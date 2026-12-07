package com.condominio.backend.service;

import com.condominio.backend.model.Invitacion;
import com.condominio.backend.model.RegistroAcceso;
import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Unidad;
import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.InvitacionRepository;
import com.condominio.backend.repository.RegistroAccesoRepository;
import com.condominio.backend.repository.UsuarioRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AccesoService {

    private static final Set<String> TIPOS_MANUALES_VALIDOS = Set.of("VISITA", "REPARTIDOR", "PROVEEDOR");
    private static final Pattern PARAM_RESIDENTE = Pattern.compile("[?&]r=([^&#\\s]+)");
    private static final long SEGUNDOS_ANTIDUPLICADO = 10;

    private final InvitacionRepository invitacionRepository;
    private final RegistroAccesoRepository registroAccesoRepository;
    private final UnidadService unidadService;
    private final UsuarioRepository usuarioRepository;
    private final AlmacenamientoEvidenciaService almacenamientoEvidenciaService;
    private final ResidenteService residenteService;
    private final NotificacionCorreoService notificacionCorreoService;

    public AccesoService(
            InvitacionRepository invitacionRepository,
            RegistroAccesoRepository registroAccesoRepository,
            UnidadService unidadService,
            UsuarioRepository usuarioRepository,
            AlmacenamientoEvidenciaService almacenamientoEvidenciaService,
            ResidenteService residenteService,
            NotificacionCorreoService notificacionCorreoService
    ) {
        this.invitacionRepository = invitacionRepository;
        this.registroAccesoRepository = registroAccesoRepository;
        this.unidadService = unidadService;
        this.usuarioRepository = usuarioRepository;
        this.almacenamientoEvidenciaService = almacenamientoEvidenciaService;
        this.residenteService = residenteService;
        this.notificacionCorreoService = notificacionCorreoService;
    }

    public record ValidarQrRequest(
            @NotBlank(message = "El código QR es obligatorio")
            String codigoQr,
            String observaciones,
            Long unidadIdEsperada
    ) {}

    public record RegistrarEntradaManualRequest(
            @NotNull(message = "El id de la unidad es obligatorio")
            Long unidadId,
            @NotBlank(message = "El nombre del visitante o repartidor es obligatorio")
            String nombreVisitante,
            String empresaVisitante,
            String tipoVisita,
            String observaciones
    ) {}

    /** accion: ENTRADA | SALIDA. tipoQr: RESIDENTE | INVITACION. */
    public record EscaneoResponse(
            String accion,
            String tipoQr,
            RegistroAccesoResponse registro
    ) {}

    public record EvidenciaArchivoDto(
            byte[] contenido,
            MediaType mediaType
    ) {}

    public record RegistroAccesoResponse(
            Long id,
            Long invitacionId,
            String codigoQr,
            Long unidadId,
            String codigoUnidad,
            String nombreVisitante,
            String empresaVisitante,
            String tipoVisita,
            String metodoAcceso,
            String guardiaEntrada,
            String guardiaSalida,
            String observaciones,
            String evidenciaArchivo,
            LocalDateTime fechaEntrada,
            LocalDateTime fechaSalida
    ) {
        public static RegistroAccesoResponse fromEntity(RegistroAcceso reg) {
            return new RegistroAccesoResponse(
                    reg.getId(),
                    reg.getInvitacion() != null ? reg.getInvitacion().getId() : null,
                    reg.getInvitacion() != null ? reg.getInvitacion().getCodigoQr() : null,
                    reg.getUnidad().getId(),
                    reg.getUnidad().getCodigo(),
                    reg.getNombreVisitante(),
                    reg.getEmpresaVisitante(),
                    reg.getTipoVisita(),
                    reg.getMetodoAcceso(),
                    reg.getGuardiaEntrada().getNombre(),
                    reg.getGuardiaSalida() != null ? reg.getGuardiaSalida().getNombre() : null,
                    reg.getObservaciones(),
                    reg.getEvidenciaArchivo(),
                    reg.getFechaEntrada(),
                    reg.getFechaSalida()
            );
        }
    }

    @Transactional
    public RegistroAccesoResponse validarQrYRegistrarEntrada(String correoGuardia, ValidarQrRequest request) {
        Usuario guardia = buscarGuardiaActivo(correoGuardia);
        String codigo = request.codigoQr().trim();

        Invitacion invitacion = invitacionRepository.findByCodigoQr(codigo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Código QR no encontrado"));

        if (request.unidadIdEsperada() != null
                && !invitacion.getUnidad().getId().equals(request.unidadIdEsperada())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Este código QR pertenece a otra unidad (" + invitacion.getUnidad().getCodigo() + ")"
            );
        }

        LocalDateTime ahora = LocalDateTime.now();

        if (!"ACTIVA".equals(invitacion.getEstado())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "La invitación no está activa (estado actual: " + invitacion.getEstado() + ")"
            );
        }

        if (ahora.isAfter(invitacion.getVigenciaFin())) {
            invitacion.setEstado("VENCIDA");
            invitacionRepository.save(invitacion);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La invitación QR está vencida");
        }

        if (ahora.isBefore(invitacion.getVigenciaInicio())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La invitación aún no inicia su vigencia (" + invitacion.getVigenciaInicio() + ")"
            );
        }

        invitacion.setEstado("USADA");
        Invitacion invitacionActualizada = invitacionRepository.save(invitacion);

        RegistroAcceso registro = RegistroAcceso.builder()
                .invitacion(invitacionActualizada)
                .unidad(invitacionActualizada.getUnidad())
                .visitante(invitacionActualizada.getVisitante())
                .guardiaEntrada(guardia)
                .nombreVisitante(invitacionActualizada.getNombreVisitante())
                .empresaVisitante(invitacionActualizada.getEmpresaVisitante())
                .tipoVisita(invitacionActualizada.getTipoVisita())
                .metodoAcceso("QR")
                .evidenciaArchivo(invitacionActualizada.getEvidenciaArchivo())
                .observaciones(normalizarOpcional(request.observaciones()))
                .fechaEntrada(ahora)
                .build();

        RegistroAcceso guardado = registroAccesoRepository.save(registro);
        notificarLlegadaAUnidad(guardado);
        return RegistroAccesoResponse.fromEntity(guardado);
    }

    /**
     * Punto único de escaneo para ADMIN y GUARDIA.
     * - QR de residente (RES-...): registra ENTRADA, o SALIDA si ya tiene una entrada abierta.
     * - QR de invitación (CONDO-...): valida la invitación y registra la ENTRADA del visitante.
     * Acepta el código crudo o la URL completa del QR del residente (.../visita?r=RES-...).
     */
    @Transactional
    public EscaneoResponse escanearQr(String correoOperador, ValidarQrRequest request) {
        String codigo = extraerCodigo(request.codigoQr());

        if (codigo.startsWith("RES-")) {
            return escanearResidente(correoOperador, codigo, request.observaciones(), request.unidadIdEsperada());
        }

        RegistroAccesoResponse registro = validarQrYRegistrarEntrada(
                correoOperador,
                new ValidarQrRequest(codigo, request.observaciones(), request.unidadIdEsperada())
        );
        return new EscaneoResponse("ENTRADA", "INVITACION", registro);
    }

    private EscaneoResponse escanearResidente(
            String correoOperador,
            String codigo,
            String observaciones,
            Long unidadIdEsperada
    ) {
        Usuario operador = buscarGuardiaActivo(correoOperador);
        Residente residente = residenteService.buscarPorCodigoQr(codigo);

        if (unidadIdEsperada != null && !residente.getUnidad().getId().equals(unidadIdEsperada)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Este QR de residente pertenece a otra unidad (" + residente.getUnidad().getCodigo() + ")"
            );
        }

        if (!Boolean.TRUE.equals(residente.getUsuario().getActivo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El residente está inactivo");
        }

        LocalDateTime ahora = LocalDateTime.now();
        Optional<RegistroAcceso> abierto = registroAccesoRepository
                .findFirstByResidenteIdAndFechaSalidaIsNullOrderByFechaEntradaDesc(residente.getId());

        if (abierto.isPresent()) {
            RegistroAcceso registro = abierto.get();
            if (registro.getFechaEntrada().isAfter(ahora.minusSeconds(SEGUNDOS_ANTIDUPLICADO))) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Escaneo duplicado: este residente acaba de registrarse"
                );
            }
            registro.setGuardiaSalida(operador);
            registro.setFechaSalida(ahora);
            return new EscaneoResponse(
                    "SALIDA",
                    "RESIDENTE",
                    RegistroAccesoResponse.fromEntity(registroAccesoRepository.save(registro))
            );
        }

        RegistroAcceso nuevo = RegistroAcceso.builder()
                .residente(residente)
                .unidad(residente.getUnidad())
                .guardiaEntrada(operador)
                .nombreVisitante(residente.getUsuario().getNombre())
                .tipoVisita("RESIDENTE")
                .metodoAcceso("QR")
                .observaciones(normalizarOpcional(observaciones))
                .fechaEntrada(ahora)
                .build();

        return new EscaneoResponse(
                "ENTRADA",
                "RESIDENTE",
                RegistroAccesoResponse.fromEntity(registroAccesoRepository.save(nuevo))
        );
    }

    private String extraerCodigo(String contenido) {
        String texto = contenido.trim();
        Matcher matcher = PARAM_RESIDENTE.matcher(texto);
        if (matcher.find()) {
            try {
                return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formato de código QR inválido");
            }
        }
        return texto;
    }

    @Transactional
    public RegistroAccesoResponse registrarEntradaManual(String correoGuardia, RegistrarEntradaManualRequest request) {
        Usuario guardia = buscarGuardiaActivo(correoGuardia);
        Unidad unidad = unidadService.buscarEntidadPorId(request.unidadId());

        if (!Boolean.TRUE.equals(unidad.getActiva())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La unidad seleccionada está inactiva");
        }

        String tipo = (request.tipoVisita() == null || request.tipoVisita().isBlank())
                ? "REPARTIDOR"
                : request.tipoVisita().trim().toUpperCase();

        if (!TIPOS_MANUALES_VALIDOS.contains(tipo)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tipo de visita inválido. Valores permitidos: VISITA, REPARTIDOR, PROVEEDOR"
            );
        }

        RegistroAcceso registro = RegistroAcceso.builder()
                .unidad(unidad)
                .guardiaEntrada(guardia)
                .nombreVisitante(request.nombreVisitante().trim())
                .empresaVisitante(normalizarOpcional(request.empresaVisitante()))
                .tipoVisita(tipo)
                .metodoAcceso("MANUAL")
                .observaciones(normalizarOpcional(request.observaciones()))
                .fechaEntrada(LocalDateTime.now())
                .build();

        RegistroAcceso guardado = registroAccesoRepository.save(registro);
        notificarLlegadaAUnidad(guardado);
        return RegistroAccesoResponse.fromEntity(guardado);
    }

    @Transactional
    public RegistroAccesoResponse adjuntarEvidencia(Long registroId, String correoGuardia, MultipartFile archivo) {
        buscarGuardiaActivo(correoGuardia);
        RegistroAcceso registro = buscarRegistroPorId(registroId);
        String nombreArchivo = almacenamientoEvidenciaService.guardarEvidencia(archivo);
        registro.setEvidenciaArchivo(nombreArchivo);
        return RegistroAccesoResponse.fromEntity(registroAccesoRepository.save(registro));
    }

    @Transactional(readOnly = true)
    public EvidenciaArchivoDto obtenerEvidencia(Long registroId, String correoSolicitante, boolean esResidente) {
        RegistroAcceso registro = buscarRegistroPorId(registroId);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoSolicitante);
            if (!registro.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No tienes permiso para ver evidencia de otra unidad"
                );
            }
        }
        Path archivo = almacenamientoEvidenciaService.resolverArchivo(registro.getEvidenciaArchivo());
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

    @Transactional
    public RegistroAccesoResponse registrarSalida(Long registroId, String correoGuardia) {
        Usuario guardia = buscarGuardiaActivo(correoGuardia);
        RegistroAcceso registro = buscarRegistroPorId(registroId);

        if (registro.getFechaSalida() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este acceso ya tiene registrada su salida");
        }

        registro.setGuardiaSalida(guardia);
        registro.setFechaSalida(LocalDateTime.now());
        RegistroAcceso guardado = registroAccesoRepository.save(registro);
        if (guardado.getResidente() == null) {
            notificarSalidaDeUnidad(guardado);
        }
        return RegistroAccesoResponse.fromEntity(guardado);
    }

    @Transactional(readOnly = true)
    public List<RegistroAccesoResponse> historialDeResidente(Long residenteId, LocalDate desde, LocalDate hasta) {
        residenteService.buscarPorId(residenteId);
        return consultarHistorial(residenteId, desde, hasta);
    }

    @Transactional(readOnly = true)
    public List<RegistroAccesoResponse> miHistorial(String correoResidente, LocalDate desde, LocalDate hasta) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);
        return consultarHistorial(residente.getId(), desde, hasta);
    }

    private List<RegistroAccesoResponse> consultarHistorial(Long residenteId, LocalDate desde, LocalDate hasta) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate inicio = desde != null ? desde : fin.minusDays(30);

        if (inicio.isAfter(fin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha inicial no puede ser posterior a la final");
        }
        if (ChronoUnit.DAYS.between(inicio, fin) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El rango máximo de consulta es de un año");
        }

        return registroAccesoRepository
                .findHistorialResidente(residenteId, inicio.atStartOfDay(), fin.plusDays(1).atStartOfDay())
                .stream()
                .map(RegistroAccesoResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistroAccesoResponse> listarRecientes() {
        return registroAccesoRepository.findTop50ByOrderByFechaEntradaDesc().stream()
                .map(RegistroAccesoResponse::fromEntity)
                .toList();
    }

    private void notificarLlegadaAUnidad(RegistroAcceso registro) {
        List<String> correos = residenteService.obtenerCorreosActivosPorUnidad(registro.getUnidad().getId());
        notificacionCorreoService.notificarLlegadaVisita(
                correos,
                registro.getUnidad().getCodigo(),
                registro.getNombreVisitante(),
                registro.getTipoVisita(),
                registro.getMetodoAcceso(),
                registro.getFechaEntrada()
        );
    }

    private void notificarSalidaDeUnidad(RegistroAcceso registro) {
        List<String> correos = residenteService.obtenerCorreosActivosPorUnidad(registro.getUnidad().getId());
        notificacionCorreoService.notificarSalidaVisita(
                correos,
                registro.getUnidad().getCodigo(),
                registro.getNombreVisitante(),
                registro.getTipoVisita(),
                registro.getFechaSalida()
        );
    }

    private RegistroAcceso buscarRegistroPorId(Long registroId) {
        return registroAccesoRepository.findById(registroId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro de acceso no encontrado"));
    }

    private Usuario buscarGuardiaActivo(String correo) {
        Usuario usuario = usuarioRepository.findByCorreo(correo.trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado"));
        if (!Boolean.TRUE.equals(usuario.getActivo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El usuario está inactivo");
        }
        return usuario;
    }

    private String normalizarOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return valor.trim();
    }
}