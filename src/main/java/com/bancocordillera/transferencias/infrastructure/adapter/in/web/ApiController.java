package com.bancocordillera.transferencias.infrastructure.adapter.in.web;

import com.bancocordillera.transferencias.application.port.in.TransferenciasUseCase;
import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.ApiException;
import com.bancocordillera.transferencias.application.dto.TransferenciaResult;
import com.bancocordillera.transferencias.application.dto.MovimientoResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@RestController
class ApiController {
    private final TransferenciasUseCase service;
    ApiController(TransferenciasUseCase service) { this.service=service; }
    @PostMapping("/transferencias")
    @ResponseStatus(HttpStatus.CREATED)
    Creada crear(@RequestHeader("X-Cliente-Id") String cliente,@RequestHeader("Idempotency-Key") String key,
                 @Valid @RequestBody TransferenciaRequest request) {
        try { UUID.fromString(key); } catch(IllegalArgumentException e) { throw new ApiException(400,"Idempotency-Key debe ser UUID"); }
        TransferenciaResult t=service.crear(cliente,key,request.toCommand());
        return new Creada(t.id(),t.estado(),t.monto(),t.gmf(),t.totalDebito(),t.creadaEn());
    }
    @GetMapping("/transferencias/{id}")
    Detalle obtener(@RequestHeader("X-Cliente-Id") String cliente,@PathVariable String id) {
        TransferenciaResult t=service.obtener(cliente,id);
        return new Detalle(t.id(),t.estado(),t.monto(),t.gmf(),t.totalDebito(),t.bancoDestino(),t.cuentaDestino(),t.codigoRechazo(),t.creadaEn(),t.actualizadaEn());
    }
    @GetMapping("/cuentas/{id}/movimientos")
    Movimientos movimientos(@RequestHeader("X-Cliente-Id") String cliente,@PathVariable String id,
                       @RequestParam LocalDate desde,@RequestParam LocalDate hasta,
                       @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="100") int size) {
        if(page<0||size<1||size>500||(long)page*size>Integer.MAX_VALUE)
            throw new ApiException(400,"Paginación inválida: size máximo 500");
        var result=service.movimientos(cliente,id,desde,hasta,new PageQuery(page,size));
        return new Movimientos(id,desde,hasta,result.content().stream().map(ApiController::movimientoDto).toList(),
                result.page(),result.size(),result.totalElements(),result.hasNext());
    }
    private static MovimientoDto movimientoDto(MovimientoResult movimiento) {
        return new MovimientoDto(movimiento.id(),movimiento.fechaContable(),movimiento.tipo(),movimiento.valor(),movimiento.referencia());
    }
    record Creada(String id,String estado,long monto,long gmf,long totalDebito,Instant creadaEn) {}
    record Detalle(String id,String estado,long monto,long gmf,long totalDebito,String bancoDestino,String cuentaDestino,String codigoRechazo,Instant creadaEn,Instant actualizadaEn) {}
    record MovimientoDto(String id,java.time.OffsetDateTime fechaContable,String tipo,long valor,String referencia) {}
    record Movimientos(String cuenta,LocalDate desde,LocalDate hasta,java.util.List<MovimientoDto> movimientos,int pagina,int tamano,long total,boolean haySiguiente) {}
}
