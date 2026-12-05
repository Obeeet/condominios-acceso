package com.condominio.backend.repository;

import com.condominio.backend.model.Paquete;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface PaqueteRepository extends JpaRepository<Paquete, Long> {

    List<Paquete> findTop100ByOrderByFechaRecepcionDesc();

    List<Paquete> findByEstadoOrderByFechaRecepcionDesc(String estado);

    List<Paquete> findByUnidadIdOrderByFechaRecepcionDesc(Long unidadId);

    List<Paquete> findByFechaRecepcionBetweenOrderByFechaRecepcionDesc(LocalDateTime inicio, LocalDateTime fin);
}
