# Guía: implementar `GET /transferencias?cuentaOrigen=&estado=`

Esta guía es el siguiente cambio esperado. Mantén autorización por cliente y no devuelvas campos del beneficiario.

## Límites de arquitectura

El controlador HTTP vive en `infrastructure/adapter/in/web`, el puerto de entrada en `application/port/in`, los puertos de salida en `application/port/out` y las reglas/modelos en `domain/model` y `domain/policy`. El adaptador JPA está en `infrastructure/adapter/out/persistence`. Agrega cambios hacia dentro: HTTP debe depender del puerto de entrada, aplicación de puertos y dominio, y nunca dominio de Spring/JPA.

1. **Define filtros permitidos.** Agrega un DTO de respuesta resumido (`id`, `estado`, `monto`, `gmf`, `totalDebito`, fechas). Acepta `cuentaOrigen` opcional y `estado` opcional; valida estado contra `PENDIENTE`, `ENVIADA`, `APLICADA`, `RECHAZADA`. Define `page` y `size` con los mismos límites del extracto.
2. **Implementa consulta paginada.** Añade un método al puerto `TransferenciaStore` con el cliente obligatorio y filtros opcionales; impleméntalo en el adaptador JPA usando Spring Data `Page` internamente, pero devuelve `PageResult` de aplicación. Evita cargar entidades completas como lista sin límite.
3. **Aplica autorización.** En el servicio, si `cuentaOrigen` viene, confirma que esa cuenta pertenece al cliente autenticado. Nunca confíes en que conocer el identificador de transferencia o cuenta concede acceso.
4. **Añade el caso de uso.** Declara `listar(clienteId, cuentaOrigen, estado, PageQuery)` en el puerto `application/port/in/TransferenciasUseCase`; impleméntalo en `application/usecase`, devuelve un DTO de aplicación paginado y valida propiedad de cuenta dentro del caso de uso.
5. **Expón el endpoint.** Añade `@GetMapping("/transferencias")` en `infrastructure/adapter/in/web/ApiController`, recibe DTOs validados, usa paginación acotada y convierte resultados a un DTO que no incluya cuenta destino, documento ni nombre.
6. **Asegura rendimiento.** Añade el índice requerido en la entidad JPA/migración para filtros reales, por ejemplo `(cliente_id, cuenta_origen, estado, creada_en)`, y valida plan con PostgreSQL antes de desplegar.
7. **Prueba.** Cubre filtros independientes/combinados, página vacía, tamaño inválido, estado inválido y dos clientes con transferencias ajenas. Verifica que el segundo cliente no vea filas del primero.
8. **Valida y documenta.** Ejecuta `.\mvnw.cmd test`, añade contrato de API y documenta orden, límites y métricas. No loguees request/response completos.
