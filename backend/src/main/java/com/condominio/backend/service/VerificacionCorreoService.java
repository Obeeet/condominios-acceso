package com.condominio.backend.service;

import com.condominio.backend.model.TokenVerificacionCorreo;
import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.TokenVerificacionCorreoRepository;
import com.condominio.backend.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class VerificacionCorreoService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UsuarioRepository usuarioRepository;
    private final TokenVerificacionCorreoRepository tokenRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final long horasValidez;
    private final long segundosEntreReenvios;
    private final boolean requerida;

    public VerificacionCorreoService(
            UsuarioRepository usuarioRepository,
            TokenVerificacionCorreoRepository tokenRepository,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.verificacion.token-horas:24}") long horasValidez,
            @Value("${app.verificacion.reenvio-segundos:60}") long segundosEntreReenvios,
            @Value("${app.verificacion.requerida:true}") boolean requerida
    ) {
        this.usuarioRepository = usuarioRepository;
        this.tokenRepository = tokenRepository;
        this.eventPublisher = eventPublisher;
        this.horasValidez = horasValidez;
        this.segundosEntreReenvios = segundosEntreReenvios;
        this.requerida = requerida;
    }

    /** Si es false (p. ej. en desarrollo sin SMTP), el login no exige correo verificado. */
    public boolean esRequerida() {
        return requerida;
    }

    /** Genera un token nuevo (invalidando los anteriores) y encola el correo para después del commit. */
    @Transactional
    public void enviarVerificacion(Usuario usuario) {
        LocalDateTime ahora = LocalDateTime.now();
        invalidarPendientes(usuario.getId(), ahora);

        String token = generarToken();
        tokenRepository.save(TokenVerificacionCorreo.builder()
                .usuario(usuario)
                .tokenHash(hash(token))
                .expiraEn(ahora.plusHours(horasValidez))
                .build());

        eventPublisher.publishEvent(new VerificacionCorreoEvent(
                usuario.getCorreo(),
                usuario.getNombre(),
                token,
                horasValidez
        ));
    }

    @Transactional
    public void verificar(String tokenCrudo) {
        TokenVerificacionCorreo token = tokenRepository.findByTokenHash(hash(tokenCrudo.trim()))
                .orElseThrow(this::enlaceInvalido);

        Usuario usuario = token.getUsuario();
        LocalDateTime ahora = LocalDateTime.now();

        if (token.getUsadoEn() != null) {
            // Doble clic o recarga: si la cuenta ya quedó verificada con este enlace, no es un error.
            if (Boolean.TRUE.equals(usuario.getCorreoVerificado())) {
                return;
            }
            throw enlaceInvalido();
        }

        if (token.getExpiraEn().isBefore(ahora)) {
            throw new ResponseStatusException(
                    HttpStatus.GONE,
                    "El enlace expiró. Inicia sesión para solicitar uno nuevo"
            );
        }

        token.setUsadoEn(ahora);
        tokenRepository.save(token);
        marcarVerificado(usuario, ahora);
        invalidarPendientes(usuario.getId(), ahora);
    }

    /**
     * Reenvío público. Nunca revela si el correo existe: siempre responde igual, y solo envía
     * si la cuenta existe, está activa, sigue sin verificar y pasó el tiempo mínimo entre envíos.
     */
    @Transactional
    public void reenviarPorCorreo(String correo) {
        usuarioRepository.findByCorreo(correo.trim().toLowerCase(Locale.ROOT)).ifPresent(usuario -> {
            if (Boolean.TRUE.equals(usuario.getCorreoVerificado()) || !Boolean.TRUE.equals(usuario.getActivo())) {
                return;
            }
            LocalDateTime limite = LocalDateTime.now().minusSeconds(segundosEntreReenvios);
            boolean muyReciente = tokenRepository.findFirstByUsuarioIdOrderByCreadoEnDesc(usuario.getId())
                    .map(t -> t.getCreadoEn().isAfter(limite))
                    .orElse(false);
            if (!muyReciente) {
                enviarVerificacion(usuario);
            }
        });
    }

    @Transactional
    public void reenviarComoAdmin(Long usuarioId) {
        Usuario usuario = buscarUsuario(usuarioId);
        if (Boolean.TRUE.equals(usuario.getCorreoVerificado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cuenta ya tiene el correo verificado");
        }
        enviarVerificacion(usuario);
    }

    /** Para cuentas cuyo dueño no puede recibir correo (o SMTP caído): el admin confirma a mano. */
    @Transactional
    public Usuario verificarManualmente(Long usuarioId) {
        Usuario usuario = buscarUsuario(usuarioId);
        LocalDateTime ahora = LocalDateTime.now();
        marcarVerificado(usuario, ahora);
        invalidarPendientes(usuario.getId(), ahora);
        return usuario;
    }

    private void marcarVerificado(Usuario usuario, LocalDateTime ahora) {
        usuario.setCorreoVerificado(true);
        usuario.setCorreoVerificadoEn(ahora);
        usuarioRepository.save(usuario);
    }

    private void invalidarPendientes(Long usuarioId, LocalDateTime ahora) {
        var pendientes = tokenRepository.findByUsuarioIdAndUsadoEnIsNull(usuarioId);
        pendientes.forEach(t -> t.setUsadoEn(ahora));
        tokenRepository.saveAll(pendientes);
    }

    private Usuario buscarUsuario(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private ResponseStatusException enlaceInvalido() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "El enlace de verificación no es válido o ya fue utilizado"
        );
    }

    private static String generarToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String valor) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
