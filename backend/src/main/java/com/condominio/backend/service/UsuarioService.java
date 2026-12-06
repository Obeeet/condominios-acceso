package com.condominio.backend.service;

import com.condominio.backend.model.Usuario;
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

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class UsuarioService {

    private static final Set<String> ROLES_STAFF = Set.of("ADMIN", "GUARDIA");

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final VerificacionCorreoService verificacionCorreoService;

    public UsuarioService(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            VerificacionCorreoService verificacionCorreoService
    ) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.verificacionCorreoService = verificacionCorreoService;
    }

    public record CrearUsuarioStaffRequest(
            @NotBlank(message = "El nombre es obligatorio")
            @Size(max = 120, message = "El nombre es demasiado largo")
            String nombre,

            @NotBlank(message = "El correo es obligatorio")
            @Email(message = "El formato del correo no es válido")
            @Size(max = 150, message = "El correo es demasiado largo")
            String correo,

            @NotBlank(message = "La contraseña es obligatoria")
            @Size(min = 6, message = "La contraseña debe tener al menos 6 caracteres")
            String password,

            @NotBlank(message = "El rol es obligatorio")
            String rol
    ) {}

    public record CambiarEstadoUsuarioRequest(
            @NotNull(message = "El campo activo es obligatorio")
            Boolean activo
    ) {}

    public record UsuarioResponse(
            Long id,
            String nombre,
            String correo,
            String rol,
            Boolean activo,
            Boolean correoVerificado,
            LocalDateTime creadoEn
    ) {
        public static UsuarioResponse fromEntity(Usuario u) {
            return new UsuarioResponse(
                    u.getId(),
                    u.getNombre(),
                    u.getCorreo(),
                    u.getRol(),
                    u.getActivo(),
                    u.getCorreoVerificado(),
                    u.getCreadoEn()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listarTodos() {
        return usuarioRepository.findAll().stream()
                .sorted(Comparator.comparing(Usuario::getId))
                .map(UsuarioResponse::fromEntity)
                .toList();
    }

    @Transactional
    public UsuarioResponse crearStaff(CrearUsuarioStaffRequest request) {
        String correoNormalizado = request.correo().trim().toLowerCase(Locale.ROOT);
        if (usuarioRepository.existsByCorreo(correoNormalizado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un usuario con ese correo");
        }

        String rolNormalizado = request.rol().trim().toUpperCase(Locale.ROOT);
        if ("RESIDENTE".equals(rolNormalizado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Para crear residentes vinculados a una unidad usa el endpoint /api/residentes"
            );
        }
        if (!ROLES_STAFF.contains(rolNormalizado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rol inválido para personal. Valores permitidos: ADMIN, GUARDIA"
            );
        }

        Usuario nuevo = Usuario.builder()
                .nombre(request.nombre().trim())
                .correo(correoNormalizado)
                .passwordHash(passwordEncoder.encode(request.password()))
                .rol(rolNormalizado)
                .activo(true)
                .build();

        Usuario guardado = usuarioRepository.save(nuevo);
        verificacionCorreoService.enviarVerificacion(guardado);
        return UsuarioResponse.fromEntity(guardado);
    }

    @Transactional
    public void reenviarVerificacion(Long id) {
        verificacionCorreoService.reenviarComoAdmin(id);
    }

    @Transactional
    public UsuarioResponse verificarCorreoManualmente(Long id) {
        return UsuarioResponse.fromEntity(verificacionCorreoService.verificarManualmente(id));
    }

    @Transactional
    public UsuarioResponse cambiarEstado(Long id, boolean activo, String correoAdminActual) {
        Usuario objetivo = usuarioRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        String correoActual = correoAdminActual != null ? correoAdminActual.trim().toLowerCase(Locale.ROOT) : "";
        if (!activo && objetivo.getCorreo().equalsIgnoreCase(correoActual)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "No puedes desactivar tu propia cuenta de administrador"
            );
        }

        objetivo.setActivo(activo);
        return UsuarioResponse.fromEntity(usuarioRepository.save(objetivo));
    }
}
