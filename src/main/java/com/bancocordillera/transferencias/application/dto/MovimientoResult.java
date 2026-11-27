package com.bancocordillera.transferencias.application.dto;

import com.bancocordillera.transferencias.domain.model.MovimientoContable;

import java.time.OffsetDateTime;

public record MovimientoResult(
        String id,
        OffsetDateTime fechaContable,
        String tipo,
        long valor,
        String referencia) {
    public static MovimientoResult desde(MovimientoContable movimiento) {
        return new MovimientoResult(
                movimiento.id,
                movimiento.fechaContable,
                movimiento.tipo.name(),
                movimiento.valor,
                movimiento.referencia);
    }
}
