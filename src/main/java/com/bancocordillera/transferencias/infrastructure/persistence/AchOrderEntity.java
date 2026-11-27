package com.bancocordillera.transferencias.infrastructure.persistence;

import com.bancocordillera.transferencias.domain.EstadoAch;
import jakarta.persistence.*;

@Entity
@Table(name="ach_ordenes")
class AchOrderEntity {
    @Id String referencia;
    @Enumerated(EnumType.STRING) EstadoAch estado;
    String codigoRechazo;
    protected AchOrderEntity() {}
}
