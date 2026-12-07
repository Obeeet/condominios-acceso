package com.condominio.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * Envío transaccional vía HTTPS (puerto 443) con la API v3 de Brevo.
 * Permite enviar correos reales en plataformas como Railway (Free/Trial/Hobby) o Render Free
 * donde los puertos SMTP salientes (25, 465, 587) están bloqueados.
 */
@Component
public class BrevoEmailClient {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailClient.class);
    private static final URI BREVO_ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");

    private final String apiKey;
    private final String senderName;
    private final HttpClient httpClient;

    public BrevoEmailClient(
            @Value("${app.mail.brevo-api-key:}") String apiKey,
            @Value("${app.mail.from-name:Condominios Acceso}") String senderName
    ) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.senderName = (senderName == null || senderName.isBlank()) ? "Condominios Acceso" : senderName.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public boolean estaConfigurado() {
        return !this.apiKey.isBlank();
    }

    public void enviar(
            String fromEmail,
            String toEmail,
            String subject,
            String htmlContent,
            String attachmentName,
            byte[] attachmentBytes,
            String contexto
    ) {
        String remitente = (fromEmail == null || fromEmail.isBlank()) ? "no-reply@condominios.local" : fromEmail.trim();
        String destino = toEmail == null ? "" : toEmail.trim();

        StringBuilder payload = new StringBuilder(512);
        payload.append("{\"sender\":{\"name\":")
                .append(jsonQuote(senderName))
                .append(",\"email\":")
                .append(jsonQuote(remitente))
                .append("},\"to\":[{\"email\":")
                .append(jsonQuote(destino))
                .append("}],\"subject\":")
                .append(jsonQuote(subject))
                .append(",\"htmlContent\":")
                .append(jsonQuote(htmlContent));

        if (attachmentName != null && !attachmentName.isBlank()
                && attachmentBytes != null && attachmentBytes.length > 0) {
            payload.append(",\"attachment\":[{\"name\":")
                    .append(jsonQuote(attachmentName))
                    .append(",\"content\":")
                    .append(jsonQuote(Base64.getEncoder().encodeToString(attachmentBytes)))
                    .append("}]");
        }
        payload.append('}');

        try {
            HttpRequest request = HttpRequest.newBuilder(BREVO_ENDPOINT)
                    .timeout(Duration.ofSeconds(10))
                    .header("accept", "application/json")
                    .header("content-type", "application/json; charset=UTF-8")
                    .header("api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Correo de {} enviado por Brevo HTTPS API a {}", contexto, destino);
            } else {
                log.error(
                        "Error HTTP {} al enviar correo de {} por Brevo a {}: {}",
                        response.statusCode(),
                        contexto,
                        destino,
                        response.body()
                );
            }
        } catch (Exception ex) {
            log.error("Error de red al enviar correo de {} por Brevo a {}: {}", contexto, destino, ex.getMessage());
        }
    }

    private static String jsonQuote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
