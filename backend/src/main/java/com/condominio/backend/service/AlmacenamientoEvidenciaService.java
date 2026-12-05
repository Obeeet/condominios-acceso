package com.condominio.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AlmacenamientoEvidenciaService {

    private static final long MAX_BYTES = 5L * 1024 * 1024; // 5 MB
    private static final Set<String> EXTENSIONES_PERMITIDAS = Set.of(".jpg", ".jpeg", ".png", ".webp");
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

        String extensionOriginal = extraerExtension(archivo.getOriginalFilename());
        if (extensionOriginal != null && !EXTENSIONES_PERMITIDAS.contains(extensionOriginal)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Extensión no permitida. Solo se aceptan imágenes JPG, JPEG, PNG o WEBP"
            );
        }

        byte[] bytes;
        try {
            bytes = archivo.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer el archivo adjunto");
        }

        if (bytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo está vacío");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "La imagen supera el límite de 5 MB");
        }

        String tipoDetectado = detectarTipoPorMagicBytes(bytes);
        if (tipoDetectado == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El archivo no es una imagen real válida (JPG, PNG o WEBP)"
            );
        }

        String contentTypeDeclarado = normalizarContentType(archivo.getContentType());
        if (contentTypeDeclarado != null
                && !"application/octet-stream".equals(contentTypeDeclarado)
                && !tipoDetectado.equals(contentTypeDeclarado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El tipo MIME declarado no coincide con el contenido real de la imagen"
            );
        }

        if (extensionOriginal != null && !extensionCoincideConTipo(extensionOriginal, tipoDetectado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La extensión del archivo no coincide con el formato real de la imagen"
            );
        }

        if ("image/jpeg".equals(tipoDetectado) || "image/png".equals(tipoDetectado)) {
            validarImagenDecodificable(bytes);
        }

        String extensionSegura = EXTENSION_POR_TIPO.get(tipoDetectado);
        String nombreSeguro = UUID.randomUUID() + extensionSegura;

        try {
            Files.createDirectories(directorioEvidencias);
            Path destino = directorioEvidencias.resolve(nombreSeguro).normalize();

            if (!destino.startsWith(directorioEvidencias)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de archivo inválida");
            }

            Files.write(destino, bytes);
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
        String lower = nombreArchivo == null ? "" : nombreArchivo.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }

    private String detectarTipoPorMagicBytes(byte[] bytes) {
        // JPEG: FF D8 FF
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "image/png";
        }
        // WEBP: "RIFF" + 4 bytes + "WEBP"
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private void validarImagenDecodificable(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "La imagen está dañada o tiene un contenido falsificado"
                );
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La imagen está dañada o no es válida"
            );
        }
    }

    private String extraerExtension(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return null;
        }
        String limpio = originalFilename.trim();
        int slash = Math.max(limpio.lastIndexOf('/'), limpio.lastIndexOf('\\'));
        if (slash >= 0) {
            limpio = limpio.substring(slash + 1);
        }
        int dot = limpio.lastIndexOf('.');
        if (dot < 0 || dot == limpio.length() - 1) {
            return null;
        }
        return limpio.substring(dot).toLowerCase(Locale.ROOT);
    }

    private String normalizarContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        String base = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if ("image/jpg".equals(base)) {
            return "image/jpeg";
        }
        return base;
    }

    private boolean extensionCoincideConTipo(String extension, String tipoDetectado) {
        return switch (tipoDetectado) {
            case "image/jpeg" -> ".jpg".equals(extension) || ".jpeg".equals(extension);
            case "image/png" -> ".png".equals(extension);
            case "image/webp" -> ".webp".equals(extension);
            default -> false;
        };
    }
}