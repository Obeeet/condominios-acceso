-- El QR del residente ahora vence (y se renueva): fecha de expiración por residente
ALTER TABLE residentes ADD COLUMN IF NOT EXISTS codigo_qr_expira_en TIMESTAMP;
UPDATE residentes SET codigo_qr_expira_en = CURRENT_TIMESTAMP + INTERVAL '30 days'
 WHERE codigo_qr_expira_en IS NULL;
ALTER TABLE residentes ALTER COLUMN codigo_qr_expira_en SET NOT NULL;

-- Consultas de historial por residente
CREATE INDEX IF NOT EXISTS idx_registros_residente_fecha
    ON registros_acceso(residente_id, fecha_entrada);
