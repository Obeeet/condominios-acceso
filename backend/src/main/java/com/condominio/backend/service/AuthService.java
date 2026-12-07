package com.condominio.backend.service;

import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.UsuarioRepository;
import com.condominio.backend.security.JwtService;
import com.condominio.backend.service.GoogleIdTokenVerifier.GoogleIdentity;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final VerificacionCorreoService verificacionCorreoService;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;

    public AuthService(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            VerificacionCorreoService verificacionCorreoService,
            GoogleIdTokenVerifier googleIdTokenVerifier
    ) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.verificacionCorreoService = verificacionCorreoService;
        this.googleIdTokenVerifier = googleIdTokenVerifier;
    }

    public record LoginRequest(
            @NotBlank(message = "El correo es obligatorio")
            @Email(message = "El formato del correo no es válido")
            String correo,

            @NotBlank(message = "La contraseña es obligatoria")
            String password
    ) {}

    public record LoginResponse(
            String token,
            String tipo,
            Long usuarioId,
            String nombre,
            String correo,
            String rol
    ) {}

    public LoginResponse login(LoginRequest request) {
        Usuario usuario = usuarioRepository.findByCorreo(request.correo().trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales inválidas"));

        if (!Boolean.TRUE.equals(usuario.getActivo())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "El usuario está inactivo");
        }

        if (!passwordEncoder.matches(request.password(), usuario.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales inválidas");
        }

        // Se revisa DESPUÉS de la contraseña: quien no la conoce no averigua si la cuenta está verificada.
        // 403 (y no 401) permite que el login ofrezca "Reenviar enlace de verificación".
        if (verificacionCorreoService.esRequerida() && !Boolean.TRUE.equals(usuario.getCorreoVerificado())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Debes verificar tu correo antes de iniciar sesión. Revisa tu bandeja o solicita un nuevo enlace"
            );
        }

        return crearRespuesta(usuario);
    }

    /**
     * Entrada con Google SOLO para cuentas que ya existen: no se crean usuarios ni roles desde aquí.
     * Si Google confirma el correo, también queda probada la propiedad de ese buzón, así que la cuenta
     * se marca como verificada.
     */
    public LoginResponse loginConGoogle(String credential) {
        GoogleIdentity identidad = googleIdTokenVerifier.verificar(credential);

        Usuario usuario = usuarioRepository.findByCorreo(identidad.email())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Esta cuenta de Google no está registrada en el condominio. "
                                + "Pide al administrador que te dé de alta con este correo"
                ));

        if (!Boolean.TRUE.equals(usuario.getActivo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El usuario está inactivo");
        }

        if (!Boolean.TRUE.equals(usuario.getCorreoVerificado())) {
            usuario.setCorreoVerificado(true);
            usuario.setCorreoVerificadoEn(LocalDateTime.now());
            usuarioRepository.save(usuario);
        }

        return crearRespuesta(usuario);
    }

    private LoginResponse crearRespuesta(Usuario usuario) {
        String token = jwtService.generateToken(usuario);
        return new LoginResponse(
                token,
                "Bearer",
                usuario.getId(),
                usuario.getNombre(),
                usuario.getCorreo(),
                usuario.getRol()
        );
    }
}