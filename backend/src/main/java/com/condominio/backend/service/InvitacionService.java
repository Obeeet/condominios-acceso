package com.condominio.backend.service;

import com.condominio.backend.model.Invitacion;
import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Visitante;
import com.condominio.backend.repository.InvitacionRepository;
import com.condominio.backend.repository.VisitanteRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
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
    private final long vigenciaHorasAutoRegistro;

    public InvitacionService(
            InvitacionRepository invitacionRepository,
            VisitanteRepository visitanteRepository,
            ResidenteService residenteService,
            NotificacionCorreoService notificacionCorreoService,
            @Value("${app.visitas.vigencia-horas:12}") long vigenciaHorasAutoRegistro
    ) {
        this.invitacionRepository = invitacionRepository;
        this.visitanteRepository = visitanteRepository;
        this.residenteService = residenteService;
        this.notificacionCorreoService = notificacionCorreoService;
        this.vigenciaHorasAutoRegistro = vigenciaHorasAutoRegistro;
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

    // ---------- Auto-registro de visitantes (público, vía QR del residente) ----------

    public record AutoRegistroVisitaRequest(
            @NotBlank(message = "El código del residente es obligatorio")
            String codigoResidente,
            @NotBlank(message = "Tu nombre es obligatorio")
            @Size(max = 120, message = "El nombre es demasiado largo")
            String nombreVisitante,
            @Email(message = "El correo no tiene un formato válido")
            @Size(max = 150, message = "El correo es demasiado largo")
            String correoVisitante,
            @Size(max = 30, message = "El teléfono es demasiado largo")
            String telefonoVisitante,
            @Size(max = 100, message = "La empresa es demasiado larga")
            String empresaVisitante,
            @Size(max = 60, message = "La identificación es demasiado larga")
            String identificacionVisitante,
            String tipoVisita,
            @Size(max = 255, message = "El motivo es demasiado largo")
            String motivo
    ) {}

    public record ResidentePublicoResponse(String nombreResidente, String codigoUnidad) {}

    public record VisitaPublicaResponse(
            String codigoQr,
            String estado,
            String nombreVisitante,
            String nombreResidente,
            String codigoUnidad,
            LocalDateTime vigenciaFin
    ) {
        public static VisitaPublicaResponse fromEntity(Invitacion inv, String estado) {
            return new VisitaPublicaResponse(
                    inv.getCodigoQr(),
                    estado,
                    inv.getNombreVisitante(),
                    inv.getResidente().getUsuario().getNombre(),
                    inv.getUnidad().getCodigo(),
                    inv.getVigenciaFin()
            );
        }
    }

    @Transactional(readOnly = true)
    public ResidentePublicoResponse infoResidentePublico(String codigoResidente) {
        Residente residente = buscarResidenteActivoPorCodigo(codigoResidente);
        return new ResidentePublicoResponse(
                residente.getUsuario().getNombre(),
                residente.getUnidad().getCodigo()
        );
    }

    /** El visitante se anuncia con el QR del residente; queda PENDIENTE_APROBACION hasta que el residente decida. */
    @Transactional
    public VisitaPublicaResponse autoRegistrarVisita(AutoRegistroVisitaRequest request) {
        Residente residente = buscarResidenteActivoPorCodigo(request.codigoResidente());
        String tipo = normalizarTipo(request.tipoVisita());

        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime fin = ahora.plusHours(vigenciaHorasAutoRegistro);

        Visitante visitante = resolverOGuardarVisitante(new CrearInvitacionRequest(
                request.nombreVisitante(),
                request.correoVisitante(),
                request.telefonoVisitante(),
                request.empresaVisitante(),
                request.identificacionVisitante(),
                tipo,
                ahora,
                fin,
                request.motivo()
        ));

        Invitacion invitacion = Invitacion.builder()
                .codigoQr(generarCodigoQrUnico())
                .unidad(residente.getUnidad())
                .residente(residente)
                .visitante(visitante)
                .nombreVisitante(request.nombreVisitante().trim())
                .correoVisitante(normalizarOpcional(request.correoVisitante()))
                .telefonoVisitante(normalizarOpcional(request.telefonoVisitante()))
                .empresaVisitante(normalizarOpcional(request.empresaVisitante()))
                .tipoVisita(tipo)
                .estado("PENDIENTE_APROBACION")
                .vigenciaInicio(ahora)
                .vigenciaFin(fin)
                .motivo(normalizarOpcional(request.motivo()))
                .build();

        Invitacion guardada = invitacionRepository.save(invitacion);
        return VisitaPublicaResponse.fromEntity(guardada, guardada.getEstado());
    }

    @Transactional(readOnly = true)
    public VisitaPublicaResponse consultarVisitaPublica(String codigoQr) {
        Invitacion invitacion = buscarPorCodigoPublico(codigoQr);
        return VisitaPublicaResponse.fromEntity(invitacion, estadoVigente(invitacion));
    }

    /** Devuelve el código a pintar como QR, solo si la invitación ya fue aprobada y sigue vigente. */
    @Transactional(readOnly = true)
    public String codigoParaQrPublico(String codigoQr) {
        Invitacion invitacion = buscarPorCodigoPublico(codigoQr);
        String estado = estadoVigente(invitacion);
        if (!"ACTIVA".equals(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "El pase todavía no está disponible (estado actual: " + estado + ")"
            );
        }
        return invitacion.getCodigoQr();
    }

    @Transactional
    public InvitacionResponse decidirSolicitud(Long invitacionId, String correoResidente, boolean aprobar) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);
        Invitacion invitacion = buscarEntidadPorId(invitacionId);

        if (!invitacion.getResidente().getId().equals(residente.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes gestionar solicitudes de otro residente");
        }

        if (!"PENDIENTE_APROBACION".equals(invitacion.getEstado())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "La solicitud ya fue resuelta (estado actual: " + invitacion.getEstado() + ")"
            );
        }

        if (aprobar) {
            LocalDateTime ahora = LocalDateTime.now();
            invitacion.setEstado("ACTIVA");
            invitacion.setVigenciaInicio(ahora);
            invitacion.setVigenciaFin(ahora.plusHours(vigenciaHorasAutoRegistro));
        } else {
            invitacion.setEstado("RECHAZADA");
        }

        Invitacion guardada = invitacionRepository.save(invitacion);
        if (aprobar) {
            notificacionCorreoService.enviarInvitacionConQr(guardada);
        }
        return InvitacionResponse.fromEntity(guardada);
    }

    @Transactional(readOnly = true)
    public List<InvitacionResponse> listarTodas() {
        return invitacionRepository.findAll().stream()
                .map(InvitacionResponse::fromEntity)
                .toList();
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

    private Residente buscarResidenteActivoPorCodigo(String codigoResidente) {
        Residente residente = residenteService.buscarPorCodigoQr(codigoResidente);
        if (!Boolean.TRUE.equals(residente.getUsuario().getActivo())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Código de residente no válido");
        }
        return residente;
    }

    private Invitacion buscarPorCodigoPublico(String codigoQr) {
        return invitacionRepository.findByCodigoQr(codigoQr.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no encontrada"));
    }

    private String estadoVigente(Invitacion invitacion) {
        if ("ACTIVA".equals(invitacion.getEstado()) && LocalDateTime.now().isAfter(invitacion.getVigenciaFin())) {
            return "VENCIDA";
        }
        return invitacion.getEstado();
    }

    private String normalizarTipo(String tipoVisita) {
        String tipo = (tipoVisita == null || tipoVisita.isBlank()) ? "VISITA" : tipoVisita.trim().toUpperCase();
        if (!TIPOS_VALIDOS.contains(tipo)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tipo de visita inválido. Valores permitidos: VISITA, REPARTIDOR, PROVEEDOR"
            );
        }
        return tipo;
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