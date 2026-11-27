package com.bancocordillera.transferencias.domain.model;

import java.time.Instant;

public class Transferencia {
    public String id, clienteId, cuentaOrigen, bancoDestino, cuentaDestino, tipoCuentaDestino;
    public String documentoBeneficiario, nombreBeneficiario, codigoRechazo, referencia;
    public long monto, gmf, totalDebito;
    public int achAttempts;
    public Instant nextAttemptAt;
    public java.time.YearMonth periodoGmf;
    public Estado estado;
    public Instant creadaEn, actualizadaEn;
}
