# Registro de decisiones — DS-BE-20261119-m43t
Inicio: 2026-11-27 18:20:41 -05:00 · Fin de la Parte 1: 2026-11-27 18:24:21 -05:00 · Fin: 2026-11-27 18:54:25 -05:00

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | El API gateway valida JWT y propaga `cliente_id` como `X-Cliente-Id` no falsificable desde Internet. | El reto excluye integrar proveedor real de autenticación. | Validar JWT localmente o usar introspección, y remover confianza en encabezado. |
| S-02 | H2 sirve para desarrollo; PostgreSQL se configura mediante variables de entorno. | No hay servicio de BD entregado en el repositorio. | Ejecutar pruebas de integración y migraciones sobre PostgreSQL real. |
| S-03 | Rango de extracto permite máximo 31 días naturales. | Restricción de rendimiento del enunciado. | Ajustar contrato y particionamiento si negocio requiere rangos mayores. |

## Decisiones
### D-01 Persistencia relacional
- **Tema:** stack
- **Contexto:** Reservas y saldo requieren consistencia transaccional.
- **Alternativas consideradas:** PostgreSQL/JPA (transacciones e integridad; más configuración); almacenamiento en memoria (simple; pierde datos/reinicio).
- **Decisión:** Spring Data JPA; H2 local y PostgreSQL configurable.
- **Por qué:** Mantiene transacciones y habilita despliegue con el motor exigido.
- **Consecuencias y trade-offs:** DDL automático útil en demo; producción requiere migraciones versionadas.
- **Dónde se ve:** `pom.xml`, `application.properties`, entidades JPA.

### D-02 Reserva con bloqueo pesimista
- **Tema:** patrón
- **Contexto:** Dos transferencias concurrentes no deben gastar el mismo saldo disponible.
- **Alternativas consideradas:** bloqueo optimista (mayor reintento/conflicto); bloqueo pesimista (serializa por cuenta).
- **Decisión:** Bloquear la fila de cuenta durante autorización y reserva.
- **Por qué:** La corrección monetaria tiene prioridad; limita contención a la cuenta afectada.
- **Consecuencias y trade-offs:** La transacción debe ser corta; nunca esperar red ACH dentro de ella en diseño productivo.
- **Dónde se ve:** `infrastructure/adapter/out/persistence/Repositories`, `application/usecase/TransferenciaService`.

### D-03 GMF sobre excedente exento
- **Tema:** diseño
- **Contexto:** La exención tiene acumulado mensual y tope.
- **Alternativas consideradas:** cobrar sobre monto completo (incorrecto); cobrar sobre excedente (regla).
- **Decisión:** Calcular el GMF solo sobre el excedente y aplicar redondeo entero mitad hacia arriba con aritmética entera.
- **Por qué:** Coincide con regla y umbral de medio peso.
- **Consecuencias y trade-offs:** El acumulado se reinicia al cambiar `YearMonth`; el calendario y cierres regulatorios deben confirmarse con Operaciones.
- **Dónde se ve:** `domain/policy/GmfPolicy`, `application/usecase/TransferenciaService`.

### D-04 Cifrado autenticado
- **Tema:** seguridad
- **Contexto:** Tres campos sensibles deben cifrarse en base.
- **Alternativas consideradas:** AES-GCM aplicativo (integridad/privacidad; gestión de claves requerida); texto claro (inaceptable); cifrado de disco (no protege dump).
- **Decisión:** Converter AES-256-GCM con nonce aleatorio y clave externa.
- **Por qué:** Protege datos a nivel de campo y detecta alteración.
- **Consecuencias y trade-offs:** La clave local incluida es solo demostrativa; no existe rotación versionada ni KMS en esta entrega.
- **Dónde se ve:** `EncryptedStringConverter`.

### D-05 Idempotencia por clave UUID y huella
- **Tema:** diseño
- **Contexto:** Reintentos de canales no deben crear débitos duplicados.
- **Alternativas consideradas:** cache en memoria (se pierde al reiniciar); tabla única persistente (sobrevive reinicios).
- **Decisión:** Persistir clave, huella SHA-256 con campos codificados por longitud y transferencia en la misma transacción de reserva; repetir la comprobación bajo bloqueo de cuenta y devolver snapshot PENDIENTE.
- **Por qué:** La unicidad la impone la BD.
- **Consecuencias y trade-offs:** La unicidad se impone con PK de BD; una clave usada por distintos clientes no revela la transferencia.
- **Dónde se ve:** `domain/model/Idempotencia`, `application/usecase/TransferenciaService`.

### D-06 Extractos paginados y acotados
- **Tema:** rendimiento
- **Contexto:** C-1005 causó OOM por 1.712.448 filas y payload 412 MB.
- **Alternativas consideradas:** subir heap (no elimina causa); paginar y limitar (memoria acotada; cliente debe iterar).
- **Decisión:** 100 por defecto, 500 máximo, máximo 31 días inclusivos, filtro en BD e índice por cuenta/fecha/ID.
- **Por qué:** La consulta no puede materializar todos los movimientos en memoria.
- **Consecuencias y trade-offs:** Requiere paginación cliente y medición real bajo carga.
- **Dónde se ve:** `infrastructure/adapter/in/web/ApiController`, `infrastructure/adapter/out/persistence/MovimientoEntity`, README.

