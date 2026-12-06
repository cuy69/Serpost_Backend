package com.servicios.soa.clientes.service;

public class ClienteDuplicadoException extends RuntimeException {
    public ClienteDuplicadoException() {
        super("Cliente duplicado");
    }
}
