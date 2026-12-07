# GestionarCliente

Backend REST en Java 25 y Spring Boot con PostgreSQL 18.

## Requisitos

- Docker Desktop con Docker Compose

No necesitas instalar Java ni Maven para ejecutar el entorno local; Docker construye y ejecuta la aplicación.

## Configuración y ejecución

Desde la raíz del proyecto, crea tu archivo de configuración local y levanta la aplicación y PostgreSQL:

```powershell
Copy-Item .env.example .env
docker compose up --build
```

La primera construcción descarga dependencias y puede tardar unos minutos. La API queda en `http://localhost:8081`, así no choca con otros proyectos que usen el puerto `8080`. Compose activa el perfil `local`, pensado para desarrollo y pruebas en una red de confianza. Para cambiar el puerto del host, define `BACKEND_PORT` en `.env`.

### Acceso desde las computadoras de colaboradores

Ejecuta Docker Compose y PostgreSQL en una sola computadora que permanecerá encendida: esa será la computadora anfitriona y allí quedará la base compartida. Las demás computadoras envían sus solicitudes HTTP a la API del anfitrión; no instales ni ejecutes otra copia de PostgreSQL para cada colaborador. Los cambios guardados por la API estarán disponibles en la misma base y se verán al consultar de nuevo desde pgAdmin en el anfitrión.

1. Conecta los equipos a la misma red local. En el anfitrión, ejecuta `ipconfig` y anota su dirección IPv4 (por ejemplo, `192.168.1.50`). Conviene reservar esa dirección en el router para que no cambie.
2. En el `.env` del anfitrión, configura `GUIAS_TRACKING_BASE_URL=http://192.168.1.50:8081/guias`, sustituyendo la IP por la real. Configura también una contraseña propia en `SERPOST_DB_PASSWORD`; no uses la contraseña de ejemplo para compartir el servicio.
3. Inicia o reinicia los contenedores con `docker compose up --build -d`.
4. Permite el puerto TCP `8081` en el Firewall de Windows para la red privada/local. No abras ni reenvíes el puerto `5432`: PostgreSQL queda publicado solo en `127.0.0.1` del anfitrión.
5. En Postman de cada colaborador, usa `http://192.168.1.50:8081` como URL base (con la IP real del anfitrión). Por ejemplo, `POST http://192.168.1.50:8081/clientes`. Las solicitudes y consultas deben apuntar siempre a esa misma dirección.

El perfil `local` permite algunas operaciones sin autenticación; úsalo solo en una red privada y de confianza, nunca lo publiques en Internet. Las demás rutas requieren un issuer OAuth/JWT real. Para uso productivo o acceso desde fuera de la oficina, configura autenticación y HTTPS en un servidor desplegado; no expongas directamente este perfil de desarrollo.

Fuera del perfil local, la API valida los JWT Bearer usando los metadatos/JWK del issuer y requiere autenticación. En producción, configura un issuer real y publica el servicio únicamente detrás de HTTPS.

El backend usa PostgreSQL 18 para clientes, envíos, reglas de contenido, cobros, guías, notificaciones y logística de envíos.

## PostgreSQL 18

La URL, el usuario y la contraseña de la aplicación se pueden cambiar con `DATABASE_URL`, `DATABASE_USERNAME` y `DATABASE_PASSWORD`. Compose admite `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` y `POSTGRES_PORT`. El volumen `postgres_data` conserva los datos al reiniciar el contenedor; `docker compose down -v` lo elimina. Flyway aplica migraciones versionadas al arrancar y Hibernate valida el esquema.

Usa el mismo valor para `POSTGRES_PASSWORD` y `DATABASE_PASSWORD` en `.env`. La imagen de PostgreSQL aplica `POSTGRES_PASSWORD` solo al inicializar un volumen vacío; cambiar la variable después no cambia la contraseña guardada en la base.

Para detener los servicios usa `docker compose down`; los datos persisten en `postgres_data`. `docker compose down -v` también elimina la base local.

Los archivos JSON heredados ya no son leídos ni escritos por el backend. Sus datos no se importan automáticamente a PostgreSQL.

## API

URL base local: `http://localhost:8081`. Desde otra computadora, reemplaza `localhost` por la IPv4 del anfitrión, por ejemplo `http://192.168.1.50:8081`.

Fuera del perfil local, envía `Authorization: Bearer <access_token>` en cada solicitud. El campo `tipo_documento` admite `DNI`, `RUC`, `CE` o `pasaporte`; `rol` admite `remitente` o `destinatario`. Teléfono y correo son opcionales.

Los clientes guardan `direccion` como dirección principal y pueden incluir `direcciones` como lista al crear o actualizar. Las respuestas de consulta incluyen el arreglo `direcciones` con la dirección principal y las adicionales. En un registro nuevo, si se omite la lista, se guarda solo la dirección principal; en una actualización que la omita, se conservan las direcciones existentes. Enviar la lista permite reemplazarlas.

