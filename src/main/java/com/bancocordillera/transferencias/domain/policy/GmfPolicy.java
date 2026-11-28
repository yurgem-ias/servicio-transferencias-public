package com.bancocordillera.transferencias.domain.policy;

public final class GmfPolicy {
    private static final long LIMITE_EXENCION = 17_300_000L;
    private static final long TARIFA_POR_MIL = 4;

    private GmfPolicy() {}

    public static long calcular(long monto, boolean exenta, long acumuladoMes) {
        long baseGravable = exenta
                ? Math.max(0, monto - Math.max(0, LIMITE_EXENCION - acumuladoMes))
                : monto;
        return Math.floorDiv(Math.addExact(Math.multiplyExact(baseGravable, TARIFA_POR_MIL), 500), 1000);
    }
}
