package com.condominio.backend.security;

import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UsuarioRepository usuarioRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UsuarioRepository usuarioRepository) {
        this.jwtService = jwtService;
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7).trim();
        boolean tokenValido = jwtService.isTokenValid(token);
        String correoExtraido = tokenValido ? jwtService.extractCorreo(token) : "NO_VALIDO";
        Usuario encontrado = tokenValido ? usuarioRepository.findByCorreo(correoExtraido).orElse(null) : null;
        System.out.println("[JWT-DEBUG] valid=" + tokenValido
                + " | correo=" + correoExtraido
                + " | usuarioEncontrado=" + (encontrado != null)
                + " | activo=" + (encontrado != null ? encontrado.getActivo() : "N/A")
                + " | rol=" + (encontrado != null ? encontrado.getRol() : "N/A"));
        if (token.isEmpty() || !jwtService.isTokenValid(token)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String correo = jwtService.extractCorreo(token);
            Usuario usuario = usuarioRepository.findByCorreo(correo).orElse(null);

            if (usuario != null && Boolean.TRUE.equals(usuario.getActivo())) {
                String rol = usuario.getRol();
                String authority = rol.startsWith("ROLE_") ? rol : "ROLE_" + rol;

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                usuario.getCorreo(),
                                null,
                                List.of(new SimpleGrantedAuthority(authority))
                        );
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }
}