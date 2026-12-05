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
@Table(name = "paquetes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Paquete {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unidad_id", nullable = false)
    private Unidad unidad;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "guardia_recepcion_id", nullable = false)
    private Usuario guardiaRecepcion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "guardia_entrega_id")
    private Usuario guardiaEntrega;

    @Column(nullable = false, length = 100)
    private String empresa;

    @Column(nullable = false, length = 255)
    private String descripcion;

    @Column(name = "codigo_rastreo", length = 100)
    private String codigoRastreo;

    @Column(length = 120)
    private String destinatario;

    @Column(name = "foto_archivo", length = 255)
    private String fotoArchivo;

    @Column(name = "comprobante_entrega", length = 255)
    private String comprobanteEntrega;

    @Column(name = "recibido_por", length = 120)
    private String recibidoPor;

    @Column(nullable = false, length = 20)
    private String estado;

    @Column(name = "fecha_recepcion", nullable = false, updatable = false)
    private LocalDateTime fechaRecepcion;

    @Column(name = "fecha_entrega")
    private LocalDateTime fechaEntrega;

    @Version
    @Column(nullable = false)
    private Long version;

    @PrePersist
    protected void onCreate() {
        if (this.fechaRecepcion == null) {
            this.fechaRecepcion = LocalDateTime.now();
        }
        if (this.estado == null || this.estado.isBlank()) {
            this.estado = "EN_CASETA";
        }
    }
}
