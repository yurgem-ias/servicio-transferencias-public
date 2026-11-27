package com.bancocordillera.transferencias.application.port.out;
import com.bancocordillera.transferencias.domain.model.Idempotencia;
import java.util.Optional;
public interface IdempotenciaStore {
    Optional<Idempotencia> findById(String clave);
    Idempotencia guardar(Idempotencia idempotencia);
}
