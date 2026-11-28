package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.domain.model.Estado;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="transferencias", indexes={
        @Index(name="ix_transferencia_cuenta_fecha",columnList="cuentaOrigen,creadaEn"),
        @Index(name="ix_transferencia_fifo",columnList="cuentaOrigen,estado,creadaEn,id"),
        @Index(name="ix_transferencia_estado_reintento",columnList="estado,nextAttemptAt,creadaEn"),
        @Index(name="ix_transferencia_estado_lease",columnList="estado,nextAttemptAt,dispatchLeaseUntil,creadaEn")})
class TransferenciaEntity {
    @Id String id;
    @Column(nullable=false) String clienteId;
    @Column(nullable=false) String cuentaOrigen;
    @Column(nullable=false) String bancoDestino;
    @Convert(converter=EncryptedStringConverter.class)
    @Column(length=1024) String cuentaDestino;
    @Column(nullable=false) String tipoCuentaDestino;
    @Convert(converter=EncryptedStringConverter.class)
    @Column(length=1024) String documentoBeneficiario;
    @Convert(converter=EncryptedStringConverter.class)
    @Column(length=1024) String nombreBeneficiario;
    long monto, gmf, totalDebito;
    int achAttempts;
    String dispatchLeaseToken;
    @Enumerated(EnumType.STRING) Estado estado;
    String codigoRechazo;
    String periodoGmf;
    @Column(nullable=false,unique=true) String referencia;
    Instant creadaEn, actualizadaEn, nextAttemptAt, dispatchLeaseUntil;
    protected TransferenciaEntity() {}
}
