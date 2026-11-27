package com.bancocordillera.transferencias.application.port.out;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import com.bancocordillera.transferencias.domain.model.Estado;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
public interface TransferenciaStore {
    Optional<Transferencia> findById(String id);
    Optional<Transferencia> buscarBloqueada(String id);
    Transferencia guardar(Transferencia transferencia);
    List<Transferencia> buscarPorEstados(Estado primero, Estado segundo, Instant ahora, int limite);
}
