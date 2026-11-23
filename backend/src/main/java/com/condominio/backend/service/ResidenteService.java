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
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class ResidenteService {

    private final ResidenteRepository residenteRepository;
    private final UsuarioRepository usuarioRepository;
    private final UnidadService unidadService;
    private final PasswordEncoder passwordEncoder;

    public ResidenteService(
            ResidenteRepository residenteRepository,
            UsuarioRepository usuarioRepository,
            UnidadService unidadService,
            PasswordEncoder passwordEncoder
    ) {
        this.residenteRepository = residenteRepository;
        this.usuarioRepository = usuarioRepository;
        this.unidadService = unidadService;
        this.passwordEncoder = passwordEncoder;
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
    public Residente buscarPorCorreoUsuario(String correo) {
        return residenteRepository.findByUsuarioCorreo(correo.trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Perfil de residente no encontrado"));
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

        Residente residente = Residente.builder()
                .usuario(usuarioGuardado)
                .unidad(unidad)
                .telefono(request.telefono() != null ? request.telefono().trim() : null)
                .build();

        return ResidenteResponse.fromEntity(residenteRepository.save(residente));
    }
}