### Registrar cliente

`POST /clientes` — responde `201 Created`.

```json
{
  "tipo_documento": "DNI",
  "numero_documento": "12345678",
  "nombres": "Ana Pérez",
  "direccion": "Calle Principal 123",
  "telefono": "555123456",
  "correo": "ana@example.com",
  "rol": "remitente"
}
```

Respuesta:

```json
{
  "id_cliente": "uuid",
  "estado": "registrado"
}
```

### Consultar cliente

`GET /clientes/{id_cliente}` — responde `200 OK` con los datos del cliente.

### Actualizar cliente

`PUT /clientes/{id_cliente}` — requiere los mismos campos que el registro y responde `200 OK`.

```json
{
  "id_cliente": "uuid",
  "estado": "actualizado"
}
```

## Errores

- `400 Bad Request`: formato o validación de datos incorrectos.
- `401 Unauthorized`: falta un token Bearer válido.
- `404 Not Found`: el identificador de cliente no existe.
- `409 Conflict`: ya existe un cliente con el mismo tipo y número de documento.
- `503 Service Unavailable`: indisponibilidad de la aplicación o sus dependencias.

Los errores de la API contienen `timestamp`, `status`, `error`, `mensaje` y `campos` (con errores de validación por campo).

## Registrar y consultar envíos

`POST /envios` guarda el envío en PostgreSQL y responde solo `id_envio` y `estado: registrado`; `GET /envios/{id_envio}` devuelve sus detalles. El registro requiere `id_remitente` e `id_destinatario` como UUID, peso positivo, contenido, una línea de negocio permitida (`Personal`, `Empresarial`, `Encomienda` o `Filatelia`), origen y destino. Las reglas iniciales de contenido prohibido se insertan con la migración Flyway y la comparación ignora mayúsculas y tildes; una coincidencia devuelve `422`. Un duplicado devuelve `409`.

Fuera del perfil `local`, `POST /envios` requiere `SCOPE_personal_admision` o `ROLE_PERSONAL_ADMISION`.

## Calcular tarifa de envío

`POST /tarifas/calculos` (versión `1.0.0`) calcula el desglose de una tarifa con el tarifario configurado. Requiere un JWT Bearer válido con el scope `atencion_cliente` o la autoridad `ROLE_ATENCION_CLIENTE`; como el resto de la API, debe exponerse mediante HTTPS en producción.

```json
{
  "linea_negocio": "Encomienda",
  "peso_kg": 2.5,
  "origen": "Chimbote",
  "destino": "Lima",
  "tipo_servicio": "Estándar"
}
```

La respuesta contiene `tarifa_base`, `recargos`, `igv`, `tarifa_total` y `moneda`. El servicio prioriza las reglas por ruta (`serpost.tarifas.reglas`) y, si no encuentra una coincidencia, aplica una tarifa general (`serpost.tarifas.reglas-generales`) por línea de negocio, servicio y rango de peso; esta última permite cotizar nuevas direcciones sin editar la configuración. Las reglas generales se usan como valores de demostración y no representan un tarifario comercial. Si ninguna regla general cubre la combinación solicitada, la API devuelve `404`. Para producción, configura ambos tarifarios en `application.yml` o en la configuración externa de Spring Boot. Las reglas por ruta requieren `linea-negocio`, `origen`, `destino`, `tipo-servicio`, `peso-min-kg`, `peso-max-kg`, `tarifa-base`, `recargos`, `tasa-igv` y `moneda`; las generales no incluyen `origen` ni `destino`. `recargo-por-kg` es opcional y agrega un recargo variable según el peso. Los límites de peso son inclusivos; IGV es un porcentaje aplicado a base más recargos. La moneda debe indicarse explícitamente. Si más de una regla coincidente tiene igual prioridad, el tarifario es ambiguo y debe corregirse.

Para probar tarifas y notificaciones localmente sin un proveedor OAuth, inicia con el perfil `local` usando `mvn spring-boot:run "-Dspring-boot.run.profiles=local"`. Este perfil permite registrar clientes, calcular tarifas y crear/consultar notificaciones sin token, y limita el servidor a `127.0.0.1`; las demás rutas siguen requiriendo autenticación. No actives este perfil en producción. En Postman selecciona **No Auth** para esas pruebas.

- `400 Bad Request`: campos obligatorios ausentes, línea de negocio no admitida o peso no positivo.
- `401 Unauthorized`: falta un token Bearer válido.
- `403 Forbidden`: el token no tiene el scope o rol requerido.
- `404 Not Found`: no existe una regla para la línea, peso, origen, destino y tipo de servicio solicitados.

## Enviar y consultar notificaciones

