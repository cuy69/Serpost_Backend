ALTER TABLE envios
    ADD COLUMN tarifa_base NUMERIC(12, 2),
    ADD COLUMN recargos NUMERIC(12, 2),
    ADD COLUMN igv NUMERIC(12, 2),
    ADD COLUMN moneda VARCHAR(3),
    ADD COLUMN fecha_cotizacion TIMESTAMP WITH TIME ZONE;
