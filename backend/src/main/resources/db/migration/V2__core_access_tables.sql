CREATE TABLE visitantes (
                            id BIGSERIAL PRIMARY KEY,
                            nombre VARCHAR(120) NOT NULL,
                            telefono VARCHAR(30),
                            correo VARCHAR(150),
                            identificacion VARCHAR(60),
                            empresa VARCHAR(100),
                            foto_url VARCHAR(255),
                            creado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE invitaciones (
                              id BIGSERIAL PRIMARY KEY,
                              codigo_qr VARCHAR(64) NOT NULL UNIQUE,
                              unidad_id BIGINT NOT NULL REFERENCES unidades(id) ON DELETE RESTRICT,
                              residente_id BIGINT NOT NULL REFERENCES residentes(id) ON DELETE RESTRICT,
                              visitante_id BIGINT REFERENCES visitantes(id) ON DELETE SET NULL,
                              nombre_visitante VARCHAR(120) NOT NULL,
                              correo_visitante VARCHAR(150),
                              telefono_visitante VARCHAR(30),
                              empresa_visitante VARCHAR(100),
                              tipo_visita VARCHAR(20) NOT NULL CHECK (tipo_visita IN ('VISITA', 'REPARTIDOR', 'PROVEEDOR')),
                              estado VARCHAR(25) NOT NULL CHECK (estado IN ('PENDIENTE_APROBACION', 'ACTIVA', 'USADA', 'VENCIDA', 'RECHAZADA', 'CANCELADA')),
                              vigencia_inicio TIMESTAMP NOT NULL,
                              vigencia_fin TIMESTAMP NOT NULL,
                              motivo VARCHAR(255),
                              creado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE registros_acceso (
                                  id BIGSERIAL PRIMARY KEY,
                                  invitacion_id BIGINT REFERENCES invitaciones(id) ON DELETE SET NULL,
                                  unidad_id BIGINT NOT NULL REFERENCES unidades(id) ON DELETE RESTRICT,
                                  visitante_id BIGINT REFERENCES visitantes(id) ON DELETE SET NULL,
                                  guardia_entrada_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE RESTRICT,
                                  guardia_salida_id BIGINT REFERENCES usuarios(id) ON DELETE RESTRICT,
                                  nombre_visitante VARCHAR(120) NOT NULL,
                                  empresa_visitante VARCHAR(100),
                                  tipo_visita VARCHAR(20) NOT NULL CHECK (tipo_visita IN ('VISITA', 'REPARTIDOR', 'PROVEEDOR')),
                                  metodo_acceso VARCHAR(20) NOT NULL CHECK (metodo_acceso IN ('QR', 'MANUAL')),
                                  foto_evidencia_url VARCHAR(255),
                                  observaciones VARCHAR(255),
                                  fecha_entrada TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  fecha_salida TIMESTAMP
);

CREATE INDEX idx_invitaciones_codigo_qr ON invitaciones(codigo_qr);
CREATE INDEX idx_invitaciones_unidad ON invitaciones(unidad_id);
CREATE INDEX idx_invitaciones_estado ON invitaciones(estado);
CREATE INDEX idx_registros_unidad ON registros_acceso(unidad_id);
CREATE INDEX idx_registros_fecha_entrada ON registros_acceso(fecha_entrada);