package com.bancocordillera.transferencias;

import com.bancocordillera.transferencias.application.port.out.TransferenciaStore;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ach-dispatch-tests;DB_CLOSE_DELAY=-1",
        "ach.dispatch.enabled=false",
        "ach.simulator.latency-ms=0"
})
class AchDispatchConcurrencyTests {
    @Autowired
    private TransferenciaStore store;

    @Test
    void onlyOneConcurrentWorkerCanClaimATransfer() throws Exception {
        Transferencia transferencia=crearTransferencia("CLAIM");
        CountDownLatch start=new CountDownLatch(1);
        var executor=Executors.newFixedThreadPool(2);
        try {
            var first=executor.submit(()->reclamar(start,transferencia.id,"worker-a"));
            var second=executor.submit(()->reclamar(start,transferencia.id,"worker-b"));
            start.countDown();
            assertEquals(1,(first.get(10,TimeUnit.SECONDS)?1:0)+(second.get(10,TimeUnit.SECONDS)?1:0));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void claimEnforcesPerAccountFifoUntilEarlierTransferIsTerminal() {
        Instant created=Instant.now().minusSeconds(10);
        String account="C-FIFO-"+UUID.randomUUID();
        Transferencia earlier=crearTransferencia("FIFO-A",created,account);
        Transferencia later=crearTransferencia("FIFO-B",created.plusSeconds(1),account);

        assertTrue(store.reclamarParaDespacho(later.id,Instant.now(),
                Instant.now().plusSeconds(30),"later-worker").isEmpty());
        var candidates=store.buscarPorEstados(Estado.PENDIENTE,Estado.ENVIADA,Instant.now(),100);
        assertTrue(candidates.stream().anyMatch(t->t.id.equals(earlier.id)));
        assertFalse(candidates.stream().anyMatch(t->t.id.equals(later.id)));

        assertTrue(store.reclamarParaDespacho(earlier.id,Instant.now(),
                Instant.now().plusSeconds(30),"earlier-worker").isPresent());
        assertTrue(store.reclamarParaDespacho(later.id,Instant.now(),
                Instant.now().plusSeconds(30),"later-worker").isEmpty());

        earlier.estado=Estado.APLICADA;
        store.guardar(earlier);
        assertTrue(store.reclamarParaDespacho(later.id,Instant.now(),
                Instant.now().plusSeconds(30),"later-worker").isPresent());
    }

    @Test
    void staleRetrySaveCannotOverwriteTerminalState() {
        Transferencia creada=crearTransferencia("STALE");
        Transferencia claimed=store.reclamarParaDespacho(creada.id,Instant.now(),
                Instant.now().plusSeconds(30),"dispatch-owner").orElseThrow();

        claimed.estado=Estado.RECHAZADA;
        claimed.codigoRechazo="R01";
        store.guardar(claimed);

        claimed.estado=Estado.ENVIADA;
        claimed.achAttempts++;
        claimed.actualizadaEn=Instant.now();
        claimed.nextAttemptAt=Instant.now().plusSeconds(10);
        assertFalse(store.guardarDespacho(claimed,"dispatch-owner"));
        assertEquals(Estado.RECHAZADA,store.findById(creada.id).orElseThrow().estado);
    }

    @Test
    void leaseDoesNotMarkDeliveryUntilAcceptedResultIsConfirmed() {
        Transferencia creada=crearTransferencia("DELIVERY");
        Transferencia claimed=store.reclamarParaDespacho(creada.id,Instant.now(),
                Instant.now().plusSeconds(30),"delivery-owner").orElseThrow();
        assertEquals(Estado.PENDIENTE,claimed.estado);
        assertEquals(Estado.PENDIENTE,store.findById(creada.id).orElseThrow().estado);
        assertFalse(store.confirmarEntrega(creada.id,"wrong-owner",Instant.now()));
        assertTrue(store.confirmarEntrega(creada.id,"delivery-owner",Instant.now()));
        assertEquals(Estado.ENVIADA,store.findById(creada.id).orElseThrow().estado);
    }

    @Test
    void expiredLeaseCanBeReclaimedAndOldOwnerCannotSave() throws InterruptedException {
        Transferencia creada=crearTransferencia("LEASE");
        Instant firstClaim=Instant.now();
        Transferencia oldOwner=store.reclamarParaDespacho(creada.id,firstClaim,
                firstClaim.plusMillis(1),"old-owner").orElseThrow();
        Thread.sleep(10);

        Instant secondClaim=Instant.now();
        Transferencia newOwner=store.reclamarParaDespacho(creada.id,secondClaim,
                secondClaim.plusSeconds(30),"new-owner").orElseThrow();
        oldOwner.achAttempts=1;
        oldOwner.actualizadaEn=Instant.now();
        oldOwner.nextAttemptAt=Instant.now().plusSeconds(10);
        assertFalse(store.guardarDespacho(oldOwner,"old-owner"));

        newOwner.achAttempts=2;
        newOwner.actualizadaEn=Instant.now();
        newOwner.nextAttemptAt=Instant.now().plusSeconds(5);
        assertTrue(store.guardarDespacho(newOwner,"new-owner"));
        assertEquals(2,store.findById(creada.id).orElseThrow().achAttempts);
    }

    private boolean reclamar(CountDownLatch start,String id,String token) throws Exception {
        assertTrue(start.await(5,TimeUnit.SECONDS));
        Instant now=Instant.now();
        return store.reclamarParaDespacho(id,now,now.plusSeconds(30),token).isPresent();
    }

    private Transferencia crearTransferencia(String suffix) {
        return crearTransferencia(suffix,Instant.now(),"C-DISPATCH-"+UUID.randomUUID());
    }

    private Transferencia crearTransferencia(String suffix,Instant createdAt) {
        return crearTransferencia(suffix,createdAt,"C-DISPATCH-"+UUID.randomUUID());
    }

    private Transferencia crearTransferencia(String suffix,Instant createdAt,String account) {
        String unique=UUID.randomUUID().toString().replace("-","").toUpperCase();
        Transferencia transferencia=new Transferencia();
        transferencia.id="dispatch-"+unique;
        transferencia.clienteId="dispatch-test";
        transferencia.cuentaOrigen=account;
        transferencia.bancoDestino="1007";
        transferencia.cuentaDestino="1234567890";
        transferencia.tipoCuentaDestino="AHORROS";
        transferencia.documentoBeneficiario="12345678";
        transferencia.nombreBeneficiario="Prueba";
        transferencia.monto=1_000;
        transferencia.totalDebito=1_004;
        transferencia.estado=Estado.PENDIENTE;
        transferencia.referencia=("D"+suffix+unique).substring(0,20);
        transferencia.creadaEn=createdAt;
        transferencia.actualizadaEn=createdAt;
        store.guardar(transferencia);
        return transferencia;
    }
}
