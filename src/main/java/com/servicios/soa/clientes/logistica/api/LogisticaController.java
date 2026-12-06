package com.servicios.soa.clientes.logistica.api;

import com.servicios.soa.clientes.logistica.api.LogisticaContracts.ActualizarEstadoRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.AsignarRutaRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.AsyncAcceptedResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.ClasificarEnvioRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaAcceptedResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EstadoEnvioResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EstadoHistorialResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.OutboxEventAckResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.OutboxEventResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.RegistrarEntregaRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.RutaResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.SolicitudLogisticaResponse;
import com.servicios.soa.clientes.logistica.service.LogisticaException;
import com.servicios.soa.clientes.logistica.service.LogisticaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
public class LogisticaController {
    private final LogisticaService service;

    public LogisticaController(LogisticaService service) {
        this.service = service;
    }

    @PostMapping("/clasificaciones")
    public ResponseEntity<AsyncAcceptedResponse> clasificar(
            @Valid @RequestBody ClasificarEnvioRequest request) {
        AsyncAcceptedResponse response = service.clasificar(request);
        return ResponseEntity.accepted()
                .location(URI.create("/solicitudes/" + response.idSolicitud()))
                .body(response);
    }

    @PostMapping("/rutas")
    public ResponseEntity<AsyncAcceptedResponse> asignarRuta(
            @Valid @RequestBody AsignarRutaRequest request) {
        AsyncAcceptedResponse response = service.asignarRuta(request);
        return ResponseEntity.accepted()
                .location(URI.create("/solicitudes/" + response.idSolicitud()))
                .body(response);
    }

    @PostMapping("/entregas")
    public ResponseEntity<EntregaAcceptedResponse> registrarEntrega(
            @Valid @RequestBody RegistrarEntregaRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        String idResponsable = jwt == null ? "mensajero-local" : jwt.getSubject();
        if (idResponsable == null || idResponsable.isBlank()) {
            throw new LogisticaException(HttpStatus.UNAUTHORIZED, "No autenticado");
        }
        EntregaAcceptedResponse response = service.registrarEntrega(request, idResponsable);
        return ResponseEntity.accepted()
                .location(URI.create("/entregas/" + response.idIntento()))
                .body(response);
    }

    @GetMapping("/solicitudes/{id_solicitud}")
    public SolicitudLogisticaResponse consultarSolicitud(
            @PathVariable("id_solicitud") UUID idSolicitud) {
        return service.consultarSolicitud(idSolicitud);
    }

    @GetMapping("/rutas/{id_ruta}")
    public RutaResponse consultarRuta(@PathVariable("id_ruta") UUID idRuta) {
        return service.consultarRuta(idRuta);
    }

    @GetMapping("/entregas/{id_intento}")
    public EntregaResponse consultarEntrega(@PathVariable("id_intento") UUID idIntento) {
        return service.consultarEntrega(idIntento);
    }

    @PostMapping("/envios/{codigo_guia}/estados")
    public EstadoEnvioResponse actualizarEstado(
            @PathVariable("codigo_guia") String codigoGuia,
            @Valid @RequestBody ActualizarEstadoRequest request) {
        return service.actualizarEstado(codigoGuia, request);
    }

    @GetMapping("/envios/{codigo_guia}/estados")
    public List<EstadoHistorialResponse> consultarHistorial(
            @PathVariable("codigo_guia") String codigoGuia) {
        return service.consultarHistorial(codigoGuia);
    }

    @GetMapping("/eventos")
    public List<OutboxEventResponse> consultarEventosPendientes() {
        return service.consultarEventosPendientes();
    }

    @PostMapping("/eventos/{id_evento}/publicar")
    public OutboxEventAckResponse publicarEvento(@PathVariable("id_evento") UUID idEvento) {
        return service.publicarEvento(idEvento);
    }
}
