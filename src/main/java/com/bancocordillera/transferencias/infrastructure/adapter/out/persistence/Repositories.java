package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;

interface CuentaRepository extends JpaRepository<CuentaEntity,String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CuentaEntity c where c.id=:id")
    Optional<CuentaEntity> buscarBloqueada(@Param("id") String id);
}
interface TransferenciaRepository extends JpaRepository<TransferenciaEntity,String> {
    @Query("select max(t.creadaEn) from TransferenciaEntity t where t.cuentaOrigen=:cuenta")
    java.time.Instant ultimaCreacion(@Param("cuenta") String cuenta);
    @Query("select coalesce(sum(t.monto),0) from TransferenciaEntity t where t.cuentaOrigen=:cuenta and t.estado in (com.bancocordillera.transferencias.domain.model.Estado.PENDIENTE,com.bancocordillera.transferencias.domain.model.Estado.ENVIADA)")
    long montoPendiente(@Param("cuenta") String cuenta);
    @Query("select count(t) from TransferenciaEntity t where t.cuentaOrigen=:cuenta and t.estado in (com.bancocordillera.transferencias.domain.model.Estado.PENDIENTE,com.bancocordillera.transferencias.domain.model.Estado.ENVIADA) and (t.creadaEn<:fecha or (t.creadaEn=:fecha and t.id<:id))")
    long anterioresPendientes(@Param("cuenta") String cuenta, @Param("fecha") java.time.Instant fecha, @Param("id") String id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from TransferenciaEntity t where t.id=:id")
    java.util.Optional<TransferenciaEntity> buscarBloqueada(@org.springframework.data.repository.query.Param("id") String id);
    @org.springframework.data.jpa.repository.Query("select t from TransferenciaEntity t where t.estado in :estados and (t.nextAttemptAt is null or t.nextAttemptAt<=:ahora) order by t.creadaEn asc")
    java.util.List<TransferenciaEntity> buscarDespachables(@org.springframework.data.repository.query.Param("estados") java.util.Collection<com.bancocordillera.transferencias.domain.model.Estado> estados, @org.springframework.data.repository.query.Param("ahora") java.time.Instant ahora, org.springframework.data.domain.Pageable pageable);
}
interface MovimientoRepository extends JpaRepository<MovimientoEntity,String> {
    Page<MovimientoEntity> findByCuentaIdAndFechaContableBetweenOrderByFechaContableDescIdAsc(String cuentaId, java.time.OffsetDateTime desde, java.time.OffsetDateTime hasta, Pageable pageable);
}
interface IdempotenciaRepository extends JpaRepository<IdempotenciaEntity,String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from IdempotenciaEntity i where i.clave=:clave")
    Optional<IdempotenciaEntity> bloquear(@Param("clave") String clave);
}
interface AchOrderRepository extends JpaRepository<AchOrderEntity,String> {}
