package com.bancocordillera.transferencias.application.port.out;

import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.dto.PageResult;
import com.bancocordillera.transferencias.domain.model.MovimientoContable;
import java.time.LocalDate;

public interface MovimientoStore {
    MovimientoContable guardar(MovimientoContable movimiento);
    PageResult<MovimientoContable> buscarPorCuentaYRango(String cuentaId, LocalDate desde, LocalDate hasta, PageQuery page);
}
