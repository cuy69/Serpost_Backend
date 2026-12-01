package com.servicios.soa.clientes.tarifas.service;

import com.servicios.soa.clientes.tarifas.api.CalcularTarifaRequest;
import com.servicios.soa.clientes.tarifas.api.CalcularTarifaResponse;
import com.servicios.soa.clientes.tarifas.config.TarifarioProperties;
import com.servicios.soa.clientes.tarifas.config.TarifarioProperties.Regla;
import com.servicios.soa.clientes.tarifas.config.TarifarioProperties.ReglaGeneral;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class TarifaService {
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);
    private static final int ESCALA_MONETARIA = 2;

    private final TarifarioProperties tarifario;

    public TarifaService(TarifarioProperties tarifario) {
        this.tarifario = tarifario;
    }

    public CalcularTarifaResponse calcular(CalcularTarifaRequest request) {
        List<Regla> coincidencias = tarifario.reglas().stream()
                .filter(regla -> coincide(regla, request))
                .toList();

        if (coincidencias.size() > 1) {
            throw new IllegalStateException("El tarifario contiene reglas coincidentes ambiguas");
        }
        if (!coincidencias.isEmpty()) {
            Regla regla = coincidencias.get(0);
            return calcular(request, regla.tarifaBase(), regla.recargos(), regla.recargoPorKg(),
                    regla.tasaIgv(), regla.moneda());
        }

        List<ReglaGeneral> reglasGenerales = tarifario.reglasGenerales().stream()
                .filter(regla -> coincide(regla, request))
                .toList();
        if (reglasGenerales.isEmpty()) {
            throw new TarifaNoEncontradaException();
        }
        if (reglasGenerales.size() > 1) {
            throw new IllegalStateException("El tarifario contiene reglas generales coincidentes ambiguas");
        }

        ReglaGeneral regla = reglasGenerales.get(0);
        return calcular(request, regla.tarifaBase(), regla.recargos(), regla.recargoPorKg(),
                regla.tasaIgv(), regla.moneda());
    }

    private CalcularTarifaResponse calcular(CalcularTarifaRequest request, BigDecimal tarifaBase,
                                             BigDecimal recargosFijos, BigDecimal recargoPorKg,
                                             BigDecimal tasaIgv, String moneda) {
        BigDecimal base = tarifaBase.setScale(ESCALA_MONETARIA, RoundingMode.HALF_UP);
        BigDecimal recargos = recargosFijos.add(recargoPorKg.multiply(request.peso_kg()))
                .setScale(ESCALA_MONETARIA, RoundingMode.HALF_UP);
        BigDecimal igv = base.add(recargos)
                .multiply(tasaIgv)
                .divide(CIEN, ESCALA_MONETARIA, RoundingMode.HALF_UP);
        BigDecimal total = base.add(recargos).add(igv).setScale(ESCALA_MONETARIA, RoundingMode.HALF_UP);

        return new CalcularTarifaResponse(base, recargos, igv, total, moneda);
    }

    private boolean coincide(Regla regla, CalcularTarifaRequest request) {
        return coincide(regla.lineaNegocio(), regla.tipoServicio(), regla.pesoMinKg(),
                regla.pesoMaxKg(), request)
                && regla.origen().equalsIgnoreCase(request.origen())
                && regla.destino().equalsIgnoreCase(request.destino());
    }

    private boolean coincide(ReglaGeneral regla, CalcularTarifaRequest request) {
        return coincide(regla.lineaNegocio(), regla.tipoServicio(), regla.pesoMinKg(),
                regla.pesoMaxKg(), request);
    }

    private boolean coincide(String lineaNegocio, String tipoServicio, BigDecimal pesoMinKg,
                             BigDecimal pesoMaxKg, CalcularTarifaRequest request) {
        return lineaNegocio.equalsIgnoreCase(request.linea_negocio())
                && tipoServicio.equalsIgnoreCase(request.tipo_servicio())
                && request.peso_kg().compareTo(pesoMinKg) >= 0
                && request.peso_kg().compareTo(pesoMaxKg) <= 0;
    }
}
