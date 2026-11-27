package com.bancocordillera.transferencias.application.port;
import com.bancocordillera.transferencias.domain.MovimientoContable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDate;
public interface MovimientoStore {
    MovimientoContable guardar(MovimientoContable movimiento);
    Page<MovimientoContable> findByCuentaIdAndFechaContableBetweenOrderByFechaContableDesc(String cuentaId, LocalDate desde, LocalDate hasta, Pageable pageable);
}
