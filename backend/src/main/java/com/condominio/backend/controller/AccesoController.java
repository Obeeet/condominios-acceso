package com.condominio.backend.controller;

import com.condominio.backend.service.AccesoService;
import com.condominio.backend.service.AccesoService.EscaneoResponse;
import com.condominio.backend.service.AccesoService.EvidenciaArchivoDto;
import com.condominio.backend.service.AccesoService.RegistrarEntradaManualRequest;
import com.condominio.backend.service.AccesoService.RegistroAccesoResponse;
import com.condominio.backend.service.AccesoService.ValidarQrRequest;
import com.condominio.backend.service.ReporteAccesoPdfService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/accesos")
public class AccesoController {

    private final AccesoService accesoService;
    private final ReporteAccesoPdfService reporteAccesoPdfService;

    public AccesoController(AccesoService accesoService, ReporteAccesoPdfService reporteAccesoPdfService) {
        this.accesoService = accesoService;
        this.reporteAccesoPdfService = reporteAccesoPdfService;
    }

    @GetMapping("/reporte.pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<byte[]> descargarReportePdf(
            @RequestParam(name = "periodo", defaultValue = "diario") String periodo
    ) {
        String periodoSanitizado = reporteAccesoPdfService.resolverRango(periodo).periodo();
        byte[] pdfBytes = reporteAccesoPdfService.generarPdf(periodoSanitizado);
        String filename = "reporte-accesos-" + periodoSanitizado + ".pdf";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(pdfBytes);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<RegistroAccesoResponse>> listarRecientes() {
        return ResponseEntity.ok(accesoService.listarRecientes());
    }

    @GetMapping("/historial/residente/{residenteId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<RegistroAccesoResponse>> historialDeResidente(
            @PathVariable Long residenteId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta
    ) {
        return ResponseEntity.ok(accesoService.historialDeResidente(residenteId, desde, hasta));
    }

    @GetMapping("/mi-historial")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<List<RegistroAccesoResponse>> miHistorial(
            Authentication authentication,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta
    ) {
        return ResponseEntity.ok(accesoService.miHistorial(authentication.getName(), desde, hasta));
    }

    @PostMapping("/escanear")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<EscaneoResponse> escanear(
            Authentication authentication,
            @Valid @RequestBody ValidarQrRequest request
    ) {
        return ResponseEntity.ok(accesoService.escanearQr(authentication.getName(), request));
    }

    @PostMapping("/validar-qr")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> validarQr(
            Authentication authentication,
            @Valid @RequestBody ValidarQrRequest request
    ) {
        RegistroAccesoResponse registro = accesoService.validarQrYRegistrarEntrada(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(registro);
    }

    @PostMapping("/entrada-manual")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> registrarEntradaManual(
            Authentication authentication,
            @Valid @RequestBody RegistrarEntradaManualRequest request
    ) {
        RegistroAccesoResponse registro = accesoService.registrarEntradaManual(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(registro);
    }

    @PostMapping(value = "/{id}/evidencia", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> subirEvidencia(
            @PathVariable Long id,
            Authentication authentication,
            @RequestParam("archivo") MultipartFile archivo
    ) {
        return ResponseEntity.ok(accesoService.adjuntarEvidencia(id, authentication.getName(), archivo));
    }

    @GetMapping("/{id}/evidencia")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<byte[]> verEvidencia(
            @PathVariable Long id,
            Authentication authentication
    ) {
        EvidenciaArchivoDto evidencia = accesoService.obtenerEvidencia(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        );
        return ResponseEntity.ok()
                .contentType(evidencia.mediaType())
                .body(evidencia.contenido());
    }

    @PatchMapping("/{id}/salida")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> registrarSalida(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(accesoService.registrarSalida(id, authentication.getName()));
    }

    private boolean esSoloResidente(Authentication authentication) {
        boolean tieneResidente = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_RESIDENTE".equals(a.getAuthority()));
        boolean tieneStaff = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_GUARDIA".equals(a.getAuthority()));
        return tieneResidente && !tieneStaff;
    }
}