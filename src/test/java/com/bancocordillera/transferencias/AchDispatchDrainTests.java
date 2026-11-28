package com.bancocordillera.transferencias;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.TransferenciaStore;
import com.bancocordillera.transferencias.application.usecase.DespacharTransferencias;
import com.bancocordillera.transferencias.application.usecase.LiquidacionTransferencia;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AchDispatchDrainTests {
    @Test
    void dispatchRunDrainsNewlyEligibleFifoTransfers() {
        TransferenciaStore store=mock(TransferenciaStore.class);
        AchGateway ach=mock(AchGateway.class);
        LiquidacionTransferencia liquidation=mock(LiquidacionTransferencia.class);
        Transferencia first=transfer("fifo-first");
        Transferencia second=transfer("fifo-second");

        when(store.buscarPorEstados(any(Estado.class),any(Estado.class),any(Instant.class),anyInt()))
                .thenReturn(List.of(first))
                .thenReturn(List.of(second))
                .thenReturn(List.of());
        when(store.reclamarParaDespacho(eq(first.id),any(Instant.class),any(Instant.class),anyString()))
                .thenReturn(Optional.of(first));
        when(store.reclamarParaDespacho(eq(second.id),any(Instant.class),any(Instant.class),anyString()))
                .thenReturn(Optional.of(second));
        when(store.confirmarEntrega(anyString(),anyString(),any(Instant.class))).thenReturn(true);
        when(ach.consultar(anyString())).thenReturn(null);
        when(ach.enviar(any(Transferencia.class)))
                .thenReturn(new AchGateway.Resultado(EstadoAch.APLICADA,null));

        new DespacharTransferencias(store,ach,liquidation).ejecutar();

        verify(liquidation).aplicar(first.id,new AchGateway.Resultado(EstadoAch.APLICADA,null));
        verify(liquidation).aplicar(second.id,new AchGateway.Resultado(EstadoAch.APLICADA,null));
        verify(store,times(3)).buscarPorEstados(any(Estado.class),any(Estado.class),
                any(Instant.class),anyInt());
    }

    @Test
    void known503DoesNotMarkPendingTransferAsDelivered() {
        TransferenciaStore store=mock(TransferenciaStore.class);
        AchGateway ach=mock(AchGateway.class);
        LiquidacionTransferencia liquidation=mock(LiquidacionTransferencia.class);
        Transferencia pending=transfer("unavailable");
        pending.estado=Estado.PENDIENTE;
        when(store.buscarPorEstados(any(Estado.class),any(Estado.class),any(Instant.class),anyInt()))
                .thenReturn(List.of(pending)).thenReturn(List.of());
        when(store.reclamarParaDespacho(eq(pending.id),any(Instant.class),any(Instant.class),anyString()))
                .thenReturn(Optional.of(pending));
        when(ach.consultar(pending.referencia)).thenReturn(null);
        when(ach.enviar(pending)).thenThrow(new AchGateway.AchServiceUnavailableException());

        new DespacharTransferencias(store,ach,liquidation).ejecutar();

        org.junit.jupiter.api.Assertions.assertEquals(Estado.PENDIENTE,pending.estado);
        verify(store).guardarDespacho(eq(pending),anyString());
        verify(store,never()).confirmarEntrega(anyString(),anyString(),any(Instant.class));
        verifyNoInteractions(liquidation);
    }

    @Test
    void acceptedResponseMarksDeliveryBeforeLiquidation() {
        TransferenciaStore store=mock(TransferenciaStore.class);
        AchGateway ach=mock(AchGateway.class);
        LiquidacionTransferencia liquidation=mock(LiquidacionTransferencia.class);
        Transferencia pending=transfer("accepted");
        pending.estado=Estado.PENDIENTE;
        when(store.buscarPorEstados(any(Estado.class),any(Estado.class),any(Instant.class),anyInt()))
                .thenReturn(List.of(pending)).thenReturn(List.of());
        when(store.reclamarParaDespacho(eq(pending.id),any(Instant.class),any(Instant.class),anyString()))
                .thenReturn(Optional.of(pending));
        when(store.confirmarEntrega(eq(pending.id),anyString(),any(Instant.class))).thenReturn(true);
        AchGateway.Resultado accepted=new AchGateway.Resultado(EstadoAch.APLICADA,null);
        when(ach.consultar(pending.referencia)).thenReturn(accepted);

        new DespacharTransferencias(store,ach,liquidation).ejecutar();

        var ordered=inOrder(store,liquidation);
        ordered.verify(store).confirmarEntrega(eq(pending.id),anyString(),any(Instant.class));
        ordered.verify(liquidation).aplicar(pending.id,accepted);
    }

    private static Transferencia transfer(String id) {
        Transferencia transferencia=new Transferencia();
        transferencia.id=id;
        transferencia.referencia=id.toUpperCase();
        transferencia.estado=Estado.ENVIADA;
        return transferencia;
    }
}
