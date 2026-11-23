package com.condominio.backend.config;

import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    @Bean
    public ApplicationRunner seedInitialAdmin(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.seed.admin-email}") String adminEmail,
            @Value("${app.seed.admin-password}") String adminPassword
    ) {
        return args -> {
            String normalizedEmail = adminEmail.trim().toLowerCase();
            if (!usuarioRepository.existsByCorreo(normalizedEmail)) {
                Usuario admin = Usuario.builder()
                        .nombre("Administrador General")
                        .correo(normalizedEmail)
                        .passwordHash(passwordEncoder.encode(adminPassword))
                        .rol("ADMIN")
                        .activo(true)
                        .build();
                usuarioRepository.save(admin);
                log.info("Usuario ADMIN inicial creado con Argon2 para: {}", normalizedEmail);
            }
        };
    }
}