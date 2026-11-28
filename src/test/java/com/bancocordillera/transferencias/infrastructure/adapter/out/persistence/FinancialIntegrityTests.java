package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import com.bancocordillera.transferencias.application.ApiException;
import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import com.bancocordillera.transferencias.application.dto.TransferenciaResult;
import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.usecase.LiquidacionTransferencia;
import com.bancocordillera.transferencias.application.usecase.TransferenciaService;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:financial;DB_CLOSE_DELAY=-1",
        "spring.datasource.hikari.maximum-pool-size=2",
        "ach.dispatch.enabled=false", "ach.simulator.latency-ms=0"})
@Import(FinancialIntegrityTests.TimeConfig.class)
class FinancialIntegrityTests {
    @Autowired TransferenciaService service;
    @Autowired LiquidacionTransferencia liquidacion;
    @Autowired CuentaRepository cuentas;
    @Autowired TransferenciaRepository transferencias;
    @Autowired MovimientoRepository movimientos;
    @Autowired IdempotenciaRepository idempotencias;
    @Autowired MutableClock clock;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("delete from auditoria_transferencias");
        idempotencias.deleteAll();
        movimientos.deleteAll();
        transferencias.deleteAll();
        cuentas.deleteAll();
        clock.instant.set(Instant.parse("2026-11-27T12:00:00Z"));
        CuentaEntity cuenta=new CuentaEntity("C-TEST","CL-TEST","ahorros",50_000_000,50_000_000,true,15_900_000);
        cuenta.periodoGmf="2026-11";
        cuentas.save(cuenta);
    }

    @Test
    void pendientesNoReutilizanExencionYLiquidacionEsIdempotente() {
        var first=crear("C-TEST",1_000_000);
        var second=crear("C-TEST",1_000_000);
        assertEquals(0,first.gmf());
        assertEquals(2400,second.gmf());
        assertThrows(IllegalStateException.class,()->aplicar(second.id()));
        aplicar(first.id());
        aplicar(second.id());
        aplicar(second.id());
        CuentaEntity cuenta=cuentas.findById("C-TEST").orElseThrow();
        assertEquals(17_900_000,cuenta.acumuladoExentoMes);
        assertEquals(47_997_600,cuenta.saldoDisponible);
        assertEquals(cuenta.saldoContable,cuenta.saldoDisponible);
        assertEquals(0,cuenta.reservado);
        assertEquals(3,movimientos.count());
        assertEquals(4L,jdbc.queryForObject("select count(*) from auditoria_transferencias",Long.class));
        assertEquals(0L,jdbc.queryForObject("select count(*) from auditoria_transferencias where conservar_hasta<DATEADD('YEAR',5,fecha)",Long.class));
        var transferencia=transferencias.findById(second.id()).orElseThrow();
        assertTrue(movimientos.findAll().stream().anyMatch(m->m.valor==2400 && m.referencia.equals(transferencia.referencia)));
    }

    @Test
    void rechazoReintegraCuotaYExcesoReservadoSinCambiarRespuestaOriginal() {
        var first=crear("C-TEST",1_000_000);
        String key=UUID.randomUUID().toString();
        var command=comando("C-TEST",1_000_000);
        var second=service.crear("CL-TEST",key,command);
        liquidacion.aplicar(first.id(),new AchGateway.Resultado(EstadoAch.RECHAZADA,"R01"));
        aplicar(second.id());
        assertEquals(0,service.obtener("CL-TEST",second.id()).gmf());
        assertEquals(second,service.crear("CL-TEST",key,command));
        assertEquals(49_000_000,cuentas.findById("C-TEST").orElseThrow().saldoDisponible);
        assertEquals(1,movimientos.count());
        assertEquals("R01",service.obtener("CL-TEST",first.id()).codigoRechazo());
    }

    @Test
    void cambioDeMesUsaFechaDeAplicacionYDevuelveExceso() {
        CuentaEntity cuenta=cuentas.findById("C-TEST").orElseThrow();
        cuenta.acumuladoExentoMes=17_300_000;
        cuentas.save(cuenta);
        var transferencia=crear("C-TEST",1_000_000);
        assertEquals(4000,transferencia.gmf());
        clock.instant.set(Instant.parse("2026-12-01T05:00:00Z"));
        aplicar(transferencia.id());
        cuenta=cuentas.findById("C-TEST").orElseThrow();
        assertEquals("2026-12",cuenta.periodoGmf);
        assertEquals(1_000_000,cuenta.acumuladoExentoMes);
        assertEquals(49_000_000,cuenta.saldoDisponible);
        assertEquals(0,service.obtener("CL-TEST",transferencia.id()).gmf());
    }

    @Test
    void claveConcurrenteIdenticaSoloReservaUnaVez() throws Exception {
        String key=UUID.randomUUID().toString();
        var executor=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            var first=executor.submit(()->{start.await();return service.crear("CL-TEST",key,comando("C-TEST",1000));});
            var second=executor.submit(()->{start.await();return service.crear("CL-TEST",key,comando("C-TEST",1000));});
            start.countDown();
            assertEquals(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS));
            assertEquals(1,transferencias.count());
            assertEquals(1000,cuentas.findById("C-TEST").orElseThrow().reservado);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void claveConcurrenteEntreCuentasNoSobrescribeAsociacion() throws Exception {
        cuentas.save(new CuentaEntity("C-OTHER","CL-TEST","corriente",100_000,100_000,false,0));
        String key=UUID.randomUUID().toString();
        var executor=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        try {
            var first=executor.submit(()->{start.await();return crearConConflicto(key,"C-TEST");});
            var second=executor.submit(()->{start.await();return crearConConflicto(key,"C-OTHER");});
            start.countDown();
            assertEquals(1,first.get(10,TimeUnit.SECONDS)+second.get(10,TimeUnit.SECONDS));
            assertEquals(1,transferencias.count());
            assertNotNull(idempotencias.findById(key).orElseThrow().transferenciaId);
        } finally {
            executor.shutdownNow();
        }
    }
        @Test
        void preparacionDeClavesNoAgotaPoolConTransaccionesAnidadas() throws Exception {
            var executor=Executors.newFixedThreadPool(8);
            CountDownLatch start=new CountDownLatch(1);
            try {
                java.util.List<java.util.concurrent.Future<TransferenciaResult>> requests=new java.util.ArrayList<>();
                for(int i=0;i<8;i++) requests.add(executor.submit(()->{
                    start.await();
                    return crear("C-TEST",1000);
                }));
                start.countDown();
                for(var request:requests) assertNotNull(request.get(15,TimeUnit.SECONDS));
                assertEquals(8,transferencias.count());
                assertEquals(8000,cuentas.findById("C-TEST").orElseThrow().reservado);
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        void falloDeReservaSePuedeReintentarSinCrearTransferenciaHuerfana() {
            String key=UUID.randomUUID().toString();
            var command=comando("C-TEST",50_000_000);
            assertEquals(422,assertThrows(ApiException.class,()->service.crear("CL-TEST",key,command)).status);
            assertEquals(0,transferencias.count());
            assertEquals(0,cuentas.findById("C-TEST").orElseThrow().reservado);
            CuentaEntity cuenta=cuentas.findById("C-TEST").orElseThrow();
            cuenta.saldoDisponible=60_000_000;
            cuenta.saldoContable=60_000_000;
            cuentas.save(cuenta);
            assertNotNull(service.crear("CL-TEST",key,command).id());
            assertEquals(1,transferencias.count());
        }

        @Test
        void todosLosCamposSensiblesSePersistenCifradosInclusoUnicode() {
            String nombre="\u00e9".repeat(100);
            var command=new CrearTransferenciaCommand("C-TEST","1007","1234567890","AHORROS","12345678",nombre,1000);
            var result=service.crear("CL-TEST",UUID.randomUUID().toString(),command);
            var stored=jdbc.queryForMap("select cuenta_destino,documento_beneficiario,nombre_beneficiario from transferencias where id=?",result.id());
            assertNotEquals(command.cuentaDestino(),stored.get("CUENTA_DESTINO"));
            assertNotEquals(command.documentoBeneficiario(),stored.get("DOCUMENTO_BENEFICIARIO"));
            assertNotEquals(nombre,stored.get("NOMBRE_BENEFICIARIO"));
            assertEquals(nombre,transferencias.findById(result.id()).orElseThrow().nombreBeneficiario);
        }

    private int crearConConflicto(String key,String cuenta) {
        try {
            service.crear("CL-TEST",key,comando(cuenta,1000));
            return 1;
        } catch(ApiException exception) {
            assertEquals(409,exception.status);
            return 0;
        }
    }

    private TransferenciaResult crear(String cuenta,long monto) {
        return service.crear("CL-TEST",UUID.randomUUID().toString(),comando(cuenta,monto));
    }

    private static CrearTransferenciaCommand comando(String cuenta,long monto) {
        return new CrearTransferenciaCommand(cuenta,"1007","1234567890","AHORROS","12345678","Beneficiario",monto);
    }

    private void aplicar(String id) {
        liquidacion.aplicar(id,new AchGateway.Resultado(EstadoAch.APLICADA,null));
    }

    @TestConfiguration
    static class TimeConfig {
        @Bean @Primary MutableClock mutableClock() { return new MutableClock(); }
    }

    static class MutableClock extends Clock {
        final AtomicReference<Instant> instant=new AtomicReference<>(Instant.parse("2026-11-27T12:00:00Z"));
        @Override public ZoneId getZone() { return ZoneId.of("America/Bogota"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(),zone); }
        @Override public Instant instant() { return instant.get(); }
    }
}
