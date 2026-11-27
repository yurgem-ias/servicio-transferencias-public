package com.bancocordillera.transferencias.infrastructure.adapter.in.web;

import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import jakarta.validation.constraints.*;

public record TransferenciaRequest(
        @NotBlank String cuentaOrigen,
        @NotBlank @Pattern(regexp="1007|1013|1019|1051") String bancoDestino,
        @NotBlank @Pattern(regexp="[0-9]{6,20}") String cuentaDestino,
        @NotBlank @Pattern(regexp="AHORROS|CORRIENTE") String tipoCuentaDestino,
        @NotBlank @Size(max=32) String documentoBeneficiario,
        @NotBlank @Size(max=100) String nombreBeneficiario,
        @Min(1000) @Max(50000000) long monto) {
    public CrearTransferenciaCommand toCommand() {
        return new CrearTransferenciaCommand(cuentaOrigen,bancoDestino,cuentaDestino,tipoCuentaDestino,
                documentoBeneficiario,nombreBeneficiario,monto);
    }
}
