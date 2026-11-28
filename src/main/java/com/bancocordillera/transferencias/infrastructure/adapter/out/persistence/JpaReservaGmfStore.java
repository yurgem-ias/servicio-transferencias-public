package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.application.port.out.ReservaGmfStore;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
class JpaReservaGmfStore implements ReservaGmfStore {
    private final TransferenciaRepository repository;

    JpaReservaGmfStore(TransferenciaRepository repository) {
        this.repository = repository;
    }

    @Override
    public long montoPendiente(String cuenta) {
        return repository.montoPendiente(cuenta);
    }

    @Override
    public boolean hayAnteriores(String cuenta, Instant creadaEn, String id) {
        return repository.anterioresPendientes(cuenta, creadaEn, id) > 0;
    }

    @Override
    public Instant ultimaCreacion(String cuenta) {
        return repository.ultimaCreacion(cuenta);
    }
}
