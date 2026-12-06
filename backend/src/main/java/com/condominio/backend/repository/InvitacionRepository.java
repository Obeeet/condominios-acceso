package com.condominio.backend.repository;

import com.condominio.backend.model.Invitacion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvitacionRepository extends JpaRepository<Invitacion, Long> {

    Optional<Invitacion> findByCodigoQr(String codigoQr);

    boolean existsByCodigoQr(String codigoQr);

    List<Invitacion> findByResidenteIdOrderByCreadoEnDesc(Long residenteId);

    List<Invitacion> findByUnidadIdAndEstadoOrderByCreadoEnDesc(Long unidadId, String estado);

    long countByResidenteIdAndEstado(Long residenteId, String estado);
}