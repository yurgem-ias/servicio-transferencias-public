package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.domain.model.EstadoAch;
import jakarta.persistence.*;

@Entity
@Table(name="ach_ordenes")
class AchOrderEntity {
    @Id String referencia;
    @Enumerated(EnumType.STRING) EstadoAch estado;
    String codigoRechazo;
    protected AchOrderEntity() {}
}
