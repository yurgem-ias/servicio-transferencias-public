package com.bancocordillera.transferencias.domain.model;

import java.time.YearMonth;

public class Cuenta {
    public String id, clienteId, tipo;
    public long saldoContable, saldoDisponible, acumuladoExentoMes, reservado, version;
    public boolean exentaGmf;
    public YearMonth periodoGmf;
    public Cuenta() {}
    public Cuenta(String id,String clienteId,String tipo,long contable,long disponible,boolean exenta,long acumulado) {
        this.id=id; this.clienteId=clienteId; this.tipo=tipo; saldoContable=contable;
        saldoDisponible=disponible; exentaGmf=exenta; acumuladoExentoMes=acumulado;
    }

    public void reservar(long valor) {
        if(valor<=0 || valor>saldoDisponible) throw new IllegalStateException("Reserva inválida");
        saldoDisponible-=valor;
        reservado=Math.addExact(reservado,valor);
    }

    public void liberar(long valor) {
        if(valor<=0 || valor>reservado) throw new IllegalStateException("Liberación inválida");
        reservado-=valor;
        saldoDisponible=Math.addExact(saldoDisponible,valor);
    }

    public void aplicar(long reserva, long debito) {
        if(reserva<=0 || reserva>reservado || debito<=0 || debito>reserva || debito>saldoContable)
            throw new IllegalStateException("Liquidación inválida");
        reservado-=reserva;
        saldoContable-=debito;
        saldoDisponible=Math.addExact(saldoDisponible,reserva-debito);
    }
}
