package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import jakarta.persistence.*;

@Entity
@Table(name="cuentas")
class CuentaEntity {
    @Id String id;
    @Column(nullable=false) String clienteId;
    @Column(nullable=false) String tipo;
    long saldoContable, saldoDisponible, acumuladoExentoMes, reservado;
    boolean exentaGmf;
    String periodoGmf;
    @Version long version;
    protected CuentaEntity() {}
    CuentaEntity(String id,String clienteId,String tipo,long contable,long disponible,boolean exenta,long acumulado) {
        this.id=id; this.clienteId=clienteId; this.tipo=tipo; saldoContable=contable;
        saldoDisponible=disponible; exentaGmf=exenta; acumuladoExentoMes=acumulado;
    }
}
