package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.domain.model.TipoMovimiento;
import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name="movimientos",indexes=@Index(name="ix_mov_cuenta_fecha",columnList="cuentaId,fechaContable,id"))
class MovimientoEntity {
    @Id String id;
    @Column(nullable=false) String cuentaId;
    @Column(nullable=false) OffsetDateTime fechaContable;
    @Enumerated(EnumType.STRING) TipoMovimiento tipo;
    long valor;
    @Column(nullable=false) String referencia;
    protected MovimientoEntity() {}
}
