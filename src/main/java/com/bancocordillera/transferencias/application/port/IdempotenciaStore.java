package com.bancocordillera.transferencias.application.port;
import com.bancocordillera.transferencias.domain.Idempotencia;
import java.util.Optional;
public interface IdempotenciaStore {
    Optional<Idempotencia> findById(String clave);
    Idempotencia guardar(Idempotencia idempotencia);
}
