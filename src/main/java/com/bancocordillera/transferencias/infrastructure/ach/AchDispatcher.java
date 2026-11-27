package com.bancocordillera.transferencias.infrastructure.ach;

import com.bancocordillera.transferencias.application.LiquidacionTransferencia;
import com.bancocordillera.transferencias.application.TransferenciaService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(name="ach.dispatch.enabled",havingValue="true",matchIfMissing=true)
class AchDispatcher {
    private final TransferenciaService service;
    private final LiquidacionTransferencia liquidacion;
    AchDispatcher(TransferenciaService service,LiquidacionTransferencia liquidacion) {
        this.service=service; this.liquidacion=liquidacion;
    }
    @Scheduled(fixedDelayString="${ach.dispatch.delay-ms:1000}")
    void dispatch() { service.despacharPendientes(liquidacion); }
}
