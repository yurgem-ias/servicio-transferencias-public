package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.application.port.out.*;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.dto.PageResult;
import com.bancocordillera.transferencias.domain.model.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.Optional;

@Repository
class JpaCuentaStore implements CuentaStore {
    private final CuentaRepository repo;
    JpaCuentaStore(CuentaRepository repo) { this.repo=repo; }
    @Override public Optional<Cuenta> buscarBloqueada(String id) { return repo.buscarBloqueada(id).map(JpaStores::domain); }
    @Override public Optional<Cuenta> findById(String id) { return repo.findById(id).map(JpaStores::domain); }
    @Override public Cuenta guardar(Cuenta c) {
        CuentaEntity e=repo.findById(c.id).orElseGet(()->new CuentaEntity());
        e.id=c.id; e.clienteId=c.clienteId; e.tipo=c.tipo; e.saldoContable=c.saldoContable;
        e.saldoDisponible=c.saldoDisponible; e.exentaGmf=c.exentaGmf; e.acumuladoExentoMes=c.acumuladoExentoMes;
        e.reservado=c.reservado; e.periodoGmf=c.periodoGmf==null?null:c.periodoGmf.toString();
        return JpaStores.domain(repo.save(e));
    }
}

@Repository
class JpaTransferenciaStore implements TransferenciaStore {
    private final TransferenciaRepository repo;
    JpaTransferenciaStore(TransferenciaRepository repo) { this.repo=repo; }
    @Override public Optional<Transferencia> findById(String id) { return repo.findById(id).map(JpaStores::domain); }
    @Override public Optional<Transferencia> buscarBloqueada(String id) { return repo.buscarBloqueada(id).map(JpaStores::domain); }
    @Override public Transferencia guardar(Transferencia t) {
        TransferenciaEntity e=new TransferenciaEntity();
        e.id=t.id; e.clienteId=t.clienteId; e.cuentaOrigen=t.cuentaOrigen; e.bancoDestino=t.bancoDestino;
        e.cuentaDestino=t.cuentaDestino; e.tipoCuentaDestino=t.tipoCuentaDestino;
        e.documentoBeneficiario=t.documentoBeneficiario; e.nombreBeneficiario=t.nombreBeneficiario;
        e.monto=t.monto; e.gmf=t.gmf; e.totalDebito=t.totalDebito; e.estado=t.estado;
        e.codigoRechazo=t.codigoRechazo; e.referencia=t.referencia; e.creadaEn=t.creadaEn; e.actualizadaEn=t.actualizadaEn;
        e.achAttempts=t.achAttempts; e.nextAttemptAt=t.nextAttemptAt;
        e.periodoGmf=t.periodoGmf==null?null:t.periodoGmf.toString();
        return JpaStores.domain(repo.save(e));
    }
    @Override public java.util.List<Transferencia> buscarPorEstados(Estado primero,Estado segundo,java.time.Instant ahora,int limite) {
        return repo.buscarDespachables(java.util.List.of(primero,segundo),ahora,PageRequest.of(0,limite)).stream().map(JpaStores::domain).toList();
    }
}

@Repository
class JpaMovimientoStore implements MovimientoStore {
    private final MovimientoRepository repo;
    JpaMovimientoStore(MovimientoRepository repo) { this.repo=repo; }
    @Override public MovimientoContable guardar(MovimientoContable m) {
        MovimientoEntity e=new MovimientoEntity();
        e.id=m.id; e.cuentaId=m.cuentaId; e.fechaContable=m.fechaContable; e.tipo=m.tipo; e.valor=m.valor; e.referencia=m.referencia;
        repo.save(e); return m;
    }
    @Override public PageResult<MovimientoContable> buscarPorCuentaYRango(String cuenta,LocalDate desde,LocalDate hasta,PageQuery page) {
        var inicio=desde.atStartOfDay().atOffset(java.time.ZoneOffset.ofHours(-5));
        var fin=hasta.plusDays(1).atStartOfDay().atOffset(java.time.ZoneOffset.ofHours(-5)).minusNanos(1);
        var result=repo.findByCuentaIdAndFechaContableBetweenOrderByFechaContableDescIdAsc(
                cuenta,inicio,fin,PageRequest.of(page.page(),page.size()));
        return new PageResult<>(result.getContent().stream().map(JpaStores::domain).toList(),
                page.page(),page.size(),result.getTotalElements());
    }
}

