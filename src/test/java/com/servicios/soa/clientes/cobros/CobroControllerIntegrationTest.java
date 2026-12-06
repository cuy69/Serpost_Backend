package com.servicios.soa.clientes.cobros;

import com.servicios.soa.clientes.cobros.repository.CobroRepository;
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
class CobroControllerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CobroRepository repository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void limpiarCobros() {
        repository.deleteAll();
    }

    @Test
    void requiereReferenciaParaPagosDigitales() throws Exception {
        mockMvc.perform(post("/cobros")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_cajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_envio": "00000000-0000-0000-0000-000000000001",
                                  "monto": 10.00,
                                  "moneda": "PEN",
                                  "medio_pago": "tarjeta"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Datos inválidos"));
    }

    @Test
    void devuelveLosDatosDelCobroRegistrado() throws Exception {
        mockMvc.perform(post("/cobros")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_cajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_envio": "00000000-0000-0000-0000-000000000001",
                                  "monto": 10.00,
                                  "moneda": "PEN",
                                  "medio_pago": "transferencia",
                                  "referencia_operacion": "OP-123"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id_cobro").isNotEmpty())
                .andExpect(jsonPath("$.estado_pago").value("aprobado"))
                .andExpect(jsonPath("$.fecha_hora").isNotEmpty())
                .andExpect(jsonPath("$.id_envio").doesNotExist());
    }

    @Test
    void devuelve404AlConsultarCobroInexistente() throws Exception {
        mockMvc.perform(get("/cobros/{id_cobro}", "00000000-0000-0000-0000-000000000001")
                        .with(requireNonNull(jwt())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Cobro no encontrado (en consultas)."));
    }

    @Test
    void rechazaCobrosDuplicadosConLaMismaReferencia() throws Exception {
        String solicitud = """
                {
                  "id_envio": "00000000-0000-0000-0000-000000000001",
                  "monto": 10.00,
                  "moneda": "PEN",
                  "medio_pago": "transferencia",
                  "referencia_operacion": "OP-DUPLICADA"
                }
                """;
        mockMvc.perform(post("/cobros")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_cajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(solicitud))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/cobros")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_cajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content(solicitud))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje")
                        .value("Cobro duplicado (mismo envío y misma referencia de operación)."));
    }

    @Test
    void devuelve422CuandoLaPasarelaRechazaElPago() throws Exception {
        mockMvc.perform(post("/cobros")
                        .with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_cajero"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_envio": "00000000-0000-0000-0000-000000000001",
                                  "monto": 10.00,
                                  "moneda": "PEN",
                                  "medio_pago": "tarjeta",
                                  "referencia_operacion": "RECHAZADO"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.mensaje").value("Pago rechazado por la pasarela o el banco."));
    }
}
