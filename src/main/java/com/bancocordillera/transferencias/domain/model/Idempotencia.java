package com.bancocordillera.transferencias.domain.model;

public class Idempotencia {
    public String clave, huella, transferenciaId, clienteId;
    public long gmfInicial, totalDebitoInicial;
    public Idempotencia() {}
    public Idempotencia(String clave,String huella,String id) {
        this.clave=clave; this.huella=huella; this.transferenciaId=id;
    }
}
