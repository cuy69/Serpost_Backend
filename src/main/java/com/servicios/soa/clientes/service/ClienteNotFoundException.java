package com.servicios.soa.clientes.service;

public class ClienteNotFoundException extends RuntimeException {
    public ClienteNotFoundException() {
        super("Cliente no encontrado");
    }
}
