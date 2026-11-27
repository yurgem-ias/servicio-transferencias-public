# Matriz de riesgos técnicos y operativos

| Riesgo | Probabilidad | Impacto | Mitigación |
|---|---|---|---|
| Clave local de cifrado usada en producción | Media | Crítico: exposición de beneficiarios | Inyectar secret de 32 bytes desde KMS, impedir arranque de producción sin clave segura y establecer rotación/recuperación. |
| Confianza indebida en `X-Cliente-Id` | Media | Crítico: acceso entre clientes | Red privada y gateway que valida JWT, elimina encabezados entrantes y firma/propaga identidad; añadir autenticación local antes de exposición. |
| ACH simulado comparte la BD y no valida transporte mTLS ni la red de compensación | Alta hasta reemplazar adaptador | Crítico: fallas de conectividad/certificado al integrar | Adaptador HTTP independiente con mTLS, rotación de certificados, pruebas de contrato y certificación ACH. |
| Respuesta ACH incierta o mantenimientos prolongados retienen reservas | Media | Alto: fondos no disponibles | Worker durable reconsulta por referencia y aplica backoff; alarmar antigüedad de ENVIADA y operar una cola de reconciliación manual. |
| `ddl-auto=update` cambia esquema sin control | Media | Alto: migración incompatible | Usar Flyway/Liquibase y desactivar DDL automático en producción. |
| La métrica p95 de 9 ms es de H2 con 204 filas, no de carga productiva | Alta | Alto: SLO <800 ms podría incumplirse a escala | Medir con PostgreSQL, volumen cercano a C-1005 y concurrencia ERP; alertas p95 y presupuesto de conexiones. |
| Paginación offset se degrada en páginas profundas | Media | Medio: consultas lentas/filas inestables | El orden es estable por fecha e ID; evaluar cursor/seek pagination y límites de profundidad tras revisar patrón real de clientes. |
| Retención de cinco años no automatizada | Media | Alto: incumplimiento auditoría | Política de retención/archivo auditable con backup inmutable, controles de acceso y pruebas de restauración. |
| Excepción genérica oculta diagnóstico | Media | Medio: resolución lenta | Trazas correlacionadas sin payload sensible y manejo tipado de errores con métricas sanitizadas. |
| Disputa concurrente de clave idempotente entre cuentas distintas | Baja | Alto: error de conflicto transitorio | Mantener unicidad de BD y probar reintento; considerar claim atómico de idempotencia distribuido si se ejecuta en varias instancias. |
