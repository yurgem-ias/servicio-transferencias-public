package com.bancocordillera.transferencias.application.usecase;

import com.bancocordillera.transferencias.application.port.out.*;
import com.bancocordillera.transferencias.domain.model.*;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

@Service
public class LiquidacionTransferencia {
    private final TransferenciaStore transferencias;
    private final CuentaStore cuentas;
    private final MovimientoStore movimientos;

    public LiquidacionTransferencia(TransferenciaStore transferencias,CuentaStore cuentas,MovimientoStore movimientos) {
        this.transferencias=transferencias; this.cuentas=cuentas; this.movimientos=movimientos;
    }

    @Transactional
    public void aplicar(String id,AchGateway.Resultado resultado) {
        Transferencia t=transferencias.buscarBloqueada(id).orElseThrow();
        if(t.estado==Estado.APLICADA||t.estado==Estado.RECHAZADA) return;
        Cuenta c=cuentas.buscarBloqueada(t.cuentaOrigen).orElseThrow();
        if(resultado.estado()==EstadoAch.APLICADA) {
            c.reservado-=t.totalDebito; c.saldoContable-=t.totalDebito;
            movimientos.guardar(new MovimientoContable(c.id,TipoMovimiento.DEBITO_TRANSFERENCIA,t.monto,t.referencia));
            if(t.gmf>0) movimientos.guardar(new MovimientoContable(c.id,TipoMovimiento.DEBITO_GMF,t.gmf,t.referencia));
            if(c.exentaGmf && t.periodoGmf!=null && t.periodoGmf.equals(c.periodoGmf))
                c.acumuladoExentoMes=Math.addExact(c.acumuladoExentoMes,t.monto);
            t.estado=Estado.APLICADA;
        } else if(resultado.estado()==EstadoAch.RECHAZADA) {
            c.reservado-=t.totalDebito; c.saldoDisponible+=t.totalDebito;
            t.estado=Estado.RECHAZADA; t.codigoRechazo=resultado.codigoRechazo();
        } else {
            return;
        }
        t.actualizadaEn=Instant.now();
        cuentas.guardar(c);
        transferencias.guardar(t);
    }
}
