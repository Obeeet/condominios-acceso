-- Soporte de foto de evidencia previa en solicitudes de caseta (repartidores sin aviso)
ALTER TABLE invitaciones
    ADD COLUMN IF NOT EXISTS evidencia_archivo VARCHAR(255);

-- Módulo completo de Paquetería en caseta
CREATE TABLE IF NOT EXISTS paquetes (
    id BIGSERIAL PRIMARY KEY,
    unidad_id BIGINT NOT NULL REFERENCES unidades(id) ON DELETE RESTRICT,
    guardia_recepcion_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE RESTRICT,
    guardia_entrega_id BIGINT REFERENCES usuarios(id) ON DELETE RESTRICT,
    empresa VARCHAR(100) NOT NULL,
    descripcion VARCHAR(255) NOT NULL,
    codigo_rastreo VARCHAR(100),
    destinatario VARCHAR(120),
    foto_archivo VARCHAR(255),
    comprobante_entrega VARCHAR(255),
    recibido_por VARCHAR(120),
    estado VARCHAR(20) NOT NULL CHECK (estado IN ('EN_CASETA', 'ENTREGADO')),
    fecha_recepcion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_entrega TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_paquetes_unidad_estado ON paquetes(unidad_id, estado);
CREATE INDEX IF NOT EXISTS idx_paquetes_fecha_recepcion ON paquetes(fecha_recepcion);
