package com.servicios.soa.clientes.logistica.service;

import org.springframework.http.HttpStatus;

public class LogisticaException extends RuntimeException {
    private final HttpStatus status;

    public LogisticaException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
