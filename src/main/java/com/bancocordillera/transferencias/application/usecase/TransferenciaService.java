package com.bancocordillera.transferencias.application.usecase;

import com.bancocordillera.transferencias.application.ApiException;
import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.dto.PageResult;
import com.bancocordillera.transferencias.application.dto.MovimientoResult;
import com.bancocordillera.transferencias.application.dto.TransferenciaResult;
import com.bancocordillera.transferencias.application.port.in.TransferenciasUseCase;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.TipoMovimiento;
import com.bancocordillera.transferencias.domain.policy.GmfPolicy;
import com.bancocordillera.transferencias.domain.model.Cuenta;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import com.bancocordillera.transferencias.domain.model.MovimientoContable;
import com.bancocordillera.transferencias.domain.model.Idempotencia;
import com.bancocordillera.transferencias.application.port.out.CuentaStore;
import com.bancocordillera.transferencias.application.port.out.TransferenciaStore;
import com.bancocordillera.transferencias.application.port.out.MovimientoStore;
import com.bancocordillera.transferencias.application.port.out.IdempotenciaStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.time.YearMonth;

@Service
public class TransferenciaService implements TransferenciasUseCase {
    private static final Set<String> BANCOS=Set.of("1007","1013","1019","1051");
    private final CuentaStore cuentas;
    private final TransferenciaStore transferencias;
    private final MovimientoStore movimientos;
    private final IdempotenciaStore idempotencias;
    public TransferenciaService(CuentaStore c, TransferenciaStore t, MovimientoStore m, IdempotenciaStore i) {
        cuentas=c; transferencias=t; movimientos=m; idempotencias=i;
    }
    @Transactional
    public TransferenciaResult crear(String cliente, String clave, CrearTransferenciaCommand r) {
        String huella=huella(r);
        Idempotencia previa=idempotencias.findById(clave).orElse(null);
        if(previa!=null) {
            return TransferenciaResult.desde(respuestaIdempotente(cliente,huella,previa));
        }
        Cuenta c=cuentas.buscarBloqueada(r.cuentaOrigen()).orElseThrow(()->new ApiException(404,"Cuenta no encontrada"));
        previa=idempotencias.findById(clave).orElse(null);
        if(previa!=null) return TransferenciaResult.desde(respuestaIdempotente(cliente,huella,previa));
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
        return TransferenciaResult.desde(persistida);
    }
    private Transferencia respuestaIdempotente(String cliente,String huella,Idempotencia previa) {
        if(!previa.huella.equals(huella)) throw new ApiException(409,"Idempotency-Key ya usada con otro cuerpo");
        Transferencia existente=transferencias.findById(previa.transferenciaId).orElseThrow();
        if(!existente.clienteId.equals(cliente)) throw new ApiException(403,"Operación no autorizada");
        existente.estado=Estado.PENDIENTE;
        return existente;
    }
    @Transactional(readOnly=true,timeout=5)
    public TransferenciaResult obtener(String cliente,String id) {
        Transferencia t=transferencias.findById(id).orElseThrow(()->new ApiException(404,"Transferencia no encontrada"));
        if(!t.clienteId.equals(cliente)) throw new ApiException(403,"Transferencia no pertenece al cliente");
        return TransferenciaResult.desde(t);
    }
    @Transactional(readOnly=true,timeout=5)
    public PageResult<MovimientoResult> movimientos(String cliente,String cuenta,LocalDate desde,LocalDate hasta,PageQuery page) {
        Cuenta c=cuentas.findById(cuenta).orElseThrow(()->new ApiException(404,"Cuenta no encontrada"));
        if(!c.clienteId.equals(cliente)) throw new ApiException(403,"La cuenta no pertenece al cliente");
        if(desde.isAfter(hasta)||hasta.isAfter(LocalDate.now())||desde.isBefore(hasta.minusDays(30)))
            throw new ApiException(400,"Rango inválido: máximo 31 días y no futuro");
        var result=movimientos.buscarPorCuentaYRango(cuenta,desde,hasta,page);
        return new PageResult<>(result.content().stream().map(MovimientoResult::desde).toList(),
                result.page(),result.size(),result.totalElements());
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
