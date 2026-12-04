package com.condominio.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.MediaType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AlmacenamientoEvidenciaService {

    private static final long MAX_BYTES = 5L * 1024 * 1024; // 5 MB
    private static final Set<String> TIPOS_PERMITIDOS = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );
    private static final Map<String, String> EXTENSION_POR_TIPO = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    private final Path directorioEvidencias;

    public AlmacenamientoEvidenciaService(
            @Value("${app.storage.uploads-dir:uploads}") String uploadsDir
    ) {
        this.directorioEvidencias = Paths.get(uploadsDir)
                .toAbsolutePath()
                .normalize()
                .resolve("evidencias");
    }

    public String guardarEvidencia(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debes adjuntar una imagen de evidencia");
        }

        if (archivo.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "La imagen supera el límite de 5 MB");
        }

        String contentType = archivo.getContentType();
        if (contentType == null || !TIPOS_PERMITIDOS.contains(contentType.toLowerCase())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Formato no permitido. Solo se aceptan imágenes JPG, PNG o WEBP"
            );
        }

        String extension = EXTENSION_POR_TIPO.get(contentType.toLowerCase());
        String nombreSeguro = UUID.randomUUID() + extension;

        try {
            Files.createDirectories(directorioEvidencias);
            Path destino = directorioEvidencias.resolve(nombreSeguro).normalize();

            if (!destino.startsWith(directorioEvidencias)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de archivo inválida");
            }

            Files.copy(archivo.getInputStream(), destino, StandardCopyOption.REPLACE_EXISTING);
            return nombreSeguro;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo guardar la imagen de evidencia"
            );
        }
    }

    public Path resolverArchivo(String nombreArchivo) {
        if (nombreArchivo == null || nombreArchivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El registro no tiene evidencia asociada");
        }
        Path archivo = directorioEvidencias.resolve(nombreArchivo).normalize();
        if (!archivo.startsWith(directorioEvidencias) || !Files.exists(archivo)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo de evidencia no encontrado");
        }
        return archivo;
    }

    public MediaType detectarMediaType(String nombreArchivo) {
        String lower = nombreArchivo == null ? "" : nombreArchivo.toLowerCase();
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }

}