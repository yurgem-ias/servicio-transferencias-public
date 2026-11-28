package com.bancocordillera.transferencias.application.port.out;

import com.bancocordillera.transferencias.domain.model.EstadoAch;
import com.bancocordillera.transferencias.domain.model.Transferencia;

public interface AchGateway {
    record Resultado(EstadoAch estado,String codigoRechazo) {}
    Resultado enviar(Transferencia transferencia);
    Resultado consultar(String referencia);
    class AchUnavailableException extends RuntimeException {
        public AchUnavailableException(String message) { super(message); }
    }
    class AchConflictException extends AchUnavailableException {
        public AchConflictException() { super("Referencia ACH duplicada sin estado recuperable (409)"); }
    }
    class AchRateLimitedException extends AchUnavailableException {
        private final long retryAfterSeconds;
        public AchRateLimitedException(long retryAfterSeconds) {
            super("ACH limitó solicitudes (429)");
            this.retryAfterSeconds=Math.max(1,retryAfterSeconds);
        }
        public long retryAfterSeconds() { return retryAfterSeconds; }
    }
    class AchServiceUnavailableException extends AchUnavailableException {
        public AchServiceUnavailableException() { super("ACH temporalmente no disponible (503)"); }
    }
    class AchTimeoutException extends AchUnavailableException {
        public AchTimeoutException() { super("Timeout ACH; resultado incierto"); }
    }
    class AchProtocolException extends AchUnavailableException {
        public AchProtocolException() { super("Respuesta ACH inválida"); }
    }
}
