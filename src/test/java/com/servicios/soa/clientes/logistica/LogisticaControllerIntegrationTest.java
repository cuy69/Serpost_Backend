package com.servicios.soa.clientes.logistica;

import com.jayway.jsonpath.JsonPath;
import com.servicios.soa.clientes.guias.model.Guia;
import com.servicios.soa.clientes.guias.repository.GuiaRepository;
import com.servicios.soa.clientes.logistica.service.LogisticaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static java.util.Objects.requireNonNull;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LogisticaControllerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GuiaRepository guias;

    @Autowired
    private LogisticaService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void limpiarDatos() {
        jdbc.update("DELETE FROM logistica_eventos_outbox");
        jdbc.update("DELETE FROM logistica_solicitudes");
        jdbc.update("DELETE FROM logistica_estados_envio");
        jdbc.update("DELETE FROM logistica_entregas");
        jdbc.update("DELETE FROM logistica_paradas_ruta");
        jdbc.update("DELETE FROM logistica_rutas");
        jdbc.update("DELETE FROM logistica_clasificaciones");
        jdbc.update("DELETE FROM logistica_lotes");
        guias.deleteAll();
    }

    @Test
    void procesaClasificacionRutaEntregaYPublicaEventos() throws Exception {
        String code = createGuide();

        String classificationResponse = mockMvc.perform(post("/clasificaciones")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_ccpl"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(classificationRequest(code)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id_solicitud").isNotEmpty())
                .andExpect(jsonPath("$.estado").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        UUID classificationRequestId = UUID.fromString(
                JsonPath.read(classificationResponse, "$.id_solicitud"));

        service.procesarSiguienteSolicitud();
        String classificationResult = mockMvc.perform(get(
                        "/solicitudes/{id_solicitud}", classificationRequestId)
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_ccpl")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("completada"))
                .andExpect(jsonPath("$.resultado.estado").value("clasificado"))
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(post("/clasificaciones")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_ccpl"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(classificationRequest(code)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("El envío ya fue clasificado"));
        String lotId = JsonPath.read(classificationResult, "$.resultado.id_lote");

        String routeRequest = """
                {
                  "id_lote": "%s",
                  "zona_destino": "Lima Centro",
                  "fecha_reparto": "%s"
                }
                """.formatted(lotId, LocalDate.now().plusDays(1));
        String routeAccepted = mockMvc.perform(post("/rutas")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_OPERACIONES"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(routeRequest))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        UUID routeOperationId = UUID.fromString(JsonPath.read(routeAccepted, "$.id_solicitud"));
        service.procesarSiguienteSolicitud();

        String routeResult = mockMvc.perform(get(
                        "/solicitudes/{id_solicitud}", routeOperationId)
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_operaciones")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("completada"))
                .andReturn().getResponse().getContentAsString();
        String routeId = JsonPath.read(routeResult, "$.resultado.id_ruta");

        String deliveryRequest = """
                {
                  "id_ruta": "%s",
                  "codigo_guia": "%s",
                  "resultado_intento": "entregado",
                  "fecha_hora": "%s",
                  "geolocalizacion": {"latitud": -12.0464, "longitud": -77.0428}
                }
                """.formatted(routeId, code, Instant.now());
        mockMvc.perform(post("/entregas")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_mensajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(deliveryRequest))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.mensaje").value("Falta la evidencia en una entrega"));

        deliveryRequest = deliveryRequest.replace(
                "\"resultado_intento\": \"entregado\",",
                "\"resultado_intento\": \"entregado\",\n  \"evidencia\": \"uploads/entrega/1.jpg\",");
        String deliveryAccepted = mockMvc.perform(post("/entregas")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_mensajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(deliveryRequest))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado_entrega").value("entregado"))
                .andReturn().getResponse().getContentAsString();
        String attemptId = JsonPath.read(deliveryAccepted, "$.id_intento");
        mockMvc.perform(post("/entregas")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_mensajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(deliveryRequest))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("Intento ya registrado"));
        service.procesarSiguienteSolicitud();

        mockMvc.perform(get("/entregas/{id_intento}", attemptId)
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_mensajero")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado_entrega").value("entregado"))
                .andExpect(jsonPath("$.evidencia").value("uploads/entrega/1.jpg"));
        mockMvc.perform(get("/envios/{codigo_guia}/estados", code)
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_LOGISTICA")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nuevo_estado").value("registrado"))
                .andExpect(jsonPath("$[1].nuevo_estado").value("clasificado"))
                .andExpect(jsonPath("$[2].nuevo_estado").value("en ruta"))
                .andExpect(jsonPath("$[3].nuevo_estado").value("entregado"));
        mockMvc.perform(get("/eventos")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_logistica")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tipo_evento").value("EnvioClasificado"))
                .andExpect(jsonPath("$[1].tipo_evento").value("RutaAsignada"))
                .andExpect(jsonPath("$[2].tipo_evento").value("EnvioEntregado"));
    }

    @Test
    void requiereLaAutoridadDelProcesoParaClasificar() throws Exception {
        mockMvc.perform(post("/clasificaciones")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_operaciones"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(classificationRequest(createGuide())))
                .andExpect(status().isForbidden());
    }

    @Test
    void devuelve404CuandoNoExisteLaGuiaY409ParaTransicionInvalida() throws Exception {
        mockMvc.perform(post("/clasificaciones")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_ccpl"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(classificationRequest("SP-NO-EXISTE")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Guía no encontrada"));

        String code = createGuide();
        mockMvc.perform(post("/envios/{codigo_guia}/estados", code)
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_logistica"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "nuevo_estado": "entregado",
                                  "fecha_hora": "%s",
                                  "id_responsable": "operaciones-1"
                                }
                                """.formatted(Instant.now())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("Transición de estado no válida"));
    }

    private String createGuide() {
        String code = "SPTEST" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 12).toUpperCase();
        guias.saveAndFlush(new Guia(UUID.randomUUID(), UUID.randomUUID(), code,
                "https://example.test/guias/" + code, Instant.now()));
        return code;
    }

    private String classificationRequest(String code) {
        return """
                {
                  "codigo_guia": "%s",
                  "id_ccpl": "CCPL-LIM",
                  "peso_kg": 1.250,
                  "ubigeo_destino": "150101",
                  "tipo_envio": "Encomienda"
                }
                """.formatted(code);
    }
}
