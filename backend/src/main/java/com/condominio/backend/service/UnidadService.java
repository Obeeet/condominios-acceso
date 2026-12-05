package com.condominio.backend.service;

import com.condominio.backend.model.Unidad;
import com.condominio.backend.repository.UnidadRepository;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class UnidadService {

    private final UnidadRepository unidadRepository;

    public UnidadService(UnidadRepository unidadRepository) {
        this.unidadRepository = unidadRepository;
    }

    public record CrearUnidadRequest(
            @NotBlank(message = "El código de la unidad es obligatorio")
            String codigo,
            String torreOCalle,
            @NotBlank(message = "El número o lote es obligatorio")
            String numeroOLote
    ) {}

    public record UnidadResponse(
            Long id,
            String codigo,
            String torreOCalle,
            String numeroOLote,
            Boolean activa
    ) {
        public static UnidadResponse fromEntity(Unidad unidad) {
            return new UnidadResponse(
                    unidad.getId(),
                    unidad.getCodigo(),
                    unidad.getTorreOCalle(),
                    unidad.getNumeroOLote(),
                    unidad.getActiva()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<UnidadResponse> listarTodas() {
        return unidadRepository.findAll().stream()
                .map(UnidadResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public Unidad buscarEntidadPorId(Long id) {
        return unidadRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unidad no encontrada"));
    }

    @Transactional
    public UnidadResponse crear(CrearUnidadRequest request) {
        String codigoNormalizado = request.codigo().trim().toUpperCase();
        if (unidadRepository.existsByCodigo(codigoNormalizado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una unidad con ese código");
        }

        Unidad unidad = Unidad.builder()
                .codigo(codigoNormalizado)
                .torreOCalle(request.torreOCalle() != null ? request.torreOCalle().trim() : null)
                .numeroOLote(request.numeroOLote().trim())
                .activa(true)
                .build();

        return UnidadResponse.fromEntity(unidadRepository.save(unidad));
    }

    @Transactional
    public UnidadResponse cambiarEstado(Long id, boolean activa) {
        Unidad unidad = buscarEntidadPorId(id);
        unidad.setActiva(activa);
        return UnidadResponse.fromEntity(unidadRepository.save(unidad));
    }
}
