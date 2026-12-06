package com.servicios.soa.clientes.tarifas.service;

public class TarifaNoEncontradaException extends RuntimeException {
    public TarifaNoEncontradaException() {
        super("Sin tarifa definida para esa línea, origen y destino");
    }
}
