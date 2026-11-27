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

El POST persiste la reserva, transferencia PENDIENTE y la clave idempotente en una transacción corta; el worker despacha fuera de la transacción HTTP. Antes de reintentar una orden consulta su referencia en ACH. Estados y ordenes simuladas persisten en BD para recuperar después de reinicios.

## Requisitos y ejecución

- Java 17.
- PostgreSQL 15+ para uso persistente. Defina `DATABASE_URL=jdbc:postgresql://localhost:5432/transferencias`, `DATABASE_USERNAME` y `DATABASE_PASSWORD`. El driver ya está incluido.
- `FIELD_ENCRYPTION_KEY`: Base64 de una clave AES de 32 bytes, gestionada por un secret manager. Sin ella se habilita una clave local de desarrollo, que no debe usarse en producción.

```powershell
.\mvnw.cmd spring-boot:run
```

En local, si no se configura `DATABASE_URL`, se usa H2 en `./data/transferencias`. El sembrado inicial carga cuentas, movimientos con hora UTC-5 y la reserva PENDIENTE de 500.000 de C-1003; esta fila preexistente queda fuera del despacho automático porque el enunciado no aporta su estado remoto en ACH. El gateway autenticado debe validar JWT y propagar su claim `cliente_id` como `X-Cliente-Id`; el servicio no debe exponerse directamente al exterior sin ese gateway.

## API

`POST /transferencias` requiere `Idempotency-Key` UUID, `X-Cliente-Id` y el cuerpo establecido en el reto. `GET /transferencias/{id}` y `GET /cuentas/{id}/movimientos` también requieren identidad de cliente. Los movimientos aceptan `desde`, `hasta` en ISO `AAAA-MM-DD`, `page` (base cero) y `size` (predeterminado 100, máximo 500). Toda consulta se limita a 31 días. La respuesta del extracto incluye metadatos de paginación.

Las transferencias se responden inicialmente como `PENDIENTE`; el worker las actualiza a `ENVIADA`, `APLICADA` o `RECHAZADA`. La integración está detrás del puerto `AchGateway`, con simulador HTTP local `POST /ordenes` y `GET /ordenes/{referencia}`.

El simulador usa una latencia predeterminada de 900 ms. Para ensayar condiciones, configure `ACH_SIMULATOR_MAINTENANCE=true` (503), `ACH_SIMULATOR_DROP_RESPONSE_AFTER_ACCEPT=true` (respuesta perdida tras registrar) o `ACH_SIMULATOR_LATENCY_MS=16000` (timeout al límite de 15 s). Destinos terminados en `0001`, `0002`, `0003` producen R01, R02 y R03; terminados en `0004` quedan RECIBIDA. El simulador aplica 429 al superar 50 POST por segundo del banco. No es mTLS ni reemplaza el proveedor ACH real.

Ejemplo movimientos:

```powershell
curl.exe "http://localhost:8080/cuentas/C-1005/movimientos?desde=2026-11-01&hasta=2026-11-03&page=0&size=100" -H "X-Cliente-Id: CL-777"
```

## Pruebas y presupuesto

Comando único para compilar y ejecutar todas las pruebas automatizadas:

```powershell
.\mvnw.cmd test
```

Verificación ligera incluida en `.\mvnw.cmd test`: 30 peticiones medidas, precedidas por 5 de calentamiento, página de 100 y 204 filas disponibles en H2 local; última ejecución p95 **12 ms**. Es una medición de desarrollo, no representa PostgreSQL ni la carga del banco. El objetivo en PostgreSQL sigue siendo GET movimientos p95 <800 ms para rangos de 31 días. La API limita página a 500 filas, el índice `(cuenta_id, fecha_contable, id)` sirve el filtro/orden, hay timeout de conexión al pool (2 s) y límite de consulta (5 s).

## Seguridad y operación

Los campos sensibles usan AES-256-GCM por fila con nonce aleatorio. Mantenga la clave fuera de la base de datos, con rotación y respaldo operacional; con `APP_ENV=prod` o perfil `prod` la clave es obligatoria. No registrar DTOs ni entidades. El gateway valida JWT y propaga el claim `cliente_id` como `X-Cliente-Id`; despliegue solo en red privada desde ese gateway.

Antes de producción: sustituir el simulador por cliente ACH con mTLS y configuración de certificados, añadir migraciones versionadas, definir rotación/KMS de clave y validar p95 con PostgreSQL y volumen representativo. El simulador y su contrato no validan mTLS.
