package com.servicios.soa.clientes.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    @Profile("!local")
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.POST, "/tarifas/calculos")
                        .hasAnyAuthority("SCOPE_atencion_cliente", "ROLE_ATENCION_CLIENTE")
                        .requestMatchers(HttpMethod.POST, "/envios")
                        .hasAnyAuthority("SCOPE_personal_admision", "ROLE_PERSONAL_ADMISION")
                        .requestMatchers(HttpMethod.POST, "/cobros")
                        .hasAnyAuthority("SCOPE_cajero", "ROLE_CAJERO",
                                "SCOPE_servicio_autorizado", "ROLE_SERVICIO_AUTORIZADO")
                        .requestMatchers(HttpMethod.POST, "/guias")
                        .hasAnyAuthority("SCOPE_personal_admision", "ROLE_PERSONAL_ADMISION",
                                "SCOPE_servicio_autorizado", "ROLE_SERVICIO_AUTORIZADO")
                        .requestMatchers(HttpMethod.POST, "/clasificaciones")
                        .hasAnyAuthority("SCOPE_ccpl", "ROLE_CCPL")
                        .requestMatchers(HttpMethod.POST, "/rutas")
                        .hasAnyAuthority("SCOPE_operaciones", "ROLE_OPERACIONES")
                        .requestMatchers(HttpMethod.POST, "/entregas")
                        .hasAnyAuthority("SCOPE_mensajero", "ROLE_MENSAJERO")
                        .requestMatchers(HttpMethod.GET, "/rutas/**")
                        .hasAnyAuthority("SCOPE_operaciones", "ROLE_OPERACIONES",
                                "SCOPE_mensajero", "ROLE_MENSAJERO", "SCOPE_logistica", "ROLE_LOGISTICA")
                        .requestMatchers(HttpMethod.GET, "/entregas/**")
                        .hasAnyAuthority("SCOPE_mensajero", "ROLE_MENSAJERO",
                                "SCOPE_logistica", "ROLE_LOGISTICA")
                        .requestMatchers(HttpMethod.POST, "/envios/*/estados")
                        .hasAnyAuthority("SCOPE_logistica", "ROLE_LOGISTICA")
                        .requestMatchers(HttpMethod.GET, "/envios/*/estados")
                        .hasAnyAuthority("SCOPE_logistica", "ROLE_LOGISTICA")
                        .requestMatchers("/eventos/**")
                        .hasAnyAuthority("SCOPE_logistica", "ROLE_LOGISTICA")
                        .requestMatchers("/solicitudes/**")
                        .hasAnyAuthority("SCOPE_ccpl", "ROLE_CCPL", "SCOPE_operaciones", "ROLE_OPERACIONES",
                                "SCOPE_mensajero", "ROLE_MENSAJERO", "SCOPE_logistica", "ROLE_LOGISTICA")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(Customizer.withDefaults()))
                .build();
    }
}
