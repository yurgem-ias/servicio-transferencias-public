# Matriz de riesgos técnicos y operativos

| Riesgo | Probabilidad | Impacto | Mitigación |
|---|---|---|---|
| Clave local de cifrado usada en producción | Media | Crítico: exposición de beneficiarios | Inyectar secret de 32 bytes desde KMS, impedir arranque de producción sin clave segura y establecer rotación/recuperación. |
| Confianza indebida en `X-Cliente-Id` | Media | Crítico: acceso entre clientes | Red privada y gateway que valida JWT, elimina encabezados entrantes y firma/propaga identidad; añadir autenticación local antes de exposición. |
| ACH simulado comparte la BD y no valida transporte mTLS ni la red de compensación | Alta hasta reemplazar adaptador | Crítico: fallas de conectividad/certificado al integrar | Adaptador HTTP independiente con mTLS, rotación de certificados, pruebas de contrato y certificación ACH. |
| Respuesta ACH incierta o mantenimientos prolongados retienen reservas | Media | Alto: fondos no disponibles | Worker durable reconsulta por referencia y aplica backoff; alarmar antigüedad de ENVIADA y operar una cola de reconciliación manual. |
| `ddl-auto=update` cambia esquema sin control | Media | Alto: migración incompatible | Usar Flyway/Liquibase y desactivar DDL automático en producción. |
| La medición local con 60.000 movimientos no representa PostgreSQL con 1,7 millones | Alta | Alto: SLO <800 ms podría incumplirse a escala | Suite PostgreSQL opt-in; medir volumen mensual y concurrencia ERP/POST antes de afirmar cumplimiento del SLO. |
| Paginación offset se degrada en páginas profundas | Media | Medio: consultas lentas/filas inestables | El orden es estable por fecha e ID; evaluar cursor/seek pagination y límites de profundidad tras revisar patrón real de clientes. |
| La auditoría persistente no sustituye retención operacional inmutable | Media | Alto: incumplimiento auditoría | Eventos transaccionales con conservarHasta de cinco años, sin borrado aplicativo; completar permisos append-only, backup inmutable y pruebas de restauración. |
| Diagnóstico sanitizado insuficiente para incidentes complejos | Media | Medio: resolución lenta | Se registra el tipo de error sin payload; completar correlación, métricas y alertas sin datos sensibles. |
| Claves idempotentes incompletas después de un fallo | Baja | Medio: acumulación de registros | Claim insert-only, bloqueo por clave y reintento del mismo cuerpo; no borrar asociaciones completadas mientras puedan reintentarse órdenes. |
| FIFO por cuenta limita rendimiento de cuentas de alto volumen | Media | Medio: cola creciente | Prioriza corrección de GMF y estados; medir antigüedad de pendientes y throughput antes de ampliar paralelismo. |
