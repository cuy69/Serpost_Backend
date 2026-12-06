package com.servicios.soa.clientes.envios;

import com.servicios.soa.clientes.envios.repository.EnvioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static java.util.Objects.requireNonNull;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EnvioControllerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EnvioRepository repository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void limpiarEnvios() {
        repository.deleteAll();
    }

    @Test
    void requiereIdentificadoresUuidDeRemitenteYDestinatario() throws Exception {
        mockMvc.perform(post("/envios").with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "peso_kg": 1.5,
                                  "contenido": "Contenido postal",
                                  "linea_negocio": "Personal",
                                  "origen": "Lima",
                                  "destino": "Cusco"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Datos inválidos"));
    }

    @Test
    void rechazaLineasDeNegocioFueraDelContrato() throws Exception {
        mockMvc.perform(post("/envios").with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_remitente": "00000000-0000-0000-0000-000000000001",
                                  "id_destinatario": "00000000-0000-0000-0000-000000000002",
                                  "peso_kg": 1.5,
                                  "contenido": "Contenido postal",
                                  "linea_negocio": "Urgente",
                                  "origen": "Lima",
                                  "destino": "Cusco"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.lineaNegocio")
                        .value("debe ser Personal, Empresarial, Encomienda o Filatelia"));
    }

    @Test
    void registraEnvioConUuidYLineaPermitida() throws Exception {
        mockMvc.perform(post("/envios").with(requireNonNull(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_personal_admision"))))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("""
                                {
                                  "id_remitente": "00000000-0000-0000-0000-000000000001",
                                  "id_destinatario": "00000000-0000-0000-0000-000000000002",
                                  "peso_kg": 1.5,
                                  "contenido": "Contenido postal",
                                  "linea_negocio": "Personal",
                                  "origen": "Lima",
                                  "destino": "Cusco"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("registrado"))
                .andExpect(jsonPath("$.origen").doesNotExist())
                .andExpect(jsonPath("$.id_remitente")
                        .doesNotExist())
                .andExpect(jsonPath("$.id_envio").isNotEmpty());
    }

    @Test
    void requiereAutoridadDePersonalDeAdmisionParaRegistrar() throws Exception {
        mockMvc.perform(post("/envios").with(requireNonNull(jwt()))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void restringeLaEmisionDeGuiasAPersonalDeAdmisionOServiciosAutorizados() throws Exception {
        mockMvc.perform(post("/guias").with(requireNonNull(jwt()))
                        .contentType(requireNonNull(APPLICATION_JSON))
                        .content("{}"))
                .andExpect(status().isForbidden());
    }
}
