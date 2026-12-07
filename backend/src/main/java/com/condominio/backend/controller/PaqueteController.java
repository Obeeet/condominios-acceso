package com.condominio.backend.controller;

import com.condominio.backend.service.PaqueteService;
import com.condominio.backend.service.PaqueteService.EntregarPaqueteRequest;
import com.condominio.backend.service.PaqueteService.FotoPaqueteDto;
import com.condominio.backend.service.PaqueteService.PaqueteResponse;
import com.condominio.backend.service.PaqueteService.RegistrarPaqueteRequest;
import com.condominio.backend.service.ReportePaquetePdfService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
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

import java.util.List;

@RestController
@RequestMapping("/api/paquetes")
public class PaqueteController {

    private final PaqueteService paqueteService;
    private final ReportePaquetePdfService reportePaquetePdfService;

    public PaqueteController(PaqueteService paqueteService, ReportePaquetePdfService reportePaquetePdfService) {
        this.paqueteService = paqueteService;
        this.reportePaquetePdfService = reportePaquetePdfService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<PaqueteResponse> registrarRecepcion(
            Authentication authentication,
            @Valid @RequestBody RegistrarPaqueteRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paqueteService.registrarRecepcion(authentication.getName(), request));
    }

    @PostMapping(value = "/{id}/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<PaqueteResponse> subirFoto(
            @PathVariable Long id,
            Authentication authentication,
            @RequestParam("archivo") MultipartFile archivo
    ) {
        return ResponseEntity.ok(paqueteService.adjuntarFoto(id, authentication.getName(), archivo));
    }

    @GetMapping("/{id}/foto")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<byte[]> verFoto(
            @PathVariable Long id,
            Authentication authentication
    ) {
        FotoPaqueteDto foto = paqueteService.obtenerFoto(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        );
        return ResponseEntity.ok()
                .contentType(foto.mediaType())
                .body(foto.contenido());
    }

    @PatchMapping("/{id}/entregar")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<PaqueteResponse> marcarEntregado(
            @PathVariable Long id,
            Authentication authentication,
            @Valid @RequestBody EntregarPaqueteRequest request
    ) {
        return ResponseEntity.ok(paqueteService.marcarEntregado(id, authentication.getName(), request));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<PaqueteResponse>> listarTodos(
            @RequestParam(required = false) String estado
    ) {
        return ResponseEntity.ok(paqueteService.listarTodos(estado));
    }

    @GetMapping("/mios")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<List<PaqueteResponse>> misPaquetes(Authentication authentication) {
        return ResponseEntity.ok(paqueteService.listarMisPaquetes(authentication.getName()));
    }

    @GetMapping("/unidad/{unidadId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<List<PaqueteResponse>> listarPorUnidad(
            @PathVariable Long unidadId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(paqueteService.listarPorUnidad(
                unidadId,
                authentication.getName(),
                esSoloResidente(authentication)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<PaqueteResponse> obtenerPorId(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(paqueteService.obtenerPorId(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        ));
    }

    @GetMapping("/reporte.pdf")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> descargarReportePdf(
            @RequestParam(name = "periodo", defaultValue = "diario") String periodo
    ) {
        String periodoSanitizado = reportePaquetePdfService.resolverRango(periodo).periodo();
        byte[] pdfBytes = reportePaquetePdfService.generarPdf(periodoSanitizado);
        String filename = "reporte-paquetes-" + periodoSanitizado + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(pdfBytes);
    }

    private boolean esSoloResidente(Authentication authentication) {
        boolean tieneResidente = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_RESIDENTE".equals(a.getAuthority()));
        boolean tieneStaff = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_GUARDIA".equals(a.getAuthority()));
        return tieneResidente && !tieneStaff;
    }
}
