package com.servicios.soa.clientes.guias.service;

public class GuiaNotFoundException extends RuntimeException {
    public GuiaNotFoundException() {
        super("Guía no encontrada.");
    }
}
