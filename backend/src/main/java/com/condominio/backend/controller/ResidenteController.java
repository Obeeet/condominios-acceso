package com.condominio.backend.controller;

import com.condominio.backend.service.QrService;
import com.condominio.backend.service.ResidenteService;
import com.condominio.backend.service.ResidenteService.CrearResidenteRequest;
import com.condominio.backend.service.ResidenteService.ResidenteResponse;
import com.condominio.backend.model.Residente;
import com.condominio.backend.service.QrService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/residentes")
public class ResidenteController {

    private final ResidenteService residenteService;
    private final QrService qrService;
    private final String publicBaseUrl;

    public ResidenteController(
            ResidenteService residenteService,
            QrService qrService,
            @Value("${app.public-base-url:http://localhost:8088}") String publicBaseUrl
    ) {
        this.residenteService = residenteService;
        this.qrService = qrService;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @GetMapping(value = "/mi-qr", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<byte[]> obtenerMiQr(Authentication authentication) {
        Residente residente = residenteService.obtenerConQrVigente(authentication.getName());
        // El QR codifica una URL: la cámara del visitante abre /visita?r=..., y el escáner del
        // guardia/admin extrae el parámetro r (ver AccesoService.extraerCodigo).
        String contenido = publicBaseUrl + "/visita?r=" + residente.getCodigoQr();
        byte[] imagenPng = qrService.generarPngBytes(contenido, 360, 360);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header("X-QR-Expira-En", residente.getCodigoQrExpiraEn().toString())
                .body(imagenPng);
    }

    @PostMapping("/mi-qr/renovar")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<Map<String, String>> renovarMiQr(Authentication authentication) {
        Residente residente = residenteService.renovarQr(authentication.getName());
        return ResponseEntity.ok(Map.of("expiraEn", residente.getCodigoQrExpiraEn().toString()));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<ResidenteResponse>> listarTodos() {
        return ResponseEntity.ok(residenteService.listarTodos());
    }

    @GetMapping("/perfil")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<ResidenteResponse> miPerfil(Authentication authentication) {
        return ResponseEntity.ok(
                ResidenteResponse.fromEntity(residenteService.buscarPorCorreoUsuario(authentication.getName()))
        );
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResidenteResponse> crear(@Valid @RequestBody CrearResidenteRequest request) {
        ResidenteResponse creado = residenteService.crear(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }
}