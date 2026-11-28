package com.bancocordillera.transferencias.application.dto;

import com.bancocordillera.transferencias.domain.model.Transferencia;

import java.time.Instant;

public record TransferenciaResult(
        String id,
        String estado,
        long monto,
        long gmf,
        long totalDebito,
        String bancoDestino,
        String cuentaDestino,
        String codigoRechazo,
        Instant creadaEn,
        Instant actualizadaEn) {
    public static TransferenciaResult desde(Transferencia transferencia) {
        return new TransferenciaResult(
                transferencia.id,
                transferencia.estado.name(),
                transferencia.monto,
                transferencia.gmf,
                transferencia.totalDebito,
                transferencia.bancoDestino,
                transferencia.cuentaDestino,
                transferencia.codigoRechazo,
                transferencia.creadaEn,
                transferencia.actualizadaEn);
    }
}
