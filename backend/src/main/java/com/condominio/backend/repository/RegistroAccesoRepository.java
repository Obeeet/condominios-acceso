package com.condominio.backend.repository;

import com.condominio.backend.model.RegistroAcceso;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RegistroAccesoRepository extends JpaRepository<RegistroAcceso, Long> {

    List<RegistroAcceso> findTop50ByOrderByFechaEntradaDesc();

    List<RegistroAcceso> findByUnidadIdOrderByFechaEntradaDesc(Long unidadId);

    List<RegistroAcceso> findByFechaSalidaIsNullOrderByFechaEntradaDesc();

    /** Accesos del propio residente más los de los visitantes que invitó, dentro de [desde, hasta). */
    @Query("""
            select r from RegistroAcceso r
            left join r.residente res
            left join r.invitacion inv
            left join inv.residente invRes
            where (res.id = :residenteId or invRes.id = :residenteId)
              and r.fechaEntrada >= :desde and r.fechaEntrada < :hasta
            order by r.fechaEntrada desc
            """)
    List<RegistroAcceso> findHistorialResidente(
            @Param("residenteId") Long residenteId,
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta
    );

    Optional<RegistroAcceso> findFirstByResidenteIdAndFechaSalidaIsNullOrderByFechaEntradaDesc(Long residenteId);
}