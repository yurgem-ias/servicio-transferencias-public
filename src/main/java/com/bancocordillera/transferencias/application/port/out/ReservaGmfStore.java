package com.bancocordillera.transferencias.application.port.out;

import java.time.Instant;

public interface ReservaGmfStore {
    long montoPendiente(String cuenta);
    boolean hayAnteriores(String cuenta, Instant creadaEn, String id);
    Instant ultimaCreacion(String cuenta);
}
