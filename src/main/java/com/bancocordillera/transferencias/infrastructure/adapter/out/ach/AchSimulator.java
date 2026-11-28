package com.bancocordillera.transferencias.infrastructure.adapter.out.ach;

import com.bancocordillera.transferencias.application.port.out.AchGateway.*;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.HashMap;
import java.util.Map;

@RestController
public class AchSimulator {
    public record Orden(String referencia,String bancoOrigen,String cuentaOrigen,String bancoDestino,
                        String cuentaDestino,String tipoCuenta,String documentoBeneficiario,long valor) {}
    public record Respuesta(String referencia,String estado,String codigoRechazo) {}

    private final AchOrderStore orders;
    private final long latencyMillis;
    private final boolean maintenance;
    private final boolean dropResponseAfterAccept;
    private final int receivedPolls;
    private final EstadoAch receivedTerminal;
    private final Map<String,Integer> pollCounts=new HashMap<>();
    private long windowSecond=-1;
    private int windowCount=0;

    @Autowired
    public AchSimulator(AchOrderStore orders,
                        @Value("${ach.simulator.latency-ms:900}") long latencyMillis,
                        @Value("${ach.simulator.maintenance:false}") boolean maintenance,
                        @Value("${ach.simulator.drop-response-after-accept:false}") boolean dropResponseAfterAccept,
                        @Value("${ach.simulator.received-polls:2}") int receivedPolls,
                        @Value("${ach.simulator.received-terminal:APLICADA}") EstadoAch receivedTerminal) {
        this.orders=orders; this.latencyMillis=latencyMillis; this.maintenance=maintenance;
        this.dropResponseAfterAccept=dropResponseAfterAccept;
        if(receivedPolls<1||receivedTerminal==EstadoAch.RECIBIDA)
            throw new IllegalArgumentException("Progresión ACH debe llegar a estado terminal");
        this.receivedPolls=receivedPolls; this.receivedTerminal=receivedTerminal;
    }

    public AchSimulator(AchOrderStore orders,long latencyMillis,boolean maintenance,
                        boolean dropResponseAfterAccept) {
        this(orders,latencyMillis,maintenance,dropResponseAfterAccept,2,EstadoAch.APLICADA);
    }

    public Resultado enviar(Transferencia t) {
        Orden orden=new Orden(t.referencia,"1099",t.cuentaOrigen,t.bancoDestino,t.cuentaDestino,
                t.tipoCuentaDestino,t.documentoBeneficiario,t.monto);
        Resultado accepted;
        synchronized(this) {
            var existing=orders.buscar(t.referencia);
            if(existing.isPresent()) return existing.get();
            accepted=aceptar(orden);
        }
        esperarRespuesta();
        return accepted;
    }

    private Resultado aceptar(Orden orden) {
        validar(orden);
        if(maintenance) throw new AchServiceUnavailableException();
        if(!aceptarVentana()) throw new AchRateLimitedException(1);
        Resultado accepted=new Resultado(EstadoAch.APLICADA,null);
        if(orden.cuentaDestino().endsWith("0001")) accepted=new Resultado(EstadoAch.RECHAZADA,"R01");
        else if(orden.cuentaDestino().endsWith("0002")) accepted=new Resultado(EstadoAch.RECHAZADA,"R02");
        else if(orden.cuentaDestino().endsWith("0003")) accepted=new Resultado(EstadoAch.RECHAZADA,"R03");
        else if(orden.cuentaDestino().endsWith("0004")) accepted=new Resultado(EstadoAch.RECIBIDA,null);
        orders.guardar(orden.referencia(),accepted);
        return accepted;
    }

    private void esperarRespuesta() {
        pause(Math.max(0,latencyMillis));
        if(dropResponseAfterAccept) throw new AchTimeoutException();
    }

    public synchronized Resultado consultar(String referencia) {
        if(maintenance) throw new AchServiceUnavailableException();
        Resultado resultado=orders.buscar(referencia).orElse(null);
        if(resultado!=null&&resultado.estado()==EstadoAch.RECIBIDA) {
            int polls=pollCounts.merge(referencia,1,Integer::sum);
            if(polls>=receivedPolls) {
                resultado=new Resultado(receivedTerminal,receivedTerminal==EstadoAch.RECHAZADA?"R03":null);
                orders.guardar(referencia,resultado);
                pollCounts.remove(referencia);
            }
        }
        return resultado;
    }

    @PostMapping("/ordenes")
    public ResponseEntity<Respuesta> crearOrden(@RequestBody Orden orden) {
        try {
            validar(orden);
            Resultado resultado;
            synchronized(this) {
                if(maintenance) throw new AchServiceUnavailableException();
                if(orders.existe(orden.referencia())) return ResponseEntity.status(HttpStatus.CONFLICT).build();
                resultado=aceptar(orden);
            }
            esperarRespuesta();
            return ResponseEntity.ok(respuesta(orden.referencia(),resultado));
        } catch(IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch(AchRateLimitedException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After","1").build();
        } catch(AchTimeoutException e) {
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        } catch(AchUnavailableException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    @GetMapping("/ordenes/{referencia}")
    public ResponseEntity<Respuesta> obtenerOrden(@PathVariable String referencia) {
        try {
            Resultado resultado=consultar(referencia);
            return resultado==null?ResponseEntity.notFound().build():
                    ResponseEntity.ok(respuesta(referencia,resultado));
        } catch(AchServiceUnavailableException exception) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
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
