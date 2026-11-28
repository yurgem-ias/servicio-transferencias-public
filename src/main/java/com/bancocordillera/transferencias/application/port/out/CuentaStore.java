package com.bancocordillera.transferencias.application.port.out;
import com.bancocordillera.transferencias.domain.model.Cuenta;
import java.util.Optional;
public interface CuentaStore {
    Optional<Cuenta> buscarBloqueada(String id);
    Optional<Cuenta> findById(String id);
    Cuenta guardar(Cuenta cuenta);
}
