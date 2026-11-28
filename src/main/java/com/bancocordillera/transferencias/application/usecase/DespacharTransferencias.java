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
import org.springframework.beans.factory.annotation.Value;

import java.time.Instant;
import java.util.UUID;

@Service
public class DespacharTransferencias implements DespacharTransferenciasUseCase {
    private static final int MAX_DISPATCH_PER_RUN=100;
    private static final Logger log = LoggerFactory.getLogger(DespacharTransferencias.class);
    private final TransferenciaStore transferencias;
    private final AchGateway ach;
    private final LiquidacionTransferencia liquidacion;
    @Value("${ach.dispatch.lease-ms:30000}")
    private long configuredLeaseMillis;
    @Value("${ach.client.timeout-ms:${ACH_CLIENT_TIMEOUT_MS:3000}}")
    private long configuredHttpTimeoutMillis;

    public DespacharTransferencias(TransferenciaStore transferencias, AchGateway ach,
                                   LiquidacionTransferencia liquidacion) {
        this.transferencias = transferencias;
        this.ach = ach;
        this.liquidacion = liquidacion;
    }

    @Override
    public void ejecutar() {
        long leaseMillis=Math.max(configuredLeaseMillis,3*configuredHttpTimeoutMillis+5_000);
        int dispatched=0;
        while(dispatched<MAX_DISPATCH_PER_RUN) {
            Instant ahora=Instant.now();
            var pendientes=transferencias.buscarPorEstados(Estado.PENDIENTE,Estado.ENVIADA,ahora,
                    MAX_DISPATCH_PER_RUN-dispatched);
            if(pendientes.isEmpty()) break;
            boolean claimedAny=false;
            for(Transferencia candidato:pendientes) {
                if(dispatched>=MAX_DISPATCH_PER_RUN) break;
                Instant claimTime=Instant.now();
                String token=UUID.randomUUID().toString();
                var reclamada=transferencias.reclamarParaDespacho(candidato.id,claimTime,
                        claimTime.plusMillis(leaseMillis),token);
                if(reclamada.isEmpty()) continue;
                claimedAny=true;
                dispatched++;
                despachar(reclamada.get(),token);
            }
            if(!claimedAny) break;
        }
    }

    private void despachar(Transferencia transferencia,String token) {
        try {
            AchGateway.Resultado resultado=ach.consultar(transferencia.referencia);
            if(resultado==null) resultado=ach.enviar(transferencia);
            if(resultado==null) {
                throw new AchGateway.AchUnavailableException(
                        "ACH no devolvió un resultado para la referencia");
            }
            if(!transferencias.confirmarEntrega(transferencia.id,token,Instant.now())) return;
            transferencia.estado=Estado.ENVIADA;
            if(resultado.estado()==EstadoAch.APLICADA||resultado.estado()==EstadoAch.RECHAZADA) {
                liquidacion.aplicar(transferencia.id,resultado);
            } else {
                transferencia.achAttempts++;
                transferencia.actualizadaEn=Instant.now();
                transferencia.nextAttemptAt=transferencia.actualizadaEn.plusSeconds(5);
                guardarSiPropietario(transferencia,token);
            }
        } catch(AchGateway.AchUnavailableException exception) {
            transferencia.achAttempts++;
            transferencia.actualizadaEn=Instant.now();
            long retrySeconds=Math.min(60,1L<<Math.min(transferencia.achAttempts,6));
            if(exception instanceof AchGateway.AchRateLimitedException limited) {
                retrySeconds=Math.max(retrySeconds,limited.retryAfterSeconds());
            }
            transferencia.nextAttemptAt=transferencia.actualizadaEn
                    .plusSeconds(retrySeconds);
            guardarSiPropietario(transferencia,token);
            log.warn("Fallo transitorio ACH referencia={} intento={}",
                    transferencia.referencia,transferencia.achAttempts);
        }
    }

    private void guardarSiPropietario(Transferencia transferencia,String token) {
        if(!transferencias.guardarDespacho(transferencia,token)) {
            log.debug("Se omitió guardar intento ACH sin lease vigente referencia={}",
                    transferencia.referencia);
        }
    }
}
