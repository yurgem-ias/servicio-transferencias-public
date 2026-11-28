package com.bancocordillera.transferencias.infrastructure.adapter.out.ach;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class HttpAchGatewayTests {
    private HttpServer server;
    private ExecutorService executor;
    private HttpAchGateway gateway;

    @BeforeEach
    void start() throws IOException {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        executor=Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.start();
        gateway=new HttpAchGateway(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),
                Duration.ofMillis(300));
    }

    @AfterEach
    void stop() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void postsContractJsonAndRecoversDuplicateByGet() {
        AtomicReference<String> body=new AtomicReference<>();
        AtomicInteger posts=new AtomicInteger();
        server.createContext("/ordenes",exchange->{
            if(exchange.getRequestMethod().equals("POST")) {
                body.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                posts.incrementAndGet();
                reply(exchange,409,"");
            } else reply(exchange,200,response("APLICADA",null));
        });
        assertEquals(EstadoAch.APLICADA,gateway.enviar(order()).estado());
        assertEquals(1,posts.get());
        assertTrue(body.get().contains("\"bancoOrigen\":\"1099\""));
        assertTrue(body.get().contains("\"valor\":1000"));
        assertTrue(body.get().contains("\"tipoCuenta\":\"AHORROS\""));
    }

    @Test
    void rateLimitMaintenanceAndUnresolvedConflictAreTyped() {
        AtomicInteger status=new AtomicInteger(429);
        server.createContext("/ordenes",exchange->{
            exchange.getResponseHeaders().set("Retry-After","7");
            int code=exchange.getRequestMethod().equals("GET")&&status.get()==409?404:status.get();
            reply(exchange,code,"");
        });
        assertEquals(7,assertThrows(AchGateway.AchRateLimitedException.class,
                ()->gateway.enviar(order())).retryAfterSeconds());
        status.set(503);
        assertThrows(AchGateway.AchServiceUnavailableException.class,()->gateway.consultar("HTTP001"));
        status.set(409);
        assertThrows(AchGateway.AchConflictException.class,()->gateway.enviar(order()));
    }

    @Test
    void timeoutAfterAcceptIsRecoveredByReferenceWithoutAnotherPost() {
        AtomicInteger posts=new AtomicInteger();
        server.createContext("/ordenes",exchange->{
            if(exchange.getRequestMethod().equals("POST")) {
                posts.incrementAndGet();
                try { Thread.sleep(700); }
                catch(InterruptedException exception) { Thread.currentThread().interrupt(); }
            }
            try { reply(exchange,200,response("APLICADA",null)); }
            catch(IOException disconnected) { exchange.close(); }
        });
        assertThrows(AchGateway.AchTimeoutException.class,()->gateway.enviar(order()));
        assertEquals(EstadoAch.APLICADA,gateway.consultar("HTTP001").estado());
        assertEquals(1,posts.get());
    }

    @Test
    void validatesReferenceStateAndRejectionCode() {
        AtomicReference<String> body=new AtomicReference<>(response("RECHAZADA","R02"));
        server.createContext("/ordenes",exchange->reply(exchange,200,body.get()));
        assertEquals("R02",gateway.consultar("HTTP001").codigoRechazo());
        body.set(response("UNKNOWN",null));
        assertThrows(AchGateway.AchProtocolException.class,()->gateway.consultar("HTTP001"));
        body.set("{\"referencia\":\"OTHER\",\"estado\":\"APLICADA\"}");
        assertThrows(AchGateway.AchProtocolException.class,()->gateway.consultar("HTTP001"));
        body.set("not-json");
        assertThrows(AchGateway.AchProtocolException.class,()->gateway.consultar("HTTP001"));
    }

    private static String response(String state,String code) {
        return "{\"referencia\":\"HTTP001\",\"estado\":\""+state+
                "\",\"codigoRechazo\":"+(code==null?"null":"\""+code+"\"")+"}";
    }

    private static void reply(HttpExchange exchange,int status,String body) throws IOException {
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type","application/json");
        exchange.sendResponseHeaders(status,bytes.length==0?-1:bytes.length);
        if(bytes.length>0) exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static Transferencia order() {
        Transferencia t=new Transferencia();
        t.referencia="HTTP001"; t.cuentaOrigen="C-1001"; t.bancoDestino="1007";
        t.cuentaDestino="1234567890"; t.tipoCuentaDestino="AHORROS";
        t.documentoBeneficiario="12345678"; t.monto=1000;
        return t;
    }
}
