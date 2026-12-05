package com.condominio.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "unidades")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Unidad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String codigo;

    @Column(name = "torre_o_calle", length = 80)
    private String torreOCalle;

    @Column(name = "numero_o_lote", nullable = false, length = 40)
    private String numeroOLote;

    @Column(nullable = false)
    @Builder.Default
    private Boolean activa = true;

    @PrePersist
    protected void onCreate() {
        if (this.activa == null) {
            this.activa = true;
        }
    }
}