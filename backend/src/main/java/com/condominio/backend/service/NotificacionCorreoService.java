package com.condominio.backend.service;

import com.condominio.backend.model.Invitacion;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

@Service
public class NotificacionCorreoService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionCorreoService.class);
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaMailSender mailSender;
    private final QrService qrService;
    private final boolean mailEnabled;
    private final String fromAddress;

    public NotificacionCorreoService(
            JavaMailSender mailSender,
            QrService qrService,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@condominios.local}") String fromAddress
    ) {
        this.mailSender = mailSender;
        this.qrService = qrService;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
    }

    public void enviarInvitacionConQr(Invitacion invitacion) {
        if (invitacion.getCorreoVisitante() == null || invitacion.getCorreoVisitante().isBlank()) {
            log.info("Invitación {} sin correo de visitante; se omite envío de correo.", invitacion.getCodigoQr());
            return;
        }

        if (!mailEnabled) {
            log.info(
                    "[MAIL DESHABILITADO] Invitación QR {} preparada para {} (Unidad {}, vigencia {} - {})",
                    invitacion.getCodigoQr(),
                    invitacion.getCorreoVisitante(),
                    invitacion.getUnidad().getCodigo(),
                    invitacion.getVigenciaInicio().format(FORMATO),
                    invitacion.getVigenciaFin().format(FORMATO)
            );
            return;
        }

        try {
            byte[] qrPng = qrService.generarPngBytes(invitacion.getCodigoQr(), 320, 320);

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(invitacion.getCorreoVisitante());
            helper.setSubject("Tu pase de acceso QR - Unidad " + invitacion.getUnidad().getCodigo());

            String html = """
                    <div style="font-family: Arial, sans-serif; line-height: 1.5;">
                      <h2>Acceso autorizado - %s</h2>
                      <p>Hola <strong>%s</strong>, <strong>%s</strong> te ha generado una invitación de tipo <strong>%s</strong>.</p>
                      <p><strong>Código QR:</strong> %s</p>
                      <p><strong>Vigencia:</strong> %s a %s</p>
                      <p>Presenta este código QR en caseta al ingresar.</p>
                      <img src="cid:qrImage" alt="Código QR de acceso" style="width:220px;height:220px;" />
                    </div>
                    """.formatted(
                    invitacion.getUnidad().getCodigo(),
                    invitacion.getNombreVisitante(),
                    invitacion.getResidente().getUsuario().getNombre(),
                    invitacion.getTipoVisita(),
                    invitacion.getCodigoQr(),
                    invitacion.getVigenciaInicio().format(FORMATO),
                    invitacion.getVigenciaFin().format(FORMATO)
            );

            helper.setText(html, true);
            helper.addInline("qrImage", new ByteArrayResource(qrPng), "image/png");

            mailSender.send(message);
            log.info("Correo con QR enviado a {} para invitación {}", invitacion.getCorreoVisitante(), invitacion.getCodigoQr());
        } catch (Exception ex) {
            log.error("No se pudo enviar el correo de invitación {}: {}", invitacion.getCodigoQr(), ex.getMessage());
        }
    }
}