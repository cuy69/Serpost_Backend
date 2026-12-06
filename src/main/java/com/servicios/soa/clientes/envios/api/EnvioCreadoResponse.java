package com.servicios.soa.clientes.envios.api;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record EnvioCreadoResponse(@JsonProperty("id_envio") UUID idEnvio, String estado) {
}
