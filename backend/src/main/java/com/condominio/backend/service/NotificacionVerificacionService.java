package com.condominio.backend.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.util.Locale;

@Service
public class NotificacionVerificacionService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionVerificacionService.class);

    private final JavaMailSender mailSender;
    private final BrevoEmailClient brevoEmailClient;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final String publicBaseUrl;

    public NotificacionVerificacionService(
            JavaMailSender mailSender,
            BrevoEmailClient brevoEmailClient,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@condominios.local}") String fromAddress,
            @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl
    ) {
        this.mailSender = mailSender;
        this.brevoEmailClient = brevoEmailClient;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public void enviarVerificacion(VerificacionCorreoEvent evento) {
        String destino = evento.correoDestino() == null ? "" : evento.correoDestino().trim();
        if (destino.isEmpty() || destino.toLowerCase(Locale.ROOT).endsWith(".local")) {
            log.info("[MAIL OMITIDO - DOMINIO .local] Verificación omitida para {}", destino);
            return;
        }

        if (!mailEnabled) {
            // El enlace lleva un secreto: no se escribe en los logs.
            log.info("[MAIL DESHABILITADO] Verificación de correo pendiente para {}", destino);
            return;
        }

        // El token solo usa caracteres URL-safe (A-Z a-z 0-9 - _), no necesita codificarse.
        String enlace = publicBaseUrl + "/verificar-correo?token=" + evento.token();
        String nombre = HtmlUtils.htmlEscape(evento.nombreDestino());

        String html = "<div style=\"background:#f4f1ea;padding:24px;font-family:Arial,sans-serif;color:#222\">"
                + "<div style=\"max-width:520px;margin:0 auto;background:#fff\">"
                + "<div style=\"background:#111;color:#fff;padding:18px 24px;font-size:18px\">Condominios Acceso</div>"
                + "<div style=\"padding:24px;line-height:1.5;font-size:14px\">"
                + "<p>Hola " + nombre + ",</p>"
                + "<p>Se creó una cuenta con este correo en el sistema de control de acceso del condominio. "
                + "Confirma que es tuyo para poder iniciar sesión.</p>"
                + "<p style=\"margin:24px 0\"><a href=\"" + enlace + "\" "
                + "style=\"background:#111;color:#fff;text-decoration:none;padding:10px 18px;"
                + "border-radius:4px;font-size:14px;display:inline-block\">Verificar mi correo</a></p>"
                + "<p style=\"color:#666;font-size:12px\">Si el botón no funciona, copia este enlace en tu navegador:<br>"
                + "<span style=\"word-break:break-all\">" + enlace + "</span></p>"
                + "<p style=\"color:#666;font-size:12px\">El enlace caduca en " + evento.horasValidez()
                + " horas y solo puede usarse una vez.</p>"
                + "</div>"
                + "<div style=\"padding:14px 24px;border-top:1px solid #eee;color:#888;font-size:12px\">"
                + "Si no esperabas este correo, ignóralo: nadie podrá usar la cuenta sin verificarlo.</div>"
                + "</div></div>";

        if (brevoEmailClient.estaConfigurado()) {
            brevoEmailClient.enviar(
                    fromAddress,
                    destino,
                    "Verifica tu correo para iniciar sesión",
                    html,
                    null,
                    null,
                    "verificación de correo"
            );
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(destino);
            helper.setSubject("Verifica tu correo para iniciar sesión");
            helper.setText(html, true);
            mailSender.send(message);
            log.info("Correo de verificación enviado a {}", destino);
        } catch (Exception ex) {
            log.error("No se pudo enviar el correo de verificación a {}: {}", destino, ex.getMessage());
        }
    }
}