- `POST /notificaciones` acepta avisos y devuelve `202 Accepted` con `notificacion_id`, `estado` y `fecha_envio`. El estado inicial es `pendiente`; consulta `GET /notificaciones/{notificacion_id}` para ver el resultado del procesamiento asíncrono.
- Los tipos admitidos son `correccion_datos`, `restriccion_contenido` y `problema_pago`; los canales son `correo`, `sms` y `mensajeria`. Correo usa el email del cliente; SMS y mensajería usan su teléfono.
- `campos_invalidos` es obligatorio para correcciones. Para restricciones y problemas de pago son obligatorios `envio_id` y `motivo`. Cuando se omite `mensaje`, se genera una plantilla en español.
- Si se proporciona `envio_id`, se valida directamente contra los envíos guardados en PostgreSQL.
- En perfil `local`, el adaptador simula la entrega y no envía correo, SMS ni mensajes reales. Fuera de ese perfil no se ha configurado un proveedor: `POST` devuelve `503` con el ID creado y estado `pendiente`, y las notificaciones se reintentan hasta el límite `serpost.notificaciones.reintentos.maximo` (por defecto 3). Consulta el ID para revisar el estado; los intentos se auditan en la base de datos.
- El contrato actual registra los campos inválidos y los intentos, pero no incluye valores anteriores/nuevos de los datos corregidos; para auditar versiones de datos (RNF-04.2) se debe ampliar la solicitud con esas versiones.
- El perfil local permite `POST /clientes` para crear el cliente de prueba. Usa el `id_cliente` de la respuesta en la notificación. Todas estas excepciones de seguridad local solo aplican al perfil `local`.



## Generar y consultar guías

El servicio Java también expone `POST /guias` y `GET /guias/{codigo_guia}`. Para emitir una guía, consulta el envío en `GET /envios/{id_envio}` y el cobro en `GET /cobros/{id_cobro}`; solo la guarda si Cobro responde `estado_pago: "aprobado"`. La guía queda asociada de forma única al envío.

Fuera del perfil `local`, `POST /guias` requiere `SCOPE_personal_admision`, `ROLE_PERSONAL_ADMISION`, `SCOPE_servicio_autorizado` o `ROLE_SERVICIO_AUTORIZADO`.

Envíos, cobros y guías consultan PostgreSQL dentro de la misma aplicación. Configura `GUIAS_TRACKING_BASE_URL` en `.env` para que los enlaces de seguimiento devueltos también apunten a la dirección accesible por los colaboradores, por ejemplo `http://192.168.1.50:8081/guias`.

Solicitud para Postman (`POST http://localhost:8081/guias`, con `Authorization: Bearer <access_token>`):

```json
{
  "id_envio": "8d4f9a2c-0e3b-4f61-9c72-5a1b3d7e8f90",
  "id_cobro": "a1957e60-826e-4f4c-9a52-53ec0f9a8b21"
}
```

La respuesta `201 Created` y la consulta incluyen `codigo_guia`, `url_seguimiento` y `fecha_emision`. Usa el código devuelto en `GET http://localhost:8081/guias/{codigo_guia}` para consultar la guía. Los errores siguen el contrato: `400` datos inválidos, `401` no autenticado, `404` envío o cobro no encontrado, `409` ya existe una guía para ese envío, `422` pago no aprobado y `503` servicio no disponible.

Las guías se guardan en la tabla `guias` de PostgreSQL.

## Proceso 2: Logística de envíos

La API implementa Clasificación CCPL, Ruta de reparto, Distribución de última milla y Trazabilidad. Las solicitudes asíncronas se persisten en PostgreSQL y el worker las procesa en segundo plano. Los eventos `EnvioClasificado`, `RutaAsignada` y `EnvioEntregado` se guardan en el outbox consultable; no se requiere Kafka ni RabbitMQ.

### Clasificación CCPL

`POST /clasificaciones` recibe `codigo_guia`, `id_ccpl`, `peso_kg`, `ubigeo_destino` (seis dígitos) y `tipo_envio`. Un ubigeo registrado determina la zona y el envío se agrega a un lote abierto compatible. Responde `202 Accepted` con `id_solicitud`; consulta `GET /solicitudes/{id_solicitud}` para conocer el resultado. El evento `EnvioClasificado` incluye `codigo_guia`, `id_lote`, `zona_destino` y `estado`.

```json
{
  "codigo_guia": "SP1234567890123456",
  "id_ccpl": "CCPL-LIM",
  "peso_kg": 1.25,
  "ubigeo_destino": "150101",
  "tipo_envio": "Encomienda"
}
```

### Asignar ruta

`POST /rutas` recibe `id_lote`, `zona_destino` y `fecha_reparto` (fecha ISO 8601). Responde `202 Accepted` con `id_solicitud`; el worker asigna un transportista y vehículo activos con capacidad suficiente y disponibles en esa fecha. `GET /rutas/{id_ruta}` devuelve la ruta y el orden de guías. El evento `RutaAsignada` contiene `id_ruta`, `id_transportista`, `id_vehiculo` y `orden_entrega`.

