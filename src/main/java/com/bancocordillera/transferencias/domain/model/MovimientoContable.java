package com.bancocordillera.transferencias.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public class MovimientoContable {
    public String id, cuentaId, referencia;
    public OffsetDateTime fechaContable;
    public TipoMovimiento tipo;
    public long valor;
    public MovimientoContable() {}
    public MovimientoContable(String cuenta,TipoMovimiento tipo,long valor,String referencia) {
        id="M-"+UUID.randomUUID(); cuentaId=cuenta; this.tipo=tipo; this.valor=valor;
        this.referencia=referencia; fechaContable=OffsetDateTime.now(java.time.ZoneOffset.ofHours(-5));
    }
}
