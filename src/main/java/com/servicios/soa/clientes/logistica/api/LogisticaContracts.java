package com.servicios.soa.clientes.logistica.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class LogisticaContracts {
    private LogisticaContracts() {
    }

    public record ClasificarEnvioRequest(
            @JsonProperty("codigo_guia") @NotBlank @Size(max = 18) String codigoGuia,
            @JsonProperty("id_ccpl") @NotBlank @Size(max = 30) String idCcpl,
            @JsonProperty("peso_kg") @NotNull @DecimalMin("0.001") BigDecimal pesoKg,
            @JsonProperty("ubigeo_destino") @NotBlank @Pattern(regexp = "\\d{6}") String ubigeoDestino,
            @JsonProperty("tipo_envio") @NotBlank @Size(max = 40) String tipoEnvio) {
        public ClasificarEnvioRequest {
            codigoGuia = upper(trim(codigoGuia));
            idCcpl = trim(idCcpl);
            ubigeoDestino = trim(ubigeoDestino);
            tipoEnvio = trim(tipoEnvio);
        }
    }

    public record AsignarRutaRequest(
            @JsonProperty("id_lote") @NotBlank @Size(max = 36) String idLote,
            @JsonProperty("zona_destino") @NotBlank @Size(max = 80) String zonaDestino,
            @JsonProperty("fecha_reparto") @NotNull LocalDate fechaReparto) {
        public AsignarRutaRequest {
            idLote = trim(idLote);
            zonaDestino = trim(zonaDestino);
        }
    }

    public record RegistrarEntregaRequest(
            @JsonProperty("id_ruta") @NotBlank @Size(max = 36) String idRuta,
            @JsonProperty("codigo_guia") @NotBlank @Size(max = 18) String codigoGuia,
            @JsonProperty("resultado_intento") @NotBlank
            @Pattern(regexp = "(?i)entregado|no entregado|reprogramado") String resultadoIntento,
            @Size(max = 2048) String evidencia,
            @JsonProperty("fecha_hora") @NotNull Instant fechaHora,
            @Valid Geolocalizacion geolocalizacion) {
        public RegistrarEntregaRequest {
            idRuta = trim(idRuta);
            codigoGuia = upper(trim(codigoGuia));
            resultadoIntento = normalize(resultadoIntento).replace('_', ' ');
            evidencia = trim(evidencia);
        }
    }

    public record Geolocalizacion(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") @Digits(integer = 2, fraction = 6)
            BigDecimal latitud,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") @Digits(integer = 3, fraction = 6)
            BigDecimal longitud) {
    }

    public record ActualizarEstadoRequest(
            @JsonProperty("nuevo_estado") @NotBlank
            @Pattern(regexp = "(?i)registrado|clasificado|en ruta|entregado|no entregado")
            String nuevoEstado,
            @JsonProperty("fecha_hora") @NotNull Instant fechaHora,
            @Size(max = 250) String ubicacion,
            @JsonProperty("id_responsable") @NotBlank @Size(max = 100) String idResponsable) {
        public ActualizarEstadoRequest {
            nuevoEstado = normalize(nuevoEstado);
            ubicacion = trim(ubicacion);
            idResponsable = trim(idResponsable);
        }
    }

    public record AsyncAcceptedResponse(@JsonProperty("id_solicitud") UUID idSolicitud) {
    }

    public record EntregaAcceptedResponse(
            @JsonProperty("id_intento") UUID idIntento,
            @JsonProperty("estado_entrega") String estadoEntrega) {
    }

    public record SolicitudLogisticaResponse(
            @JsonProperty("id_solicitud") UUID idSolicitud,
            String tipo,
            String estado,
            JsonNode resultado,
            @JsonProperty("codigo_error") Integer codigoError,
            @JsonProperty("mensaje_error") String mensajeError,
            @JsonProperty("fecha_solicitud") Instant fechaSolicitud,
            @JsonProperty("fecha_actualizacion") Instant fechaActualizacion) {
    }

    public record EstadoEnvioResponse(boolean registrado,
                                      @JsonProperty("estado_actual") String estadoActual) {
    }

    public record EstadoHistorialResponse(
            @JsonProperty("nuevo_estado") String nuevoEstado,
            @JsonProperty("fecha_hora") Instant fechaHora,
            String ubicacion,
            @JsonProperty("id_responsable") String idResponsable) {
    }

    public record RutaResponse(
            @JsonProperty("id_ruta") UUID idRuta,
            @JsonProperty("id_lote") UUID idLote,
            @JsonProperty("zona_destino") String zonaDestino,
            @JsonProperty("fecha_reparto") LocalDate fechaReparto,
            @JsonProperty("id_transportista") UUID idTransportista,
            @JsonProperty("id_vehiculo") UUID idVehiculo,
            String estado,
            @JsonProperty("orden_entrega") List<String> ordenEntrega) {
    }

    public record EntregaResponse(
            @JsonProperty("id_intento") UUID idIntento,
            @JsonProperty("id_ruta") UUID idRuta,
            @JsonProperty("codigo_guia") String codigoGuia,
            @JsonProperty("estado_entrega") String estadoEntrega,
            String evidencia,
            @JsonProperty("fecha_hora") Instant fechaHora,
            Geolocalizacion geolocalizacion) {
    }

    public record OutboxEventResponse(
            @JsonProperty("id_evento") UUID idEvento,
            @JsonProperty("tipo_evento") String tipoEvento,
            @JsonProperty("agregado_id") String agregadoId,
            JsonNode payload,
            String estado,
            @JsonProperty("fecha_creacion") Instant fechaCreacion) {
    }

    public record OutboxEventAckResponse(boolean publicado) {
    }

    public record ClasificacionEvent(
            @JsonProperty("codigo_guia") String codigoGuia,
            @JsonProperty("id_lote") UUID idLote,
            @JsonProperty("zona_destino") String zonaDestino,
            String estado) {
    }

    public record RutaEvent(
            @JsonProperty("id_ruta") UUID idRuta,
            @JsonProperty("id_transportista") UUID idTransportista,
            @JsonProperty("id_vehiculo") UUID idVehiculo,
            @JsonProperty("orden_entrega") List<String> ordenEntrega) {
    }

    public record EntregaEvent(
            @JsonProperty("codigo_guia") String codigoGuia,
            @JsonProperty("fecha_hora") Instant fechaHora) {
    }

    public record EntregaCommand(RegistrarEntregaRequest solicitud, String idResponsable) {
    }

    private static String trim(String value) {
        return value == null ? null : value.strip();
    }

    private static String normalize(String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