@Repository
class JpaIdempotenciaStore implements IdempotenciaStore {
    private final IdempotenciaRepository repo;
    JpaIdempotenciaStore(IdempotenciaRepository repo) { this.repo=repo; }
    @Override public Optional<Idempotencia> findById(String id) { return repo.findById(id).map(JpaStores::domain); }
    @Override public Idempotencia guardar(Idempotencia i) {
        IdempotenciaEntity e=new IdempotenciaEntity(); e.clave=i.clave; e.huella=i.huella; e.transferenciaId=i.transferenciaId;
        repo.save(e); return i;
    }
}

@Repository
class JpaAchOrderStore implements AchOrderStore {
    private final AchOrderRepository repo;
    JpaAchOrderStore(AchOrderRepository repo) { this.repo=repo; }
    @Override public Optional<com.bancocordillera.transferencias.application.port.out.AchGateway.Resultado> buscar(String ref) {
        return repo.findById(ref).map(e->new com.bancocordillera.transferencias.application.port.out.AchGateway.Resultado(e.estado,e.codigoRechazo));
    }
    @Override public boolean existe(String ref) { return repo.existsById(ref); }
    @Override public void guardar(String ref,com.bancocordillera.transferencias.application.port.out.AchGateway.Resultado r) {
        AchOrderEntity e=new AchOrderEntity(); e.referencia=ref; e.estado=r.estado(); e.codigoRechazo=r.codigoRechazo(); repo.save(e);
    }
}

final class JpaStores {
    private JpaStores() {}
    static Cuenta domain(CuentaEntity e) {
        Cuenta c=new Cuenta(e.id,e.clienteId,e.tipo,e.saldoContable,e.saldoDisponible,e.exentaGmf,e.acumuladoExentoMes);
        c.reservado=e.reservado; c.version=e.version;
        c.periodoGmf=e.periodoGmf==null?null:java.time.YearMonth.parse(e.periodoGmf); return c;
    }
    static Transferencia domain(TransferenciaEntity e) {
        Transferencia t=new Transferencia(); t.id=e.id; t.clienteId=e.clienteId; t.cuentaOrigen=e.cuentaOrigen;
        t.bancoDestino=e.bancoDestino; t.cuentaDestino=e.cuentaDestino; t.tipoCuentaDestino=e.tipoCuentaDestino;
        t.documentoBeneficiario=e.documentoBeneficiario; t.nombreBeneficiario=e.nombreBeneficiario;
        t.monto=e.monto; t.gmf=e.gmf; t.totalDebito=e.totalDebito; t.estado=e.estado;
        t.codigoRechazo=e.codigoRechazo; t.referencia=e.referencia; t.creadaEn=e.creadaEn; t.actualizadaEn=e.actualizadaEn;
        t.achAttempts=e.achAttempts; t.nextAttemptAt=e.nextAttemptAt;
        t.periodoGmf=e.periodoGmf==null?null:java.time.YearMonth.parse(e.periodoGmf);
        return t;
    }
    static MovimientoContable domain(MovimientoEntity e) {
        MovimientoContable m=new MovimientoContable(); m.id=e.id; m.cuentaId=e.cuentaId; m.fechaContable=e.fechaContable;
        m.tipo=e.tipo; m.valor=e.valor; m.referencia=e.referencia; return m;
    }
    static Idempotencia domain(IdempotenciaEntity e) {
        return new Idempotencia(e.clave,e.huella,e.transferenciaId);
    }
}
