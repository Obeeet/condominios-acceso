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

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@Service
public class NotificacionCorreoService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionCorreoService.class);
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaMailSender mailSender;
    private final QrService qrService;
    private final BrevoEmailClient brevoEmailClient;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final String publicBaseUrl;

    public NotificacionCorreoService(
            JavaMailSender mailSender,
            QrService qrService,
            BrevoEmailClient brevoEmailClient,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@condominios.local}") String fromAddress,
            @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl
    ) {
        this.mailSender = mailSender;
        this.qrService = qrService;
        this.brevoEmailClient = brevoEmailClient;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public void enviarInvitacionConQr(Invitacion invitacion) {
        String destinatario = invitacion.getCorreoVisitante();
        if (esCorreoOmitible(destinatario, "invitación QR " + invitacion.getCodigoQr())) {
            return;
        }

        if (!mailEnabled) {
            log.info(
                    "[MAIL DESHABILITADO] Invitación QR {} preparada para {} (Unidad {}, vigencia {} - {})",
                    invitacion.getCodigoQr(),
                    destinatario,
                    invitacion.getUnidad().getCodigo(),
                    invitacion.getVigenciaInicio().format(FORMATO),
                    invitacion.getVigenciaFin().format(FORMATO)
            );
            return;
        }

        try {
            byte[] qrPng = qrService.generarPngBytes(invitacion.getCodigoQr(), 320, 320);
            String asunto = "Tu pase de acceso QR - Unidad " + invitacion.getUnidad().getCodigo();

            if (brevoEmailClient.estaConfigurado()) {
                String qrPublicUrl = publicBaseUrl + "/api/publico/visitas/" + invitacion.getCodigoQr() + "/qr";
                String htmlBrevo = construirHtmlInvitacion(invitacion, qrPublicUrl);
                brevoEmailClient.enviar(
                        fromAddress,
                        destinatario.trim(),
                        asunto,
                        htmlBrevo,
                        "pase-qr.png",
                        qrPng,
                        "invitación QR " + invitacion.getCodigoQr()
                );
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(destinatario.trim());
            helper.setSubject(asunto);

            String html = construirHtmlInvitacion(invitacion, "cid:qrImage");
            helper.setText(html, true);
            helper.addInline("qrImage", new ByteArrayResource(qrPng), "image/png");

            mailSender.send(message);
            log.info("Correo con QR enviado a {} para invitación {}", destinatario, invitacion.getCodigoQr());
        } catch (Exception ex) {
            log.error("No se pudo enviar el correo de invitación {}: {}", invitacion.getCodigoQr(), ex.getMessage());
        }
    }

    private String construirHtmlInvitacion(Invitacion invitacion, String imgSrc) {
        return """
                <div style="font-family: Arial, sans-serif; line-height: 1.5; color: #0f172a;">
                  <h2>Acceso autorizado - Unidad %s</h2>
                  <p>Hola <strong>%s</strong>, <strong>%s</strong> te ha generado una invitación de tipo <strong>%s</strong>.</p>
                  <p><strong>Código QR:</strong> %s</p>
                  <p><strong>Vigencia:</strong> %s a %s</p>
                  <p>Presenta este código QR en caseta al ingresar (también lo encuentras adjunto en este correo).</p>
                  <img src="%s" alt="Código QR de acceso" style="width:220px;height:220px;" />
                </div>
                """.formatted(
                escapeHtml(invitacion.getUnidad().getCodigo()),
                escapeHtml(invitacion.getNombreVisitante()),
                escapeHtml(invitacion.getResidente().getUsuario().getNombre()),
                escapeHtml(invitacion.getTipoVisita()),
                escapeHtml(invitacion.getCodigoQr()),
                invitacion.getVigenciaInicio().format(FORMATO),
                invitacion.getVigenciaFin().format(FORMATO),
                escapeHtml(imgSrc)
        );
    }

    public void notificarSolicitudPendienteResidente(
            String correoResidente,
            String nombreResidente,
            String codigoUnidad,
            String nombreVisitante,
            String tipoVisita,
            String empresa,
            String motivo
    ) {
        if (esCorreoOmitible(correoResidente, "solicitud pendiente para unidad " + codigoUnidad)) {
            return;
        }

        String empresaTexto = (empresa != null && !empresa.isBlank()) ? " (" + empresa + ")" : "";
        String motivoTexto = (motivo != null && !motivo.isBlank()) ? motivo : "Sin motivo especificado";

        if (!mailEnabled) {
            log.info(
                    "[MAIL DESHABILITADO] Solicitud pendiente para {} (Unidad {}): {} [{}]{} - {}",
                    correoResidente, codigoUnidad, nombreVisitante, tipoVisita, empresaTexto, motivoTexto
            );
            return;
        }

        String panelUrl = publicBaseUrl + "/dashboard";
        String html = """
                <div style="font-family: Arial, sans-serif; line-height: 1.5; color: #0f172a;">
                  <h2>Solicitud de acceso pendiente - Unidad %s</h2>
                  <p>Hola <strong>%s</strong>,</p>
                  <p><strong>%s%s</strong> solicita autorización de ingreso como <strong>%s</strong>.</p>
                  <p><strong>Motivo:</strong> %s</p>
                  <p>Ingresa a tu panel de residente para <strong>Autorizar o Rechazar</strong> la entrada:</p>
                  <p>
                    <a href="%s" style="display:inline-block;padding:10px 18px;background:#0284c7;color:#ffffff;text-decoration:none;border-radius:6px;font-weight:bold;">
                      Abrir panel para Autorizar / Rechazar
                    </a>
                  </p>
                </div>
                """.formatted(
                escapeHtml(codigoUnidad),
                escapeHtml(nombreResidente),
                escapeHtml(nombreVisitante),
                escapeHtml(empresaTexto),
                escapeHtml(tipoVisita),
                escapeHtml(motivoTexto),
                escapeHtml(panelUrl)
        );

        enviarHtmlSimple(
                correoResidente,
                "Autorización requerida (" + tipoVisita + ") - Unidad " + codigoUnidad,
                html,
                "solicitud pendiente"
        );
    }

    public void notificarLlegadaVisita(
            List<String> correosResidentes,
            String codigoUnidad,
            String nombreVisitante,
            String tipoVisita,
            String metodoAcceso,
            LocalDateTime fechaEntrada
    ) {
        if (correosResidentes == null || correosResidentes.isEmpty()) {
            return;
        }

        String fechaFmt = (fechaEntrada != null ? fechaEntrada : LocalDateTime.now()).format(FORMATO);
        for (String correo : correosResidentes) {
            if (esCorreoOmitible(correo, "aviso de llegada a unidad " + codigoUnidad)) {
                continue;
            }
            if (!mailEnabled) {
                log.info(
                        "[MAIL DESHABILITADO] Aviso de llegada para {} (Unidad {}): {} [{} / {}] a las {}",
                        correo, codigoUnidad, nombreVisitante, tipoVisita, metodoAcceso, fechaFmt
                );
                continue;
            }

            String html = """
                    <div style="font-family: Arial, sans-serif; line-height: 1.5; color: #0f172a;">
                      <h2>Aviso de llegada - Unidad %s</h2>
                      <p>Se registró el ingreso de <strong>%s</strong> a tu unidad.</p>
                      <ul>
                        <li><strong>Tipo:</strong> %s</li>
                        <li><strong>Método de acceso:</strong> %s</li>
                        <li><strong>Fecha y hora de entrada:</strong> %s</li>
                      </ul>
                    </div>
                    """.formatted(
                    escapeHtml(codigoUnidad),
                    escapeHtml(nombreVisitante),
                    escapeHtml(tipoVisita),
                    escapeHtml(metodoAcceso),
                    fechaFmt
            );

            enviarHtmlSimple(
                    correo,
                    "Aviso de llegada: " + nombreVisitante + " - Unidad " + codigoUnidad,
                    html,
                    "aviso de llegada"
            );
        }
    }

    public void notificarSalidaVisita(
            List<String> correosResidentes,
            String codigoUnidad,
            String nombreVisitante,
            String tipoVisita,
            LocalDateTime fechaSalida
    ) {
        if (correosResidentes == null || correosResidentes.isEmpty()) {
            return;
        }

        String fechaFmt = (fechaSalida != null ? fechaSalida : LocalDateTime.now()).format(FORMATO);
        // Sin saltos de línea en el asunto: el nombre lo escribe el visitante.
        String nombreAsunto = nombreVisitante == null ? "" : nombreVisitante.replaceAll("[\\r\\n]+", " ").trim();

        for (String correo : correosResidentes) {
            if (esCorreoOmitible(correo, "aviso de salida de unidad " + codigoUnidad)) {
                continue;
            }
            if (!mailEnabled) {
                log.info(
                        "[MAIL DESHABILITADO] Aviso de salida para {} (Unidad {}): {} [{}] a las {}",
                        correo, codigoUnidad, nombreVisitante, tipoVisita, fechaFmt
                );
                continue;
            }

            String html = """
                    <div style="font-family: Arial, sans-serif; line-height: 1.5; color: #0f172a;">
                      <h2>Aviso de salida - Unidad %s</h2>
                      <p><strong>%s</strong> acaba de salir del condominio.</p>
                      <ul>
                        <li><strong>Tipo:</strong> %s</li>
                        <li><strong>Fecha y hora de salida:</strong> %s</li>
                      </ul>
                    </div>
                    """.formatted(
                    escapeHtml(codigoUnidad),
                    escapeHtml(nombreVisitante),
                    escapeHtml(tipoVisita),
                    fechaFmt
            );

            enviarHtmlSimple(
                    correo,
                    "Aviso de salida: " + nombreAsunto + " - Unidad " + codigoUnidad,
                    html,
                    "aviso de salida"
            );
        }
    }

    public void notificarPaqueteEnCaseta(
            List<String> correosResidentes,
            String codigoUnidad,
            String empresa,
            String descripcion,
            String codigoRastreo,
            LocalDateTime fechaRecepcion
    ) {
        if (correosResidentes == null || correosResidentes.isEmpty()) {
            return;
        }

        String fechaFmt = (fechaRecepcion != null ? fechaRecepcion : LocalDateTime.now()).format(FORMATO);
        String guiaTexto = (codigoRastreo != null && !codigoRastreo.isBlank()) ? codigoRastreo : "No especificada";

        for (String correo : correosResidentes) {
            if (esCorreoOmitible(correo, "paquete recibido para unidad " + codigoUnidad)) {
                continue;
            }
            if (!mailEnabled) {
                log.info(
                        "[MAIL DESHABILITADO] Paquete en caseta para {} (Unidad {}): {} - {} (Guía: {}, {})",
                        correo, codigoUnidad, empresa, descripcion, guiaTexto, fechaFmt
                );
                continue;
            }

            String html = """
                    <div style="font-family: Arial, sans-serif; line-height: 1.5; color: #0f172a;">
                      <h2>Paquete recibido en caseta - Unidad %s</h2>
                      <p>Tienes un paquete listo para recoger en caseta de vigilancia.</p>
                      <ul>
                        <li><strong>Empresa:</strong> %s</li>
                        <li><strong>Descripción:</strong> %s</li>
                        <li><strong>Guía / Rastreo:</strong> %s</li>
                        <li><strong>Recibido el:</strong> %s</li>
                      </ul>
                    </div>
                    """.formatted(
                    escapeHtml(codigoUnidad),
                    escapeHtml(empresa),
                    escapeHtml(descripcion),
                    escapeHtml(guiaTexto),
                    fechaFmt
            );

            enviarHtmlSimple(
                    correo,
                    "Paquete en caseta (" + empresa + ") - Unidad " + codigoUnidad,
                    html,
                    "aviso de paquetería"
            );
        }
    }

    private void enviarHtmlSimple(String destinatario, String asunto, String html, String contexto) {
        if (brevoEmailClient.estaConfigurado()) {
            brevoEmailClient.enviar(fromAddress, destinatario.trim(), asunto, html, null, null, contexto);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(destinatario.trim());
            helper.setSubject(asunto);
            helper.setText(html, true);
            mailSender.send(message);
            log.info("Correo de {} enviado a {}", contexto, destinatario);
        } catch (Exception ex) {
            log.error("No se pudo enviar correo de {} a {}: {}", contexto, destinatario, ex.getMessage());
        }
    }

    private boolean esCorreoOmitible(String correo, String contexto) {
        if (correo == null || correo.isBlank()) {
            log.info("Sin correo destino para {}; se omite envío.", contexto);
            return true;
        }
        String limpio = correo.trim().toLowerCase(Locale.ROOT);
        if (limpio.endsWith(".local")) {
            log.info("[MAIL OMITIDO - DOMINIO .local] {} -> {}", contexto, limpio);
            return true;
        }
        return false;
    }

    private String escapeHtml(String texto) {
        if (texto == null) {
            return "";
        }
        return texto
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}