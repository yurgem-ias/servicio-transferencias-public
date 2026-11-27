package com.bancocordillera.transferencias.application.usecase;

import com.bancocordillera.transferencias.application.port.in.DespacharTransferenciasUseCase;
import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.TransferenciaStore;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class DespacharTransferencias implements DespacharTransferenciasUseCase {
    private static final Logger log = LoggerFactory.getLogger(DespacharTransferencias.class);
    private final TransferenciaStore transferencias;
    private final AchGateway ach;
    private final LiquidacionTransferencia liquidacion;

    public DespacharTransferencias(TransferenciaStore transferencias, AchGateway ach,
                                   LiquidacionTransferencia liquidacion) {
        this.transferencias = transferencias;
        this.ach = ach;
        this.liquidacion = liquidacion;
    }

    @Override
    public void ejecutar() {
        var pendientes = transferencias.buscarPorEstados(
                Estado.PENDIENTE, Estado.ENVIADA, Instant.now(), 100);
        for (Transferencia transferencia : pendientes) {
            try {
                if (transferencia.estado == Estado.PENDIENTE) {
                    transferencia.estado = Estado.ENVIADA;
                    transferencia.actualizadaEn = Instant.now();
                    transferencias.guardar(transferencia);
                }
                AchGateway.Resultado resultado = ach.consultar(transferencia.referencia);
                if (resultado == null) {
                    resultado = ach.enviar(transferencia);
                }
                if (resultado != null && (resultado.estado() == EstadoAch.APLICADA
                        || resultado.estado() == EstadoAch.RECHAZADA)) {
                    liquidacion.aplicar(transferencia.id, resultado);
                } else if (resultado != null) {
                    transferencia.achAttempts++;
                    transferencia.nextAttemptAt = Instant.now().plusSeconds(5);
                    transferencias.guardar(transferencia);
                }
            } catch (AchGateway.AchUnavailableException exception) {
                transferencia.achAttempts++;
                transferencia.actualizadaEn = Instant.now();
                transferencia.nextAttemptAt = Instant.now()
                        .plusSeconds(Math.min(60, 1L << Math.min(transferencia.achAttempts, 6)));
                transferencias.guardar(transferencia);
                log.warn("Fallo transitorio ACH referencia={} intento={}",
                        transferencia.referencia, transferencia.achAttempts);
            }
        }
    }
}
