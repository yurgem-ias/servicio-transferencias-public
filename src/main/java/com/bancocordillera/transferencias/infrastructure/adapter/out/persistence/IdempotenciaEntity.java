package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import jakarta.persistence.*;

@Entity
@Table(name="idempotencias")
class IdempotenciaEntity {
    @Id String clave;
    @Column(nullable=false) String huella;
    @Column(nullable=false) String transferenciaId;
    protected IdempotenciaEntity() {}
}
