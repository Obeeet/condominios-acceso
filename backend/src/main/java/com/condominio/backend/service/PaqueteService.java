package com.condominio.backend.service;

import com.condominio.backend.model.Paquete;
import com.condominio.backend.model.Residente;
import com.condominio.backend.model.Unidad;
import com.condominio.backend.model.Usuario;
import com.condominio.backend.repository.PaqueteRepository;
import com.condominio.backend.repository.UsuarioRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class PaqueteService {

    private static final Set<String> ESTADOS_VALIDOS = Set.of("EN_CASETA", "ENTREGADO");

    private final PaqueteRepository paqueteRepository;
    private final UnidadService unidadService;
    private final UsuarioRepository usuarioRepository;
    private final ResidenteService residenteService;
    private final AlmacenamientoEvidenciaService almacenamientoEvidenciaService;
    private final NotificacionCorreoService notificacionCorreoService;

    public PaqueteService(
            PaqueteRepository paqueteRepository,
            UnidadService unidadService,
            UsuarioRepository usuarioRepository,
            ResidenteService residenteService,
            AlmacenamientoEvidenciaService almacenamientoEvidenciaService,
            NotificacionCorreoService notificacionCorreoService
    ) {
        this.paqueteRepository = paqueteRepository;
        this.unidadService = unidadService;
        this.usuarioRepository = usuarioRepository;
        this.residenteService = residenteService;
        this.almacenamientoEvidenciaService = almacenamientoEvidenciaService;
        this.notificacionCorreoService = notificacionCorreoService;
    }

    public record RegistrarPaqueteRequest(
            @NotNull(message = "El id de la unidad es obligatorio")
            Long unidadId,

            @NotBlank(message = "La empresa de paquetería es obligatoria")
            @Size(max = 100, message = "La empresa es demasiado larga")
            String empresa,

            @NotBlank(message = "La descripción del paquete es obligatoria")
            @Size(max = 255, message = "La descripción es demasiado larga")
            String descripcion,

            @Size(max = 100, message = "El código de rastreo es demasiado largo")
            String codigoRastreo,

            @Size(max = 120, message = "El nombre del destinatario es demasiado largo")
            String destinatario
    ) {}

    public record EntregarPaqueteRequest(
            @NotBlank(message = "El nombre de quien recibe el paquete es obligatorio")
            @Size(max = 120, message = "El nombre es demasiado largo")
            String recibidoPor,

            @Size(max = 255, message = "El comprobante es demasiado largo")
            String comprobanteEntrega
    ) {}

    public record FotoPaqueteDto(
            byte[] contenido,
            MediaType mediaType
    ) {}

    public record PaqueteResponse(
            Long id,
            Long unidadId,
            String codigoUnidad,
            String empresa,
            String descripcion,
            String codigoRastreo,
            String destinatario,
            String fotoArchivo,
            String comprobanteEntrega,
            String recibidoPor,
            String estado,
            String guardiaRecepcion,
            String guardiaEntrega,
            LocalDateTime fechaRecepcion,
            LocalDateTime fechaEntrega
    ) {
        public static PaqueteResponse fromEntity(Paquete p) {
            return new PaqueteResponse(
                    p.getId(),
                    p.getUnidad().getId(),
                    p.getUnidad().getCodigo(),
                    p.getEmpresa(),
                    p.getDescripcion(),
                    p.getCodigoRastreo(),
                    p.getDestinatario(),
                    p.getFotoArchivo(),
                    p.getComprobanteEntrega(),
                    p.getRecibidoPor(),
                    p.getEstado(),
                    p.getGuardiaRecepcion().getNombre(),
                    p.getGuardiaEntrega() != null ? p.getGuardiaEntrega().getNombre() : null,
                    p.getFechaRecepcion(),
                    p.getFechaEntrega()
            );
        }
    }

    @Transactional
    public PaqueteResponse registrarRecepcion(String correoGuardia, RegistrarPaqueteRequest request) {
        Usuario guardia = buscarOperadorActivo(correoGuardia);
        Unidad unidad = unidadService.buscarEntidadPorId(request.unidadId());

        if (!Boolean.TRUE.equals(unidad.getActiva())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La unidad seleccionada está inactiva");
        }

        Paquete paquete = Paquete.builder()
                .unidad(unidad)
                .guardiaRecepcion(guardia)
                .empresa(request.empresa().trim())
                .descripcion(request.descripcion().trim())
                .codigoRastreo(normalizarOpcional(request.codigoRastreo()))
                .destinatario(normalizarOpcional(request.destinatario()))
                .estado("EN_CASETA")
                .fechaRecepcion(LocalDateTime.now())
                .build();

        Paquete guardado = paqueteRepository.save(paquete);

        List<String> correos = residenteService.obtenerCorreosActivosPorUnidad(unidad.getId());
        notificacionCorreoService.notificarPaqueteEnCaseta(
                correos,
                unidad.getCodigo(),
                guardado.getEmpresa(),
                guardado.getDescripcion(),
                guardado.getCodigoRastreo(),
                guardado.getFechaRecepcion()
        );

        return PaqueteResponse.fromEntity(guardado);
    }

    @Transactional
    public PaqueteResponse adjuntarFoto(Long paqueteId, String correoGuardia, MultipartFile archivo) {
        buscarOperadorActivo(correoGuardia);
        Paquete paquete = buscarEntidadPorId(paqueteId);
        String nombreArchivo = almacenamientoEvidenciaService.guardarEvidencia(archivo);
        paquete.setFotoArchivo(nombreArchivo);
        return PaqueteResponse.fromEntity(paqueteRepository.save(paquete));
    }

    @Transactional(readOnly = true)
    public FotoPaqueteDto obtenerFoto(Long paqueteId, String correoSolicitante, boolean esResidente) {
        Paquete paquete = buscarEntidadPorId(paqueteId);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoSolicitante);
            if (!paquete.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No puedes consultar la foto de paquetes de otra unidad"
                );
            }
        }
        Path archivo = almacenamientoEvidenciaService.resolverArchivo(paquete.getFotoArchivo());
        try {
            byte[] bytes = Files.readAllBytes(archivo);
            MediaType mediaType = MediaTypeFactory.getMediaType(archivo.getFileName().toString())
                    .orElse(MediaType.APPLICATION_OCTET_STREAM);
            return new FotoPaqueteDto(bytes, mediaType);
        } catch (IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo leer la foto del paquete"
            );
        }
    }

    @Transactional
    public PaqueteResponse marcarEntregado(Long paqueteId, String correoGuardia, EntregarPaqueteRequest request) {
        Usuario guardia = buscarOperadorActivo(correoGuardia);
        Paquete paquete = buscarEntidadPorId(paqueteId);

        if ("ENTREGADO".equals(paquete.getEstado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este paquete ya fue entregado previamente");
        }

        paquete.setEstado("ENTREGADO");
        paquete.setGuardiaEntrega(guardia);
        paquete.setFechaEntrega(LocalDateTime.now());
        paquete.setRecibidoPor(request.recibidoPor().trim());
        paquete.setComprobanteEntrega(normalizarOpcional(request.comprobanteEntrega()));

        return PaqueteResponse.fromEntity(paqueteRepository.save(paquete));
    }

    @Transactional(readOnly = true)
    public List<PaqueteResponse> listarTodos(String estadoRaw) {
        if (estadoRaw == null || estadoRaw.isBlank()) {
            return paqueteRepository.findTop100ByOrderByFechaRecepcionDesc().stream()
                    .map(PaqueteResponse::fromEntity)
                    .toList();
        }
        String estado = estadoRaw.trim().toUpperCase(Locale.ROOT);
        if (!ESTADOS_VALIDOS.contains(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Estado inválido. Valores permitidos: EN_CASETA, ENTREGADO"
            );
        }
        return paqueteRepository.findByEstadoOrderByFechaRecepcionDesc(estado).stream()
                .map(PaqueteResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaqueteResponse> listarPorUnidad(Long unidadId, String correoSolicitante, boolean esResidente) {
        unidadService.buscarEntidadPorId(unidadId);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoSolicitante);
            if (!residente.getUnidad().getId().equals(unidadId)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No puedes consultar paquetes de otra unidad"
                );
            }
        }
        return paqueteRepository.findByUnidadIdOrderByFechaRecepcionDesc(unidadId).stream()
                .map(PaqueteResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaqueteResponse> listarMisPaquetes(String correoResidente) {
        Residente residente = residenteService.buscarPorCorreoUsuario(correoResidente);
        return paqueteRepository.findByUnidadIdOrderByFechaRecepcionDesc(residente.getUnidad().getId()).stream()
                .map(PaqueteResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public PaqueteResponse obtenerPorId(Long id, String correoSolicitante, boolean esResidente) {
        Paquete paquete = buscarEntidadPorId(id);
        if (esResidente) {
            Residente residente = residenteService.buscarPorCorreoUsuario(correoSolicitante);
            if (!paquete.getUnidad().getId().equals(residente.getUnidad().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No puedes consultar paquetes de otra unidad"
                );
            }
        }
        return PaqueteResponse.fromEntity(paquete);
    }

    private Paquete buscarEntidadPorId(Long id) {
        return paqueteRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paquete no encontrado"));
    }

    private Usuario buscarOperadorActivo(String correo) {
        Usuario usuario = usuarioRepository.findByCorreo(correo.trim().toLowerCase(Locale.ROOT))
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
