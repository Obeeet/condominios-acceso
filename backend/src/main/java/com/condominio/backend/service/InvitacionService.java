package com.condominio.backend.service;

import com.condominio.backend.model.Invitacion;
import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Visitante;
import com.condominio.backend.repository.InvitacionRepository;
import com.condominio.backend.repository.VisitanteRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class InvitacionService {

    private static final Set<String> TIPOS_VALIDOS = Set.of("VISITA", "REPARTIDOR", "PROVEEDOR");

    private final InvitacionRepository invitacionRepository;
    private final VisitanteRepository visitanteRepository;
    private final ResidenteService residenteService;
    private final NotificacionCorreoService notificacionCorreoService;

    public InvitacionService(
            InvitacionRepository invitacionRepository,
            VisitanteRepository visitanteRepository,
            ResidenteService residenteService,
            NotificacionCorreoService notificacionCorreoService
    ) {
        this.invitacionRepository = invitacionRepository;
        this.visitanteRepository = visitanteRepository;
        this.residenteService = residenteService;
        this.notificacionCorreoService = notificacionCorreoService;
    }

    public record CrearInvitacionRequest(
            @NotBlank(message = "El nombre del visitante es obligatorio")
            String nombreVisitante,
            String correoVisitante,
            String telefonoVisitante,
            String empresaVisitante,
            String identificacionVisitante,
            String tipoVisita,
            @NotNull(message = "La fecha de inicio de vigencia es obligatoria")
            LocalDateTime vigenciaInicio,
            @NotNull(message = "La fecha de fin de vigencia es obligatoria")
            LocalDateTime vigenciaFin,
            String motivo
    ) {}

    public record InvitacionResponse(
            Long id,
            String codigoQr,
            Long unidadId,
            String codigoUnidad,
            String nombreResidente,
            String nombreVisitante,
            String correoVisitante,
            String telefonoVisitante,
            String empresaVisitante,
            String tipoVisita,
            String estado,
            LocalDateTime vigenciaInicio,
            LocalDateTime vigenciaFin,
            String motivo,
            LocalDateTime creadoEn
    ) {
        public static InvitacionResponse fromEntity(Invitacion inv) {
            return new InvitacionResponse(
                    inv.getId(),
                    inv.getCodigoQr(),
                    inv.getUnidad().getId(),
                    inv.getUnidad().getCodigo(),
                    inv.getResidente().getUsuario().getNombre(),
                    inv.getNombreVisitante(),
                    inv.getCorreoVisitante(),
                    inv.getTelefonoVisitante(),
                    inv.getEmpresaVisitante(),
                    inv.getTipoVisita(),
                    inv.getEstado(),
                    inv.getVigenciaInicio(),
                    inv.getVigenciaFin(),
                    inv.getMotivo(),
                    inv.getCreadoEn()
            );
        }
    }

    @Transactional
    public InvitacionResponse crearParaResidente(String correoResidente, CrearInvitacionRequest request) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);

        if (!request.vigenciaFin().isAfter(request.vigenciaInicio())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La fecha de fin debe ser posterior a la fecha de inicio"
            );
        }

        if (request.vigenciaFin().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "No puedes crear una invitación que ya esté vencida"
            );
        }

        String tipoNormalizado = (request.tipoVisita() == null || request.tipoVisita().isBlank())
                ? "VISITA"
                : request.tipoVisita().trim().toUpperCase();

        if (!TIPOS_VALIDOS.contains(tipoNormalizado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tipo de visita inválido. Valores permitidos: VISITA, REPARTIDOR, PROVEEDOR"
            );
        }

        Visitante visitante = resolverOGuardarVisitante(request);
        String codigoQr = generarCodigoQrUnico();

        Invitacion invitacion = Invitacion.builder()
                .codigoQr(codigoQr)
                .unidad(residente.getUnidad())
                .residente(residente)
                .visitante(visitante)
                .nombreVisitante(request.nombreVisitante().trim())
                .correoVisitante(normalizarOpcional(request.correoVisitante()))
                .telefonoVisitante(normalizarOpcional(request.telefonoVisitante()))
                .empresaVisitante(normalizarOpcional(request.empresaVisitante()))
                .tipoVisita(tipoNormalizado)
                .estado("ACTIVA")
                .vigenciaInicio(request.vigenciaInicio())
                .vigenciaFin(request.vigenciaFin())
                .motivo(normalizarOpcional(request.motivo()))
                .build();

        Invitacion guardada = invitacionRepository.save(invitacion);
        notificacionCorreoService.enviarInvitacionConQr(guardada);
        return InvitacionResponse.fromEntity(guardada);
    }

    @Transactional(readOnly = true)
    public List<InvitacionResponse> listarMisInvitaciones(String correoResidente) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);
        return invitacionRepository.findByResidenteIdOrderByCreadoEnDesc(residente.getId()).stream()
                .map(InvitacionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public Invitacion buscarEntidadPorId(Long id) {
        return invitacionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitación no encontrada"));
    }

    @Transactional
    public InvitacionResponse cancelar(Long invitacionId, String correoResidente) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);
        Invitacion invitacion = buscarEntidadPorId(invitacionId);

        if (!invitacion.getResidente().getId().equals(residente.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes cancelar invitaciones de otro residente");
        }

        if (!"ACTIVA".equals(invitacion.getEstado()) && !"PENDIENTE_APROBACION".equals(invitacion.getEstado())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Solo se pueden cancelar invitaciones activas o pendientes (estado actual: " + invitacion.getEstado() + ")"
            );
        }

        invitacion.setEstado("CANCELADA");
        return InvitacionResponse.fromEntity(invitacionRepository.save(invitacion));
    }

    private Visitante resolverOGuardarVisitante(CrearInvitacionRequest request) {
        String correo = normalizarOpcional(request.correoVisitante());
        if (correo != null) {
            return visitanteRepository.findByCorreo(correo.toLowerCase())
                    .orElseGet(() -> visitanteRepository.save(Visitante.builder()
                            .nombre(request.nombreVisitante().trim())
                            .correo(correo.toLowerCase())
                            .telefono(normalizarOpcional(request.telefonoVisitante()))
                            .identificacion(normalizarOpcional(request.identificacionVisitante()))
                            .empresa(normalizarOpcional(request.empresaVisitante()))
                            .build()));
        }

        return visitanteRepository.save(Visitante.builder()
                .nombre(request.nombreVisitante().trim())
                .telefono(normalizarOpcional(request.telefonoVisitante()))
                .identificacion(normalizarOpcional(request.identificacionVisitante()))
                .empresa(normalizarOpcional(request.empresaVisitante()))
                .build());
    }

    private String generarCodigoQrUnico() {
        String codigo;
        do {
            codigo = "CONDO-" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
        } while (invitacionRepository.existsByCodigoQr(codigo));
        return codigo;
    }

    private String normalizarOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return valor.trim();
    }
}