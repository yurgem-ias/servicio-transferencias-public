package com.bancocordillera.transferencias.domain.policy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GmfPolicyTests {
    @Test
    void redondeaMedioPesoHaciaArriba() {
        assertEquals(4,GmfPolicy.calcular(1124,false,0));
        assertEquals(5,GmfPolicy.calcular(1125,false,0));
    }

    @Test
    void gravaSoloLaPorcionQueCruzaElTope() {
        assertEquals(0,GmfPolicy.calcular(1000,true,17_299_000));
        assertEquals(1,GmfPolicy.calcular(1125,true,17_299_000));
        assertEquals(4,GmfPolicy.calcular(1000,true,17_300_000));
    }
}