### Registrar entrega de última milla

`POST /entregas` recibe `id_ruta`, `codigo_guia`, `resultado_intento` (`entregado`, `no entregado` o `reprogramado`), `fecha_hora`, `geolocalizacion` opcional y una referencia `evidencia` obligatoria para una entrega confirmada. La evidencia se registra como URL o ruta de archivo; el backend no almacena la imagen. Responde `202 Accepted` con `id_intento` y `estado_entrega`; consulta `GET /entregas/{id_intento}` para obtener el intento. Solo el resultado `entregado` publica `EnvioEntregado`.

```json
{
  "id_ruta": "a1957e60-826e-4f4c-9a52-53ec0f9a8b21",
  "codigo_guia": "SP1234567890123456",
  "resultado_intento": "entregado",
  "evidencia": "https://evidencias.example/entrega/123.jpg",
  "fecha_hora": "2026-12-01T15:30:00Z",
  "geolocalizacion": {
    "latitud": -12.0464,
    "longitud": -77.0428
  }
}
```

### Trazabilidad

`POST /envios/{codigo_guia}/estados` recibe `nuevo_estado` (`registrado`, `clasificado`, `en ruta`, `entregado` o `no entregado`), `fecha_hora`, `id_responsable` y `ubicacion` opcional. Cada transición válida queda auditada. `GET /envios/{codigo_guia}/estados` devuelve el historial. No se permiten transiciones inválidas, como marcar como entregado un envío que aún no está en ruta.

### Eventos, errores y permisos

- `GET /eventos` devuelve hasta 100 eventos outbox pendientes; después de que el consumidor procese uno, `POST /eventos/{id_evento}/publicar` lo marca como publicado.
- Clasificación: `400` datos inválidos, `404` guía o CCPL no encontrados, `409` envío ya clasificado, `422` destino no reconocido y `503` servicio no disponible.
- Ruta: `400` datos inválidos, `404` lote o ruta no encontrados, `409` lote ya asignado, `422` sin transporte disponible para la zona y fecha y `503` servicio no disponible.
- Distribución: `400` datos inválidos, `404` ruta o guía no encontradas, `409` intento duplicado, `422` falta evidencia para una entrega confirmada y `503` servicio no disponible.
- Trazabilidad: `400` datos inválidos, `401` no autenticado, `403` sin permiso, `404` guía no encontrada, `409` transición inválida y `503` servicio no disponible.
- Fuera del perfil `local`, se requieren `SCOPE_ccpl`/`ROLE_CCPL`, `SCOPE_operaciones`/`ROLE_OPERACIONES`, `SCOPE_mensajero`/`ROLE_MENSAJERO` y `SCOPE_logistica`/`ROLE_LOGISTICA` para las operaciones correspondientes. El perfil `local` mantiene el acceso sin token para desarrollo.

Solo se implementan los procesos 1 (Procesamiento de envíos) y 2 (Logística de envíos). Reclamos y Filatelia quedan fuera de alcance.

### Prueba local sin OAuth

Para pruebas locales de Postman puedes iniciar Spring Boot con el perfil `local`, que permite solicitudes sin Bearer token. Actívalo solo en tu entorno local con `$env:SPRING_PROFILES_ACTIVE = "local"` antes de iniciar la aplicación. Sin ese perfil, las rutas siguen exigiendo JWT. No uses el perfil local en producción.

## Registrar y consultar cobros

El servicio Java expone `POST /cobros` para registrar pagos y `GET /cobros/{id_cobro}` para consultarlos. Los registros se guardan en la tabla `cobros` de PostgreSQL junto con monto, moneda, medio, referencia, estado y fecha.

En modo local, usa **No Auth** en Postman. Para registrar un pago, envía `id_envio`, `monto` positivo, moneda de tres letras, `medio_pago` (`efectivo`, `tarjeta` o `transferencia`) y `referencia_operacion` para pagos digitales. El servicio devuelve `id_cobro`, `estado_pago` y `fecha_hora`. Una referencia igual a `RECHAZADO` simula un rechazo para probar el `422`; el proyecto no está conectado a una pasarela bancaria real. Los errores documentados son `400` datos inválidos, `401` no autenticado, `404` cobro no encontrado en consultas, `409` cobro duplicado por envío y referencia, `422` pago rechazado y `503` servicio no disponible.

Guías consulta Cobros desde la misma base de datos. En producción, `POST /cobros` requiere un JWT con `SCOPE_cajero`, `ROLE_CAJERO`, `SCOPE_servicio_autorizado` o `ROLE_SERVICIO_AUTORIZADO`.
