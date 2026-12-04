package com.condominio.backend.controller;

import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.UsuarioRepository;
import com.condominio.backend.service.AlmacenamientoEvidenciaService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioRepository usuarioRepository;
    private final AlmacenamientoEvidenciaService almacenamientoService;

    public UsuarioController(UsuarioRepository usuarioRepository,
                             AlmacenamientoEvidenciaService almacenamientoService) {
        this.usuarioRepository = usuarioRepository;
        this.almacenamientoService = almacenamientoService;
    }

    private Usuario buscarUsuarioActual(Authentication authentication) {
        String correo = authentication.getName().trim().toLowerCase();
        return usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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