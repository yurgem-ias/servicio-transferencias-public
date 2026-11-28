package com.bancocordillera.transferencias.infrastructure.adapter.out.ach;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AchSimulatorHttpTests {
    @Test
    void maintenanceAndUncertainAcceptanceExposeHttpStatuses() throws Exception {
        MockMvc maintenance=mvc(new AchSimulator(new Store(),0,true,false));
        maintenance.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(order("MAINTHTTP")))
                .andExpect(status().isServiceUnavailable());
        Store store=new Store();
        MockMvc uncertain=mvc(new AchSimulator(store,0,false,true));
        uncertain.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(order("UNCERTAINHTTP")))
                .andExpect(status().isGatewayTimeout());
        uncertain.perform(get("/ordenes/UNCERTAINHTTP"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APLICADA"));
        uncertain.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(order("UNCERTAINHTTP")))
                .andExpect(status().isConflict());
    }

    @Test
    void rateLimitIncludesRetryAfterHeader() throws Exception {
        MockMvc simulator=mvc(new AchSimulator(new Store(),0,false,false));
        boolean limited=false;
        for(int i=0;i<150&&!limited;i++) {
            var result=simulator.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON)
                    .content(order("RATEHTTP"+i))).andReturn().getResponse();
            if(result.getStatus()==429) {
                assertEquals("1",result.getHeader("Retry-After"));
                limited=true;
            } else assertEquals(200,result.getStatus());
        }
        assertTrue(limited,"El simulador debe limitar ráfagas");
    }

    @Test
    void controlledReceivedScenarioCanEndInRejection() throws Exception {
        Store store=new Store();
        MockMvc simulator=mvc(new AchSimulator(store,0,false,false,2,EstadoAch.RECHAZADA));
        String received=order("RECEIVEDHTTP").replace("1234567890","1234560004");
        simulator.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(received))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECIBIDA"));
        simulator.perform(get("/ordenes/RECEIVEDHTTP"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECIBIDA"));
        simulator.perform(get("/ordenes/RECEIVEDHTTP"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"))
                .andExpect(jsonPath("$.codigoRechazo").value("R03"));
        assertEquals(EstadoAch.RECHAZADA,store.buscar("RECEIVEDHTTP").orElseThrow().estado());
    }

    private static MockMvc mvc(AchSimulator simulator) {
        return MockMvcBuilders.standaloneSetup(simulator).build();
    }

    private static String order(String reference) {
        return """
                {"referencia":"%s","bancoOrigen":"1099","cuentaOrigen":"C-1001",
                 "bancoDestino":"1007","cuentaDestino":"1234567890","tipoCuenta":"AHORROS",
                 "documentoBeneficiario":"12345678","valor":1000}
                """.formatted(reference);
    }

    private static class Store implements AchOrderStore {
        private final Map<String,AchGateway.Resultado> results=new HashMap<>();
        public Optional<AchGateway.Resultado> buscar(String reference) { return Optional.ofNullable(results.get(reference)); }
        public boolean existe(String reference) { return results.containsKey(reference); }
        public void guardar(String reference,AchGateway.Resultado result) { results.put(reference,result); }
    }
}
