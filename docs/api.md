# API

Hay **dos APIs**, con papeles muy distintos:

| API | Entre | Para qué | ¿Bloquea el servicio si falla? |
|---|---|---|---|
| **Local** | Comanderas ↔ TPV Core, en la LAN del bar | Comandas, mesas, marcha | Sí: si cae, se pasa a la comanda en papel |
| **Nube** | TPV Core → backend | Copia, informes, latido | **Nunca** |

**El diseño de los contratos importa ahora, aunque no existan todavía**: la app no
se puede escribir contra un contrato que cambia cada semana.

---

# API local (Core ↔ comanderas)

Servidor **Ktor (Netty)** dentro de la app del Core. Decisión y motivos en el
[ADR 0002](adr/0002-core-y-comanderas.md).

## Descubrimiento y transporte

Puerto **8443**, solo HTTPS: toda la API va cifrada. (La única excepción es el
[servidor de reparto](#servidor-de-reparto), aparte y en otro puerto, que no tiene rutas de la API.)
El emparejamiento usa la IP que viene en el
QR; después, si la IP cambia, el móvil vuelve a encontrar la caja por NSD.

- El Core se anuncia por **NSD/mDNS**. Un candidato solo se acepta si pasa la
  fijación completa de la huella; si no, se ignora sin avisar. Si el router
  bloquea NSD, queda la IP del emparejamiento (conviene reservarla).
- **TLS** con un certificado **autofirmado EC P-256** que genera el Core. La
  comandera lo **fija por huella SHA-256** (la que viene en el QR) durante el
  emparejamiento: solo confía en ese certificado. Nada viaja en claro por el Wi-Fi.
- Servidor **Ktor sobre Netty**, que se arranca desde `LaTerrazaApp` (la app del
  Core). `ServicioCore` solo mantiene la notificación en primer plano para que el
  sistema no cierre el proceso. Si el servidor no consigue arrancar (puerto
  ocupado, certificado roto), reintenta el arranque con espera creciente: 5 s,
  15 s, 30 s y después cada 60 s. Si se cae más tarde, no se reinicia solo: eso
  queda para una entrega siguiente.
- Peticiones HTTP para las órdenes y un canal **SSE** (`GET /lan/v1/eventos`) para los
  eventos en vivo. No es un WebSocket: el motor de Ktor que usa el móvil en Android no
  lo soporta.

## Emparejamiento

```
1. El gerente pulsa "Emparejar comandera" en el Core y elige el empleado por
   defecto → muestra un QR con la dirección del Core, la huella de su
   certificado y un código de un solo uso
2. La comandera lee el QR y envía el código y su modelo (POST /pair)
3. El Core muestra la solicitud y el gerente pulsa "Aceptar" (o "Rechazar")
4. La comandera consulta el estado (GET /pair/{id}, con el código en X-Codigo)
5. Al aceptarse, el Core devuelve una sola vez el id y el token del dispositivo
6. La comandera guarda el token cifrado con el Android Keystore
```

El QR es texto plano, `terraza:1?h=<ip>&p=<puerto>&f=<huella>&c=<código>`, con los
valores codificados como URL. El código vale **5 minutos** y es de **un solo uso**.
El Core guarda solo el **SHA-256 del token**, nunca el token.

### Emparejar con código (sin cámara)

Para un móvil sin cámara o un emulador, el Core enseña también, bajo el QR, la
dirección, un **código corto** y la **huella corta**. El móvil escribe dirección y
código y usa las mismas rutas `POST /pair` y `GET /pair/{id}`: el código corto vale
en lugar del del QR.

- **Código corto:** 8 caracteres del alfabeto Base32 de Crockford
  (`0123456789ABCDEFGHJKMNPQRSTVWXYZ`, sin I, L, O ni U), mostrado `XXXX-XXXX`.
  Al teclearlo se admiten minúsculas, guiones y espacios, y la O cuenta como 0 y la
  I y la L como 1. El Core lo guarda ya **normalizado**.
- **Un solo uso y 5 minutos**, como el del QR. Tras **5 códigos malos** seguidos la
  invitación se anula y hay que generar otra en el Core.
- **Huella corta:** los **16 primeros hexadecimales** (64 bits) del SHA-256 del
  certificado, en mayúsculas, mostrados `XXXX-XXXX-XXXX-XXXX`. Sin QR, el móvil no
  conoce la huella: se conecta una vez solo para leer el certificado (sin enviar
  ningún dato), enseña la huella corta y el camarero la **compara con la de la
  tablet**. Solo si coinciden se envía el código, ya con el certificado fijado.

El token identifica **el dispositivo**; el **PIN** identifica al empleado que lo
usa. Revocar el dispositivo en el Core invalida el token al instante.

## Rutas de la entrega 1

Todas bajo `/lan/v1`. Las que piden dispositivo llevan `Authorization: Bearer
<token-del-dispositivo>`; las que piden sesión, además `X-Sesion: <token-de-sesión>`.

| Ruta | Autenticación | Para qué |
|---|---|---|
| `GET /ping` | Ninguna | Comprobar que la caja responde: `{"ok":true}` |
| `POST /pair` | Código del QR en el cuerpo | Pedir el emparejamiento: `{codigo, modelo}` → `{solicitudId}` |
| `GET /pair/{id}` | Cabecera `X-Codigo` | Estado: `pendiente`, `aceptado` (con `dispositivoId` y `token`), `rechazado` o `caducado` |
| `GET /employees` | Dispositivo | Empleados activos y el empleado por defecto del dispositivo |
| `POST /session` | Dispositivo | Abrir sesión con PIN: `{empleadoId, pin}` → `{token, empleadoId, nombre, expiraTs, rol}` |
| `DELETE /session` | Dispositivo + `X-Sesion` | Cerrar la sesión; solo cierra una sesión del propio dispositivo |
| `GET /me` | Dispositivo + `X-Sesion` | Dispositivo y empleado de la sesión |

Las **sesiones de empleado** duran **12 horas** y viven solo en la memoria del Core:
si la app del Core se reinicia, hay que volver a introducir el PIN. Tras **5 fallos
seguidos** de PIN, ese empleado queda bloqueado un minuto, y la espera se dobla en
cada bloqueo hasta 30 minutos.

`rol` es `ENCARGADO` o `CAMARERO` y lo decide la caja por el empleado de la sesión: el
móvil lo usa solo para enseñar u ocultar opciones, nunca lo manda en las órdenes.

## Rutas de la entrega 2 (sala, carta y comanda)

Todas piden dispositivo **y** sesión: `Authorization: Bearer <token-del-dispositivo>`
y `X-Sesion: <token-de-sesión>`. El actor de lo que se haga es el empleado de la
sesión en ese móvil.

| Ruta | Para qué |
|---|---|
| `GET /sala` | Zonas, mesas, pases, motivos de anulación y cuentas abiertas con sus líneas |
| `GET /carta` | Carta vigente: familias, productos con formatos, notas rápidas, visibles y agotados |
| `POST /mesas/{id}/abrir` | Abrir la mesa: `{comensales?}` → la cuenta |
| `GET /cuentas/{id}` | Una cuenta con sus líneas |
| `POST /cuentas/{id}/enviar` | Añadir las líneas del borrador y enviar la comanda: `{lineas:[{id, productoId, formatoId, cantidad, nota}]}` → la cuenta |

- **`GET /sala`** trae `motivos`: la lista cerrada de motivos de anulación, que el
  móvil necesita para anular una línea o una cuenta. Cada uno lleva `id`, `texto`,
  `gastado` (`SI`, `NO` o `SEGUN_ESTADO`), `exigeNota` y `orden`. El campo es opcional
  al leer (por defecto, lista vacía); un `gastado` desconocido se lee como `SEGUN_ESTADO`.
- **`GET /carta`** lleva `ETag`. Si la petición trae `If-None-Match` con el mismo
  valor, responde **304** sin cuerpo. El contenido se ordena antes de calcular el
  `ETag`, así que el mismo contenido da siempre el mismo valor.
- **`POST /mesas/{id}/abrir`**: si la mesa ya tiene cuenta abierta responde **409
  `mesa_ocupada`** con el `cuentaId` de la que existe, para que el móvil entre en ella.
- **`POST /cuentas/{id}/enviar`** es **idempotente por `id` de línea**: el `id` es un
  UUID que pone el móvil, y repetir el envío tras un corte no duplica nada.
  - Solo añade: no hay versión que acertar. Las líneas cuyo `id` ya está en la cuenta
    se saltan; si **no queda ninguna línea nueva**, no se envía nada y se devuelve la
    cuenta tal como está (reintento de un envío que ya entró).
  - Cada plato se comprueba con la regla de la tablet (existe, está en la carta,
    no agotado, en franja, el formato existe). Si uno falla, **no se añade ni se
    envía nada**: **409 `no_disponible`** con el `lineaId` de la que falla.
  - También es 409 `no_disponible` una línea cuyo `id` ya pertenece a **otra cuenta**.
  - Dos líneas con el mismo `id` en la misma petición se rechazan (409 `conflicto`).
  - Cantidad de 1 a 99. La nota, si la hay, se recorta y no puede pasar de **140
    caracteres** (409 `conflicto`).
  - Si la cuenta ya no está viva (cobrada, anulada…): **409 `cuenta_cerrada`**.
  - El tope del cuerpo es **32 KiB** (el resto de rutas, 4 KiB): una mesa grande ronda
    las 30 líneas.
  - Solo se envían las líneas del móvil junto con lo que la cuenta tenga pendiente;
    las comandas salen en cocina (o en la impresora de respaldo) como las de la tablet.

La comandera consulta `GET /sala` y `GET /cuentas/{id}` **cada 5 s mientras la
pantalla está a la vista** (no sondea con la app en segundo plano) y `GET /carta`
cada 60 s con `If-None-Match`.

## Rutas de la entrega 3 (resto de órdenes)

Piden dispositivo **y** sesión, como las de la entrega 2. Las que llevan cuerpo aceptan hasta
**32 KiB**; las dos de agotados no leen ninguno, así que el tope no les afecta. El actor es el empleado de la sesión; el rol (encargado o camarero) lo decide
la caja por esa sesión, nunca un campo del móvil. Las órdenes sobre una cuenta llevan la
`version` que el móvil ha visto: si la cuenta ha cambiado desde entonces, responden **409
`cuenta_cambiada`** y no hacen nada. Todas devuelven la cuenta resultante, salvo las dos
de agotados (`{"ok":true}`).

El **PIN del encargado va solo en el cuerpo** (`pin`), nunca en la URL ni en cabeceras, y
la caja no lo escribe en registros ni en la auditoría. Si la sesión es de un encargado,
el PIN no hace falta y se ignora.

| Ruta | Cuerpo | Para qué |
|---|---|---|
| `POST /barra/abrir` | `{nombre, id?}` | Abrir una cuenta de barra con ese nombre; con `id`, idempotente (ver abajo) |
| `POST /cuentas/{id}/marchar` | `{version, paseId}` | Marchar un pase (pasa sus líneas de «en espera» a «marchadas») |
| `POST /cuentas/{id}/precuenta` | `{version}` | Pedir la precuenta; se imprime en la caja |
| `POST /cuentas/{id}/lineas/{lineaId}/servir` | `{version}` | Marcar la línea como servida |
| `POST /cuentas/{id}/lineas/{lineaId}/anular` | `{version, motivoId, nota?, pin?}` | Anular una línea; `nota` de hasta **140** caracteres |
| `POST /cuentas/{id}/lineas/{lineaId}/invitar` | `{version, motivo, pin?}` | Invitar una línea (sale a cero) |
| `POST /cuentas/{id}/anular` | `{version, motivoId, nota?, pin?}` | Anular la cuenta entera; `nota` de hasta **140** caracteres |
| `POST /productos/{id}/agotado` | (vacío) | Marcar el plato como agotado; solo encargado, o camarero si el encargado lo permite en Gestión (`CAMAREROS_MARCAN_AGOTADO`); el móvil solo enseña el menú al encargado |
| `DELETE /productos/{id}/agotado` | (vacío) | Quitar el agotado; mismo permiso que marcarlo |

Ejemplo: anular una línea desde un móvil de camarero (con el PIN del encargado).

```http
POST /lan/v1/cuentas/c-42/lineas/l-7/anular
Authorization: Bearer <token-del-dispositivo>
X-Sesion: <token-de-sesión>

{ "version": 12, "motivoId": "mot-error", "nota": "Se pidió por error", "pin": "****" }
```

La respuesta es la cuenta con `version: 13`. Si la cuenta ya estaba en la versión 13
porque alguien la tocó antes:

```json
{ "error": "cuenta_cambiada", "mensaje": "La cuenta ha cambiado desde otro sitio" }
```

- **Anular una línea o una cuenta, e invitar** piden autorización de encargado. Con una
  sesión de camarero sin `pin` responde **403 `pin_necesario`**; con `pin` erróneo,
  **403 `pin`**. Si el encargado aún no ha creado su PIN: **409 `pin_sin_crear`**.
  Tras varios fallos seguidos: **423 `bloqueado`** con `esperaMs`.
- **Agotados** con una sesión de camarero: **403 `sin_permiso`**, salvo que el encargado haya activado en Gestión
  que los camareros los marquen (`CAMAREROS_MARCAN_AGOTADO` = "1"). El móvil solo ofrece el menú de agotados al encargado.
- **`POST /barra/abrir` con `id`**: el móvil genera un `id` (`[A-Za-z0-9_-]{1,64}`) y lo
  reutiliza al reintentar. El mismo `id` devuelve la misma cuenta de barra viva, sin crear
  otra. Si ese `id` ya lo usa una mesa o una cuenta cerrada, responde **409**; si no es
  válido, **400**. Sin `id`, la caja pone el suyo.
- **Cobrar no existe** en el móvil (ADR 0002): no hay ruta para ello.
- Las órdenes sobre una cuenta ya cerrada responden **409 `cuenta_cerrada`**.

## Rutas de la entrega 5 (versión y actualización)

Por el mismo servidor TLS. Esta entrega solo añade rutas: no cambia las que ya había.

| Ruta | Autenticación | Respuesta |
|---|---|---|
| `GET /lan/v1/version` | Ninguna | La versión de la caja (abajo) |
| `GET /lan/v1/app.apk` | Solo el token del dispositivo (`Authorization: Bearer`), sin `X-Sesion` | El APK instalado de la caja |

```json
{"versionCode":2,"versionName":"0.2.0","protocolo":1,"tamano":29545678,"sha256":"…"}
```

- **`tamano`** son los bytes del APK y **`sha256`** su huella en hexadecimal. El móvil
  comprueba las dos cosas después de descargar y no instala nada que no coincida.
- **`/app.apk` no pide sesión de empleado**: con una versión incompatible el móvil no llega
  a entrar con su PIN y aun así tiene que poder actualizarse. Un móvil sin token, con un
  token desconocido o revocado recibe el mismo **401 `revocado`** que en el resto de la API.
- **Como mucho 2 descargas a la vez.** La tercera recibe **503 `ocupada`** y el móvil avisa
  de que se reintente en un momento. No se reanudan descargas.
- El APK se lee del propio paquete instalado y se envía por flujo; el SHA-256 se calcula una
  vez por proceso, a la primera petición.

### `PROTOCOLO_LAN`

Constante del código (`domain/lan/Versiones.kt`), hoy **1**. Se sube **a mano** solo cuando un
cambio rompe la compatibilidad entre móvil y caja. Cada release sube `versionCode`; esto no.
Qué hace un móvil al comparar con la caja (`decidirVersion`):

| Caso | Resultado |
|---|---|
| No se ha podido leer la versión, o la caja es antigua y no tiene la ruta (404) | Nada; se reintenta en la siguiente comprobación |
| Mismo protocolo y `versionCode` de la caja igual o menor | Nada |
| Mismo protocolo y `versionCode` de la caja mayor | Banda «Hay una versión nueva: toca para actualizar» en la Sala |
| Protocolo de la caja **mayor** | Pantalla completa «Hay que actualizar», con botón **Actualizar** |
| Protocolo de la caja **menor** | Pantalla completa «Hay que actualizar la caja», sin botón (Android no instala una versión más antigua encima) |

Con la pantalla completa el móvil no manda órdenes, pero **no toca el borrador**: lo no enviado
se conserva. Un móvil revocado que intenta descargar vuelve a emparejar.

## Servidor de reparto

Para la **primera instalación** en un móvil que aún no tiene la app. Es independiente del
servidor de la API.

- Puerto **8080**, **HTTP sin cifrar** (el navegador de un móvil sin la app no puede fijar
  nuestro certificado). El riesgo está aceptado en el [ADR 0002](adr/0002-core-y-comanderas.md).
- Solo existe mientras la tablet tiene abierto **Gestión › Dispositivos › Repartir la app**:
  se cierra al salir de la pantalla o a los **5 minutos**, lo que pase antes.
- Una sola ruta: `GET /laterraza.apk`, con `application/vnd.android.package-archive` y
  `Content-Disposition: attachment`. Cualquier otra da 404. **No sirve ninguna ruta de la API.**
- Si el puerto está ocupado o la tablet no tiene red, la pantalla lo dice y no enseña el QR.

Las actualizaciones posteriores no usan este servidor: van por `/lan/v1/app.apk`, cifradas y
con la huella fijada.

## Errores

Toda respuesta de error lleva la misma forma: `{ "error": "...", "mensaje": "..." }`
(más `cuentaId` o `lineaId` en `mesa_ocupada` y `no_disponible`, y `esperaMs` en `bloqueado`).
El `mensaje` es texto para mostrar; la comandera decide por `error`.

| HTTP | `error` | Cuándo |
|---|---|---|
| 400 | `peticion`, `datos` | JSON mal formado o datos no válidos |
| 401 | `revocado` | Sin token, token desconocido o dispositivo revocado |
| 401 | `sesion` | Sesión de empleado caducada, cerrada o de otro dispositivo |
| 403 | `pin` | PIN incorrecto |
| 403 | `pin_necesario` | La orden pide el PIN del encargado y la sesión es de camarero sin `pin` |
| 403 | `sin_permiso` | La sesión no puede hacerlo (marcar o quitar agotados siendo camarero) |
| 404 | `no_encontrado` | Empleado que no existe o no puede entrar |
| 409 | `conflicto` | Otro error de negocio (por ejemplo, PIN del encargado sin crear o empleado sin PIN, líneas repetidas o nota de más de 140 caracteres en «enviar») |
| 409 | `mesa_ocupada` | La mesa ya tiene cuenta abierta; el cuerpo lleva `cuentaId` |
| 409 | `cuenta_cambiada` | La cuenta cambió desde la `version` que mandó el móvil; no se hizo nada |
| 409 | `pin_sin_crear` | El encargado aún no tiene PIN y la orden lo necesita |
| 409 | `cuenta_cerrada` | La cuenta ya no admite líneas (cobrada, anulada…) |
| 409 | `no_disponible` | Un plato del pedido ya no se puede pedir, o su línea ya está en otra cuenta; el cuerpo lleva `lineaId` |
| 410 | `caducado` | Código del QR caducado o ya usado |
| 413 | `peticion` | Cuerpo de más de 4 KiB (32 KiB en `POST /cuentas/{id}/enviar` y en las rutas de la entrega 3 que llevan cuerpo) |
| 423 | `bloqueado` | Demasiados intentos de PIN; el cuerpo lleva `esperaMs`, lo que falta para poder probar otra vez |
| 500 | `interno` | Fallo inesperado en el Core |
| 503 | `ocupada` | Ya hay 2 descargas de `/lan/v1/app.apk` en curso |

## Órdenes

```http
POST /lan/v1/orders/{orderId}/lines
Authorization: Bearer <token-del-dispositivo>
X-Employee-Session: <sesión abierta con PIN>

{
  "expected_version": 7,
  "lines": [
    { "id": "uuid-generado-en-la-comandera", "product_id": "...",
      "qty": 2, "course_id": "...", "notes": "sin cebolla" }
  ]
}
```

| Situación | Respuesta | Qué hace la comandera |
|---|---|---|
| Versión correcta | `200` con la cuenta y `version: 8` | Marca la comanda como enviada |
| Línea ya recibida (mismo UUID) | `200`, sin duplicar | Igual: **idempotente** |
| Otra comandera cambió la cuenta | `409` con el estado actual | Muestra el estado y reintenta lo que falte |
| Dispositivo revocado | `401` | Pide emparejar de nuevo |

Otras órdenes, con el mismo esquema de versión: abrir mesa, cambiar comensales,
marchar pase, anular línea (con permiso), pedir precuenta.

**La comandera no cobra.** No hay órdenes de cobro en la API local.

## Eventos y estado de las impresoras

| Ruta | Para qué |
|---|---|
| `GET /eventos` | Canal de eventos en vivo (SSE) |
| `GET /impresoras` | Estado de las impresoras, el mismo que enseña la tablet |

Piden dispositivo **y** sesión, como las de la entrega 2.

### `GET /eventos`

Respuesta `text/event-stream` que no termina. Cada evento es una línea `data:` con un
JSON de **solo `tipo` e `id`**: nunca nombres, importes ni líneas. El móvil, al
recibirlo, relee por las rutas de siempre.

```text
data: {"tipo":"cuenta","id":"c-42"}

data: {"tipo":"sala"}

: latido
```

| `tipo` | Cuándo | `id` |
|---|---|---|
| `sala` | Cambian las cuentas abiertas, la sala o los pases | — |
| `cuenta` | Cambia una cuenta (nueva versión) o se cierra | La cuenta |
| `carta` | Cambian la carta, los agotados o el calendario | — |
| `impresoras` | Cambia el estado de las impresoras | — |
| `sesion` | La sesión o el dispositivo ya no valen (revocado, sesión cerrada); la caja cierra el canal | — |

- **Latido** cada **15 s** (`: latido`, un comentario SSE) y, con él, la caja vuelve a
  comprobar el token y la sesión. El primer latido sale nada más abrir el canal: el
  móvil lo toma como «conectado» y relee todo.
- **Un canal por dispositivo**: abrir otro cierra el anterior.
- El móvil da el canal por muerto si pasan **35 s sin recibir nada** (ni evento ni latido).
- Al reconectar, el móvil relee el estado completo: no se fía de haber recibido todos
  los eventos.

### `GET /impresoras`

```json
{ "impresoras": [
  { "nombre": "Cocina", "texto": "Sin respuesta", "tono": "MAL",
    "averia": "Sin papel", "pendientes": 2, "fallidos": 1 }
] }
```

`nombre`, `texto` (el estado tal como lo dice el chip de la tablet, sin el nombre:
«Sin papel», «Sin respuesta», «2 sin imprimir»), `tono` (`BIEN`, `AVISO` o `MAL`), `averia`
(opcional: «Sin papel», «Tapa abierta» o «Con error»), `pendientes` y `fallidos`. **No lleva la IP ni el último error técnico**: eso solo se ve en la tablet.

La caja no manda la banda: el móvil la compone con estos campos («Cocina: sin papel · 1 sin imprimir»), con `averia` en lugar de `texto` si la hay.

---

# API de la nube (Core → backend)

## Principios

1. **La nube nunca bloquea el cobro.** Todo lo que falla aquí se degrada, no
   rompe la venta.
2. **Idempotencia por identificador del cliente.** La app genera el UUID; el
   servidor responde igual si recibe la misma venta dos veces.
3. **Los importes viajan en céntimos enteros**, nunca en coma flotante.
4. **Las fechas en UTC ISO-8601**, con el desfase del local aplicado solo al
   mostrar.

## Autenticación

```http
POST /v1/auth/token
Content-Type: application/json

{
  "device_id": "uuid-del-core",
  "secret": "..."
}
```

Respuesta: `{"access_token": "...", "expires_in": 86400}`

**Solo el Core habla con la nube, con un token propio.** Las comanderas nunca se
conectan al backend. Los empleados y sus permisos se gestionan en el Core; la nube
recibe el `employee_id` de cada venta, pero no autentica empleados. Lo importante
es que el token no caduque en mitad de un servicio. El token se renueva con
refresco automático y, si falla, la app **sigue vendiendo** y sincroniza luego.

## Venta

```http
POST /v1/sales
Authorization: Bearer <token>
Idempotency-Key: <uuid-de-la-venta>

{
  "id": "9f1c...",
  "ticket_number": 1042,
  "ts": "2026-10-09T20:14:33Z",
  "total_cents": 1240,
  "shift_id": "...",
  "order_id": "...",
  "employee_id": "...",
  "device_id": "...",
  "payments": [
    { "method": "EFECTIVO", "amount_cents": 1240,
      "cash_given_cents": 2000, "cash_change_cents": 760 }
  ],
  "lines": [
    {
      "product_id": "...",
      "name_snapshot": "Cerveza rubia",
      "qty": 2,
      "unit_price_cents": 225,
      "vat_rate": 21,
      "line_total_cents": 450
    }
  ]
}
```

```http
201 Created
{
  "id": "9f1c...",
  "received_at": "2026-10-09T20:14:34Z",
  "sync_state": "SYNCED",
  "fiscal_record_id": "..."
}
```

| Situación | Respuesta | Qué hace la app |
|---|---|---|
| Venta nueva | `201` | Marca sincronizada |
| Misma venta repetida | `200` con el mismo cuerpo | **Idempotente: no duplica** |
| Token caducado | `401` | Renueva y reintenta una vez |
| Validación fallida | `422` con el campo | Lo guarda en cuarentena y avisa |

**El 422 es importante.** Si una venta se rechaza por un dato inválido, mandarla
en bucle nunca prosperará. Pasa a **cuarentena** y se avisa, en vez de bloquear
la cola detrás de un elemento que siempre va a fallar.

## Sincronización por lotes

```http
POST /v1/sync
```

```json
{
  "terminal_id": "...",
  "sales": [ /* … */ ],
  "shifts": [ /* … */ ],
  "stock_movements": [ /* … */ ]
}
```

Respuesta por elemento:

```json
{
  "results": [
    { "id": "9f1c...", "status": "OK" },
    { "id": "3a2b...", "status": "QUARANTINE", "reason": "line_total_mismatch" }
  ],
  "server_time": "2026-10-09T20:14:40Z"
}
```

| `status` | Significado |
|---|---|
| `OK` | Aceptada, se borra de la `outbox` |
| `QUARANTINE` | Rechazada de forma permanente, requiere revisión |
| `RETRY` | Error temporal, se reintenta con retroceso |

## Turnos y caja

```http
POST   /v1/shifts/open
POST   /v1/shifts/{id}/close
GET    /v1/shifts/{id}
```

## Catálogo

```http
GET /v1/products?updated_since=<iso>
```

Solo lectura. El catálogo se edita desde la app; el servidor es la copia
consolidada. El parámetro `updated_since` permite bajar solo lo que cambió.

## Latido

```http
POST /v1/heartbeat
```

```json
{
  "terminal_id": "...",
  "app_version": "1.0.0",
  "pending_sync": 3,
  "printers_reachable": { "BARRA": true, "COCINA": true },
  "waiter_devices_connected": 3,
  "open_orders": 5,
  "card_attempts_unresolved": 0,
  "shift_open": true,
  "ts": "2026-10-09T20:15:00Z"
}
```

Cada 5 minutos. **Sin latido durante 30 minutos salta una alerta crítica.** Es la
forma de detectar el fallo más frecuente en un TPV de un solo local: el Core
está apagado y nadie lo sabe hasta que un cliente pide pagar.

## Códigos de estado que importan

| Código | Significado | Reacción en la app |
|---|---|---|
| `200` / `201` | Correcto | Limpia la `outbox` |
| `401` | Token caducado | Renueva y reintenta **una vez** |
| `409` | Conflicto de versión | Recarga el recurso |
| `422` | Validación | Cuarentena, no reintentar |
| `429` | Límite de tasa | Espera y reintenta |
| `5xx` | Servidor caído | Reintenta con retroceso |

## Reintentos

| Reintento | Espera |
|---|---|
| 1.º | 0 s |
| 2.º | 2 s |
| 3.º | 5 s |
| 4.º | 15 s |
| 5.º | 60 s |
| Después | Backoff exponencial, hasta 30 min |

## Seguridad

- Todo por **HTTPS** con validación de certificado.
- **Nunca** datos de tarjeta: solo `card_last4`, `provider_tx_id` y `auth_code`.
  El número de tarjeta no sale del datáfono, así que no pasa por ninguna de las
  dos APIs.
- Filtro explícito de logs sobre el cuerpo de las peticiones.
- Token en almacenamiento cifrado de Android, nunca en texto plano en
  preferencias.

## Lo que este contrato **no** tiene

- **Endpoints de facturación.** El módulo fiscal es local y propio; la nube recibe
  el registro ya firmado, no lo genera.
- **Gestión de usuarios.** Empleados y dispositivos se gestionan en el Core.
- **Webhooks.** No hay nada más que notificar: la app pregunta.

Ver [Arquitectura](arquitectura.md) y [Legal](legal.md).