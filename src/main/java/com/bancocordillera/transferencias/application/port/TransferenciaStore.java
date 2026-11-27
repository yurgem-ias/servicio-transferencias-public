package com.bancocordillera.transferencias.application.port;
import com.bancocordillera.transferencias.domain.Transferencia;
import com.bancocordillera.transferencias.domain.Estado;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
public interface TransferenciaStore {
    Optional<Transferencia> findById(String id);
    Optional<Transferencia> buscarBloqueada(String id);
    Transferencia guardar(Transferencia transferencia);
    List<Transferencia> buscarPorEstados(Estado primero, Estado segundo, Instant ahora, Pageable pageable);
}
