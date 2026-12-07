-- Verificación de correo para iniciar sesión.
-- Las cuentas que ya existen quedan verificadas (no se bloquea a nadie); las nuevas nacen sin verificar.
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS correo_verificado BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE usuarios ALTER COLUMN correo_verificado SET DEFAULT FALSE;
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS correo_verificado_en TIMESTAMP;

CREATE TABLE IF NOT EXISTS tokens_verificacion_correo (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expira_en TIMESTAMP NOT NULL,
    usado_en TIMESTAMP,
    creado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_tokens_verificacion_usuario ON tokens_verificacion_correo(usuario_id, creado_en DESC);
