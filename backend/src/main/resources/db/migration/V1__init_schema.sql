CREATE TABLE usuarios (
                          id BIGSERIAL PRIMARY KEY,
                          nombre VARCHAR(120) NOT NULL,
                          correo VARCHAR(150) NOT NULL UNIQUE,
                          password_hash VARCHAR(255) NOT NULL,
                          rol VARCHAR(20) NOT NULL CHECK (rol IN ('ADMIN', 'GUARDIA', 'RESIDENTE')),
                          activo BOOLEAN NOT NULL DEFAULT TRUE,
                          creado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE unidades (
                          id BIGSERIAL PRIMARY KEY,
                          codigo VARCHAR(30) NOT NULL UNIQUE,
                          torre_o_calle VARCHAR(80),
                          numero_o_lote VARCHAR(40) NOT NULL,
                          activa BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE residentes (
                            id BIGSERIAL PRIMARY KEY,
                            usuario_id BIGINT NOT NULL UNIQUE REFERENCES usuarios(id) ON DELETE CASCADE,
                            unidad_id BIGINT NOT NULL REFERENCES unidades(id) ON DELETE RESTRICT,
                            telefono VARCHAR(30)
);

CREATE INDEX idx_usuarios_correo ON usuarios(correo);
CREATE INDEX idx_residentes_unidad ON residentes(unidad_id);