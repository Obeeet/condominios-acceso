package com.condominio.backend.repository;

import com.condominio.backend.model.RegistroAcceso;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RegistroAccesoRepository extends JpaRepository<RegistroAcceso, Long> {

    List<RegistroAcceso> findTop50ByOrderByFechaEntradaDesc();

    List<RegistroAcceso> findByUnidadIdOrderByFechaEntradaDesc(Long unidadId);

    List<RegistroAcceso> findByFechaSalidaIsNullOrderByFechaEntradaDesc();
}