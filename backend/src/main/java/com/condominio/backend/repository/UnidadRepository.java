package com.condominio.backend.repository;

import com.condominio.backend.model.Unidad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UnidadRepository extends JpaRepository<Unidad, Long> {

    Optional<Unidad> findByCodigo(String codigo);

    boolean existsByCodigo(String codigo);
}