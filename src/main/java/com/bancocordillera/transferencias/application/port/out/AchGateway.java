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
}
