package com.bancocordillera.transferencias;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
        "spring.datasource.url=jdbc:h2:mem:swagger-local;DB_CLOSE_DELAY=-1",
        "ach.dispatch.enabled=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class LocalSwaggerTests {
    @Autowired MockMvc mvc;

    @Test
    void perfilLocalPublicaUiYContratoConHeadersYEsquemas() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/transferencias'].post").exists())
                .andExpect(jsonPath("$.paths['/transferencias/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/cuentas/{id}/movimientos'].get").exists())
                .andExpect(jsonPath("$.paths['/ordenes']").doesNotExist())
                .andExpect(jsonPath("$.paths['/transferencias'].post.parameters[?(@.name=='X-Cliente-Id')]").isNotEmpty())
                .andExpect(jsonPath("$.paths['/transferencias'].post.parameters[?(@.name=='Idempotency-Key')]").isNotEmpty())
                .andExpect(jsonPath("$.components.schemas.Creada.properties.id").exists());
    }
}
