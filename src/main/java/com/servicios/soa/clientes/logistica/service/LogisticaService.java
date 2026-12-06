package com.servicios.soa.clientes.logistica.service;

import com.servicios.soa.clientes.guias.model.Guia;
import com.servicios.soa.clientes.guias.repository.GuiaRepository;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.ActualizarEstadoRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.AsignarRutaRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.AsyncAcceptedResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.ClasificacionEvent;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.ClasificarEnvioRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaEvent;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaAcceptedResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaCommand;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EntregaResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.Geolocalizacion;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.OutboxEventAckResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.OutboxEventResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.RegistrarEntregaRequest;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.RutaEvent;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.RutaResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.SolicitudLogisticaResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EstadoEnvioResponse;
import com.servicios.soa.clientes.logistica.api.LogisticaContracts.EstadoHistorialResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class LogisticaService {
    private final JdbcTemplate jdbc;
    private final GuiaRepository guias;
    private final ObjectMapper objectMapper;

    public LogisticaService(JdbcTemplate jdbc, GuiaRepository guias, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.guias = guias;
        this.objectMapper = objectMapper;
    }

    private String deliveryResult(String result) {
        return "no entregado".equals(result) ? "no_entregado" : result;
    }

    private boolean isEvidenceReference(String value) {
        return value.matches("(?i)^https?://\\S+$")
                || (!value.contains("://")
                && !value.chars().anyMatch(Character::isISOControl)
                && (value.contains("/") || value.contains("\\")));
    }

    @Transactional
    public AsyncAcceptedResponse clasificar(ClasificarEnvioRequest request) {
        requireGuide(request.codigoGuia());
        requireCcpl(request.idCcpl());
        String zone = findZone(request.ubigeoDestino())
                .orElseThrow(() -> new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Destino no reconocido"));
        if (exists("SELECT 1 FROM logistica_clasificaciones WHERE codigo_guia = ?",
                request.codigoGuia())) {
            throw new LogisticaException(HttpStatus.CONFLICT, "El envío ya fue clasificado");
        }
        String currentState = latestState(request.codigoGuia()).orElse(null);
        if (currentState != null && !"registrado".equals(currentState)) {
            throw invalidTransition();
        }
        return new AsyncAcceptedResponse(enqueue("CLASIFICACION",
                request.codigoGuia().toUpperCase(), request, null));
    }

    @Transactional
    public AsyncAcceptedResponse asignarRuta(AsignarRutaRequest request) {
        UUID lotId = parseUuid(request.idLote());
        Lot lot = findLot(lotId)
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND, "Lote no encontrado"));
        if (!lot.zone().equalsIgnoreCase(request.zonaDestino())) {
            throw new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT, "Destino no reconocido");
        }
        if (exists("SELECT 1 FROM logistica_rutas WHERE id_lote = ?", lotId)) {
            throw new LogisticaException(HttpStatus.CONFLICT, "El lote ya tiene ruta asignada");
        }
        if (!"abierto".equals(lot.state())) {
            throw new LogisticaException(HttpStatus.CONFLICT, "El lote ya tiene ruta asignada");
        }
        if (!hasRouteResources(lot.zone(), totalLotWeight(lotId), request.fechaReparto())) {
            throw new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Sin transporte disponible para esa zona y fecha");
        }
        return new AsyncAcceptedResponse(enqueue("RUTA", lotId.toString(), request, null));
    }

    @Transactional
    public EntregaAcceptedResponse registrarEntrega(RegistrarEntregaRequest request, String idResponsable) {
        UUID routeId = parseUuid(request.idRuta());
        if (!exists("SELECT 1 FROM logistica_rutas WHERE id_ruta = ?", routeId)) {
            throw new LogisticaException(HttpStatus.NOT_FOUND, "Ruta o guía no encontrada");
        }
        requireGuide(request.codigoGuia());
        if (!exists("SELECT 1 FROM logistica_paradas_ruta WHERE id_ruta = ? AND codigo_guia = ?",
                routeId, request.codigoGuia())) {
            throw new LogisticaException(HttpStatus.NOT_FOUND, "Ruta o guía no encontrada");
        }
        if ("entregado".equals(request.resultadoIntento())
                && (request.evidencia() == null || request.evidencia().isBlank())) {
            throw new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Falta la evidencia en una entrega");
        }
        if (request.evidencia() != null && !isEvidenceReference(request.evidencia())) {
            throw new LogisticaException(HttpStatus.BAD_REQUEST, "Datos inválidos");
        }
        String traceTarget = traceStateForDelivery(request.resultadoIntento());
        validateDeliveryAttempt(latestState(request.codigoGuia()).orElse(null), traceTarget);
        String key = routeId + "|" + request.codigoGuia() + "|" + request.fechaHora();
        UUID attemptId = UUID.randomUUID();
        enqueue("ENTREGA", key, new EntregaCommand(request, idResponsable), attemptId);
        return new EntregaAcceptedResponse(attemptId, deliveryResult(request.resultadoIntento()));
    }

    @Transactional
    public EstadoEnvioResponse actualizarEstado(String codigoGuia, ActualizarEstadoRequest request) {
        requireGuide(codigoGuia);
        String current = latestState(codigoGuia).orElse(null);
        validateTransition(current, request.nuevoEstado());
        addTraceState(codigoGuia, request.nuevoEstado(), request.fechaHora(),
                request.ubicacion(), request.idResponsable());
        return new EstadoEnvioResponse(true, request.nuevoEstado());
    }

    @Transactional(readOnly = true)
    public List<EstadoHistorialResponse> consultarHistorial(String codigoGuia) {
        requireGuide(codigoGuia);
        return jdbc.query("""
                SELECT nuevo_estado, fecha_hora, ubicacion, id_responsable
                FROM logistica_estados_envio
                WHERE codigo_guia = ?
                ORDER BY fecha_hora ASC, id_estado ASC
                """, (rs, rowNum) -> new EstadoHistorialResponse(
                rs.getString("nuevo_estado"), instant(rs, "fecha_hora"),
                rs.getString("ubicacion"), rs.getString("id_responsable")), codigoGuia);
    }

    @Transactional(readOnly = true)
    public SolicitudLogisticaResponse consultarSolicitud(UUID idSolicitud) {
        return Optional.ofNullable(jdbc.query("""
                        SELECT id_solicitud, tipo, estado, resultado_json, codigo_error,
                               mensaje_error, fecha_solicitud, fecha_actualizacion
                        FROM logistica_solicitudes WHERE id_solicitud = ?
                        """, rs -> rs.next() ? new SolicitudLogisticaResponse(
                        uuid(rs, "id_solicitud"), rs.getString("tipo"), rs.getString("estado"),
                        readTree(rs.getString("resultado_json")), (Integer) rs.getObject("codigo_error"),
                        rs.getString("mensaje_error"), instant(rs, "fecha_solicitud"),
                        instant(rs, "fecha_actualizacion")) : null, idSolicitud))
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND,
                        "Solicitud logística no encontrada"));
    }

    @Transactional(readOnly = true)
    public RutaResponse consultarRuta(UUID idRuta) {
        Route route = Optional.ofNullable(jdbc.query("""
                SELECT id_ruta, id_lote, zona_destino, fecha_reparto,
                       id_transportista, id_vehiculo, estado
                FROM logistica_rutas WHERE id_ruta = ?
                """, rs -> rs.next() ? new Route(
                uuid(rs, "id_ruta"), uuid(rs, "id_lote"), rs.getString("zona_destino"),
                rs.getDate("fecha_reparto").toLocalDate(), uuid(rs, "id_transportista"),
                uuid(rs, "id_vehiculo"), rs.getString("estado")) : null, idRuta))
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND, "Ruta no encontrada"));
        List<String> stops = jdbc.query("""
                SELECT codigo_guia FROM logistica_paradas_ruta
                WHERE id_ruta = ? ORDER BY orden_entrega
                """, (rs, rowNum) -> rs.getString("codigo_guia"), idRuta);
        return new RutaResponse(route.id(), route.lotId(), route.zone(), route.date(),
                route.transporterId(), route.vehicleId(), route.state(), stops);
    }

    @Transactional(readOnly = true)
    public EntregaResponse consultarEntrega(UUID idIntento) {
        List<EntregaResponse> results = jdbc.query("""
                SELECT id_intento, id_ruta, codigo_guia, resultado_intento, evidencia,
                       fecha_hora, latitud, longitud
                FROM logistica_entregas WHERE id_intento = ?
                """, (rs, rowNum) -> new EntregaResponse(
                uuid(rs, "id_intento"), uuid(rs, "id_ruta"), rs.getString("codigo_guia"),
                rs.getString("resultado_intento"), rs.getString("evidencia"),
                instant(rs, "fecha_hora"), geolocation(rs)), idIntento);
        if (!results.isEmpty()) {
            return results.getFirst();
        }
        return Optional.ofNullable(jdbc.query("""
                        SELECT solicitud_json, estado, codigo_error, mensaje_error
                        FROM logistica_solicitudes
                        WHERE id_recurso = ? AND tipo = 'ENTREGA'
                        """, rs -> {
                    if (!rs.next()) {
                        return null;
                    }
                    if ("fallida".equals(rs.getString("estado"))) {
                        Integer errorCode = (Integer) rs.getObject("codigo_error");
                        HttpStatus errorStatus = errorCode == null
                                ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.resolve(errorCode);
                        throw new LogisticaException(
                                errorStatus == null ? HttpStatus.SERVICE_UNAVAILABLE : errorStatus,
                                rs.getString("mensaje_error") == null
                                        ? "Servicio no disponible" : rs.getString("mensaje_error"));
                    }
                    EntregaCommand command = decode(
                            rs.getString("solicitud_json"), EntregaCommand.class);
                    RegistrarEntregaRequest request = command.solicitud();
                    return new EntregaResponse(idIntento, parseUuid(request.idRuta()),
                            request.codigoGuia(), deliveryResult(request.resultadoIntento()),
                            request.evidencia(), request.fechaHora(), request.geolocalizacion());
                }, idIntento))
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND,
                        "Intento de entrega no encontrado"));
    }

    @Transactional(readOnly = true)
    public List<OutboxEventResponse> consultarEventosPendientes() {
        return jdbc.query("""
                SELECT id_evento, tipo_evento, agregado_id, payload_json, estado, fecha_creacion
                FROM logistica_eventos_outbox
                WHERE estado = 'pendiente'
                ORDER BY fecha_creacion ASC
                LIMIT 100
                """, (rs, rowNum) -> new OutboxEventResponse(
                uuid(rs, "id_evento"), rs.getString("tipo_evento"), rs.getString("agregado_id"),
                readTree(rs.getString("payload_json")), rs.getString("estado"),
                instant(rs, "fecha_creacion")));
    }

    @Transactional
    public OutboxEventAckResponse publicarEvento(UUID idEvento) {
        int updated = jdbc.update("""
                UPDATE logistica_eventos_outbox
                SET estado = 'publicado', fecha_publicacion = ?
                WHERE id_evento = ? AND estado = 'pendiente'
                """, timestamp(Instant.now()), idEvento);
        if (updated == 0 && !exists("SELECT 1 FROM logistica_eventos_outbox WHERE id_evento = ?", idEvento)) {
            throw new LogisticaException(HttpStatus.NOT_FOUND, "Evento logístico no encontrado");
        }
        return new OutboxEventAckResponse(true);
    }

    @Transactional
    public boolean procesarSiguienteSolicitud() {
        List<PendingRequest> pending = jdbc.query("""
                SELECT id_solicitud, id_recurso, tipo, solicitud_json
                FROM logistica_solicitudes
                WHERE estado = 'pendiente'
                ORDER BY fecha_solicitud ASC
                LIMIT 1
                FOR UPDATE
                """, (rs, rowNum) -> new PendingRequest(
                uuid(rs, "id_solicitud"), rs.getString("id_recurso") == null
                        ? null : uuid(rs, "id_recurso"),
                rs.getString("tipo"), rs.getString("solicitud_json")));
        if (pending.isEmpty()) {
            return false;
        }

        PendingRequest request = pending.getFirst();
        jdbc.update("""
                UPDATE logistica_solicitudes
                SET estado = 'procesando', fecha_actualizacion = ?
                WHERE id_solicitud = ?
                """, timestamp(Instant.now()), request.id());
        try {
            Object result = switch (request.type()) {
                case "CLASIFICACION" -> procesarClasificacion(
                        decode(request.json(), ClasificarEnvioRequest.class));
                case "RUTA" -> procesarRuta(decode(request.json(), AsignarRutaRequest.class));
                case "ENTREGA" -> {
                    EntregaCommand command = decode(request.json(), EntregaCommand.class);
                    yield procesarEntrega(command.solicitud(), command.idResponsable(),
                            request.resourceId());
                }
                default -> throw new IllegalStateException("Tipo de solicitud logística no soportado");
            };
            jdbc.update("""
                    UPDATE logistica_solicitudes
                    SET estado = 'completada', resultado_json = ?, codigo_error = NULL,
                        mensaje_error = NULL, fecha_actualizacion = ?
                    WHERE id_solicitud = ?
                    """, encode(result), timestamp(Instant.now()), request.id());
        } catch (LogisticaException exception) {
            jdbc.update("""
                    UPDATE logistica_solicitudes
                    SET estado = 'fallida', codigo_error = ?, mensaje_error = ?,
                        fecha_actualizacion = ?
                    WHERE id_solicitud = ?
                    """, exception.getStatus().value(), exception.getMessage(),
                    timestamp(Instant.now()), request.id());
        }
        return true;
    }

    private Object procesarClasificacion(ClasificarEnvioRequest request) {
        Guia guia = requireGuide(request.codigoGuia());
        String zone = findZone(request.ubigeoDestino())
                .orElseThrow(() -> new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Destino no reconocido"));
        String currentState = latestState(request.codigoGuia()).orElse(null);
        if (currentState != null && !"registrado".equals(currentState)) {
            throw invalidTransition();
        }
        UUID lotId = findOpenLot(request.idCcpl(), zone, request.tipoEnvio())
                .orElseGet(() -> createLot(request.idCcpl(), zone, request.tipoEnvio()));
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO logistica_clasificaciones
                (id_clasificacion, codigo_guia, id_lote, id_ccpl, peso_kg,
                 ubigeo_destino, tipo_envio, zona_destino, estado, fecha_clasificacion)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'clasificado', ?)
                """, UUID.randomUUID(), request.codigoGuia(), lotId, request.idCcpl(),
                request.pesoKg(), request.ubigeoDestino(), request.tipoEnvio(), zone, timestamp(now));
        if (currentState == null) {
            addTraceState(request.codigoGuia(), "registrado", guia.fechaEmision(),
                    "Admisión", "sistema_admision");
        }
        addTraceState(request.codigoGuia(), "clasificado", now, "Centro de clasificación",
                request.idCcpl());
        ClasificacionEvent event = new ClasificacionEvent(
                request.codigoGuia(), lotId, zone, "clasificado");
        addOutboxEvent("EnvioClasificado", request.codigoGuia(), event);
        return event;
    }

    private Object procesarRuta(AsignarRutaRequest request) {
        UUID lotId = parseUuid(request.idLote());
        Lot lot = findLot(lotId)
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND, "Lote no encontrado"));
        if (!lot.zone().equalsIgnoreCase(request.zonaDestino())) {
            throw new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT, "Destino no reconocido");
        }
        if (exists("SELECT 1 FROM logistica_rutas WHERE id_lote = ?", lotId)) {
            throw new LogisticaException(HttpStatus.CONFLICT, "El lote ya tiene ruta asignada");
        }
        List<ClassifiedItem> items = classifiedItems(lotId);
        if (items.isEmpty()) {
            throw new LogisticaException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }
        BigDecimal totalWeight = items.stream().map(ClassifiedItem::weight)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        ResourcePair resources = findRouteResources(lot.zone(), totalWeight, request.fechaReparto())
                .orElseThrow(() -> new LogisticaException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Sin transporte disponible para esa zona y fecha"));
        for (ClassifiedItem item : items) {
            validateTransition(latestState(item.code()).orElse(null), "en ruta");
        }

        UUID routeId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO logistica_rutas
                (id_ruta, id_lote, zona_destino, fecha_reparto, id_transportista,
                 id_vehiculo, estado, fecha_asignacion)
                VALUES (?, ?, ?, ?, ?, ?, 'asignada', ?)
                """, routeId, lotId, lot.zone(), request.fechaReparto(),
                resources.transporterId(), resources.vehicleId(), timestamp(now));
        jdbc.update("UPDATE logistica_lotes SET estado = 'ruteado' WHERE id_lote = ?", lotId);
        List<String> order = new ArrayList<>();
        int stopOrder = 1;
        for (ClassifiedItem item : items) {
            jdbc.update("""
                    INSERT INTO logistica_paradas_ruta (id_parada, id_ruta, codigo_guia, orden_entrega)
                    VALUES (?, ?, ?, ?)
                    """, UUID.randomUUID(), routeId, item.code(), stopOrder++);
            order.add(item.code());
            addTraceState(item.code(), "en ruta", now, lot.zone(),
                    resources.transporterId().toString());
        }
        RutaEvent event = new RutaEvent(routeId, resources.transporterId(),
                resources.vehicleId(), order);
        addOutboxEvent("RutaAsignada", routeId.toString(), event);
        return event;
    }

    private Object procesarEntrega(RegistrarEntregaRequest request, String idResponsable, UUID attemptId) {
        UUID routeId = parseUuid(request.idRuta());
        String traceTarget = traceStateForDelivery(request.resultadoIntento());
        validateDeliveryAttempt(latestState(request.codigoGuia()).orElse(null), traceTarget);
        Geolocalizacion geo = request.geolocalizacion();
        jdbc.update("""
                INSERT INTO logistica_entregas
                (id_intento, id_ruta, codigo_guia, resultado_intento, evidencia,
                 fecha_hora, latitud, longitud)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, attemptId, routeId, request.codigoGuia(), deliveryResult(request.resultadoIntento()),
                request.evidencia(), timestamp(request.fechaHora()),
                geo == null ? null : geo.latitud(), geo == null ? null : geo.longitud());
        if (traceTarget != null) {
            addTraceState(request.codigoGuia(), traceTarget, request.fechaHora(),
                    geo == null ? null : geo.latitud() + "," + geo.longitud(), idResponsable);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id_intento", attemptId);
        result.put("estado_entrega", deliveryResult(request.resultadoIntento()));
        if ("entregado".equals(request.resultadoIntento())) {
            EntregaEvent event = new EntregaEvent(request.codigoGuia(), request.fechaHora());
            addOutboxEvent("EnvioEntregado", request.codigoGuia(), event);
            result.put("evento", "EnvioEntregado");
        }
        return result;
    }

    private UUID enqueue(String type, String idempotencyKey, Object payload, UUID resourceId) {
        UUID requestId = UUID.randomUUID();
        Instant now = Instant.now();
        try {
            jdbc.update("""
                    INSERT INTO logistica_solicitudes
                    (id_solicitud, id_recurso, tipo, clave_idempotencia, estado, solicitud_json,
                     fecha_solicitud, fecha_actualizacion)
                    VALUES (?, ?, ?, ?, 'pendiente', ?, ?, ?)
                    """, requestId, resourceId, type, idempotencyKey, encode(payload),
                    timestamp(now), timestamp(now));
        } catch (DuplicateKeyException exception) {
            throw duplicateOperation(type);
        }
        return requestId;
    }

    private LogisticaException duplicateOperation(String type) {
        return switch (type) {
            case "CLASIFICACION" -> new LogisticaException(HttpStatus.CONFLICT,
                    "El envío ya fue clasificado");
            case "RUTA" -> new LogisticaException(HttpStatus.CONFLICT,
                    "El lote ya tiene ruta asignada");
            case "ENTREGA" -> new LogisticaException(HttpStatus.CONFLICT,
                    "Intento ya registrado");
            default -> new LogisticaException(HttpStatus.CONFLICT, "Solicitud duplicada");
        };
    }

    private Optional<String> findZone(String ubigeo) {
        List<String> zones = jdbc.query("""
                SELECT zona_destino FROM logistica_zonas_destino WHERE ubigeo = ?
                """, (rs, rowNum) -> rs.getString(1), ubigeo);
        return zones.stream().findFirst();
    }

    private void requireCcpl(String idCcpl) {
        if (!exists("SELECT 1 FROM logistica_ccpl WHERE id_ccpl = ? AND activo = TRUE", idCcpl)) {
            throw new LogisticaException(HttpStatus.NOT_FOUND,
                    "Centro de clasificación no encontrado");
        }
    }

    private Optional<UUID> findOpenLot(String idCcpl, String zone, String type) {
        List<UUID> lots = jdbc.query("""
                SELECT id_lote FROM logistica_lotes
                WHERE id_ccpl = ? AND zona_destino = ? AND tipo_envio = ? AND estado = 'abierto'
                ORDER BY fecha_creacion ASC
                LIMIT 1
                """, (rs, rowNum) -> uuid(rs, "id_lote"), idCcpl, zone, type);
        return lots.stream().findFirst();
    }

    private UUID createLot(String idCcpl, String zone, String type) {
        UUID lotId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO logistica_lotes
                (id_lote, id_ccpl, zona_destino, tipo_envio, estado, fecha_creacion)
                VALUES (?, ?, ?, ?, 'abierto', ?)
                """, lotId, idCcpl, zone, type, timestamp(Instant.now()));
        return lotId;
    }

    private Optional<Lot> findLot(UUID lotId) {
        return jdbc.query("""
                SELECT id_lote, id_ccpl, zona_destino, tipo_envio, estado
                FROM logistica_lotes WHERE id_lote = ?
                """, rs -> rs.next() ? Optional.of(new Lot(
                uuid(rs, "id_lote"), rs.getString("id_ccpl"), rs.getString("zona_destino"),
                rs.getString("tipo_envio"), rs.getString("estado"))) : Optional.empty(), lotId);
    }

    private BigDecimal totalLotWeight(UUID lotId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(peso_kg), 0)
                FROM logistica_clasificaciones WHERE id_lote = ?
                """, BigDecimal.class, lotId);
    }

    private boolean hasRouteResources(String zone, BigDecimal totalWeight, LocalDate date) {
        return findRouteResources(zone, totalWeight, date).isPresent();
    }

    private Optional<ResourcePair> findRouteResources(String zone, BigDecimal totalWeight, LocalDate date) {
        List<ResourcePair> results = jdbc.query("""
                SELECT t.id_transportista, v.id_vehiculo
                FROM logistica_transportistas t
                JOIN logistica_vehiculos v ON v.zona_destino = t.zona_destino
                WHERE t.zona_destino = ? AND t.activo = TRUE AND v.activo = TRUE
                  AND v.capacidad_kg >= ?
                  AND NOT EXISTS (
                      SELECT 1 FROM logistica_rutas r
                      WHERE r.fecha_reparto = ? AND r.estado = 'asignada'
                        AND (r.id_transportista = t.id_transportista OR r.id_vehiculo = v.id_vehiculo)
                  )
                ORDER BY t.nombre, v.placa
                LIMIT 1
                """, (rs, rowNum) -> new ResourcePair(
                uuid(rs, "id_transportista"), uuid(rs, "id_vehiculo")), zone, totalWeight, date);
        return results.stream().findFirst();
    }

    private List<ClassifiedItem> classifiedItems(UUID lotId) {
        return jdbc.query("""
                SELECT codigo_guia, peso_kg
                FROM logistica_clasificaciones
                WHERE id_lote = ?
                ORDER BY fecha_clasificacion ASC, codigo_guia ASC
                """, (rs, rowNum) -> new ClassifiedItem(
                rs.getString("codigo_guia"), rs.getBigDecimal("peso_kg")), lotId);
    }

    private Optional<String> latestState(String code) {
        List<String> values = jdbc.query("""
                SELECT nuevo_estado FROM logistica_estados_envio
                WHERE codigo_guia = ?
                ORDER BY fecha_hora DESC, id_estado DESC
                LIMIT 1
                """, (rs, rowNum) -> rs.getString(1), code);
        return values.stream().findFirst();
    }

    private void addTraceState(String code, String state, Instant at, String location, String responsible) {
        jdbc.update("""
                INSERT INTO logistica_estados_envio
                (id_estado, codigo_guia, nuevo_estado, fecha_hora, ubicacion, id_responsable)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), code, state, timestamp(at), location, responsible);
    }

    private void validateTransition(String current, String next) {
        boolean valid = current == null
                ? "registrado".equals(next)
                : switch (current) {
                    case "registrado" -> "clasificado".equals(next);
                    case "clasificado" -> "en ruta".equals(next);
                    case "en ruta" -> "entregado".equals(next) || "no entregado".equals(next);
                    case "no entregado" -> "en ruta".equals(next)
                            || "no entregado".equals(next) || "entregado".equals(next);
                    default -> false;
                };
        if (!valid) {
            throw invalidTransition();
        }
    }

    private LogisticaException invalidTransition() {
        return new LogisticaException(HttpStatus.CONFLICT, "Transición de estado no válida");
    }

    private String traceStateForDelivery(String result) {
        return switch (result) {
            case "entregado" -> "entregado";
            case "no entregado" -> "no entregado";
            case "reprogramado" -> null;
            default -> throw new LogisticaException(HttpStatus.BAD_REQUEST, "Datos inválidos");
        };
    }

    private void validateDeliveryAttempt(String current, String target) {
        if (!"en ruta".equals(current) && !"no entregado".equals(current)) {
            throw invalidTransition();
        }
        if (target != null) {
            validateTransition(current, target);
        }
    }

    private Guia requireGuide(String code) {
        return guias.findByCodigoGuia(code)
                .orElseThrow(() -> new LogisticaException(HttpStatus.NOT_FOUND, "Guía no encontrada"));
    }

    private void addOutboxEvent(String eventType, String aggregateId, Object payload) {
        jdbc.update("""
                INSERT INTO logistica_eventos_outbox
                (id_evento, tipo_evento, agregado_id, payload_json, estado, fecha_creacion)
                VALUES (?, ?, ?, ?, 'pendiente', ?)
                """, UUID.randomUUID(), eventType, aggregateId, encode(payload),
                timestamp(Instant.now()));
    }

    private boolean exists(String sql, Object... args) {
        List<Integer> rows = jdbc.query(sql, (rs, rowNum) -> rs.getInt(1), args);
        return !rows.isEmpty();
    }

    private UUID parseUuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) {
                throw new IllegalArgumentException("UUID no canónico");
            }
            return id;
        } catch (IllegalArgumentException exception) {
            throw new LogisticaException(HttpStatus.BAD_REQUEST, "Datos inválidos");
        }
    }

    private String encode(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("No se pudo serializar la solicitud logística", exception);
        }
    }

    private <T> T decode(String json, Class<T> target) {
        try {
            return objectMapper.readValue(json, target);
        } catch (JacksonException exception) {
            throw new IllegalStateException("No se pudo leer la solicitud logística persistida", exception);
        }
    }

    private JsonNode readTree(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JacksonException exception) {
            throw new IllegalStateException("No se pudo leer el resultado logístico persistido", exception);
        }
    }

    private static UUID uuid(ResultSet rs, String column) throws SQLException {
        return UUID.fromString(rs.getString(column));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.from(instant);
    }

    private static Geolocalizacion geolocation(ResultSet rs) throws SQLException {
        BigDecimal latitude = rs.getBigDecimal("latitud");
        BigDecimal longitude = rs.getBigDecimal("longitud");
        return latitude == null || longitude == null ? null
                : new Geolocalizacion(latitude, longitude);
    }

    private record PendingRequest(UUID id, UUID resourceId, String type, String json) {
    }

    private record Lot(UUID id, String ccpl, String zone, String type, String state) {
    }

    private record ResourcePair(UUID transporterId, UUID vehicleId) {
    }

    private record ClassifiedItem(String code, BigDecimal weight) {
    }

    private record Route(UUID id, UUID lotId, String zone, LocalDate date,
                         UUID transporterId, UUID vehicleId, String state) {
    }
}
