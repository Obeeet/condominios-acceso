package com.condominio.backend.service;

/** Objeto plano: se procesa después del commit y en otro hilo, sin sesión de Hibernate. */
public record VerificacionCorreoEvent(
        String correoDestino,
        String nombreDestino,
        String token,
        long horasValidez
) {}
