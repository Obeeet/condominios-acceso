package com.condominio.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "registros_acceso")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegistroAcceso {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invitacion_id")
    private Invitacion invitacion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unidad_id", nullable = false)
    private Unidad unidad;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "visitante_id")
    private Visitante visitante;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "residente_id")
    private Residente residente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "guardia_entrada_id", nullable = false)
    private Usuario guardiaEntrada;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "guardia_salida_id")
    private Usuario guardiaSalida;

    @Column(name = "nombre_visitante", nullable = false, length = 120)
    private String nombreVisitante;

    @Column(name = "empresa_visitante", length = 100)
    private String empresaVisitante;

    @Column(name = "tipo_visita", nullable = false, length = 20)
    private String tipoVisita;

    @Column(name = "metodo_acceso", nullable = false, length = 20)
    private String metodoAcceso;

    @Column(name = "foto_evidencia_url", length = 255)
    private String fotoEvidenciaUrl;

    @Column(length = 255)
    private String observaciones;

    @Column(name = "fecha_entrada", nullable = false, updatable = false)
    private LocalDateTime fechaEntrada;

    @Column(name = "fecha_salida")
    private LocalDateTime fechaSalida;

    @Column(name = "evidencia_archivo", length = 255)
    private String evidenciaArchivo;

    @PrePersist
    protected void onCreate() {
        if (this.fechaEntrada == null) {
            this.fechaEntrada = LocalDateTime.now();
        }
    }
}