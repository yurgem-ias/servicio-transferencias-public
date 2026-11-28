package com.bancocordillera.transferencias;

import com.bancocordillera.transferencias.application.usecase.TransferenciaService;
import com.bancocordillera.transferencias.application.dto.CrearTransferenciaCommand;
import com.bancocordillera.transferencias.application.ApiException;
import com.bancocordillera.transferencias.application.port.in.DespacharTransferenciasUseCase;
import com.bancocordillera.transferencias.domain.model.Estado;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import com.bancocordillera.transferencias.infrastructure.adapter.out.ach.AchSimulator;
import com.bancocordillera.transferencias.infrastructure.adapter.out.persistence.EncryptedStringConverter;
import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.application.port.out.AchOrderStore;
import com.bancocordillera.transferencias.application.port.out.MovimientoStore;
import com.bancocordillera.transferencias.domain.model.MovimientoContable;
import com.bancocordillera.transferencias.domain.model.TipoMovimiento;
import com.bancocordillera.transferencias.domain.policy.GmfPolicy;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.http.MediaType;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.UUID;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1","ach.dispatch.enabled=false","ach.simulator.latency-ms=0"})
@AutoConfigureMockMvc
class ServicioTransferenciasApplicationTests {

	@Autowired TransferenciaService service;
	@Autowired DespacharTransferenciasUseCase despacharTransferencias;
	@Autowired AchGateway ach;
	@Autowired MockMvc mockMvc;
	@Autowired MovimientoStore movimientoStore;
	@Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

	@Test
	void contextLoads() {
	}

	@Test
	void aplicaGmfYReservaExactaConRedondeoAlPeso() {
		var request = new CrearTransferenciaCommand("C-1001", "1007", "1234567890", "AHORROS", "12345678", "Beneficiario", 1001);
		var result = service.crear("CL-501", "1a9a1074-0cef-4fe6-8bc0-a8432e9c3d11", request);
		assertEquals(4, result.gmf());
		assertEquals(1005, result.totalDebito());
		assertEquals(Estado.PENDIENTE.name(), result.estado());
		despacharTransferencias.ejecutar();
		assertEquals(Estado.APLICADA.name(),service.obtener("CL-501",result.id()).estado());
	}

	@Test
	void mismaClaveYCuerpoDevuelveTransferenciaExistenteYCuerpoDistintoConflicta() {
		var request = new CrearTransferenciaCommand("C-1001", "1007", "1234567890", "AHORROS", "12345678", "Beneficiario", 1000);
		String key = "0b4a1f22-64ec-45a1-bfdc-542e6a988d91";
		var first = service.crear("CL-501", key, request);
		despacharTransferencias.ejecutar();
		var retry = service.crear("CL-501", key, request);
		assertEquals(first.id(), retry.id());
		assertEquals(Estado.PENDIENTE.name(),retry.estado());
		var changed = new CrearTransferenciaCommand("C-1001", "1007", "1234567890", "AHORROS", "12345678", "Beneficiario", 2000);
		assertEquals(409, assertThrows(ApiException.class, () -> service.crear("CL-501", key, changed)).status);
	}

	@Test
	void simuladorAchNoDuplicaOrdenYDevuelveMismoResultado() {
		var order = new Transferencia();
		order.referencia = "TTEST1";
		order.cuentaOrigen = "C-1001";
		order.bancoDestino = "1007";
		order.cuentaDestino = "1234567890";
		order.tipoCuentaDestino = "AHORROS";
		order.documentoBeneficiario = "12345678";
		order.monto = 1000;
		assertEquals(ach.enviar(order), ach.enviar(order));
	}

