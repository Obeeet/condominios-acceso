package com.condominio.backend.config;

import com.condominio.backend.security.JwtAuthenticationFilter;
import de.mkammerer.argon2.Argon2;
import de.mkammerer.argon2.Argon2Factory;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final String allowedOrigins;
    private final String publicBaseUrl;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String allowedOrigins,
            @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.allowedOrigins = allowedOrigins;
        this.publicBaseUrl = publicBaseUrl;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        Argon2 argon2 = Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id);

        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                char[] passwordChars = rawPassword.toString().toCharArray();
                try {
                    return argon2.hash(3, 65536, 1, passwordChars);
                } finally {
                    argon2.wipeArray(passwordChars);
                }
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                if (encodedPassword == null || encodedPassword.isBlank()) {
                    return false;
                }
                char[] passwordChars = rawPassword.toString().toCharArray();
                try {
                    return argon2.verify(encodedPassword, passwordChars);
                } finally {
                    argon2.wipeArray(passwordChars);
                }
            }
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        String baseOrigin = publicBaseUrl == null ? "" : publicBaseUrl.trim().replaceAll("/+$", "");
        List<String> origins = Stream.concat(
                        Arrays.stream(allowedOrigins.split(",")),
                        Stream.of(baseOrigin)
                )
                .map(String::trim)
                .filter(s -> s.startsWith("http://") || s.startsWith("https://"))
                .distinct()
                .toList();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                escribirErrorJson(
                                        response,
                                        HttpServletResponse.SC_UNAUTHORIZED,
                                        "No autenticado o sesión JWT expirada/inválida"
                                ))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                escribirErrorJson(
                                        response,
                                        HttpServletResponse.SC_FORBIDDEN,
                                        "Acceso denegado: no tienes permisos para realizar esta acción"
                                ))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/",
                                "/login",
                                "/dashboard",
                                "/visita",
                                "/verificar-correo",
                                "/api/publico/**",
                                "/css/**",
                                "/js/**",
                                "/images/**",
                                "/error",
                                "/api/auth/**"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private void escribirErrorJson(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String escaped = message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"message\":\"" + escaped + "\"}");
    }
}