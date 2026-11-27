package com.bancocordillera.transferencias.application.port.in;

import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.dto.PageResult;
import com.bancocordillera.transferencias.application.dto.MovimientoResult;
import com.bancocordillera.transferencias.application.dto.TransferenciaResult;
import java.time.LocalDate;

public interface TransferenciasUseCase {
    TransferenciaResult crear(String cliente,String clave,CrearTransferenciaCommand comando);
    TransferenciaResult obtener(String cliente,String id);
    PageResult<MovimientoResult> movimientos(String cliente,String cuenta,LocalDate desde,LocalDate hasta,PageQuery page);
}
