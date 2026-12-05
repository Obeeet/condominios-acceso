package com.condominio.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.PrePersist;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "residentes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Residente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unidad_id", nullable = false)
    private Unidad unidad;

    @Column(length = 30)
    private String telefono;

    @Column(name = "codigo_qr", unique = true, nullable = false, length = 80)
    private String codigoQr;

    @Column(name = "codigo_qr_expira_en", nullable = false)
    private LocalDateTime codigoQrExpiraEn;

    @PrePersist
    protected void onCreateResidente() {
        if (this.codigoQrExpiraEn == null) {
            this.codigoQrExpiraEn = LocalDateTime.now().plusDays(30);
        }
        if (this.codigoQr == null || this.codigoQr.isBlank()) {
            this.codigoQr = "RES-" + java.util.UUID.randomUUID();
        }
    }
}