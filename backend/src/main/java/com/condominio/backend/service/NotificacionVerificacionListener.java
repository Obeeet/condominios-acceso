package com.condominio.backend.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envía el correo solo si la transacción que creó la cuenta/token se confirmó (AFTER_COMMIT),
 * y sin bloquear la petición. Un fallo del SMTP nunca revierte la creación de la cuenta.
 */
@Component
public class NotificacionVerificacionListener {

    private final NotificacionVerificacionService notificacionVerificacionService;

    public NotificacionVerificacionListener(NotificacionVerificacionService notificacionVerificacionService) {
        this.notificacionVerificacionService = notificacionVerificacionService;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void alSolicitarVerificacion(VerificacionCorreoEvent evento) {
        notificacionVerificacionService.enviarVerificacion(evento);
    }
}
