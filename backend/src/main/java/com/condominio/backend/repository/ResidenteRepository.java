package com.condominio.backend.repository;

import com.condominio.backend.model.Residente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResidenteRepository extends JpaRepository<Residente, Long> {

    Optional<Residente> findByUsuarioId(Long usuarioId);

    Optional<Residente> findByUsuarioCorreo(String correo);

    Optional<Residente> findByCodigoQr(String codigoQr);

    boolean existsByUsuarioId(Long usuarioId);

    List<Residente> findByUnidadId(Long unidadId);
}