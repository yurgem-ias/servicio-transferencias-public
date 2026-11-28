package com.bancocordillera.transferencias.infrastructure.adapter.out.ach;

import com.bancocordillera.transferencias.application.port.out.AchGateway;
import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

@Component
public class HttpAchGateway implements AchGateway {
    private record Orden(String referencia,String bancoOrigen,String cuentaOrigen,String bancoDestino,
                         String cuentaDestino,String tipoCuenta,String documentoBeneficiario,long valor) {}
    private record Respuesta(String referencia,String estado,String codigoRechazo) {}
    private final HttpClient client;
    private final Duration timeout;
    private final Supplier<URI> baseUrl;
    private final JsonMapper json=JsonMapper.builder().build();

    @Autowired
    public HttpAchGateway(Environment environment) {
        this(()->URI.create(environment.getProperty("ach.client.base-url",
                        environment.getProperty("ACH_CLIENT_BASE_URL",
                                "http://localhost:"+environment.getProperty("local.server.port",
                                        environment.getProperty("server.port","8080"))))),
                Duration.ofMillis(environment.getProperty("ach.client.timeout-ms",Long.class,
                        environment.getProperty("ACH_CLIENT_TIMEOUT_MS",Long.class,3000L))));
    }

    public HttpAchGateway(URI baseUrl,Duration timeout) {
        this(()->baseUrl,timeout);
    }

    private HttpAchGateway(Supplier<URI> baseUrl,Duration timeout) {
        if(timeout.isZero()||timeout.isNegative()) throw new IllegalArgumentException("Timeout ACH debe ser positivo");
        this.baseUrl=baseUrl;
        this.timeout=timeout;
        this.client=HttpClient.newBuilder().connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override
    public Resultado enviar(Transferencia transferencia) {
        validarReferencia(transferencia.referencia);
        Orden orden=new Orden(transferencia.referencia,"1099",transferencia.cuentaOrigen,
                transferencia.bancoDestino,transferencia.cuentaDestino,transferencia.tipoCuentaDestino,
                transferencia.documentoBeneficiario,transferencia.monto);
        HttpRequest request=HttpRequest.newBuilder(endpoint("/ordenes"))
                .timeout(timeout).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(orden))).build();
        HttpResponse<String> response=exchange(request);
        if(response.statusCode()==409) {
            Resultado existing=consultar(transferencia.referencia);
            if(existing==null) throw new AchConflictException();
            return existing;
        }
        validarStatus(response);
        return resultado(response.body(),transferencia.referencia);
    }

    @Override
    public Resultado consultar(String referencia) {
        validarReferencia(referencia);
        HttpResponse<String> response=exchange(HttpRequest.newBuilder(endpoint("/ordenes/"+referencia))
                .timeout(timeout).GET().build());
        if(response.statusCode()==404) return null;
        validarStatus(response);
        return resultado(response.body(),referencia);
    }

    private URI endpoint(String path) {
        String base=baseUrl.get().toString().replaceAll("/+$","");
        return URI.create(base+path);
    }

    private HttpResponse<String> exchange(HttpRequest request) {
        try {
            return client.send(request,HttpResponse.BodyHandlers.ofString());
        } catch(HttpTimeoutException exception) {
            throw new AchTimeoutException();
        } catch(InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AchUnavailableException("Llamada ACH interrumpida");
        } catch(IOException exception) {
            throw new AchServiceUnavailableException();
        }
    }

    private void validarStatus(HttpResponse<String> response) {
        switch(response.statusCode()) {
            case 200,201,202 -> { }
            case 409 -> throw new AchConflictException();
            case 429 -> throw new AchRateLimitedException(retryAfter(response));
            case 503 -> throw new AchServiceUnavailableException();
            case 408,504 -> throw new AchTimeoutException();
            default -> throw new AchProtocolException();
        }
    }

    private long retryAfter(HttpResponse<String> response) {
        String header=response.headers().firstValue("Retry-After").orElse("1");
        try {
            return Math.max(1,Long.parseLong(header));
        } catch(NumberFormatException exception) {
            try {
                return Math.max(1,Duration.between(java.time.Instant.now(),
                        ZonedDateTime.parse(header,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).getSeconds());
            } catch(RuntimeException invalidDate) {
                return 1;
            }
        }
    }

    private Resultado resultado(String body,String referencia) {
        try {
            Respuesta response=json.readValue(body,Respuesta.class);
            if(response==null||!referencia.equals(response.referencia())) throw new AchProtocolException();
            EstadoAch estado=EstadoAch.valueOf(response.estado());
            if(estado==EstadoAch.RECHAZADA
                    && (response.codigoRechazo()==null||!response.codigoRechazo().matches("R0[123]"))) {
                throw new AchProtocolException();
            }
            return new Resultado(estado,response.codigoRechazo());
        } catch(RuntimeException exception) {
            throw new AchProtocolException();
        }
    }

    private static void validarReferencia(String referencia) {
        if(referencia==null||!referencia.matches("[A-Z0-9]{1,20}")) throw new AchProtocolException();
    }
}
