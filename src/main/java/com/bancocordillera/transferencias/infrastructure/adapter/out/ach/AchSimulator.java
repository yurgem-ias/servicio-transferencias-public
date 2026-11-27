package com.bancocordillera.transferencias.infrastructure.adapter.out.ach;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@RestController
@Component
public class AchSimulator implements AchGateway {
    public record Orden(String referencia,String bancoOrigen,String cuentaOrigen,String bancoDestino,
                        String cuentaDestino,String tipoCuenta,String documentoBeneficiario,long valor) {}
    public record Respuesta(String referencia,String estado,String codigoRechazo) {}

    private final AchOrderStore orders;
    private final long latencyMillis;
    private final boolean maintenance;
    private final boolean dropResponseAfterAccept;
    private long windowSecond=-1;
    private int windowCount=0;

    public AchSimulator(AchOrderStore orders,
                        @Value("${ach.simulator.latency-ms:900}") long latencyMillis,
                        @Value("${ach.simulator.maintenance:false}") boolean maintenance,
                        @Value("${ach.simulator.drop-response-after-accept:false}") boolean dropResponseAfterAccept) {
        this.orders=orders; this.latencyMillis=latencyMillis; this.maintenance=maintenance;
        this.dropResponseAfterAccept=dropResponseAfterAccept;
    }

    @Override public synchronized Resultado enviar(Transferencia t) {
        var existing=orders.buscar(t.referencia);
        if(existing.isPresent()) return existing.get();
        Orden orden=new Orden(t.referencia,"1099",t.cuentaOrigen,t.bancoDestino,t.cuentaDestino,
                t.tipoCuentaDestino,t.documentoBeneficiario,t.monto);
        validar(orden);
        if(maintenance) throw new AchUnavailableException("ACH temporalmente no disponible (503)");
        if(!aceptarVentana()) throw new AchUnavailableException("ACH limitó solicitudes (429)");
        Resultado accepted=new Resultado(EstadoAch.APLICADA,null);
        if(orden.cuentaDestino().endsWith("0001")) accepted=new Resultado(EstadoAch.RECHAZADA,"R01");
        else if(orden.cuentaDestino().endsWith("0002")) accepted=new Resultado(EstadoAch.RECHAZADA,"R02");
        else if(orden.cuentaDestino().endsWith("0003")) accepted=new Resultado(EstadoAch.RECHAZADA,"R03");
        else if(orden.cuentaDestino().endsWith("0004")) accepted=new Resultado(EstadoAch.RECIBIDA,null);
        orders.guardar(orden.referencia(),accepted);
        if(dropResponseAfterAccept || latencyMillis>15_000) {
            pause(Math.max(0,Math.min(latencyMillis,15_000)));
            throw new AchUnavailableException("Timeout ACH después de aceptar la orden");
        }
        pause(latencyMillis);
        return accepted;
    }

    @Override public Resultado consultar(String referencia) {
        return orders.buscar(referencia).orElse(null);
    }

    @PostMapping("/ordenes")
    public synchronized ResponseEntity<Respuesta> crearOrden(@RequestBody Orden orden) {
        try {
            validar(orden);
            if(maintenance) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            if(orders.existe(orden.referencia())) return ResponseEntity.status(HttpStatus.CONFLICT).build();
            Transferencia transferencia=new Transferencia();
            transferencia.referencia=orden.referencia(); transferencia.cuentaOrigen=orden.cuentaOrigen();
            transferencia.bancoDestino=orden.bancoDestino(); transferencia.cuentaDestino=orden.cuentaDestino();
            transferencia.tipoCuentaDestino=orden.tipoCuenta(); transferencia.documentoBeneficiario=orden.documentoBeneficiario();
            transferencia.monto=orden.valor();
            Resultado resultado=enviar(transferencia);
            return ResponseEntity.ok(respuesta(orden.referencia(),resultado));
        } catch(IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch(AchUnavailableException e) {
            if(e.getMessage().contains("429")) return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
            if(e.getMessage().contains("Timeout")) return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    @GetMapping("/ordenes/{referencia}")
    public ResponseEntity<Respuesta> obtenerOrden(@PathVariable String referencia) {
        return orders.buscar(referencia)
                .map(e->ResponseEntity.ok(new Respuesta(referencia,e.estado().name(),e.codigoRechazo())))
                .orElseGet(()->ResponseEntity.notFound().build());
    }

    private synchronized boolean aceptarVentana() {
        long second=System.currentTimeMillis()/1000;
        if(second!=windowSecond) { windowSecond=second; windowCount=0; }
        return ++windowCount<=50;
    }
    private static void validar(Orden o) {
        if(o==null||o.referencia()==null||!o.referencia().matches("[A-Z0-9]{1,20}")
                ||!"1099".equals(o.bancoOrigen())||o.cuentaOrigen()==null||o.cuentaDestino()==null
                ||o.bancoDestino()==null||o.tipoCuenta()==null||!o.tipoCuenta().matches("AHORROS|CORRIENTE")
                ||o.documentoBeneficiario()==null||o.documentoBeneficiario().isBlank()||o.valor()<1)
            throw new IllegalArgumentException("Orden ACH inválida");
    }
    private void pause(long millis) {
        if(millis<=0) return;
        try { Thread.sleep(millis); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new AchUnavailableException("Interrumpida llamada ACH"); }
    }
    private Respuesta respuesta(String ref,Resultado r) { return new Respuesta(ref,r.estado().name(),r.codigoRechazo()); }
}
