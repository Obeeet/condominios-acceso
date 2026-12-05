package com.condominio.backend.controller;

import com.condominio.backend.service.InvitacionService;
import com.condominio.backend.service.InvitacionService.CrearInvitacionRequest;
import com.condominio.backend.service.InvitacionService.EvidenciaArchivoDto;
import com.condominio.backend.service.InvitacionService.InvitacionResponse;
import com.condominio.backend.service.InvitacionService.SolicitudCasetaRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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

    @PostMapping("/solicitud-caseta")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<InvitacionResponse> crearSolicitudCaseta(
            @Valid @RequestBody SolicitudCasetaRequest request
    ) {
        InvitacionResponse creada = invitacionService.crearSolicitudDesdeCaseta(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @PostMapping(value = "/{id}/evidencia", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA')")
    public ResponseEntity<InvitacionResponse> subirEvidenciaSolicitud(
            @PathVariable Long id,
            @RequestParam("archivo") MultipartFile archivo
    ) {
        return ResponseEntity.ok(invitacionService.adjuntarEvidenciaSolicitud(id, archivo));
    }

    @GetMapping("/{id}/evidencia")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<byte[]> verEvidenciaSolicitud(
            @PathVariable Long id,
            Authentication authentication
    ) {
        EvidenciaArchivoDto evidencia = invitacionService.obtenerEvidenciaSolicitud(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        );
        return ResponseEntity.ok()
                .contentType(evidencia.mediaType())
                .body(evidencia.contenido());
    }

    @GetMapping("/mias")
    @PreAuthorize("hasRole('RESIDENTE')")
    public ResponseEntity<List<InvitacionResponse>> misInvitaciones(Authentication authentication) {
        return ResponseEntity.ok(invitacionService.listarMisInvitaciones(authentication.getName()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<InvitacionResponse> obtenerPorId(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(invitacionService.obtenerPorIdParaUsuario(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        ));
    }

    @GetMapping(value = "/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<byte[]> obtenerQrPng(
            @PathVariable Long id,
            Authentication authentication
    ) {
        String codigoQr = invitacionService.obtenerQrParaUsuario(
                id,
                authentication.getName(),
                esSoloResidente(authentication)
        );
        byte[] imagenPng = qrService.generarPngBytes(codigoQr, 300, 300);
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

    private boolean esSoloResidente(Authentication authentication) {
        boolean tieneResidente = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_RESIDENTE".equals(a.getAuthority()));
        boolean tieneStaff = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_GUARDIA".equals(a.getAuthority()));
        return tieneResidente && !tieneStaff;
    }
}