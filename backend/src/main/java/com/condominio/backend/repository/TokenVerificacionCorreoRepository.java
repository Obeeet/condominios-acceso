package com.condominio.backend.repository;

import com.condominio.backend.model.TokenVerificacionCorreo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TokenVerificacionCorreoRepository extends JpaRepository<TokenVerificacionCorreo, Long> {

    Optional<TokenVerificacionCorreo> findByTokenHash(String tokenHash);

    List<TokenVerificacionCorreo> findByUsuarioIdAndUsadoEnIsNull(Long usuarioId);

    Optional<TokenVerificacionCorreo> findFirstByUsuarioIdOrderByCreadoEnDesc(Long usuarioId);
}
