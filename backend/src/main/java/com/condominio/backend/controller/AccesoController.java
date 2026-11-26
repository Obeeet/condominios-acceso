package com.condominio.backend.controller;

import com.condominio.backend.service.AccesoService;
import com.condominio.backend.service.AccesoService.EvidenciaArchivoDto;
import com.condominio.backend.service.AccesoService.RegistrarEntradaManualRequest;
import com.condominio.backend.service.AccesoService.RegistroAccesoResponse;
import com.condominio.backend.service.AccesoService.ValidarQrRequest;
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

import java.util.List;

@RestController
@RequestMapping("/api/accesos")
public class AccesoController {

    private final AccesoService accesoService;

    public AccesoController(AccesoService accesoService) {
        this.accesoService = accesoService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<RegistroAccesoResponse>> listarRecientes() {
        return ResponseEntity.ok(accesoService.listarRecientes());
    }

    @PostMapping("/validar-qr")
    @PreAuthorize("hasRole('GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> validarQr(
            Authentication authentication,
            @Valid @RequestBody ValidarQrRequest request
    ) {
        RegistroAccesoResponse registro = accesoService.validarQrYRegistrarEntrada(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(registro);
    }

    @PostMapping("/entrada-manual")
    @PreAuthorize("hasRole('GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> registrarEntradaManual(
            Authentication authentication,
            @Valid @RequestBody RegistrarEntradaManualRequest request
    ) {
        RegistroAccesoResponse registro = accesoService.registrarEntradaManual(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(registro);
    }

    @PostMapping(value = "/{id}/evidencia", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> subirEvidencia(
            @PathVariable Long id,
            Authentication authentication,
            @RequestParam("archivo") MultipartFile archivo
    ) {
        return ResponseEntity.ok(accesoService.adjuntarEvidencia(id, authentication.getName(), archivo));
    }

    @GetMapping("/{id}/evidencia")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<byte[]> verEvidencia(@PathVariable Long id) {
        EvidenciaArchivoDto evidencia = accesoService.obtenerEvidencia(id);
        return ResponseEntity.ok()
                .contentType(evidencia.mediaType())
                .body(evidencia.contenido());
    }

    @PatchMapping("/{id}/salida")
    @PreAuthorize("hasRole('GUARDIA')")
    public ResponseEntity<RegistroAccesoResponse> registrarSalida(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(accesoService.registrarSalida(id, authentication.getName()));
    }
}