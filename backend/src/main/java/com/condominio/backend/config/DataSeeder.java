package com.condominio.backend.config;

import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Unidad;
import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.ResidenteRepository;
import com.condominio.backend.repository.UnidadRepository;
import com.condominio.backend.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Configuration
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    @Bean
    public ApplicationRunner seedInitialData(
            UsuarioRepository usuarioRepository,
            UnidadRepository unidadRepository,
            ResidenteRepository residenteRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.seed.admin-email}") String adminEmail,
            @Value("${app.seed.admin-password}") String adminPassword,
            @Value("${app.seed.demo-enabled:true}") boolean demoEnabled,
            @Value("${app.seed.demo-password:DemoCondo2026!}") String demoPassword
    ) {
        return args -> {
            String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
            if (!usuarioRepository.existsByCorreo(normalizedEmail)) {
                Usuario admin = Usuario.builder()
                        .nombre("Administrador General")
                        .correo(normalizedEmail)
                        .passwordHash(passwordEncoder.encode(adminPassword))
                        .rol("ADMIN")
                        .activo(true)
                        .correoVerificado(true)
                        .correoVerificadoEn(LocalDateTime.now())
                        .build();
                usuarioRepository.save(admin);
                log.info("Usuario ADMIN inicial creado con Argon2 para: {}", normalizedEmail);
            }

            if (!demoEnabled) {
                return;
            }

            Unidad a101 = asegurarUnidad(unidadRepository, "A-101", "Torre A", "101");
            Unidad a102 = asegurarUnidad(unidadRepository, "A-102", "Torre A", "102");
            Unidad b201 = asegurarUnidad(unidadRepository, "B-201", "Torre B", "201");
            Unidad b202 = asegurarUnidad(unidadRepository, "B-202", "Torre B", "202");

            asegurarUsuarioStaff(usuarioRepository, passwordEncoder, "Admin Demo 2", "admin2@condominio.local", "ADMIN", demoPassword);
            asegurarUsuarioStaff(usuarioRepository, passwordEncoder, "Guardia Caseta 1", "guardia1@condominio.local", "GUARDIA", demoPassword);
            asegurarUsuarioStaff(usuarioRepository, passwordEncoder, "Guardia Caseta 2", "guardia2@condominio.local", "GUARDIA", demoPassword);
            asegurarUsuarioStaff(usuarioRepository, passwordEncoder, "Guardia Caseta 3", "guardia3@condominio.local", "GUARDIA", demoPassword);

            asegurarResidente(usuarioRepository, residenteRepository, passwordEncoder, "Residente Demo 1", "residente1@condominio.local", "5510000001", a101, demoPassword);
            asegurarResidente(usuarioRepository, residenteRepository, passwordEncoder, "Residente Demo 2", "residente2@condominio.local", "5510000002", a102, demoPassword);
            asegurarResidente(usuarioRepository, residenteRepository, passwordEncoder, "Residente Demo 3", "residente3@condominio.local", "5510000003", b201, demoPassword);
            asegurarResidente(usuarioRepository, residenteRepository, passwordEncoder, "Residente Demo 4", "residente4@condominio.local", "5510000004", b202, demoPassword);

            log.info("Datos demo de unidades, guardias y residentes verificados correctamente.");
        };
    }

    private Unidad asegurarUnidad(UnidadRepository repo, String codigo, String torre, String numero) {
        return repo.findByCodigo(codigo).orElseGet(() -> repo.save(Unidad.builder()
                .codigo(codigo)
                .torreOCalle(torre)
                .numeroOLote(numero)
                .activa(true)
                .build()));
    }

    private Usuario asegurarUsuarioStaff(
            UsuarioRepository repo,
            PasswordEncoder encoder,
            String nombre,
            String correo,
            String rol,
            String rawPassword
    ) {
        String normalized = correo.trim().toLowerCase(Locale.ROOT);
        return repo.findByCorreo(normalized).orElseGet(() -> repo.save(Usuario.builder()
                .nombre(nombre)
                .correo(normalized)
                .passwordHash(encoder.encode(rawPassword))
                .rol(rol)
                .activo(true)
                .correoVerificado(true) // cuentas demo: sus correos .local no reciben mensajes
                .correoVerificadoEn(LocalDateTime.now())
                .build()));
    }

    private void asegurarResidente(
            UsuarioRepository usuarioRepo,
            ResidenteRepository residenteRepo,
            PasswordEncoder encoder,
            String nombre,
            String correo,
            String telefono,
            Unidad unidad,
            String rawPassword
    ) {
        Usuario usuario = asegurarUsuarioStaff(usuarioRepo, encoder, nombre, correo, "RESIDENTE", rawPassword);
        if (!residenteRepo.existsByUsuarioId(usuario.getId())) {
            residenteRepo.save(Residente.builder()
                    .usuario(usuario)
                    .unidad(unidad)
                    .telefono(telefono)
                    .codigoQr("RES-" + UUID.randomUUID())
                    .codigoQrExpiraEn(LocalDateTime.now().plusDays(30))
                    .build());
        }
    }
}