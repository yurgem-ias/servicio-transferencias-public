package com.bancocordillera.transferencias.infrastructure.web;

import com.bancocordillera.transferencias.application.TransferenciasUseCase;
import com.bancocordillera.transferencias.application.ApiException;
import com.bancocordillera.transferencias.domain.Estado;
import com.bancocordillera.transferencias.domain.TipoMovimiento;
import com.bancocordillera.transferencias.domain.Transferencia;
import com.bancocordillera.transferencias.domain.MovimientoContable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
    Object crear(@RequestHeader("X-Cliente-Id") String cliente,@RequestHeader("Idempotency-Key") String key,
                 @Valid @RequestBody TransferenciaRequest request) {
        try { UUID.fromString(key); } catch(Exception e) { throw new ApiException(400,"Idempotency-Key debe ser UUID"); }
        Transferencia t=service.crear(cliente,key,request.toCommand());
        return new Creada(t.id,t.estado,t.monto,t.gmf,t.totalDebito,t.creadaEn);
    }
    @GetMapping("/transferencias/{id}")
    Object obtener(@RequestHeader("X-Cliente-Id") String cliente,@PathVariable String id) {
        Transferencia t=service.obtener(cliente,id);
        return new Detalle(t.id,t.estado,t.monto,t.gmf,t.totalDebito,t.bancoDestino,t.cuentaDestino,t.codigoRechazo,t.creadaEn,t.actualizadaEn);
    }
    @GetMapping("/cuentas/{id}/movimientos")
    Object movimientos(@RequestHeader("X-Cliente-Id") String cliente,@PathVariable String id,
                       @RequestParam LocalDate desde,@RequestParam LocalDate hasta,
                       @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="100") int size) {
        if(page<0||size<1||size>500) throw new ApiException(400,"Paginación inválida: size máximo 500");
        var sort=Sort.by(Sort.Direction.DESC,"fechaContable").and(Sort.by(Sort.Direction.ASC,"id"));
        var result=service.movimientos(cliente,id,desde,hasta,PageRequest.of(page,size,sort));
        return new Movimientos(id,desde,hasta,result.getContent().stream().map(m->new MovimientoDto(m.id,m.fechaContable,m.tipo,m.valor,m.referencia)).toList(),
                result.getNumber(),result.getSize(),result.getTotalElements(),result.hasNext());
    }
    record Creada(String id,Estado estado,long monto,long gmf,long totalDebito,Instant creadaEn) {}
    record Detalle(String id,Estado estado,long monto,long gmf,long totalDebito,String bancoDestino,String cuentaDestino,String codigoRechazo,Instant creadaEn,Instant actualizadaEn) {}
    record MovimientoDto(String id,java.time.OffsetDateTime fechaContable,TipoMovimiento tipo,long valor,String referencia) {}
    record Movimientos(String cuenta,LocalDate desde,LocalDate hasta,java.util.List<MovimientoDto> movimientos,int pagina,int tamano,long total,boolean haySiguiente) {}
}
