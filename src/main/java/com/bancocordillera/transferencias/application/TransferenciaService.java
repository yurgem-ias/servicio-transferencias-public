package com.bancocordillera.transferencias.application;

import com.bancocordillera.transferencias.domain.Estado;
import com.bancocordillera.transferencias.domain.TipoMovimiento;
import com.bancocordillera.transferencias.domain.GmfPolicy;
import com.bancocordillera.transferencias.domain.EstadoAch;
import com.bancocordillera.transferencias.domain.Cuenta;
import com.bancocordillera.transferencias.domain.Transferencia;
import com.bancocordillera.transferencias.domain.MovimientoContable;
import com.bancocordillera.transferencias.domain.Idempotencia;
import com.bancocordillera.transferencias.application.port.AchGateway;
import com.bancocordillera.transferencias.application.port.CuentaStore;
import com.bancocordillera.transferencias.application.port.TransferenciaStore;
import com.bancocordillera.transferencias.application.port.MovimientoStore;
import com.bancocordillera.transferencias.application.port.IdempotenciaStore;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.time.YearMonth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class TransferenciaService implements TransferenciasUseCase {
    private static final Logger log=LoggerFactory.getLogger(TransferenciaService.class);
    private static final Set<String> BANCOS=Set.of("1007","1013","1019","1051");
    private final CuentaStore cuentas;
    private final TransferenciaStore transferencias;
    private final MovimientoStore movimientos;
    private final IdempotenciaStore idempotencias;
    private final AchGateway ach;
    public TransferenciaService(CuentaStore c, TransferenciaStore t, MovimientoStore m, IdempotenciaStore i, AchGateway a) {
        cuentas=c; transferencias=t; movimientos=m; idempotencias=i; ach=a;
    }
    @Transactional
    public Transferencia crear(String cliente, String clave, CrearTransferenciaCommand r) {
        String huella=huella(r);
        Idempotencia previa=idempotencias.findById(clave).orElse(null);
        if(previa!=null) {
            return respuestaIdempotente(cliente,huella,previa);
        }
        Cuenta c=cuentas.buscarBloqueada(r.cuentaOrigen()).orElseThrow(()->new ApiException(404,"Cuenta no encontrada"));
        previa=idempotencias.findById(clave).orElse(null);
        if(previa!=null) return respuestaIdempotente(cliente,huella,previa);
        if(!c.clienteId.equals(cliente)) throw new ApiException(403,"La cuenta origen no pertenece al cliente");
        YearMonth mesActual=YearMonth.now();
        if(!mesActual.equals(c.periodoGmf)) { c.periodoGmf=mesActual; c.acumuladoExentoMes=0; }
        if(!BANCOS.contains(r.bancoDestino())) throw new ApiException(400,"Banco destino inválido");
        if(r.monto()<1000 || r.monto()>50_000_000) throw new ApiException(400,"Monto fuera de rango");
        long gmf=GmfPolicy.calcular(r.monto(),c.exentaGmf,c.acumuladoExentoMes);
        long total=Math.addExact(r.monto(),gmf);
        if(c.saldoDisponible<total) throw new ApiException(422,"Saldo disponible insuficiente");
        c.saldoDisponible-=total; c.reservado+=total; cuentas.guardar(c);
        Transferencia t=new Transferencia();
        String random=UUID.randomUUID().toString().replace("-","").toUpperCase();
        t.id="T-"+random.substring(0,16);
        t.clienteId=cliente; t.cuentaOrigen=c.id; t.bancoDestino=r.bancoDestino(); t.cuentaDestino=r.cuentaDestino();
        t.tipoCuentaDestino=r.tipoCuentaDestino(); t.documentoBeneficiario=r.documentoBeneficiario();
        t.nombreBeneficiario=r.nombreBeneficiario(); t.monto=r.monto(); t.gmf=gmf; t.totalDebito=total;
        t.periodoGmf=mesActual;
        t.estado=Estado.PENDIENTE; t.referencia="T"+random.substring(0,19);
        t.creadaEn=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS); t.actualizadaEn=t.creadaEn;
        Transferencia persistida=transferencias.guardar(t);
        idempotencias.guardar(new Idempotencia(clave,huella,persistida.id));
        return persistida;
    }
    private Transferencia respuestaIdempotente(String cliente,String huella,Idempotencia previa) {
        if(!previa.huella.equals(huella)) throw new ApiException(409,"Idempotency-Key ya usada con otro cuerpo");
        Transferencia existente=transferencias.findById(previa.transferenciaId).orElseThrow();
        if(!existente.clienteId.equals(cliente)) throw new ApiException(403,"Operación no autorizada");
        existente.estado=Estado.PENDIENTE;
        return existente;
    }
    public void despacharPendientes(LiquidacionTransferencia liquidacion) {
        var pendientes=transferencias.buscarPorEstados(Estado.PENDIENTE,Estado.ENVIADA,Instant.now(),PageRequest.of(0,100));
        for(Transferencia t:pendientes) {
            try {
                if(t.estado==Estado.PENDIENTE) {
                    t.estado=Estado.ENVIADA; t.actualizadaEn=Instant.now(); transferencias.guardar(t);
                }
                AchGateway.Resultado resultado=ach.consultar(t.referencia);
                if(resultado==null) resultado=ach.enviar(t);
                if(resultado!=null && (resultado.estado()==EstadoAch.APLICADA || resultado.estado()==EstadoAch.RECHAZADA))
                    liquidacion.aplicar(t.id,resultado);
                else if(resultado!=null) {
                    t.achAttempts++; t.nextAttemptAt=Instant.now().plusSeconds(5); transferencias.guardar(t);
                }
            } catch(AchGateway.AchUnavailableException e) {
                t.achAttempts++;
                t.actualizadaEn=Instant.now();
                t.nextAttemptAt=Instant.now().plusSeconds(Math.min(60,1L << Math.min(t.achAttempts,6)));
                transferencias.guardar(t);
                log.warn("Fallo transitorio ACH referencia={} intento={}",t.referencia,t.achAttempts);
            }
        }
    }
    @Transactional(readOnly=true,timeout=5)
    public Transferencia obtener(String cliente,String id) {
        Transferencia t=transferencias.findById(id).orElseThrow(()->new ApiException(404,"Transferencia no encontrada"));
        if(!t.clienteId.equals(cliente)) throw new ApiException(403,"Transferencia no pertenece al cliente");
        return t;
    }
    @Transactional(readOnly=true,timeout=5)
    public Page<MovimientoContable> movimientos(String cliente,String cuenta,LocalDate desde,LocalDate hasta,Pageable pageable) {
        Cuenta c=cuentas.findById(cuenta).orElseThrow(()->new ApiException(404,"Cuenta no encontrada"));
        if(!c.clienteId.equals(cliente)) throw new ApiException(403,"La cuenta no pertenece al cliente");
        if(desde.isAfter(hasta)||hasta.isAfter(LocalDate.now())||desde.isBefore(hasta.minusDays(30)))
            throw new ApiException(400,"Rango inválido: máximo 31 días y no futuro");
        return movimientos.findByCuentaIdAndFechaContableBetweenOrderByFechaContableDesc(cuenta,desde,hasta,pageable);
    }
    private String huella(CrearTransferenciaCommand r) {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            agregar(digest,r.cuentaOrigen()); agregar(digest,r.bancoDestino()); agregar(digest,r.cuentaDestino());
            agregar(digest,r.tipoCuentaDestino()); agregar(digest,r.documentoBeneficiario());
            agregar(digest,r.nombreBeneficiario()); agregar(digest,Long.toString(r.monto()));
            return HexFormat.of().formatHex(digest.digest());
        } catch(Exception e) { throw new IllegalStateException("No se pudo calcular la huella de idempotencia",e); }
    }
    private static void agregar(MessageDigest digest,String value) {
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
