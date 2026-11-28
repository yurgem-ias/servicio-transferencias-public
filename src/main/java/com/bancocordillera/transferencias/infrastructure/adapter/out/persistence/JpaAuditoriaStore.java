package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.application.port.out.AuditoriaStore;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.UUID;

@Repository
class JpaAuditoriaStore implements AuditoriaStore {
    private final EntityManager entityManager;
    private final Clock clock;

    JpaAuditoriaStore(EntityManager entityManager,Clock clock) {
        this.entityManager=entityManager;
        this.clock=clock;
    }

    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public void registrar(Transferencia transferencia) {
        AuditoriaEntity event=new AuditoriaEntity();
        event.id=UUID.randomUUID().toString();
        event.transferenciaId=transferencia.id;
        event.referencia=transferencia.referencia;
        event.estado=transferencia.estado.name();
        event.fecha=clock.instant();
        event.conservarHasta=ZonedDateTime.now(clock).plusYears(5).toInstant();
        event.monto=transferencia.monto;
        event.gmf=transferencia.gmf;
        event.totalDebito=transferencia.totalDebito;
        event.codigoRechazo=transferencia.codigoRechazo;
        entityManager.persist(event);
    }
}
