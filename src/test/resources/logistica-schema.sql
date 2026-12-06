DROP TABLE IF EXISTS logistica_eventos_outbox;
DROP TABLE IF EXISTS logistica_solicitudes;
DROP TABLE IF EXISTS logistica_estados_envio;
DROP TABLE IF EXISTS logistica_entregas;
DROP TABLE IF EXISTS logistica_paradas_ruta;
DROP TABLE IF EXISTS logistica_rutas;
DROP TABLE IF EXISTS logistica_clasificaciones;
DROP TABLE IF EXISTS logistica_lotes;
DROP TABLE IF EXISTS logistica_vehiculos;
DROP TABLE IF EXISTS logistica_transportistas;
DROP TABLE IF EXISTS logistica_zonas_destino;
DROP TABLE IF EXISTS logistica_ccpl;

CREATE TABLE logistica_ccpl (
    id_ccpl VARCHAR(30) PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE logistica_zonas_destino (
    ubigeo VARCHAR(6) PRIMARY KEY,
    zona_destino VARCHAR(80) NOT NULL
);
CREATE TABLE logistica_transportistas (
    id_transportista UUID PRIMARY KEY,
    nombre VARCHAR(120) NOT NULL,
    zona_destino VARCHAR(80) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE logistica_vehiculos (
    id_vehiculo UUID PRIMARY KEY,
    placa VARCHAR(15) NOT NULL UNIQUE,
    zona_destino VARCHAR(80) NOT NULL,
    capacidad_kg NUMERIC(10, 3) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE logistica_lotes (
    id_lote UUID PRIMARY KEY,
    id_ccpl VARCHAR(30) NOT NULL,
    zona_destino VARCHAR(80) NOT NULL,
    tipo_envio VARCHAR(40) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    fecha_creacion TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE logistica_clasificaciones (
    id_clasificacion UUID PRIMARY KEY,
    codigo_guia VARCHAR(18) NOT NULL UNIQUE,
    id_lote UUID NOT NULL,
    id_ccpl VARCHAR(30) NOT NULL,
    peso_kg NUMERIC(10, 3) NOT NULL,
    ubigeo_destino VARCHAR(6) NOT NULL,
    tipo_envio VARCHAR(40) NOT NULL,
    zona_destino VARCHAR(80) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    fecha_clasificacion TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE logistica_rutas (
    id_ruta UUID PRIMARY KEY,
    id_lote UUID NOT NULL UNIQUE,
    zona_destino VARCHAR(80) NOT NULL,
    fecha_reparto DATE NOT NULL,
    id_transportista UUID NOT NULL,
    id_vehiculo UUID NOT NULL,
    estado VARCHAR(20) NOT NULL,
    fecha_asignacion TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_logistica_transportista_fecha UNIQUE (fecha_reparto, id_transportista),
    CONSTRAINT uk_logistica_vehiculo_fecha UNIQUE (fecha_reparto, id_vehiculo)
);
CREATE TABLE logistica_paradas_ruta (
    id_parada UUID PRIMARY KEY,
    id_ruta UUID NOT NULL,
    codigo_guia VARCHAR(18) NOT NULL,
    orden_entrega INTEGER NOT NULL,
    CONSTRAINT uk_logistica_parada_guia UNIQUE (id_ruta, codigo_guia),
    CONSTRAINT uk_logistica_parada_orden UNIQUE (id_ruta, orden_entrega)
);
CREATE TABLE logistica_entregas (
    id_intento UUID PRIMARY KEY,
    id_ruta UUID NOT NULL,
    codigo_guia VARCHAR(18) NOT NULL,
    resultado_intento VARCHAR(20) NOT NULL,
    evidencia VARCHAR(2048),
    fecha_hora TIMESTAMP WITH TIME ZONE NOT NULL,
    latitud NUMERIC(9, 6),
    longitud NUMERIC(9, 6),
    CONSTRAINT uk_logistica_entrega_reintento UNIQUE (id_ruta, codigo_guia, fecha_hora)
);
CREATE TABLE logistica_estados_envio (
    id_estado UUID PRIMARY KEY,
    codigo_guia VARCHAR(18) NOT NULL,
    nuevo_estado VARCHAR(30) NOT NULL,
    fecha_hora TIMESTAMP WITH TIME ZONE NOT NULL,
    ubicacion VARCHAR(250),
    id_responsable VARCHAR(100) NOT NULL
);
CREATE TABLE logistica_solicitudes (
    id_solicitud UUID PRIMARY KEY,
    id_recurso UUID,
    tipo VARCHAR(30) NOT NULL,
    clave_idempotencia VARCHAR(300) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    solicitud_json TEXT NOT NULL,
    resultado_json TEXT,
    codigo_error INTEGER,
    mensaje_error VARCHAR(500),
    fecha_solicitud TIMESTAMP WITH TIME ZONE NOT NULL,
    fecha_actualizacion TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_logistica_solicitud_idempotencia UNIQUE (tipo, clave_idempotencia)
);
CREATE TABLE logistica_eventos_outbox (
    id_evento UUID PRIMARY KEY,
    tipo_evento VARCHAR(60) NOT NULL,
    agregado_id VARCHAR(100) NOT NULL,
    payload_json TEXT NOT NULL,
    estado VARCHAR(20) NOT NULL,
    fecha_creacion TIMESTAMP WITH TIME ZONE NOT NULL,
    fecha_publicacion TIMESTAMP WITH TIME ZONE
);

INSERT INTO logistica_ccpl (id_ccpl, nombre) VALUES
    ('CCPL-LIM', 'Centro de Clasificación Postal Lima'),
    ('CCPL-CUS', 'Centro de Clasificación Postal Cusco');
INSERT INTO logistica_zonas_destino (ubigeo, zona_destino) VALUES
    ('150101', 'Lima Centro'),
    ('080101', 'Cusco Centro');
INSERT INTO logistica_transportistas (id_transportista, nombre, zona_destino) VALUES
    ('10000000-0000-0000-0000-000000000001', 'Transportista Demo Lima', 'Lima Centro'),
    ('10000000-0000-0000-0000-000000000003', 'Transportista Demo Cusco', 'Cusco Centro');
INSERT INTO logistica_vehiculos (id_vehiculo, placa, zona_destino, capacidad_kg) VALUES
    ('20000000-0000-0000-0000-000000000001', 'DEM-101', 'Lima Centro', 500.000),
    ('20000000-0000-0000-0000-000000000003', 'DEM-103', 'Cusco Centro', 350.000);
