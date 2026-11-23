package com.condominio.backend.controller;

import com.condominio.backend.service.UnidadService;
import com.condominio.backend.service.UnidadService.CrearUnidadRequest;
import com.condominio.backend.service.UnidadService.UnidadResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
}