	@Test
	void contratoHttpAchAceptaConsultaYRechazaReferenciaDuplicada() throws Exception {
		String order = """
				{"referencia":"CONTRACT001","bancoOrigen":"1099","cuentaOrigen":"C-1001",
				"bancoDestino":"1007","cuentaDestino":"1234567890","tipoCuenta":"AHORROS",
				"documentoBeneficiario":"12345678","valor":1000}
				""";
		mockMvc.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(order))
				.andExpect(status().isOk()).andExpect(jsonPath("$.referencia").value("CONTRACT001"))
				.andExpect(jsonPath("$.estado").value("APLICADA"));
		mockMvc.perform(get("/ordenes/CONTRACT001"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APLICADA"));
		mockMvc.perform(post("/ordenes").contentType(MediaType.APPLICATION_JSON).content(order))
				.andExpect(status().isConflict());
	}

	@Test
	void timeoutTrasAceptacionSeRecuperaConsultandoLaReferencia() {
		var store=new InMemoryAchOrderStore();
		var simulator=new AchSimulator(store,0,false,true);
		var order=achOrder("UNCERTAIN1");
		assertThrows(AchGateway.AchUnavailableException.class,()->simulator.enviar(order));
		assertEquals(EstadoAch.APLICADA,simulator.consultar(order.referencia).estado());
	}

	@Test
	void simuladorExponeMantenimientoYLimiteDeTasa() {
		var store=new InMemoryAchOrderStore();
		assertThrows(AchGateway.AchUnavailableException.class,
				()->new AchSimulator(store,0,true,false).enviar(achOrder("MAINT001")));
		var simulator=new AchSimulator(store,0,false,false);
		for(int i=0;i<50;i++) assertNotNull(simulator.enviar(achOrder("RATE"+String.format("%04d",i))));
		assertThrows(AchGateway.AchUnavailableException.class,()->simulator.enviar(achOrder("RATE0050")));
	}

	@Test
	void apiHttpCreaConIdempotenciaYRespetaPropiedadDeCuenta() throws Exception {
		String key="e57fcb38-17b6-4d4e-9ea1-a7e692f42c51";
		String body="""
				{"cuentaOrigen":"C-1006","bancoDestino":"1007","cuentaDestino":"1234567890",
				"tipoCuentaDestino":"AHORROS","documentoBeneficiario":"12345678",
				"nombreBeneficiario":"Beneficiario API","monto":1000}
				""";
		var first=mockMvc.perform(post("/transferencias").header("X-Cliente-Id","CL-503")
				.header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andReturn().getResponse().getContentAsString();
		var retry=mockMvc.perform(post("/transferencias").header("X-Cliente-Id","CL-503")
				.header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertEquals(first,retry);
		String id=first.replaceAll(".*\"id\":\"([^\"]+)\".*","$1");
		mockMvc.perform(get("/transferencias/"+id).header("X-Cliente-Id","CL-501"))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/transferencias/"+id).header("X-Cliente-Id","CL-503"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.cuentaDestino").value("1234567890"));
	}

	@Test
	void exencionCubreSoloElSaldoRestanteDelTope() {
		assertEquals(400,GmfPolicy.calcular(1_500_000,true,15_900_000));
		assertEquals(0,GmfPolicy.calcular(1_000,true,17_299_000));
	}

	@Test
	void cifradoDeCampoNoPersisteTextoPlanoYPermiteLectura() {
		var converter = new EncryptedStringConverter();
		String secret = "1234567890123456";
		String stored = converter.convertToDatabaseColumn(secret);
		assertNotEquals(secret, stored);
		assertEquals(secret, converter.convertToEntityAttribute(stored));
	}

	@Test
	void rechazoAchLiberaReservaYConservaSaldoDisponible() {
        long disponible=jdbc.queryForObject("select saldo_disponible from cuentas where id='C-1004'",Long.class);
		var request = new CrearTransferenciaCommand("C-1004", "1007", "1234560001", "AHORROS", "12345678", "Beneficiario", 120_000);
		var created=service.crear("CL-504","6b39a9be-9f88-4427-90a0-4feced778d13",request);
		despacharTransferencias.ejecutar();
		assertEquals(Estado.RECHAZADA.name(),service.obtener("CL-504",created.id()).estado());
        assertEquals(disponible,jdbc.queryForObject("select saldo_disponible from cuentas where id='C-1004'",Long.class));
        assertEquals(0L,jdbc.queryForObject("select reservado from cuentas where id='C-1004'",Long.class));
        assertEquals("R01",service.obtener("CL-504",created.id()).codigoRechazo());
	}

	@Test
	void bloqueoPesimistaEvitaGastoDobleConSolicitudesSimultaneas() throws Exception {
		var request=new CrearTransferenciaCommand("C-1001","1007","1234567890","AHORROS","12345678","Beneficiario",2_000_000);
		var start=new CountDownLatch(1);
		var executor=Executors.newFixedThreadPool(2);
		try {
			Callable<Boolean> submit=()->{
				start.await();
				try {
					service.crear("CL-501",UUID.randomUUID().toString(),request);
					return true;
				} catch(ApiException e) {
					if(e.status==422) return false;
					throw e;
				}
			};
			var first=executor.submit(submit);
			var second=executor.submit(submit);
			start.countDown();
			assertEquals(1,(first.get(10,TimeUnit.SECONDS)?1:0)+(second.get(10,TimeUnit.SECONDS)?1:0));
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void consultaPaginadaTienePresupuestoMedido() throws Exception {
		LocalDate today=LocalDate.now();
        var fecha=today.atStartOfDay().atOffset(java.time.ZoneOffset.ofHours(-5));
        for(int batch=0;batch<60;batch++) {
            java.util.List<Object[]> rows=new ArrayList<>();
            for(int i=0;i<1000;i++) {
                int n=batch*1000+i;
                rows.add(new Object[]{"LOAD-"+n,"C-1005",fecha,"CREDITO_RECAUDO",1000,"LOAD-"+n});
            }
            jdbc.batchUpdate("insert into movimientos (id,cuenta_id,fecha_contable,tipo,valor,referencia) values (?,?,?,?,?,?)",rows);
        }
        long rows=jdbc.queryForObject("select count(*) from movimientos where cuenta_id=? and fecha_contable>=? and fecha_contable<?",
                Long.class,"C-1005",today.minusDays(30).atStartOfDay().atOffset(java.time.ZoneOffset.ofHours(-5)),
                today.plusDays(1).atStartOfDay().atOffset(java.time.ZoneOffset.ofHours(-5)));
		String uri="/cuentas/C-1005/movimientos?desde="+today.minusDays(30)+"&hasta="+today+"&page=0&size=100";
		for(int i=0;i<5;i++) mockMvc.perform(get(uri).header("X-Cliente-Id","CL-777")).andExpect(status().isOk());
		long[] elapsed=new long[30];
		for(int i=0;i<elapsed.length;i++) {
			long start=System.nanoTime();
			mockMvc.perform(get(uri).header("X-Cliente-Id","CL-777")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.movimientos.length()").value(100))
                    .andExpect(jsonPath("$.total").value(rows))
                    .andExpect(jsonPath("$.haySiguiente").value(true));
			elapsed[i]=(System.nanoTime()-start)/1_000_000;
		}
		Arrays.sort(elapsed);
		long p95=elapsed[(int)Math.ceil(elapsed.length*.95)-1];
        String motor;
        try(var connection=java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
            motor=connection.getMetaData().getDatabaseProductName();
        }
		System.out.println("PERF_LIGHT_GET_MOVIMIENTOS engine="+motor+" p95_ms="+p95+" page_size=100 rows="+rows);
		assertTrue(p95<800,"p95 "+motor+" supera 800ms: "+p95);
        String primera=mockMvc.perform(get(uri).header("X-Cliente-Id","CL-777"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String siguiente=mockMvc.perform(get(uri.replace("page=0","page=1")).header("X-Cliente-Id","CL-777"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.movimientos.length()").value(100))
                .andReturn().getResponse().getContentAsString();
        java.util.List<String> idsPrimera=com.jayway.jsonpath.JsonPath.read(primera,"$.movimientos[*].id");
        java.util.List<String> idsSiguiente=com.jayway.jsonpath.JsonPath.read(siguiente,"$.movimientos[*].id");
        assertEquals(100,new HashSet<>(idsPrimera).size());
        assertTrue(Collections.disjoint(idsPrimera,idsSiguiente));
        mockMvc.perform(get(uri.replace("size=100","size=500")).header("X-Cliente-Id","CL-777"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.movimientos.length()").value(500));
	}

    @Test
    void postTienePresupuestoLocalSinEsperarLaCompensacion() throws Exception {
        String body="""
                {"cuentaOrigen":"C-1006","bancoDestino":"1007","cuentaDestino":"1234567890",
                "tipoCuentaDestino":"AHORROS","documentoBeneficiario":"12345678",
                "nombreBeneficiario":"Beneficiario","monto":1000}
                """;
        long[] elapsed=new long[20];
        for(int i=0;i<elapsed.length;i++) {
            long start=System.nanoTime();
            mockMvc.perform(post("/transferencias").header("X-Cliente-Id","CL-503")
                    .header("Idempotency-Key",UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"));
            elapsed[i]=(System.nanoTime()-start)/1_000_000;
        }
        Arrays.sort(elapsed);
        long p95=elapsed[(int)Math.ceil(elapsed.length*.95)-1];
        System.out.println("PERF_LIGHT_POST_TRANSFERENCIAS p95_ms="+p95+" samples="+elapsed.length);
        assertTrue(p95<1500,"p95 POST local supera 1500ms: "+p95);
    }

    @Test
    void extractoRechazaRangosTamanoYAccesoAjeno() throws Exception {
        String base="/cuentas/C-1005/movimientos?desde=2026-11-01&hasta=2026-11-03";
        mockMvc.perform(get(base+"&size=501").header("X-Cliente-Id","CL-777")).andExpect(status().isBadRequest());
        mockMvc.perform(get(base+"&page=-1").header("X-Cliente-Id","CL-777")).andExpect(status().isBadRequest());
        mockMvc.perform(get(base).header("X-Cliente-Id","CL-501")).andExpect(status().isForbidden());
        mockMvc.perform(get("/cuentas/C-1005/movimientos?desde=2026-10-01&hasta=2026-11-03")
                .header("X-Cliente-Id","CL-777")).andExpect(status().isBadRequest());
    }

    @Test
    void validacionNoExponeDatosDelBeneficiario() throws Exception {
        String body="""
                {"cuentaOrigen":"C-1006","bancoDestino":"1007","cuentaDestino":"INVALID_PRIVATE_ACCOUNT",
                "tipoCuentaDestino":"AHORROS","documentoBeneficiario":"PRIVATE_DOCUMENT",
                "nombreBeneficiario":"PRIVATE_NAME","monto":1000}
                """;
        String error=mockMvc.perform(post("/transferencias").header("X-Cliente-Id","CL-503")
                .header("Idempotency-Key",UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertFalse(error.contains("PRIVATE_"));
    }

	private static Transferencia achOrder(String reference) {
		var t=new Transferencia(); t.referencia=reference; t.cuentaOrigen="C-1001"; t.bancoDestino="1007";
		t.cuentaDestino="1234567890"; t.tipoCuentaDestino="AHORROS"; t.documentoBeneficiario="12345678"; t.monto=1000;
		return t;
	}

	private static class InMemoryAchOrderStore implements AchOrderStore {
		private final Map<String,AchGateway.Resultado> results=new HashMap<>();
		public Optional<AchGateway.Resultado> buscar(String ref) { return Optional.ofNullable(results.get(ref)); }
		public boolean existe(String ref) { return results.containsKey(ref); }
		public void guardar(String ref,AchGateway.Resultado result) { results.put(ref,result); }
	}
}
