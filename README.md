# Servicio de transferencias — Banco Cordillera

Servicio Spring Boot para reservar y aplicar transferencias interbancarias, calcular GMF y consultar extractos paginados. Java 17, Spring Data JPA y PostgreSQL en despliegue; H2 local para arranque inmediato.

## Arquitectura

La aplicación sigue puertos y adaptadores:

- `domain`: modelos y reglas financieras sin dependencias de Spring ni JPA (`GmfPolicy`).
- `application/port/in`: casos de uso expuestos a HTTP y al scheduler.
- `application/port/out`: puertos de persistencia e integración ACH; no exponen tipos de Spring Data.
- `application/usecase` y `application/dto`: orquestación y contratos internos de aplicación.
- `infrastructure/adapter/in`: adaptadores de entrada web y scheduler.
- `infrastructure/adapter/out`: adaptadores de salida JPA y ACH simulado.
- `infrastructure/config`: configuración de framework; la clase de arranque permanece en el paquete raíz para conservar el escaneo de componentes.

Las dependencias apuntan hacia dentro: los adaptadores llaman puertos de entrada, los casos de uso consumen puertos de salida y solo infraestructura conoce Spring Data/JPA. Los puertos de persistencia pertenecen a aplicación; el dominio no declara repositorios técnicos.

El POST adquiere una clave idempotente persistente y después bloquea esa clave y la cuenta en una transacción corta que guarda reserva, transferencia PENDIENTE, respuesta original y auditoría. El worker despacha fuera de la transacción HTTP. Antes de reintentar una orden consulta su referencia en ACH. Estados y órdenes simuladas persisten en BD para recuperar después de reinicios.

Las órdenes de cada cuenta se liquidan FIFO. Para no reutilizar una exención, la cotización del GMF incluye débitos aplicados del mes y montos pendientes anteriores. Al aplicar se recalcula contra el acumulado realmente aplicado; rechazos o cambio de mes pueden reducir el impuesto y el exceso reservado se devuelve al saldo disponible. GET muestra el importe final; un reintento POST devuelve la respuesta original. El calendario financiero usa `America/Bogota`.

## Requisitos y ejecución

- Java 17.
- PostgreSQL 15+ para uso persistente. Defina `SPRING_PROFILES_ACTIVE=postgres`, `DATABASE_URL=jdbc:postgresql://localhost:5432/transferencias`, `DATABASE_USERNAME` y `DATABASE_PASSWORD`. El driver ya está incluido. El perfil configura límites del driver de conexión/socket y `statement_timeout` de PostgreSQL.
- `FIELD_ENCRYPTION_KEY`: Base64 de una clave AES de 32 bytes, gestionada por un secret manager. Sin ella se habilita una clave local de desarrollo, que no debe usarse en producción.

```powershell
.\mvnw.cmd spring-boot:run
```

En local, si no se configura `DATABASE_URL`, se usa H2 en `./data/transferencias`. El sembrado inicial es atómico y carga cuentas, movimientos con hora UTC-5 y la reserva PENDIENTE de 500.000 de C-1003; esa orden participa en la reconciliación y despacho. El gateway autenticado debe validar JWT y propagar su claim `cliente_id` como `X-Cliente-Id`; el servicio no debe exponerse directamente al exterior sin ese gateway.

## API

### Swagger para pruebas locales

Swagger queda deshabilitado por defecto. Para habilitarlo en tu computadora:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Abre http://localhost:8080/swagger-ui.html. Selecciona un endpoint y pulsa **Try it out**:

- `X-Cliente-Id`: `CL-501` para `C-1001`, `CL-502` para `C-1002` o `CL-503` para `C-1003`/`C-1006`.
- En POST usa un UUID nuevo como `Idempotency-Key`; repetirlo con el mismo cuerpo prueba idempotencia.
- No necesitas JWT local: se simula la identidad que propagaría el gateway. No uses datos reales del beneficiario.

Cuerpo de ejemplo para POST:

```json
{
  "cuentaOrigen": "C-1001",
  "bancoDestino": "1007",
  "cuentaDestino": "1234567890",
  "tipoCuentaDestino": "AHORROS",
  "documentoBeneficiario": "12345678",
  "nombreBeneficiario": "Beneficiario de prueba",
  "monto": 1000
}
```

Guarda el `id` de la respuesta y consulta GET transferencia hasta ver su estado final. Para movimientos usa `desde=2026-11-01`, `hasta=2026-11-03`, `page=0`, `size=100` con `C-1001` y `CL-501`. Las pruebas manuales modifican la BD H2 local; reiniciar no restaura saldos. Para una sesión desechable agrega `"-Dspring-boot.run.arguments=--spring.datasource.url=jdbc:h2:mem:swagger"` al comando de arranque.

`POST /transferencias` requiere `Idempotency-Key` UUID, `X-Cliente-Id` y el cuerpo establecido en el reto. `GET /transferencias/{id}` y `GET /cuentas/{id}/movimientos` también requieren identidad de cliente. Los movimientos aceptan `desde`, `hasta` en ISO `AAAA-MM-DD`, `page` (base cero) y `size` (predeterminado 100, máximo 500). Toda consulta se limita a 31 días. La respuesta del extracto incluye metadatos de paginación.

