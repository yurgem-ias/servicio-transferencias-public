package com.bancocordillera.transferencias.application;

import com.bancocordillera.transferencias.domain.MovimientoContable;
import com.bancocordillera.transferencias.domain.Transferencia;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDate;

public interface TransferenciasUseCase {
    Transferencia crear(String cliente,String clave,CrearTransferenciaCommand comando);
    Transferencia obtener(String cliente,String id);
    Page<MovimientoContable> movimientos(String cliente,String cuenta,LocalDate desde,LocalDate hasta,Pageable pageable);
}
