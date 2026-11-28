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
import com.bancocordillera.transferencias.application.port.out.ReservaGmfStore;
import com.bancocordillera.transferencias.application.port.out.AuditoriaStore;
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
import java.time.Clock;

@Service
public class TransferenciaService implements TransferenciasUseCase {
    private static final Set<String> BANCOS=Set.of("1007","1013","1019","1051");
    private final CuentaStore cuentas;
    private final TransferenciaStore transferencias;
    private final MovimientoStore movimientos;
    private final IdempotenciaStore idempotencias;
    private final ReservaGmfStore reservas;
    private final Clock clock;
    private final org.springframework.transaction.support.TransactionOperations transactions;
    private final AuditoriaStore auditoria;
    public TransferenciaService(CuentaStore c, TransferenciaStore t, MovimientoStore m, IdempotenciaStore i,
                               ReservaGmfStore reservas, Clock clock,
                               org.springframework.transaction.support.TransactionOperations transactions,
                               AuditoriaStore auditoria) {
        cuentas=c; transferencias=t; movimientos=m; idempotencias=i;
        this.reservas=reservas; this.clock=clock;
        this.transactions=transactions;
        this.auditoria=auditoria;
    }
    public TransferenciaResult crear(String cliente, String clave, CrearTransferenciaCommand r) {
        validar(r);
        try {
            UUID uuid=UUID.fromString(clave);
            if (!uuid.toString().equalsIgnoreCase(clave)) throw new IllegalArgumentException();
            clave=uuid.toString();
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400,"Idempotency-Key debe ser UUID");
        }
        String huella=huella(r);
        String key=clave;
        idempotencias.preparar(key,cliente,huella);
        return java.util.Objects.requireNonNull(transactions.execute(status -> crearReservada(cliente,key,huella,r)));
    }
    private TransferenciaResult crearReservada(String cliente,String clave,String huella,CrearTransferenciaCommand r) {
        Idempotencia previa=idempotencias.reclamarBloqueada(clave,cliente,huella);
        if(!cliente.equals(previa.clienteId)) throw new ApiException(403,"Operación no autorizada");
        if(!previa.huella.equals(huella)) throw new ApiException(409,"Idempotency-Key ya usada con otro cuerpo");
        if(previa.transferenciaId!=null) return respuestaIdempotente(cliente,previa);
        Cuenta c=cuentas.buscarBloqueada(r.cuentaOrigen()).orElseThrow(()->new ApiException(404,"Cuenta no encontrada"));
        if(!c.clienteId.equals(cliente)) throw new ApiException(403,"La cuenta origen no pertenece al cliente");
        YearMonth mesActual=YearMonth.now(clock);
        if(!mesActual.equals(c.periodoGmf)) { c.periodoGmf=mesActual; c.acumuladoExentoMes=0; }
        long comprometido=Math.addExact(c.acumuladoExentoMes,reservas.montoPendiente(c.id));
        long gmf=GmfPolicy.calcular(r.monto(),c.exentaGmf,comprometido);
        long total=Math.addExact(r.monto(),gmf);
        if(c.saldoDisponible<total) throw new ApiException(422,"Saldo disponible insuficiente");
        c.reservar(total); cuentas.guardar(c);
        Transferencia t=new Transferencia();
        String random=UUID.randomUUID().toString().replace("-","").toUpperCase();
        t.id="T-"+random.substring(0,16);
        t.clienteId=cliente; t.cuentaOrigen=c.id; t.bancoDestino=r.bancoDestino(); t.cuentaDestino=r.cuentaDestino();
        t.tipoCuentaDestino=r.tipoCuentaDestino(); t.documentoBeneficiario=r.documentoBeneficiario();
        t.nombreBeneficiario=r.nombreBeneficiario(); t.monto=r.monto(); t.gmf=gmf; t.totalDebito=total;
        t.periodoGmf=mesActual;
        t.estado=Estado.PENDIENTE; t.referencia="T"+random.substring(0,19);
        t.creadaEn=clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Instant ultima=reservas.ultimaCreacion(c.id);
        if(ultima!=null && !t.creadaEn.isAfter(ultima)) t.creadaEn=ultima.plus(1,java.time.temporal.ChronoUnit.MICROS);
        t.actualizadaEn=t.creadaEn;
        Transferencia persistida=transferencias.guardar(t);
        previa.transferenciaId=persistida.id; previa.gmfInicial=gmf; previa.totalDebitoInicial=total;
        idempotencias.guardar(previa);
        auditoria.registrar(persistida);
        return TransferenciaResult.desde(persistida);
    }
    private TransferenciaResult respuestaIdempotente(String cliente,Idempotencia previa) {
        Transferencia existente=transferencias.findById(previa.transferenciaId).orElseThrow();
        if(!existente.clienteId.equals(cliente)) throw new ApiException(403,"Operación no autorizada");
        return new TransferenciaResult(existente.id,Estado.PENDIENTE.name(),existente.monto,
                previa.gmfInicial,previa.totalDebitoInicial,existente.bancoDestino,existente.cuentaDestino,
                null,existente.creadaEn,existente.creadaEn);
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
        if(desde.isAfter(hasta)||hasta.isAfter(LocalDate.now(clock))||desde.isBefore(hasta.minusDays(30)))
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
        } catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException("No se pudo calcular la huella de idempotencia",e); }
    }
    private static void validar(CrearTransferenciaCommand r) {
        if(r==null || r.cuentaOrigen()==null || r.cuentaOrigen().isBlank()
                || r.bancoDestino()==null || !BANCOS.contains(r.bancoDestino())
                || r.cuentaDestino()==null || !r.cuentaDestino().matches("[0-9]{6,20}")
                || !Set.of("AHORROS","CORRIENTE").contains(r.tipoCuentaDestino()==null?"":r.tipoCuentaDestino())
                || r.documentoBeneficiario()==null || r.documentoBeneficiario().isBlank() || r.documentoBeneficiario().length()>32
                || r.nombreBeneficiario()==null || r.nombreBeneficiario().isBlank() || r.nombreBeneficiario().length()>100
                || r.monto()<1000 || r.monto()>50_000_000)
            throw new ApiException(400,"Datos de transferencia inválidos");
    }
    private static void agregar(MessageDigest digest,String value) {
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
