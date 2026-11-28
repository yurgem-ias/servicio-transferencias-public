package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.application.port.out.*;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.application.dto.PageQuery;
import com.bancocordillera.transferencias.application.dto.PageResult;
import com.bancocordillera.transferencias.domain.model.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
    private final AuditoriaStore auditoria;
    @PersistenceContext
    private EntityManager entityManager;

    JpaTransferenciaStore(TransferenciaRepository repo,AuditoriaStore auditoria) {
        this.repo=repo; this.auditoria=auditoria;
    }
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
        var estados=java.util.List.of(primero,segundo);
        return entityManager.createQuery("""
                select t from TransferenciaEntity t
                where t.estado in :estados
                  and (t.nextAttemptAt is null or t.nextAttemptAt<=:ahora)
                  and (t.dispatchLeaseUntil is null or t.dispatchLeaseUntil<=:ahora)
                  and not exists (
                    select earlier.id from TransferenciaEntity earlier
                    where earlier.cuentaOrigen=t.cuentaOrigen
                      and earlier.estado in :estados
                      and (earlier.creadaEn<t.creadaEn
                           or (earlier.creadaEn=t.creadaEn and earlier.id<t.id))
                  )
                order by t.creadaEn asc, t.id asc
                """,TransferenciaEntity.class)
                .setParameter("estados",estados)
                .setParameter("ahora",ahora)
                .setMaxResults(limite)
                .getResultList().stream().map(JpaStores::domain).toList();
    }

    @Override
    @Transactional
    public Optional<Transferencia> reclamarParaDespacho(String id,java.time.Instant ahora,
                                                         java.time.Instant leaseHasta,String token) {
        int updated=entityManager.createQuery("""
                update TransferenciaEntity t
                set t.dispatchLeaseToken=:token,
                    t.dispatchLeaseUntil=:leaseHasta,t.actualizadaEn=:ahora
                where t.id=:id
                  and t.estado in :estados
                  and (t.nextAttemptAt is null or t.nextAttemptAt<=:ahora)
                  and (t.dispatchLeaseUntil is null or t.dispatchLeaseUntil<=:ahora)
                  and not exists (
                    select earlier.id from TransferenciaEntity earlier
                    where earlier.cuentaOrigen=t.cuentaOrigen
                      and earlier.estado in :estados
                      and (earlier.creadaEn<t.creadaEn
                           or (earlier.creadaEn=t.creadaEn and earlier.id<t.id))
                  )
                """)
                .setParameter("token",token)
                .setParameter("leaseHasta",leaseHasta)
                .setParameter("ahora",ahora)
                .setParameter("id",id)
                .setParameter("estados",java.util.List.of(Estado.PENDIENTE,Estado.ENVIADA))
                .executeUpdate();
        if(updated!=1) return Optional.empty();
        entityManager.flush();
        entityManager.clear();
        return repo.findById(id).map(JpaStores::domain);
    }

    @Override
    @Transactional
    public boolean confirmarEntrega(String id,String token,java.time.Instant cuando) {
        int updated=entityManager.createQuery("""
                update TransferenciaEntity t set t.estado=:enviada,t.actualizadaEn=:cuando
                where t.id=:id and t.dispatchLeaseToken=:token and t.estado=:pendiente
                """)
                .setParameter("enviada",Estado.ENVIADA).setParameter("pendiente",Estado.PENDIENTE)
                .setParameter("cuando",cuando).setParameter("id",id).setParameter("token",token)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
        if(updated==1) {
            auditoria.registrar(repo.findById(id).map(JpaStores::domain).orElseThrow());
            return true;
        }
        return entityManager.createQuery("""
                select count(t) from TransferenciaEntity t
                where t.id=:id and t.dispatchLeaseToken=:token and t.estado=:enviada
                """,Long.class)
                .setParameter("id",id).setParameter("token",token).setParameter("enviada",Estado.ENVIADA)
                .getSingleResult()==1;
    }

    @Override
    @Transactional
    public boolean guardarDespacho(Transferencia t,String token) {
        int updated=entityManager.createQuery("""
                update TransferenciaEntity t
                set t.achAttempts=:attempts,t.nextAttemptAt=:nextAttemptAt,
                    t.actualizadaEn=:actualizadaEn,t.dispatchLeaseToken=null,
                    t.dispatchLeaseUntil=null
                where t.id=:id and t.dispatchLeaseToken=:token and t.estado in :estados
                """)
                .setParameter("attempts",t.achAttempts)
                .setParameter("nextAttemptAt",t.nextAttemptAt)
                .setParameter("actualizadaEn",t.actualizadaEn)
                .setParameter("id",t.id)
                .setParameter("token",token)
                .setParameter("estados",java.util.List.of(Estado.PENDIENTE,Estado.ENVIADA))
                .executeUpdate();
        return updated==1;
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
    private final IdempotenciaClaim claim;
    JpaIdempotenciaStore(IdempotenciaRepository repo, IdempotenciaClaim claim) { this.repo=repo; this.claim=claim; }
    @Override public Optional<Idempotencia> findById(String id) { return repo.findById(id).map(JpaStores::domain); }
    @Override public void preparar(String clave, String cliente, String huella) {
        if (!repo.existsById(clave)) {
            try {
                claim.insertar(clave, cliente, huella);
            } catch (org.springframework.dao.DataIntegrityViolationException exception) {
                if (!repo.existsById(clave)) throw exception;
            }
        }
    }
    @Override public Idempotencia reclamarBloqueada(String clave, String cliente, String huella) {
        return repo.bloquear(clave).map(JpaStores::domain).orElseThrow();
    }
    @Override public Idempotencia guardar(Idempotencia i) {
        IdempotenciaEntity e=repo.bloquear(i.clave).orElseThrow();
        e.transferenciaId=i.transferenciaId; e.gmfInicial=i.gmfInicial; e.totalDebitoInicial=i.totalDebitoInicial;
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
        Idempotencia i=new Idempotencia(e.clave,e.huella,e.transferenciaId);
        i.clienteId=e.clienteId; i.gmfInicial=e.gmfInicial; i.totalDebitoInicial=e.totalDebitoInicial;
        return i;
    }
}
