package com.bancocordillera.transferencias;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.application.port.out.TransferenciaStore;
import com.bancocordillera.transferencias.application.port.in.DespacharTransferenciasUseCase;
import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import com.bancocordillera.transferencias.application.usecase.TransferenciaService;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import com.bancocordillera.transferencias.infrastructure.adapter.out.ach.HttpAchGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "spring.datasource.url=jdbc:h2:mem:ach-http-tests;DB_CLOSE_DELAY=-1",
        "ach.dispatch.enabled=false","ach.simulator.latency-ms=0",
        "ach.simulator.received-polls=2"
})
class AchHttpIntegrationTests {
    @Autowired AchGateway gateway;
    @Autowired AchOrderStore orders;
    @Autowired DespacharTransferenciasUseCase dispatch;
    @Autowired TransferenciaService service;
    @Autowired TransferenciaStore transfers;

    @Test
    void actualHttpConsumerPersistsAndRecoversDuplicateOrders() {
        assertInstanceOf(HttpAchGateway.class,gateway);
        Transferencia t=order("HTTPINT001","1234567890");
        assertNull(gateway.consultar(t.referencia));
        assertEquals(EstadoAch.APLICADA,gateway.enviar(t).estado());
        assertEquals(EstadoAch.APLICADA,gateway.enviar(t).estado());
        assertEquals(EstadoAch.APLICADA,orders.buscar(t.referencia).orElseThrow().estado());
    }

    @Test
    void receivedEventuallyProgressesToPersistedTerminalState() {
        Transferencia t=order("HTTPINT002","1234560004");
        assertEquals(EstadoAch.RECIBIDA,gateway.enviar(t).estado());
        assertEquals(EstadoAch.RECIBIDA,gateway.consultar(t.referencia).estado());
        assertEquals(EstadoAch.APLICADA,gateway.consultar(t.referencia).estado());
        assertEquals(EstadoAch.APLICADA,orders.buscar(t.referencia).orElseThrow().estado());
        assertEquals(EstadoAch.APLICADA,gateway.consultar(t.referencia).estado());
    }

    @Test
    void providerReturnsExactRejectionCode() {
        Transferencia t=order("HTTPINT003","1234560003");
        assertEquals(new AchGateway.Resultado(EstadoAch.RECHAZADA,"R03"),gateway.enviar(t));
    }

    @Test
    void workerReconcilesReceivedOverHttpBeforeDrainingSameAccount() {
        var first=service.crear("CL-504",UUID.randomUUID().toString(),command("1234560004"));
        var second=service.crear("CL-504",UUID.randomUUID().toString(),command("1234567890"));
        dispatch.ejecutar();
        assertEquals(Estado.ENVIADA,transfers.findById(first.id()).orElseThrow().estado);
        assertEquals(Estado.PENDIENTE,transfers.findById(second.id()).orElseThrow().estado);

        makeDue(first.id());
        dispatch.ejecutar();
        assertEquals(Estado.ENVIADA,transfers.findById(first.id()).orElseThrow().estado);
        makeDue(first.id());
        dispatch.ejecutar();
        assertEquals(Estado.APLICADA,transfers.findById(first.id()).orElseThrow().estado);
        assertEquals(Estado.APLICADA,transfers.findById(second.id()).orElseThrow().estado);
    }

    private void makeDue(String id) {
        Transferencia t=transfers.findById(id).orElseThrow();
        t.nextAttemptAt=Instant.now().minusSeconds(1);
        transfers.guardar(t);
    }

    private static CrearTransferenciaCommand command(String destination) {
        return new CrearTransferenciaCommand("C-1004","1007",destination,
                "AHORROS","12345678","Beneficiario",1000);
    }

    private static Transferencia order(String reference,String destination) {
        Transferencia t=new Transferencia();
        t.referencia=reference; t.cuentaOrigen="C-1001"; t.bancoDestino="1007";
        t.cuentaDestino=destination; t.tipoCuentaDestino="AHORROS";
        t.documentoBeneficiario="12345678"; t.monto=1000;
        return t;
    }
}
