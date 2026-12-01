package com.servicios.soa.clientes.envios.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;

public record AplicarTarifaRequest(
        @NotBlank String servicio,
        @NotNull @PositiveOrZero @JsonProperty("tarifa_base") BigDecimal tarifaBase,
        @NotNull @PositiveOrZero BigDecimal recargos,
        @NotNull @PositiveOrZero BigDecimal igv,
        @NotNull @PositiveOrZero @JsonProperty("tarifa_total") BigDecimal tarifaTotal,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String moneda,
        @NotNull @JsonProperty("fecha_cotizacion") Instant fechaCotizacion) {
}
