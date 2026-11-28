# Análisis del incidente — 3 de noviembre de 2026

## Línea de tiempo (hora Colombia)

| Hora | Evidencia |
|---|---|
| 07:55 | Servicio sano: p95 transferencias 410 ms, pool 4/20, heap 0,6/2 GB. |
| 08:00:02–08:00:33 | ERP solicita extracto C-1005 de 30 días; SQL lee 1.712.448 filas, tarda 6.840 ms y construye respuesta de 412.338.901 bytes en 31.204 ms. |
| 08:05–08:06 | Solicitudes periódicas concurrentes y reintentos tras corte del cliente; heap aumenta y pool llega a 17/20. |
| 08:06:41–08:08 | Transferencia no obtiene conexión en 5 s; OOM en `ExtractoService.armarRespuesta`, pod reiniciado, pool lleno, p95 de POST 9,8 s y 14% 5xx. |
| 08:12 | ACH p95 3.700 ms, pero errores 0%; BD CPU 38%, sin bloqueos. |
| 08:18–08:27 | Aumentar heap da alivio temporal; dos ERP repiten consultas y aparece pausa GC 7,8 s, nuevo OOM y reinicio. |
| 08:30–08:33 | C-1005 tiene 412 solicitudes de extracto/24 h; los ERP consultan cada cinco minutos y reintentan dos veces. |
| 08:41–11:58 | Se bloquea temporalmente cliente; al retirar bloqueo persiste causa por resolver. |

## Hipótesis descartadas

- **ACH lenta:** descartada como causa primaria: métricas ACH registran 0% errores y p95 3,7 s; el inicio coincide con serialización de extracto. La latencia ACH sí puede agravar la ocupación si una llamada remota se mantiene dentro de una transacción.
- **Base de datos saturada o bloqueada:** descartada: CPU 38%, cero bloqueos, plan con índice; el SQL sí lee una cantidad excesiva de filas.
- **Falta de heap como causa raíz:** descartada: subir 2→4 GB solo pospuso la caída; el mismo endpoint volvió a llenar heap.

## Causa raíz técnica

GET movimientos permitía materializar un rango completo sin paginación ni límite. La cuenta empresarial C-1005 genera cerca de 1,78 millones de movimientos mensuales; una consulta leyó 1.712.448 filas y devolvió 412 MB. Solicitudes periódicas y reintentos duplicaron trabajo. La construcción del objeto de respuesta agotó heap, GC prolongado y reinicios redujeron capacidad. El pool único de 20 conexiones y el timeout ilimitado de consulta propagaron la saturación a POST /transferencias.

## Prevención en esta solución

El endpoint exige rango máximo de 31 días, pagina con `page`/`size`, default 100 y máximo 500, consulta mediante `Page` y declara índice `(cuenta_id, fecha_contable, id)` con orden estable. La memoria de respuesta queda acotada a la página, no al rango completo. El pool tiene espera máxima de 2 s; las consultas/transacciones de lectura tienen límite de 5 s. El perfil PostgreSQL configura también timeout de conexión/socket del driver y `statement_timeout`.

El despacho ACH ocurre fuera de la transacción de reserva y no retiene una conexión durante la espera remota. La prueba ligera ahora carga 60.000 movimientos, verifica páginas acotadas y mide el p95.

Riesgo residual: sigue existiendo un pool compartido de 20 conexiones; `COUNT` y offsets profundos pueden ser costosos. Los timeouts evitan trabajo ilimitado, pero no garantizan el SLO ni cancelación inmediata por desconexión del cliente. No se ha validado PostgreSQL con los 1.712.448 movimientos del incidente ni carga concurrente de ERP/transferencias. El presupuesto objetivo sigue siendo <800 ms.