### D-07 Simulador ACH persistente y despacho asíncrono
- **Tema:** pruebas
- **Contexto:** ACH tiene p95 4 s y puede cortar conexiones a los 15 s, mientras el POST debe responder en 1,5 s p95.
- **Alternativas consideradas:** enviar sincrónicamente dentro del POST (simple; excede SLO y retiene conexiones); persistir PENDIENTE y despachar en worker (estado durable; añade polling).
- **Decisión:** Transacción HTTP corta, worker de estados pendientes, consulta GET antes de POST/reintento, backoff exponencial y simulador HTTP que persiste referencias y respuestas.
- **Por qué:** Evita bloquear el POST y reconcilia una respuesta perdida usando la misma referencia.
- **Consecuencias y trade-offs:** Simulador y contrato cubiertos en test, pero comparte la BD local y no demuestra mTLS ni la red de producción.
- **Dónde se ve:** `application/port/out/AchGateway`, `application/usecase/DespacharTransferencias`, `application/usecase/LiquidacionTransferencia`, `infrastructure/adapter/in/scheduler/AchDispatcher`, `infrastructure/adapter/out/ach/AchSimulator`.

### D-08 Identidad delegada al gateway
- **Tema:** seguridad
- **Contexto:** Enunciado entrega JWT validado por gateway, no proveedor local.
- **Alternativas consideradas:** claim confiable propagado por red privada; JWT sin verificar (vulnerable).
- **Decisión:** Usar `X-Cliente-Id` y documentar que solo gateway confiable debe invocarlo.
- **Por qué:** No se afirma validar un token que la aplicación no verifica.
- **Consecuencias y trade-offs:** No desplegar públicamente hasta implementar autenticación y autorización de infraestructura.
- **Dónde se ve:** `infrastructure/adapter/in/web/ApiController`, README.

### D-09 Alcance de verificación
- **Tema:** pruebas
- **Contexto:** H2 local no representa la BD ni el volumen productivo.
- **Alternativas consideradas:** afirmar p95 sin ejecutar (no reproducible); medir prueba ligera en H2 y explicitar sus límites.
- **Decisión:** 30 peticiones medidas tras 5 warmups, 100 por página y 204 filas disponibles; último p95 12 ms.
- **Por qué:** Da una verificación repetible, sin atribuir al resultado validez productiva.
- **Consecuencias y trade-offs:** Cumple carga ligera; queda perf test sobre PostgreSQL con volumen y concurrencia representativos.
- **Dónde se ve:** `ServicioTransferenciasApplicationTests`, README.

### D-10 Arquitectura hexagonal
- **Tema:** arquitectura
- **Contexto:** La implementación inicial mezclaba HTTP, reglas financieras, JPA y simulación ACH en un solo paquete.
- **Alternativas consideradas:** capas acopladas (menos mapeo inicial; difícil cambiar adaptadores); puertos y adaptadores (mapeo explícito; dominio aislado).
- **Decisión:** `domain/model` y `domain/policy` contienen conceptos/reglas puras; `application/port/in` expone casos de uso, `application/port/out` define dependencias externas, `application/usecase` orquesta; `infrastructure/adapter/in` y `/out` implementan las entradas y salidas.
- **Por qué:** Reglas y pruebas no necesitan depender de HTTP, JPA ni del sistema externo.
- **Consecuencias y trade-offs:** Más archivos y conversión explícita entre entidades y dominio; facilita pruebas y sustitución de infraestructura.
- **Dónde se ve:** `src/main/java/com/bancocordillera/transferencias/{domain,application,infrastructure}`; `JpaStores` mapea persistencia a dominio.

### D-11 Puertos independientes de Spring Data
- **Tema:** arquitectura
- **Contexto:** Un contrato de aplicación que expone `Page`/`Pageable` obliga a casos de uso y adaptadores entrantes a conocer Spring Data.
- **Alternativas consideradas:** usar tipos Spring en todos los contratos (menos código; mayor acoplamiento); traducir a `PageQuery`/`PageResult` propios (mapeo adicional; límites independientes del framework).
- **Decisión:** Mantener comandos, resultados y paginación en DTOs de aplicación; usar `Page`/`Pageable` solo dentro del adaptador JPA.
- **Por qué:** La API y los casos de uso mantienen contratos estables si cambia el mecanismo de persistencia.
- **Consecuencias y trade-offs:** El adaptador traduce el resultado paginado; las anotaciones Spring `@Service` y `@Transactional` se mantienen en los casos de uso como integración pragmática para conservar límites transaccionales claros.
- **Dónde se ve:** `application/dto`, `application/port/in`, `application/port/out/MovimientoStore`, `infrastructure/adapter/out/persistence/JpaStores`.

## Lo que dejé fuera y por qué

Cliente ACH real HTTP/mTLS y certificación de red; autenticación JWT dentro del servicio; migraciones Flyway; KMS/rotación de claves; prueba de carga en PostgreSQL a volumen productivo y auditoría inmutable con retención operacional. El simulador y gateway validan contrato funcional, no conectividad segura real.

## Si tuviera más tiempo

Cambiaría el polling por transactional outbox si el volumen lo requiere; movería la simulación ACH a un servicio aislado; ejecutaría pruebas de 429/503/timeout con fallos controlados y recuperación tras reinicio; añadiría Testcontainers PostgreSQL, prueba k6 de 60.000 movimientos/día y migraciones Flyway.
