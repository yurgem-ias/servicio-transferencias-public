package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.TipoMovimiento;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
class SeedData {
    @Bean CommandLineRunner seed(CuentaRepository cuentas, MovimientoRepository movimientos, TransferenciaRepository transferencias,
                                org.springframework.transaction.PlatformTransactionManager manager,
                                com.bancocordillera.transferencias.application.port.out.AuditoriaStore auditoria) {
        return args -> {
            new TransactionTemplate(manager).executeWithoutResult(status -> {
            if(cuentas.count()>0) return;
            cuentas.save(new CuentaEntity("C-1001","CL-501","ahorros",3649000,3649000,false,0));
            cuentas.save(new CuentaEntity("C-1002","CL-502","ahorros",12800000,12800000,true,3200000));
            CuentaEntity c3=new CuentaEntity("C-1003","CL-503","ahorros",22000000,21500000,true,15900000); c3.reservado=500000; cuentas.save(c3);
            cuentas.save(new CuentaEntity("C-1004","CL-504","corriente",980000,980000,false,0));
            cuentas.save(new CuentaEntity("C-1005","CL-777","corriente empresarial",3415270000L,3415270000L,false,0));
            cuentas.save(new CuentaEntity("C-1006","CL-503","corriente",1004000,1004000,false,0));
            cuentas.findById("C-1002").ifPresent(c->{c.periodoGmf="2026-11";cuentas.save(c);});
            cuentas.findById("C-1003").ifPresent(c->{c.periodoGmf="2026-11";cuentas.save(c);});
            add(movimientos,"M-9001","C-1001","2026-11-02T09:14:00-05:00",TipoMovimiento.CREDITO_NOMINA,3900000,"NOM-2211");
            add(movimientos,"M-9002","C-1001","2026-11-02T18:40:12-05:00",TipoMovimiento.DEBITO_COMPRA,250000,"POS-77812");
            add(movimientos,"M-9003","C-1001","2026-11-02T18:40:12-05:00",TipoMovimiento.DEBITO_GMF,1000,"POS-77812");
            add(movimientos,"M-9004","C-1002","2026-11-01T10:02:51-05:00",TipoMovimiento.DEBITO_TRANSFERENCIA,3200000,"T-88001");
            add(movimientos,"M-9005","C-1003","2026-11-01T08:30:07-05:00",TipoMovimiento.DEBITO_TRANSFERENCIA,9000000,"T-87990");
            add(movimientos,"M-9006","C-1003","2026-11-02T16:12:33-05:00",TipoMovimiento.DEBITO_TRANSFERENCIA,6900000,"T-88077");
            add(movimientos,"M-9007","C-1004","2026-11-02T11:00:45-05:00",TipoMovimiento.DEBITO_TRANSFERENCIA,120000,"T-88050");
            add(movimientos,"M-9008","C-1004","2026-11-02T11:00:45-05:00",TipoMovimiento.DEBITO_GMF,480,"T-88050");
            add(movimientos,"M-9009","C-1005","2026-11-03T00:00:04-05:00",TipoMovimiento.CREDITO_RECAUDO,48500,"REC-5530001");
            add(movimientos,"M-9010","C-1005","2026-11-03T00:00:04-05:00",TipoMovimiento.CREDITO_RECAUDO,112300,"REC-5530002");
            add(movimientos,"M-9011","C-1005","2026-11-03T00:00:05-05:00",TipoMovimiento.CREDITO_RECAUDO,48500,"REC-5530003");
            add(movimientos,"M-9012","C-1005","2026-11-03T00:00:05-05:00",TipoMovimiento.CREDITO_RECAUDO,75000,"REC-5530004");
            add(movimientos,"M-9013","C-1006","2026-10-30T15:20:18-05:00",TipoMovimiento.CREDITO_TRANSFERENCIA,1004000,"T-87801");
            add(movimientos,"M-9014","C-1002","2026-10-31T23:50:02-05:00",TipoMovimiento.DEBITO_TRANSFERENCIA,2100000,"T-87950");
            TransferenciaEntity pending=new TransferenciaEntity();
            pending.id="T-88099"; pending.referencia="T88099"; pending.cuentaOrigen="C-1003"; pending.clienteId="CL-503";
            pending.bancoDestino="1007"; pending.cuentaDestino="0000000000"; pending.tipoCuentaDestino="AHORROS";
            pending.documentoBeneficiario="00000000"; pending.nombreBeneficiario="Pendiente semilla"; pending.monto=500000;
            pending.gmf=0; pending.totalDebito=500000; pending.estado=Estado.PENDIENTE;
            pending.periodoGmf=java.time.YearMonth.of(2026,11).toString();
            pending.creadaEn=Instant.parse("2026-11-02T18:00:00Z"); pending.actualizadaEn=pending.creadaEn;
            transferencias.save(pending);
            auditoria.registrar(JpaStores.domain(pending));
            });
        };
    }
    private static void add(MovimientoRepository repo,String id,String cuenta,String fecha,TipoMovimiento tipo,long valor,String ref) {
        MovimientoEntity m=new MovimientoEntity(); m.id=id; m.cuentaId=cuenta; m.fechaContable=OffsetDateTime.parse(fecha);
        m.tipo=tipo; m.valor=valor; m.referencia=ref; repo.save(m);
    }
}
