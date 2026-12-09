package com.condominio.backend.service;

import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Unidad;
import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.ResidenteRepository;
import com.condominio.backend.repository.UsuarioRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class ResidenteService {

    private final ResidenteRepository residenteRepository;
    private final UsuarioRepository usuarioRepository;
    private final UnidadService unidadService;
    private final PasswordEncoder passwordEncoder;
    private final long vigenciaQrDias;
    private final VerificacionCorreoService verificacionCorreoService;

    public ResidenteService(
            ResidenteRepository residenteRepository,
            UsuarioRepository usuarioRepository,
            UnidadService unidadService,
            PasswordEncoder passwordEncoder,
            @Value("${app.residente-qr.vigencia-dias:30}") long vigenciaQrDias,
            VerificacionCorreoService verificacionCorreoService
    ) {
        this.residenteRepository = residenteRepository;
        this.usuarioRepository = usuarioRepository;
        this.unidadService = unidadService;
        this.passwordEncoder = passwordEncoder;
        this.vigenciaQrDias = vigenciaQrDias;
        this.verificacionCorreoService = verificacionCorreoService;
    }

    public record CrearResidenteRequest(
            @NotBlank(message = "El nombre es obligatorio")
            String nombre,

            @NotBlank(message = "El correo es obligatorio")
            @Email(message = "El formato del correo no es válido")
            String correo,

            @NotBlank(message = "La contraseña es obligatoria")
            @Size(min = 6, message = "La contraseña debe tener al menos 6 caracteres")
            String password,

            String telefono,

            @NotNull(message = "El id de la unidad es obligatorio")
            Long unidadId
    ) {}

    public record ResidenteResponse(
            Long id,
            Long usuarioId,
            String nombre,
            String correo,
            String telefono,
            Long unidadId,
            String codigoUnidad
    ) {
        public static ResidenteResponse fromEntity(Residente residente) {
            Usuario usuario = residente.getUsuario();
            Unidad unidad = residente.getUnidad();
            return new ResidenteResponse(
                    residente.getId(),
                    usuario.getId(),
                    usuario.getNombre(),
                    usuario.getCorreo(),
                    residente.getTelefono(),
                    unidad.getId(),
                    unidad.getCodigo()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<ResidenteResponse> listarTodos() {
        return residenteRepository.findAll().stream()
                .map(ResidenteResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResidenteResponse obtenerMiPerfil(String correo) {
        return ResidenteResponse.fromEntity(buscarPorCorreoUsuario(correo));
    }

    @Transactional(readOnly = true)
    public Residente buscarPorCorreoUsuario(String correo) {
        return residenteRepository.findByUsuarioCorreo(correo.trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Perfil de residente no encontrado"));
    }

    @Transactional(readOnly = true)
    public Residente buscarPorId(Long id) {
        return residenteRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Residente no encontrado"));
    }

    @Transactional(readOnly = true)
    public Residente buscarPrimerResidenteActivoPorUnidad(Long unidadId) {
        return residenteRepository.findByUnidadId(unidadId).stream()
                .filter(r -> r.getUsuario() != null && Boolean.TRUE.equals(r.getUsuario().getActivo()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "La unidad seleccionada no tiene residentes activos para autorizar la visita"
                ));
    }

    @Transactional(readOnly = true)
    public List<String> obtenerCorreosActivosPorUnidad(Long unidadId) {
        return residenteRepository.findByUnidadId(unidadId).stream()
                .filter(r -> r.getUsuario() != null
                        && Boolean.TRUE.equals(r.getUsuario().getActivo())
                        && r.getUsuario().getCorreo() != null
                        && !r.getUsuario().getCorreo().isBlank())
                .map(r -> r.getUsuario().getCorreo().trim())
                .distinct()
                .toList();
    }

    /** Resuelve un QR de residente. Un QR renovado deja de existir; uno vencido se rechaza. */
    @Transactional(readOnly = true)
    public Residente buscarPorCodigoQr(String codigoQr) {
        Residente residente = residenteRepository.findByCodigoQr(codigoQr.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Código de residente no válido"));

        if (!residente.getCodigoQrExpiraEn().isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "El QR del residente está vencido. Debe abrir su panel para renovarlo"
            );
        }
        return residente;
    }

    /** Devuelve el residente con un QR vigente: si el actual ya venció, se renueva solo. */
    @Transactional
    public Residente obtenerConQrVigente(String correo) {
        Residente residente = buscarPorCorreoUsuario(correo);
        if (!residente.getCodigoQrExpiraEn().isAfter(LocalDateTime.now())) {
            rotarQr(residente);
        }
        return residente;
    }

    /** Renovación manual (p. ej. si el QR se filtró): el código anterior deja de funcionar. */
    @Transactional
    public Residente renovarQr(String correo) {
        Residente residente = buscarPorCorreoUsuario(correo);
        rotarQr(residente);
        return residente;
    }

    private void rotarQr(Residente residente) {
        residente.setCodigoQr("RES-" + UUID.randomUUID());
        residente.setCodigoQrExpiraEn(LocalDateTime.now().plusDays(vigenciaQrDias));
        residenteRepository.save(residente);
    }

    @Transactional
    public ResidenteResponse crear(CrearResidenteRequest request) {
        String correoNormalizado = request.correo().trim().toLowerCase();
        if (usuarioRepository.existsByCorreo(correoNormalizado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un usuario con ese correo");
        }

        Unidad unidad = unidadService.buscarEntidadPorId(request.unidadId());
        if (!Boolean.TRUE.equals(unidad.getActiva())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La unidad seleccionada está inactiva");
        }

        Usuario usuario = Usuario.builder()
                .nombre(request.nombre().trim())
                .correo(correoNormalizado)
                .passwordHash(passwordEncoder.encode(request.password()))
                .rol("RESIDENTE")
                .activo(true)
                .build();
        Usuario usuarioGuardado = usuarioRepository.save(usuario);
        verificacionCorreoService.enviarVerificacion(usuarioGuardado);

        Residente residente = Residente.builder()
                .usuario(usuarioGuardado)
                .unidad(unidad)
                .telefono(request.telefono() != null ? request.telefono().trim() : null)
                .codigoQr("RES-" + UUID.randomUUID())
                .codigoQrExpiraEn(LocalDateTime.now().plusDays(vigenciaQrDias))
                .build();

        return ResidenteResponse.fromEntity(residenteRepository.save(residente));
    }
}