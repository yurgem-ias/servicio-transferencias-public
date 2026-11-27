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
}
