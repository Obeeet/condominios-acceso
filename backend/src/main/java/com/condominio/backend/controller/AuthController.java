package com.condominio.backend.controller;

import com.condominio.backend.service.AuthService;
import com.condominio.backend.service.AuthService.LoginRequest;
import com.condominio.backend.service.AuthService.LoginResponse;
import com.condominio.backend.service.GoogleIdTokenVerifier;
import com.condominio.backend.service.VerificacionCorreoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final VerificacionCorreoService verificacionCorreoService;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;

    public AuthController(
            AuthService authService,
            VerificacionCorreoService verificacionCorreoService,
            GoogleIdTokenVerifier googleIdTokenVerifier
    ) {
        this.authService = authService;
        this.verificacionCorreoService = verificacionCorreoService;
        this.googleIdTokenVerifier = googleIdTokenVerifier;
    }

    public record GoogleLoginRequest(
            @NotBlank(message = "La credencial de Google es obligatoria")
            @Size(max = 8192, message = "La credencial de Google no es válida")
            String credential
    ) {}

    /** Configuración pública para la pantalla de login: si no hay client id, no se muestra el botón. */
    @GetMapping("/config")
    public ResponseEntity<Map<String, String>> config() {
        return ResponseEntity.ok(Map.of("googleClientId", googleIdTokenVerifier.getClientId()));
    }

    @PostMapping("/google")
    public ResponseEntity<LoginResponse> loginConGoogle(@Valid @RequestBody GoogleLoginRequest request) {
        return ResponseEntity.ok(authService.loginConGoogle(request.credential()));
    }

    public record VerificarCorreoRequest(
            @NotBlank(message = "El enlace de verificación es obligatorio")
            @Size(max = 200, message = "El enlace de verificación no es válido")
            String token
    ) {}

    public record ReenviarVerificacionRequest(
            @NotBlank(message = "El correo es obligatorio")
            @Email(message = "El formato del correo no es válido")
            String correo
    ) {}

    @PostMapping("/verificar-correo")
    public ResponseEntity<Map<String, String>> verificarCorreo(@Valid @RequestBody VerificarCorreoRequest request) {
        verificacionCorreoService.verificar(request.token());
        return ResponseEntity.ok(Map.of("message", "Tu correo quedó verificado. Ya puedes iniciar sesión"));
    }

    @PostMapping("/reenviar-verificacion")
    public ResponseEntity<Map<String, String>> reenviarVerificacion(
            @Valid @RequestBody ReenviarVerificacionRequest request
    ) {
        verificacionCorreoService.reenviarPorCorreo(request.correo());
        // Misma respuesta exista o no la cuenta: no se puede usar para descubrir correos registrados.
        return ResponseEntity.ok(Map.of(
                "message",
                "Si existe una cuenta pendiente de verificación con ese correo, te enviamos un nuevo enlace"
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }
}