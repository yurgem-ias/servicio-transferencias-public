package com.bancocordillera.transferencias.application.port;
import com.bancocordillera.transferencias.domain.Cuenta;
import java.util.Optional;
public interface CuentaStore {
    Optional<Cuenta> buscarBloqueada(String id);
    Optional<Cuenta> findById(String id);
    Cuenta guardar(Cuenta cuenta);
}
