-- Idempotente: es seguro si algunas columnas ya existen en tu base (agregadas a mano).

-- Columnas que las entidades ya usan pero que no estaban en V1-V3
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS foto_perfil_archivo VARCHAR(255);

ALTER TABLE residentes ADD COLUMN IF NOT EXISTS codigo_qr VARCHAR(80);
UPDATE residentes SET codigo_qr = 'RES-' || gen_random_uuid() WHERE codigo_qr IS NULL;
ALTER TABLE residentes ALTER COLUMN codigo_qr SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_residentes_codigo_qr ON residentes(codigo_qr);

-- Un registro de acceso ahora puede pertenecer a un residente (entrada/salida por QR de residente)
ALTER TABLE registros_acceso
    ADD COLUMN IF NOT EXISTS residente_id BIGINT REFERENCES residentes(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_registros_residente_abierto
    ON registros_acceso(residente_id) WHERE fecha_salida IS NULL;

-- Nuevo tipo de acceso: RESIDENTE
ALTER TABLE registros_acceso DROP CONSTRAINT IF EXISTS registros_acceso_tipo_visita_check;
ALTER TABLE registros_acceso
    ADD CONSTRAINT registros_acceso_tipo_visita_check
    CHECK (tipo_visita IN ('VISITA', 'REPARTIDOR', 'PROVEEDOR', 'RESIDENTE'));
