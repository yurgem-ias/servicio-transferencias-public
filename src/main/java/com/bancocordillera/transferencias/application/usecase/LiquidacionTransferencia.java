package com.bancocordillera.transferencias.application.usecase;

import com.bancocordillera.transferencias.application.port.out.*;
import com.bancocordillera.transferencias.domain.model.*;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.policy.GmfPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.Clock;
import java.time.YearMonth;
import java.time.OffsetDateTime;

@Service
public class LiquidacionTransferencia {
    private final TransferenciaStore transferencias;
    private final CuentaStore cuentas;
    private final MovimientoStore movimientos;
    private final ReservaGmfStore reservas;
    private final Clock clock;
    private final AuditoriaStore auditoria;

    public LiquidacionTransferencia(TransferenciaStore transferencias,CuentaStore cuentas,MovimientoStore movimientos,
                                   ReservaGmfStore reservas, Clock clock, AuditoriaStore auditoria) {
        this.transferencias=transferencias; this.cuentas=cuentas; this.movimientos=movimientos;
        this.reservas=reservas; this.clock=clock;
        this.auditoria=auditoria;
    }

    @Transactional
    public void aplicar(String id,AchGateway.Resultado resultado) {
        Transferencia t=transferencias.buscarBloqueada(id).orElseThrow();
        if(t.estado==Estado.APLICADA||t.estado==Estado.RECHAZADA) return;
        Cuenta c=cuentas.buscarBloqueada(t.cuentaOrigen).orElseThrow();
        if(reservas.hayAnteriores(c.id,t.creadaEn,t.id))
            throw new IllegalStateException("La liquidación requiere orden FIFO por cuenta");
        if(resultado.estado()==EstadoAch.APLICADA) {
            YearMonth mes=YearMonth.now(clock);
            if(!mes.equals(c.periodoGmf)) { c.periodoGmf=mes; c.acumuladoExentoMes=0; }
            long gmf=GmfPolicy.calcular(t.monto,c.exentaGmf,c.acumuladoExentoMes);
            long debito=Math.addExact(t.monto,gmf);
            c.aplicar(t.totalDebito,debito);
            t.gmf=gmf; t.totalDebito=debito; t.periodoGmf=mes;
            guardarMovimiento(c.id,TipoMovimiento.DEBITO_TRANSFERENCIA,t.monto,t.referencia);
            if(t.gmf>0) guardarMovimiento(c.id,TipoMovimiento.DEBITO_GMF,t.gmf,t.referencia);
            if(c.exentaGmf)
                c.acumuladoExentoMes=Math.addExact(c.acumuladoExentoMes,t.monto);
            t.estado=Estado.APLICADA;
        } else if(resultado.estado()==EstadoAch.RECHAZADA) {
            c.liberar(t.totalDebito);
            t.estado=Estado.RECHAZADA; t.codigoRechazo=resultado.codigoRechazo();
        } else {
            return;
        }
        t.actualizadaEn=clock.instant();
        cuentas.guardar(c);
        transferencias.guardar(t);
        auditoria.registrar(t);
    }

    private void guardarMovimiento(String cuenta,TipoMovimiento tipo,long valor,String referencia) {
        MovimientoContable movimiento=new MovimientoContable(cuenta,tipo,valor,referencia);
        movimiento.fechaContable=OffsetDateTime.now(clock);
        movimientos.guardar(movimiento);
    }
}
