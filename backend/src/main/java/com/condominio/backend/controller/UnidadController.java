package com.condominio.backend.controller;

import com.condominio.backend.service.UnidadService;
import com.condominio.backend.service.UnidadService.CrearUnidadRequest;
import com.condominio.backend.service.UnidadService.UnidadResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/unidades")
public class UnidadController {

    private final UnidadService unidadService;

    public UnidadController(UnidadService unidadService) {
        this.unidadService = unidadService;
    }

    public record CambiarEstadoRequest(
            @NotNull(message = "El estado activa es obligatorio")
            Boolean activa
    ) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'GUARDIA', 'RESIDENTE')")
    public ResponseEntity<List<UnidadResponse>> listarTodas() {
        return ResponseEntity.ok(unidadService.listarTodas());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UnidadResponse> crear(@Valid @RequestBody CrearUnidadRequest request) {
        UnidadResponse creada = unidadService.crear(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UnidadResponse> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody CambiarEstadoRequest request
    ) {
        return ResponseEntity.ok(unidadService.cambiarEstado(id, request.activa()));
    }
}