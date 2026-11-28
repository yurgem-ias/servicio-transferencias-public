package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name="auditoria_transferencias",indexes=@Index(name="ix_auditoria_transferencia_fecha",columnList="transferenciaId,fecha"))
class AuditoriaEntity {
    @Id String id;
    @Column(nullable=false,updatable=false) String transferenciaId;
    @Column(nullable=false,updatable=false) String referencia;
    @Column(nullable=false,updatable=false) String estado;
    @Column(nullable=false,updatable=false) Instant fecha;
    @Column(nullable=false,updatable=false) Instant conservarHasta;
    @Column(nullable=false,updatable=false) long monto,gmf,totalDebito;
    @Column(updatable=false) String codigoRechazo;
}
