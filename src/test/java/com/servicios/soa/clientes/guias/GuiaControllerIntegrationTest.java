package com.servicios.soa.clientes.guias;

import com.servicios.soa.clientes.cobros.model.Cobro;
import com.servicios.soa.clientes.cobros.repository.CobroRepository;
import com.servicios.soa.clientes.envios.model.Envio;
import com.servicios.soa.clientes.envios.repository.EnvioRepository;
import com.servicios.soa.clientes.guias.repository.GuiaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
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
class GuiaControllerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GuiaRepository guias;

    @Autowired
    private CobroRepository cobros;

    @Autowired
    private EnvioRepository envios;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void limpiarDatos() {
        guias.deleteAll();
        cobros.deleteAll();
        envios.deleteAll();
    }

    @Test
    void generaYConsultaGuiaConPagoAprobadoYDevuelveElContrato() throws Exception {
        UUID[] ids = registrarEnvioYCobro("aprobado");
        String solicitud = solicitud(ids);

        String response = mockMvc.perform(post("/guias")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(solicitud))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo_guia").isNotEmpty())
                .andExpect(jsonPath("$.url_seguimiento").isNotEmpty())
                .andExpect(jsonPath("$.fecha_emision").isNotEmpty())
                .andExpect(jsonPath("$.id_envio").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String codigo = com.jayway.jsonpath.JsonPath.read(response, "$.codigo_guia");

        mockMvc.perform(get("/guias/{codigo_guia}", codigo).with(requireNonNull(jwt())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo_guia").value(codigo))
                .andExpect(jsonPath("$.url_seguimiento").isNotEmpty())
                .andExpect(jsonPath("$.fecha_emision").isNotEmpty())
                .andExpect(jsonPath("$.id_envio").doesNotExist())
                .andExpect(jsonPath("$.id_cobro").doesNotExist());

        mockMvc.perform(post("/guias")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(solicitud))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value("Ya existe una guía para este envío."));
    }

    @Test
    void rechazaGuiaSiElPagoNoEstaAprobado() throws Exception {
        UUID[] ids = registrarEnvioYCobro("rechazado");

        mockMvc.perform(post("/guias")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(solicitud(ids)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.mensaje").value("El pago no está aprobado."));
    }

    @Test
    void devuelve404CuandoNoExisteElEnvio() throws Exception {
        mockMvc.perform(post("/guias")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_envio": "00000000-0000-0000-0000-000000000001",
                                  "id_cobro": "00000000-0000-0000-0000-000000000002"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Envío no encontrado."));
    }

    private UUID[] registrarEnvioYCobro(String estadoPago) {
        Envio envio = envios.saveAndFlush(new Envio(
                "00000000-0000-0000-0000-000000000101",
                "00000000-0000-0000-0000-000000000102",
                new BigDecimal("1.5"), "Contenido postal", "Personal", "Lima", "Cusco"));
        Cobro cobro = cobros.saveAndFlush(new Cobro(envio.getIdEnvio(), new BigDecimal("10.00"),
                "PEN", "efectivo", "REF-" + UUID.randomUUID(), estadoPago, Instant.now()));
        return new UUID[]{envio.getIdEnvio(), cobro.getIdCobro()};
    }

    private String solicitud(UUID[] ids) {
        return """
                {
                  "id_envio": "%s",
                  "id_cobro": "%s"
                }
                """.formatted(ids[0], ids[1]);
    }
}
