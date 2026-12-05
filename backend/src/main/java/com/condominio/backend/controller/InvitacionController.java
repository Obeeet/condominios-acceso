package com.condominio.backend.controller;

import com.condominio.backend.model.Invitacion;
import com.condominio.backend.service.InvitacionService;
import com.condominio.backend.service.InvitacionService.CrearInvitacionRequest;
import com.condominio.backend.service.InvitacionService.InvitacionResponse;
import com.condominio.backend.service.QrService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/invitaciones")
public class InvitacionController {

    private final InvitacionService invitacionService;
    private final QrService qrService;

    public InvitacionController(InvitacionService invitacionService, QrService qrService) {
        this.invitacionService = invitacionService;
        this.qrService = qrService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<List<InvitacionResponse>> listarTodas() {
        return ResponseEntity.ok(invitacionService.listarTodas());
    }

    @PostMapping
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<InvitacionResponse> crear(
            Authentication authentication,
            @Valid @RequestBody CrearInvitacionRequest request
    ) {
        InvitacionResponse creada = invitacionService.crearParaResidente(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @GetMapping("/mias")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<List<InvitacionResponse>> misInvitaciones(Authentication authentication) {
        return ResponseEntity.ok(invitacionService.listarMisInvitaciones(authentication.getName()));
    }

    @GetMapping(value = "/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<byte[]> obtenerQrPng(@PathVariable Long id) {
        Invitacion invitacion = invitacionService.buscarEntidadPorId(id);
        byte[] imagenPng = qrService.generarPngBytes(invitacion.getCodigoQr(), 300, 300);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(imagenPng);
    }

    @PatchMapping("/{id}/aprobar")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<InvitacionResponse> aprobar(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(invitacionService.decidirSolicitud(id, authentication.getName(), true));
    }

    @PatchMapping("/{id}/rechazar")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<InvitacionResponse> rechazar(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(invitacionService.decidirSolicitud(id, authentication.getName(), false));
    }

    @PatchMapping("/{id}/cancelar")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<InvitacionResponse> cancelar(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(invitacionService.cancelar(id, authentication.getName()));
    }
}