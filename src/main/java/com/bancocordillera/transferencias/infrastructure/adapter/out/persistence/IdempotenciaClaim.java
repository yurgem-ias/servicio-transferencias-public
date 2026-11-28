package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
class IdempotenciaClaim {
    private final EntityManager entityManager;

    IdempotenciaClaim(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertar(String clave, String cliente, String huella) {
        IdempotenciaEntity entity = new IdempotenciaEntity();
        entity.clave = clave;
        entity.clienteId = cliente;
        entity.huella = huella;
        entityManager.persist(entity);
        entityManager.flush();
    }
}
