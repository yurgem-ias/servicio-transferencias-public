package com.bancocordillera.transferencias.application.dto;

public record CrearTransferenciaCommand(String cuentaOrigen,String bancoDestino,String cuentaDestino,
        String tipoCuentaDestino,String documentoBeneficiario,String nombreBeneficiario,long monto) {}
