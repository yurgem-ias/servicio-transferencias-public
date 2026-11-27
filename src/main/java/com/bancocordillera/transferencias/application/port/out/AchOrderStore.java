package com.bancocordillera.transferencias.application.port.out;

import java.util.Optional;

public interface AchOrderStore {
    Optional<AchGateway.Resultado> buscar(String referencia);
    boolean existe(String referencia);
    void guardar(String referencia,AchGateway.Resultado resultado);
}