Las transferencias se responden inicialmente como `PENDIENTE`; el worker las actualiza a `ENVIADA`, `APLICADA` o `RECHAZADA`. El puerto `AchGateway` se implementa mediante un cliente HTTP real que consume el proveedor simulado `POST /ordenes` y `GET /ordenes/{referencia}`. No llama al simulador en proceso. La prueba de integración recorre consumidor, contrato HTTP y liquidación.

`ACH_CLIENT_BASE_URL` (`ach.client.base-url`) permite apuntar a otra URL; sin ella se usa el puerto de ejecución de la aplicación local. `ACH_CLIENT_TIMEOUT_MS` vale 12.000 ms por defecto, por debajo del corte ACH de 15 s y por encima de su p99 observado de 11 s. El dispatcher reclama mediante leases persistidos y tokens; el lease cubre al menos tres presupuestos de red más cinco segundos. Un worker obsoleto no puede sobrescribir el resultado de otro.

El simulador usa una latencia predeterminada de 900 ms. Para ensayar condiciones, configure `ACH_SIMULATOR_MAINTENANCE=true` (503), `ACH_SIMULATOR_DROP_RESPONSE_AFTER_ACCEPT=true` (respuesta perdida tras registrar) o `ACH_SIMULATOR_LATENCY_MS=16000` (timeout). Destinos terminados en `0001`, `0002`, `0003` producen R01, R02 y R03; terminados en `0004` pasan por RECIBIDA y finalizan tras las consultas configuradas por `ach.simulator.received-polls` (2) y `ach.simulator.received-terminal` (APLICADA o RECHAZADA). El simulador aplica 429 al superar 50 POST por segundo del banco. No es mTLS ni reemplaza el proveedor ACH real.

Ejemplo movimientos:

```powershell
curl.exe "http://localhost:8080/cuentas/C-1005/movimientos?desde=2026-11-01&hasta=2026-11-03&page=0&size=100" -H "X-Cliente-Id: CL-777"
```

## Pruebas y presupuesto

Comando único para compilar y ejecutar todas las pruebas automatizadas:

```powershell
.\mvnw.cmd test
```

Verificación ligera incluida en `.\mvnw.cmd test`: carga 60.000 movimientos de recaudo, mide 30 peticiones tras 5 de calentamiento con página de 100 y verifica longitud, total real y continuación. Imprime motor, filas consultables y p95; falla si supera 800 ms. H2 no representa PostgreSQL ni los 1,7 millones de filas mensuales del incidente. La API limita página a 500 filas, el índice `(cuenta_id, fecha_contable, id)` sirve el filtro/orden, hay timeout de conexión al pool (2 s) y límite de consulta (5 s).

También mide 20 POST locales, valida respuesta PENDIENTE y falla si el p95 supera 1.500 ms. El dispatcher está deshabilitado en esa medición; no es una prueba de throughput ACH ni de carga concurrente de producción.

Ejecución conjunta del 27-11-2026, 19:23:15 UTC-5: 48 pruebas ejecutadas sin fallos; 16 de PostgreSQL omitidas explícitamente. Con 60.004 movimientos consultables, GET p95 **52 ms**; POST p95 **10 ms**. Los tiempos son locales sobre H2 y no certifican rendimiento productivo.

Para repetir la suite HTTP y el presupuesto sobre PostgreSQL, use **una base de pruebas nueva, vacía y desechable**, nunca la de producción:

```powershell
$env:TEST_POSTGRES_URL="jdbc:postgresql://localhost:5432/transferencias_test"
$env:TEST_POSTGRES_USERNAME="transferencias_test"
$env:TEST_POSTGRES_PASSWORD="<clave de pruebas>"
.\mvnw.cmd -Dtest=PostgresValidationTests test
```

Sin esas variables la suite PostgreSQL se omite explícitamente. No se ejecutó sobre PostgreSQL en esta entrega: Docker no estaba activo y se acordó continuar con validación local. No se afirma cumplimiento del SLO productivo.

## Seguridad y operación

Los campos sensibles usan AES-256-GCM por fila con nonce aleatorio. Mantenga la clave fuera de la base de datos, con rotación y respaldo operacional; con `APP_ENV=prod` o perfil `prod` la clave es obligatoria. No registrar DTOs ni entidades. El gateway valida JWT y propaga el claim `cliente_id` como `X-Cliente-Id`; despliegue solo en red privada desde ese gateway.

Antes de producción: configurar mTLS y certificados en el cliente HTTP hacia ACH real, aislar/deshabilitar el proveedor simulado, añadir migraciones versionadas, definir rotación/KMS de clave y validar p95 con PostgreSQL y volumen representativo. El simulador y su contrato no validan mTLS.

La auditoría guarda creación, entrega confirmada y liquidación junto con sus cambios transaccionales, sin datos del beneficiario, con fecha mínima de conservación de cinco años. Reclamar un lease o recibir 503 no convierte PENDIENTE en ENVIADA; esta transición requiere confirmación de ACH. El servicio no ofrece operaciones de actualización/borrado de eventos. Esto no sustituye permisos append-only de BD, copias inmutables, controles de retención ni pruebas de restauración.
