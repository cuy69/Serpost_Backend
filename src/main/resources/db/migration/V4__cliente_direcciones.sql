CREATE TABLE cliente_direcciones (
    id_cliente UUID NOT NULL,
    orden INTEGER NOT NULL,
    direccion VARCHAR(250) NOT NULL,
    CONSTRAINT pk_cliente_direcciones PRIMARY KEY (id_cliente, orden),
    CONSTRAINT fk_cliente_direcciones_cliente FOREIGN KEY (id_cliente)
        REFERENCES clientes (id_cliente) ON DELETE CASCADE
);

INSERT INTO cliente_direcciones (id_cliente, orden, direccion)
SELECT id_cliente, 0, direccion
FROM clientes;
