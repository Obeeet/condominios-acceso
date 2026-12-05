package com.condominio.backend.repository;

import com.condominio.backend.model.Visitante;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VisitanteRepository extends JpaRepository<Visitante, Long> {

    Optional<Visitante> findByCorreo(String correo);

    Optional<Visitante> findByIdentificacion(String identificacion);
}