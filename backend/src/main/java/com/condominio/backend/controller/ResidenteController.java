package com.condominio.backend.controller;

import com.condominio.backend.service.ResidenteService;
import com.condominio.backend.service.ResidenteService.CrearResidenteRequest;
import com.condominio.backend.service.ResidenteService.ResidenteResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/residentes")
public class ResidenteController {

    private final ResidenteService residenteService;

    public ResidenteController(ResidenteService residenteService) {
        this.residenteService = residenteService;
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