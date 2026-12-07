package com.condominio.backend.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.LocatorAdapter;
import io.jsonwebtoken.security.Jwk;
import io.jsonwebtoken.security.JwkSet;
import io.jsonwebtoken.security.Jwks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Key;
import java.security.PublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Valida localmente el ID token que entrega "Iniciar sesión con Google":
 * firma RS256 contra las llaves públicas de Google, audiencia (nuestro client id),
 * emisor, vigencia y que el correo esté verificado por Google.
 */
@Component
public class GoogleIdTokenVerifier {

    public record GoogleIdentity(String email, String nombre) {}

    private static final Logger log = LoggerFactory.getLogger(GoogleIdTokenVerifier.class);
    private static final String JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
    private static final Duration TTL_CLAVES = Duration.ofHours(6);
    private static final Duration ESPERA_MINIMA_ENTRE_RECARGAS = Duration.ofSeconds(60);

    private final String clientId;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private volatile Map<String, PublicKey> claves = Map.of();
    private volatile Instant ultimaCarga = Instant.EPOCH;
    private volatile Instant ultimoIntento = Instant.EPOCH;

    public GoogleIdTokenVerifier(@Value("${GOOGLE_CLIENT_ID:}") String clientId) {
        this.clientId = clientId == null ? "" : clientId.trim();
    }

    /** El client id es público (el navegador lo necesita); vacío = función desactivada. */
    public String getClientId() {
        return clientId;
    }

    public GoogleIdentity verificar(String idToken) {
        if (clientId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "El inicio de sesión con Google no está configurado"
            );
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .keyLocator(new LocatorAdapter<Key>() {
                        @Override
                        protected Key locate(JwsHeader header) {
                            return claveParaKid(header.getKeyId());
                        }
                    })
                    .requireAudience(clientId)
                    .clockSkewSeconds(60)
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("ID token de Google rechazado: {}", e.getMessage());
            throw credencialInvalida();
        }

        String emisor = claims.getIssuer();
        if (!"https://accounts.google.com".equals(emisor) && !"accounts.google.com".equals(emisor)) {
            throw credencialInvalida();
        }

        String email = claims.get("email", String.class);
        boolean emailVerificado = "true".equalsIgnoreCase(String.valueOf(claims.get("email_verified")));
        if (email == null || email.isBlank() || !emailVerificado) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google no confirma que ese correo sea tuyo");
        }

        return new GoogleIdentity(email.trim().toLowerCase(), claims.get("name", String.class));
    }

    private ResponseStatusException credencialInvalida() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No se pudo validar tu cuenta de Google");
    }

    private Key claveParaKid(String kid) {
        if (kid == null) {
            return null;
        }
        Key clave = claves.get(kid);
        boolean caducadas = Instant.now().isAfter(ultimaCarga.plus(TTL_CLAVES));
        if (clave == null || caducadas) {
            recargarClaves();
            clave = claves.get(kid);
        }
        return clave;
    }

    /** Recarga las llaves públicas de Google, como máximo una vez por minuto (evita abusos con kids falsos). */
    private synchronized void recargarClaves() {
        if (Instant.now().isBefore(ultimoIntento.plus(ESPERA_MINIMA_ENTRE_RECARGAS))) {
            return;
        }
        ultimoIntento = Instant.now();

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(JWKS_URL))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }

            JwkSet set = Jwks.setParser().build().parse(response.body());
            Map<String, PublicKey> nuevas = new HashMap<>();
            for (Jwk<?> jwk : set.getKeys()) {
                if (jwk.getId() != null && jwk.toKey() instanceof PublicKey publica) {
                    nuevas.put(jwk.getId(), publica);
                }
            }
            claves = Map.copyOf(nuevas);
            ultimaCarga = Instant.now();
        } catch (Exception e) {
            log.error("No se pudieron cargar las llaves públicas de Google: {}", e.getMessage());
        }
    }
}
