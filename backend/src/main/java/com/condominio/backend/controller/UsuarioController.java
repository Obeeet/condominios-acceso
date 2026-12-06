package com.condominio.backend.controller;

import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.UsuarioRepository;
import com.condominio.backend.service.AlmacenamientoEvidenciaService;
import com.condominio.backend.service.UsuarioService;
import com.condominio.backend.service.UsuarioService.CambiarEstadoUsuarioRequest;
import com.condominio.backend.service.UsuarioService.CrearUsuarioStaffRequest;
import com.condominio.backend.service.UsuarioService.UsuarioResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioRepository usuarioRepository;
    private final AlmacenamientoEvidenciaService almacenamientoService;
    private final UsuarioService usuarioService;

    public UsuarioController(
            UsuarioRepository usuarioRepository,
            AlmacenamientoEvidenciaService almacenamientoService,
            UsuarioService usuarioService
    ) {
        this.usuarioRepository = usuarioRepository;
        this.almacenamientoService = almacenamientoService;
        this.usuarioService = usuarioService;
    }

    private Usuario buscarUsuarioActual(Authentication authentication) {
        String correo = authentication.getName().trim().toLowerCase();
        return usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UsuarioResponse>> listarTodos() {
        return ResponseEntity.ok(usuarioService.listarTodos());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UsuarioResponse> crearStaff(@Valid @RequestBody CrearUsuarioStaffRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(usuarioService.crearStaff(request));
    }

    @PostMapping("/{id}/reenviar-verificacion")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> reenviarVerificacion(@PathVariable Long id) {
        usuarioService.reenviarVerificacion(id);
        return ResponseEntity.accepted().body(Map.of("message", "Enlace de verificación enviado"));
    }

    @PatchMapping("/{id}/verificar-correo")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UsuarioResponse> verificarCorreoManualmente(@PathVariable Long id) {
        return ResponseEntity.ok(usuarioService.verificarCorreoManualmente(id));
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UsuarioResponse> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody CambiarEstadoUsuarioRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(usuarioService.cambiarEstado(id, request.activo(), authentication.getName()));
    }

    @PostMapping(value = "/mi-foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> subirMiFoto(
            @RequestParam("archivo") MultipartFile archivo,
            Authentication authentication) {
        Usuario usuario = buscarUsuarioActual(authentication);
        String nombreGuardado = almacenamientoService.guardarEvidencia(archivo);
        usuario.setFotoPerfilArchivo(nombreGuardado);
        usuarioRepository.save(usuario);
        return ResponseEntity.ok(Map.of("archivo", nombreGuardado));
    }

    @GetMapping("/mi-foto")
    public ResponseEntity<byte[]> obtenerMiFoto(Authentication authentication) throws Exception {
        Usuario usuario = buscarUsuarioActual(authentication);
        if (usuario.getFotoPerfilArchivo() == null || usuario.getFotoPerfilArchivo().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El usuario no tiene foto de perfil");
        }
        Path ruta = almacenamientoService.resolverArchivo(usuario.getFotoPerfilArchivo());
        byte[] bytes = Files.readAllBytes(ruta);
        MediaType mediaType = almacenamientoService.detectarMediaType(usuario.getFotoPerfilArchivo());
        return ResponseEntity.ok()
                .contentType(mediaType)
                .body(bytes);
    }
}