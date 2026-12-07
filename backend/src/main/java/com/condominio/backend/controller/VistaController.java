package com.condominio.backend.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class VistaController {

    @GetMapping("/")
    public String raiz() {
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/visita")
    public String visita() {
        return "visita";
    }

    @GetMapping("/verificar-correo")
    public String verificarCorreo() {
        return "verificar-correo";
    }

    @GetMapping("/dashboard")
    public String dashboard() {
        return "dashboard";
    }
}