package com.bancocordillera.transferencias.application;

public record CrearTransferenciaCommand(String cuentaOrigen,String bancoDestino,String cuentaDestino,
        String tipoCuentaDestino,String documentoBeneficiario,String nombreBeneficiario,long monto) {}
