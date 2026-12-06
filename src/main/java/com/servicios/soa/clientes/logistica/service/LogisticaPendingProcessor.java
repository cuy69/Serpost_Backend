package com.servicios.soa.clientes.logistica.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "serpost.logistica.worker.enabled", havingValue = "true", matchIfMissing = true)
public class LogisticaPendingProcessor {
    private final LogisticaService service;

    public LogisticaPendingProcessor(LogisticaService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${serpost.logistica.intervalo-procesamiento-ms:250}")
    public void procesarPendientes() {
        for (int processed = 0; processed < 20 && service.procesarSiguienteSolicitud(); processed++) {
            // Process a bounded batch so the scheduler yields under continuous load.
        }
    }
}
