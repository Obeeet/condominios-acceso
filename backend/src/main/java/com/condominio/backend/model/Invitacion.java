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
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "invitaciones")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invitacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "codigo_qr", nullable = false, unique = true, length = 64)
    private String codigoQr;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unidad_id", nullable = false)
    private Unidad unidad;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "residente_id", nullable = false)
    private Residente residente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "visitante_id")
    private Visitante visitante;

    @Column(name = "nombre_visitante", nullable = false, length = 120)
    private String nombreVisitante;

    @Column(name = "correo_visitante", length = 150)
    private String correoVisitante;

    @Column(name = "telefono_visitante", length = 30)
    private String telefonoVisitante;

    @Column(name = "empresa_visitante", length = 100)
    private String empresaVisitante;

    @Column(name = "tipo_visita", nullable = false, length = 20)
    private String tipoVisita;

    @Column(nullable = false, length = 25)
    private String estado;

    @Column(name = "vigencia_inicio", nullable = false)
    private LocalDateTime vigenciaInicio;

    @Column(name = "vigencia_fin", nullable = false)
    private LocalDateTime vigenciaFin;

    @Column(length = 255)
    private String motivo;

    @Column(name = "evidencia_archivo", length = 255)
    private String evidenciaArchivo;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn;

    @Version
    @Column(nullable = false)
    private Long version;

    @PrePersist
    protected void onCreate() {
        if (this.creadoEn == null) {
            this.creadoEn = LocalDateTime.now();
        }
    }
}