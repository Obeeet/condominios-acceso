package com.condominio.backend.controller;

import com.condominio.backend.service.InvitacionService;
import com.condominio.backend.service.InvitacionService.AutoRegistroVisitaRequest;
import com.condominio.backend.service.InvitacionService.ResidentePublicoResponse;
import com.condominio.backend.service.InvitacionService.VisitaPublicaResponse;
import com.condominio.backend.service.QrService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints sin login para el flujo del visitante:
 * escanea el QR del residente -> se anuncia -> espera aprobación -> recibe su propio QR.
 * El código de la invitación (CONDO-...) actúa como secreto del visitante.
 */
@RestController
@RequestMapping("/api/publico")
public class PublicoController {

    private final InvitacionService invitacionService;
    private final QrService qrService;

    public PublicoController(InvitacionService invitacionService, QrService qrService) {
        this.invitacionService = invitacionService;
        this.qrService = qrService;
    }

    @GetMapping("/residentes/{codigo}")
    public ResponseEntity<ResidentePublicoResponse> residente(@PathVariable String codigo) {
        return ResponseEntity.ok(invitacionService.infoResidentePublico(codigo));
    }

    @PostMapping("/visitas")
    public ResponseEntity<VisitaPublicaResponse> registrarVisita(@Valid @RequestBody AutoRegistroVisitaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(invitacionService.autoRegistrarVisita(request));
    }

    @GetMapping("/visitas/{codigoQr}")
    public ResponseEntity<VisitaPublicaResponse> estadoVisita(@PathVariable String codigoQr) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(invitacionService.consultarVisitaPublica(codigoQr));
    }

    @GetMapping(value = "/visitas/{codigoQr}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qrVisita(@PathVariable String codigoQr) {
        String codigo = invitacionService.codigoParaQrPublico(codigoQr);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG)
                .body(qrService.generarPngBytes(codigo, 320, 320));
    }
}
