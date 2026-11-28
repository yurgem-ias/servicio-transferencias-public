package com.bancocordillera.transferencias.application.port.out;

import com.bancocordillera.transferencias.domain.model.Transferencia;

public interface AuditoriaStore {
    void registrar(Transferencia transferencia);
}
