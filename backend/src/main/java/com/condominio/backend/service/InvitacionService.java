package com.condominio.backend.service;

import com.condominio.backend.model.Invitacion;
import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Unidad;
import com.condominio.backend.model.Visitante;
import com.condominio.backend.repository.InvitacionRepository;
import com.condominio.backend.repository.VisitanteRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class InvitacionService {

    private static final Set<String> TIPOS_VALIDOS = Set.of("VISITA", "REPARTIDOR", "PROVEEDOR");
    private static final long HORAS_VIGENCIA_CASETA = 2;

    private final InvitacionRepository invitacionRepository;
    private final VisitanteRepository visitanteRepository;
    private final ResidenteService residenteService;
    private final UnidadService unidadService;
    private final AlmacenamientoEvidenciaService almacenamientoEvidenciaService;
    private final NotificacionCorreoService notificacionCorreoService;
    private final long vigenciaHorasAutoRegistro;
    private final long maxSolicitudesPendientes;

    public InvitacionService(
            InvitacionRepository invitacionRepository,
            VisitanteRepository visitanteRepository,
            ResidenteService residenteService,
            UnidadService unidadService,
            AlmacenamientoEvidenciaService almacenamientoEvidenciaService,
            NotificacionCorreoService notificacionCorreoService,
            @Value("${app.visitas.vigencia-horas:12}") long vigenciaHorasAutoRegistro,
            @Value("${app.visitas.max-pendientes:5}") long maxSolicitudesPendientes
    ) {
        this.invitacionRepository = invitacionRepository;
        this.visitanteRepository = visitanteRepository;
        this.residenteService = residenteService;
        this.unidadService = unidadService;
        this.almacenamientoEvidenciaService = almacenamientoEvidenciaService;
        this.notificacionCorreoService = notificacionCorreoService;
        this.vigenciaHorasAutoRegistro = vigenciaHorasAutoRegistro;
        this.maxSolicitudesPendientes = maxSolicitudesPendientes;
    }

    public record CrearInvitacionRequest(
            @NotBlank(message = "El nombre del visitante es obligatorio")
            @Size(max = 120, message = "El nombre del visitante es demasiado largo")
            String nombreVisitante,

            @Email(message = "El correo del visitante no tiene un formato válido")
            @Size(max = 150, message = "El correo del visitante es demasiado largo")
            String correoVisitante,

            @Size(max = 30, message = "El teléfono es demasiado largo")
            String telefonoVisitante,

            @Size(max = 100, message = "La empresa es demasiado larga")
            String empresaVisitante,

            @Size(max = 60, message = "La identificación es demasiado larga")
            String identificacionVisitante,

            String tipoVisita,

            @NotNull(message = "La fecha de inicio de vigencia es obligatoria")
            LocalDateTime vigenciaInicio,

            @NotNull(message = "La fecha de fin de vigencia es obligatoria")
            LocalDateTime vigenciaFin,

            @Size(max = 255, message = "El motivo es demasiado largo")
            String motivo
    ) {}

    public record SolicitudCasetaRequest(
            @NotNull(message = "El id de la unidad es obligatorio")
            Long unidadId,

            @NotBlank(message = "El nombre del repartidor o visitante es obligatorio")
            @Size(max = 120, message = "El nombre es demasiado largo")
            String nombreVisitante,

            @Size(max = 100, message = "La empresa es demasiado larga")
            String empresaVisitante,

            String tipoVisita,

            @Size(max = 255, message = "El motivo es demasiado largo")
            String motivo
    ) {}

    public record EvidenciaArchivoDto(
            byte[] contenido,
            MediaType mediaType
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
            String evidenciaArchivo,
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
                    inv.getEvidenciaArchivo(),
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
        String tipo = normalizarTipo(request.tipoVisita(), "VISITA");

        // Endpoint público que envía correo al residente: se limita para que nadie lo inunde.
        if (invitacionRepository.countByResidenteIdAndEstado(residente.getId(), "PENDIENTE_APROBACION")
                >= maxSolicitudesPendientes) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Este residente tiene demasiadas solicitudes pendientes. Avisa en caseta o inténtalo más tarde"
            );
        }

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
        notificacionCorreoService.notificarSolicitudPendienteResidente(
                residente.getUsuario().getCorreo(),
                residente.getUsuario().getNombre(),
                residente.getUnidad().getCodigo(),
                guardada.getNombreVisitante(),
                guardada.getTipoVisita(),
                guardada.getEmpresaVisitante(),
                guardada.getMotivo()
        );
        return VisitaPublicaResponse.fromEntity(guardada, guardada.getEstado());
    }

    /** El guardia registra un repartidor o visita sin aviso en caseta y se pide autorización al residente. */
    @Transactional
    public InvitacionResponse crearSolicitudDesdeCaseta(SolicitudCasetaRequest request) {
        Unidad unidad = unidadService.buscarEntidadPorId(request.unidadId());
        if (!Boolean.TRUE.equals(unidad.getActiva())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La unidad seleccionada está inactiva");
        }

        Residente residente = residenteService.buscarPrimerResidenteActivoPorUnidad(unidad.getId());
        String tipo = normalizarTipo(request.tipoVisita(), "REPARTIDOR");

        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime fin = ahora.plusHours(HORAS_VIGENCIA_CASETA);

        Visitante visitante = resolverOGuardarVisitante(new CrearInvitacionRequest(
                request.nombreVisitante(),
                null,
                null,
                request.empresaVisitante(),
                null,
                tipo,
                ahora,
                fin,
                request.motivo()
        ));

        Invitacion invitacion = Invitacion.builder()
                .codigoQr(generarCodigoQrUnico())
                .unidad(unidad)
                .residente(residente)
                .visitante(visitante)
                .nombreVisitante(request.nombreVisitante().trim())
                .empresaVisitante(normalizarOpcional(request.empresaVisitante()))
                .tipoVisita(tipo)
                .estado("PENDIENTE_APROBACION")
                .vigenciaInicio(ahora)
                .vigenciaFin(fin)
                .motivo(normalizarOpcional(request.motivo()))
                .build();

        Invitacion guardada = invitacionRepository.save(invitacion);
        notificacionCorreoService.notificarSolicitudPendienteResidente(
                residente.getUsuario().getCorreo(),
                residente.getUsuario().getNombre(),
                unidad.getCodigo(),
                guardada.getNombreVisitante(),
                guardada.getTipoVisita(),
                guardada.getEmpresaVisitante(),
                guardada.getMotivo()
        );
        return InvitacionResponse.fromEntity(guardada);
    }

    @Transactional
    public InvitacionResponse adjuntarEvidenciaSolicitud(Long id, MultipartFile archivo) {
        Invitacion invitacion = buscarEntidadPorId(id);
        String nombreArchivo = almacenamientoEvidenciaService.guardarEvidencia(archivo);
        invitacion.setEvidenciaArchivo(nombreArchivo);
        return InvitacionResponse.fromEntity(invitacionRepository.save(invitacion));
    }

    @Transactional(readOnly = true)
    public EvidenciaArchivoDto obtenerEvidenciaSolicitud(Long id, String correoUsuario, boolean esResidente) {
        Invitacion invitacion = buscarEntidadPorId(id);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoUsuario);
            if (!invitacion.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para ver evidencia de otra unidad");
            }
        }
        Path archivo = almacenamientoEvidenciaService.resolverArchivo(invitacion.getEvidenciaArchivo());
        try {
            byte[] bytes = Files.readAllBytes(archivo);
            MediaType mediaType = MediaTypeFactory.getMediaType(archivo.getFileName().toString())
                    .orElse(MediaType.APPLICATION_OCTET_STREAM);
            return new EvidenciaArchivoDto(bytes, mediaType);
        } catch (IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo leer el archivo de evidencia"
            );
        }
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

        if (!invitacion.getUnidad().getId().equals(residente.getUnidad().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes gestionar solicitudes de otra unidad");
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
                .sorted(Comparator.comparing(Invitacion::getCreadoEn, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(InvitacionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public InvitacionResponse obtenerPorIdParaUsuario(Long id, String correoUsuario, boolean esResidente) {
        Invitacion invitacion = buscarEntidadPorId(id);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoUsuario);
            if (!invitacion.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No tienes permiso para consultar invitaciones de otra unidad"
                );
            }
        }
        return InvitacionResponse.fromEntity(invitacion);
    }

    @Transactional(readOnly = true)
    public String obtenerQrParaUsuario(Long id, String correoUsuario, boolean esResidente) {
        Invitacion invitacion = buscarEntidadPorId(id);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoUsuario);
            if (!invitacion.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No tienes permiso para consultar el QR de otra unidad"
                );
            }
        }
        return invitacion.getCodigoQr();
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

        String tipoNormalizado = normalizarTipo(request.tipoVisita(), "VISITA");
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

        if (!invitacion.getUnidad().getId().equals(residente.getUnidad().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes cancelar invitaciones de otra unidad");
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

    private String normalizarTipo(String tipoVisita, String defecto) {
        String tipo = (tipoVisita == null || tipoVisita.isBlank()) ? defecto : tipoVisita.trim().toUpperCase();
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