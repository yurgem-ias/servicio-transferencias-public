package com.bancocordillera.transferencias.infrastructure.adapter.in.scheduler;

import com.bancocordillera.transferencias.application.port.in.DespacharTransferenciasUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(name="ach.dispatch.enabled",havingValue="true",matchIfMissing=true)
class AchDispatcher {
    private final DespacharTransferenciasUseCase useCase;
    AchDispatcher(DespacharTransferenciasUseCase useCase) {
        this.useCase=useCase;
    }
    @Scheduled(fixedDelayString="${ach.dispatch.delay-ms:1000}")
    void dispatch() { useCase.ejecutar(); }
}
