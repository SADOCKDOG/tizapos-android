# Fase 3, entrega 2: mesas y comanda desde el móvil — diseño

- **Fecha:** 2026-10-27
- **Estado:** propuesto, pendiente de revisión
- **Parte de:** [diseño de la fase 3](2026-10-23-fase3-comanderas-design.md) (§3, entrega 2)
- **Sigue a:** la entrega 1 (empleados y emparejamiento), fusionada en `main` (PR #17)

## 1. Objetivo y entregable

Un camarero abre una mesa desde su móvil, pide y la comanda sale en cocina. La
tablet (Core) sigue siendo la única fuente de verdad: precios, disponibilidad,
franjas y envío se deciden allí.

Entregable verificable: **un camarero pide desde el móvil y sale en cocina**.

## 2. Decisiones tomadas

| # | Decisión | Respuesta |
|---|---|---|
| 1 | Alcance añadido | Además de mesas y comanda: **emparejar con código** (alternativa al QR), **poder probar con el emulador** y **retroceso coherente en toda la app** |
| 2 | Cuenta en el móvil | **Carta a pantalla completa** con una barra fija abajo («3 sin enviar · 12,50 € · Enviar»); al tocarla sube una hoja con la cuenta entera |
| 3 | Borrador | **Se guarda en el móvil**, cifrado, por cuenta. Se borra al confirmar el envío o a las 12 h |
| 4 | Cómo se comparte la lógica | **Ports delante de Sala y Cuenta** (`PuertoSala`, `PuertoCuenta`): la tablet los implementa con los casos de uso de hoy y el móvil con llamadas al Core más el borrador. Mismos ViewModels |
| 5 | Conflictos al enviar | El envío **solo añade líneas**: el Core lo acepta aunque la cuenta haya cambiado. Solo hay 409 si la cuenta ya no está abierta (`cuenta_cerrada`) o si algo no está disponible (`no_disponible`). Esto ajusta la decisión 6 de la spec de la fase 3 |
| 6 | Atrás dentro de una cuenta | Pide confirmación y vuelve a la Sala **en la pestaña de la zona de esa mesa** (o Barra) |
| 7 | Atrás en la Sala | **No hace nada**, en la tablet y en el móvil. Para salir se usa el botón «Salir» |

Descartados:
- **Repositorios remotos** (el móvil ejecuta los casos de uso): la lógica correría en el móvil y el Core recibiría cuentas ya calculadas sin poder validarlas.
- **ViewModels propios del móvil**: ya descartado en la fase 3.
- **Borrador solo en memoria**: se perdería si Android cierra la app.

## 3. Arquitectura

### 3.1 Ports

`SalaViewModel` y `CuentaViewModel` dejan de recibir casos de uso y repositorios
sueltos y reciben un port cada uno:

- **`PuertoSala`**: observar la sala (zonas, mesas y cuentas abiertas en resumen) y
  abrir mesa. En la tablet también abrir cuenta de barra, abrir cajón y lo demás que
  la Sala ya hace; el móvil no lo implementa en esta entrega.
- **`PuertoCuenta`**: observar la cuenta, la carta (con franja y agotados) y las
  referencias (pases, motivos); añadir, anotar, cambiar cantidad de una línea sin
  enviar, quitar una línea sin enviar y enviar. En la tablet, además, el resto de
  órdenes de hoy (marchar, precuenta, anular, invitar, anular cuenta, servir). En el
  móvil esas órdenes no existen todavía: la pantalla del móvil no las muestra
  (entrega 3).

Implementaciones:

- **`PuertoSalaLocal` / `PuertoCuentaLocal`** (tablet): envuelven los casos de uso
  actuales sin cambiar su lógica. La tablet se comporta exactamente igual que hoy.
- **`PuertoSalaRemoto` / `PuertoCuentaRemoto`** (móvil): leen del Core por HTTP y
  guardan las líneas nuevas en el borrador local (§5).

### 3.2 Actor

Hoy los casos de uso reciben un `Actor` fijo de la tablet. Los que se llaman desde
el móvil (abrir mesa y enviar) reciben **el actor de la sesión**: empleado de la
sesión y dispositivo emparejado. El Registro muestra el **nombre del empleado** y
el de la comandera (lo que la entrega 1 dejó pendiente).

### 3.3 Caso nuevo en el Core: `EnviarDesdeComandera`

`EnviarDesdeComandera(cuentaId, lineas, actor)`, en **una sola transacción**:

1. La cuenta existe y está abierta; si no, `cuenta_cerrada`.
2. Para cada línea: si su UUID ya está en la cuenta, se salta (idempotencia).
3. Comprueba producto, formato, franja y agotados con la misma regla que
   `AnadirLinea`. Si alguna falla, **no se añade ni se envía nada** y responde
   `no_disponible` con el id de esa línea y el motivo.
4. Añade las líneas con sus UUID, su nota y el actor, y las envía igual que
   `EnviarComanda` (comandas por puesto a la cola de impresión).

No usa la versión de la cuenta: el envío solo añade.

## 4. API (`/lan/v1`)

Todas las rutas nuevas exigen el token del dispositivo y la sesión (`X-Sesion`).
Errores siempre `{error, mensaje}`.

| Ruta | Para qué | Respuesta |
|---|---|---|
| `GET /sala` | Zonas con mesas y cuentas abiertas en resumen: estado, comensales, total, minutos | 200 |
| `GET /carta` | Carta vigente: familias, platos, formatos, precios, franja en curso y agotados. Con `ETag` | 200 / 304 |
| `POST /mesas/{id}/abrir` | `{comensales?}` | 200 con la cuenta; **409 `mesa_ocupada` con el id de la cuenta abierta**, y el móvil entra en ella |
| `GET /cuentas/{id}` | Cuenta completa: líneas, estado de cada una, versión | 200 / 404 |
| `POST /cuentas/{id}/enviar` | `{lineas:[{id, productoId, formatoId, cantidad, nota}]}` | 200 con la cuenta enviada; 409 `cuenta_cerrada`; 409 `no_disponible` con `lineaId` |

- El tope de cuerpo es **32 KiB en `/enviar`** (una mesa grande lleva ~30 líneas) y
  sigue en 4 KiB en el resto.
- `GET /sala` y `GET /cuentas/{id}` los pide el móvil **cada 5 s mientras la
  pantalla está a la vista** y al volver a ella. Los eventos en vivo llegan en la
  entrega 4.
- Rutas del emparejamiento con código: §7.

## 5. El borrador en el móvil

- Una entrada por cuenta: lista de líneas con UUID, producto, formato, cantidad,
  nota y hora. Se guarda **cifrada** con el `Cifrador` del Keystore (como el token)
  en un fichero propio de la app.
- «Añadir», «Anotar», «− / +» y «Quitar» sobre líneas sin enviar solo tocan el
  borrador. Las ya enviadas no se tocan desde el móvil en esta entrega.
- `PuertoCuentaRemoto` mezcla las líneas del Core con las del borrador; las del
  borrador salen como «sin enviar».
- El precio que se ve en el borrador es el de la carta descargada. El total
  definitivo lo calcula el Core al enviar.
- Se borra al confirmar el envío, al pasar 12 h desde la última línea o si el
  móvil es revocado.

## 6. Pantallas del móvil

### 6.1 Sala

Sustituye a la pantalla provisional «Hola, Paco».

- Barra superior: nombre del empleado, nombre de la comandera y «Cerrar sesión».
  Debajo, la banda «Sin conexión con la caja» si hace falta.
- Pestañas de zonas; mesas en 2 columnas con el mismo estado que en la tablet
  (libre; abierta con total y minutos; precuenta).
- **La zona Barra no se muestra** en esta entrega (cuentas de barra: entrega 3).
- Mesa libre: diálogo de comensales (el mismo de la tablet). Mesa abierta: entra
  en su cuenta.

### 6.2 Cuenta

- Arriba: «Mesa T2 · 4 pers.».
- Familias en fichas con desplazamiento horizontal; platos debajo. Selector de
  formato si hay varios. Agotados tachados y no seleccionables.
- **Barra fija abajo:** «N sin enviar · total» y el botón **Enviar** (desactivado
  si no hay nada sin enviar).
- Al tocar la barra sube una **hoja con la cuenta**: lo enviado en gris con su
  estado (solo lectura) y lo sin enviar con − / +, nota y quitar. Una línea
  rechazada por el Core sale en rojo con el motivo.
- No se muestran marchar, precuenta, anular, invitar ni cantidades de líneas
  enviadas (entrega 3).

### 6.3 Reutilización

Mismos ViewModels que la tablet. Se comparten el diálogo de comensales, el
selector de formato, la tarjeta de mesa y los textos. Lo nuevo es la disposición:
`SalaMovil` y `CuentaMovil`.

## 7. Emparejar con código

Alternativa al QR por si la cámara o el escáner fallan; además permite emparejar
el emulador.

### 7.1 En la tablet

Junto al QR, en Gestión › Dispositivos:

> ¿Sin cámara? Dirección **192.168.1.x:8443** · Código **K7M4-Q2XP** · Huella **3F9A-21C7-8B04-D15E**

- **Código:** 8 caracteres del alfabeto Base32 de Crockford (sin 0/O ni 1/I/L),
  agrupados 4-4. Es de la misma invitación que el QR: de un solo uso y válido
  5 minutos.
- **Huella corta:** los 16 primeros caracteres hexadecimales del SHA-256 del
  certificado, agrupados 4-4-4-4. Se subió de 8 a 16 en la entrega 2: 32 bits se
  fuerzan sin red en horas; 64, no.
- **Intentos:** tras 5 códigos malos para la invitación vigente, se anula y hay
  que generar otra.

### 7.2 En el móvil

1. En «Emparejar», botón **«Emparejar con código»**: pide dirección (IP y puerto,
   8443 por defecto) y código.
2. El móvil conecta por TLS **sin fijar todavía** la huella, lee el certificado y
   muestra: «Huella de la caja: **3F9A-21C7-8B04-D15E**. ¿Es la misma que se ve en la
   tablet?».
3. Solo si el camarero confirma, envía el código (`POST /pair` con el código
   escrito en vez del del QR) y la huella completa queda fijada. Desde ahí, igual
   que con el QR: «Aceptar» en la tablet, PIN, etc.
4. Si no coincide: «No es la caja: no se conecta» y no se envía nada.

### 7.3 Emulador

El emulador llega a la tablet por la IP del Wi-Fi a través del ordenador. Con el
código no necesita cámara. El runbook lo explica.

## 8. Retroceso

En la tablet y en el móvil:

| Dónde | Atrás hace |
|---|---|
| Diálogo, ficha u hoja abierta | La cierra |
| Subpantalla de Gestión (Formatos, Pases…) | Vuelve a su pestaña |
| Cuenta (mesa o barra) | Pide confirmación «¿Volver a la sala?» (si hay líneas sin enviar: «Hay N líneas sin enviar: se quedan guardadas»); al confirmar vuelve a la Sala **en la pestaña de la zona de esa cuenta** |
| Tickets, Gestión | Vuelve a la Sala |
| Sala | **Nada.** Para salir, el botón «Salir» |
| Emparejar, «¿Quién eres?» (móvil) | Lo de la entrega 1: cancela la espera o borra el PIN; si no, nada |

## 9. Errores

| Caso | El camarero ve | Borrador |
|---|---|---|
| Sin conexión al enviar | «No se ha podido enviar: el pedido sigue guardado en el móvil» | Intacto; se reintenta con Enviar |
| Respuesta perdida tras enviar | Al reintentar, la cuenta ya enviada | Se borra (los UUID evitan duplicados) |
| `cuenta_cerrada` | «Esta mesa ya se ha cobrado o anulado» | Se conserva para pasarlo a mano a otra mesa |
| `no_disponible` | La línea en rojo con el motivo; no se envía nada | Intacto; el camarero quita o cambia la línea |
| Sesión caducada | Vuelve a «¿Quién eres?» | Intacto |
| Revocado | Vuelve a emparejar | Se borra |
| `mesa_ocupada` al abrir | Entra en la cuenta que ya existe | — |

## 10. Pruebas

### 10.1 Automáticas (JVM)

- `EnviarDesdeComandera`: idempotencia (mismo UUID dos veces), cuenta cerrada,
  plato agotado o fuera de franja (no se envía nada), actor = empleado.
- Rutas: `/sala`, `/carta` (con `ETag` y 304), `/mesas/{id}/abrir` (incluido el
  409 con el id), `/cuentas/{id}`, `/enviar` (incluido el tope de 32 KiB).
- `PuertoCuentaRemoto`: mezcla del borrador con la cuenta del Core; borrador
  guardado y recuperado; cada error de §9.
- `PuertoSalaLocal` / `PuertoCuentaLocal`: las pruebas actuales de Sala y Cuenta
  siguen pasando.
- Emparejar con código: caducidad, un solo uso, invitación anulada a los 5 fallos,
  huella corta, confirmación obligatoria.
- Retroceso: confirmación al salir de la cuenta y vuelta a la zona correcta;
  atrás en Sala no hace nada.

### 10.2 En el bar (las lanza Claude por adb; el usuario revisa)

1. Emparejar el **emulador** con código.
2. Abrir una mesa desde el móvil: se ve abierta en la tablet.
3. Pedir y enviar desde el móvil: **sale la comanda en cocina**.
4. Cortar el Wi-Fi a mitad de un envío y reintentar: no sale duplicada.
5. Cobrar la mesa en la tablet con borrador en el móvil: el móvil avisa de cuenta
   cerrada.
6. Retroceso en la tablet: dentro de una cuenta pide confirmación y vuelve a su
   zona; en Sala no hace nada.

Las pruebas 2 a 5 se pueden hacer con el Xiaomi o con el emulador. La release de
la tablet solo se actualiza instalando encima y con confirmación del usuario.

## 11. Documentación que se actualiza

- `docs/api.md`: rutas nuevas, códigos `mesa_ocupada`, `cuenta_cerrada`,
  `no_disponible`, tope de 32 KiB en `/enviar`, emparejar con código.
- `docs/runbook.md`: emparejar con código y con el emulador.
- `docs/planificacion.md`: entrega 2 hecha, al terminar.

## 12. Fuera de esta entrega

Marchar, precuenta, anular, invitar, cantidades de líneas enviadas, anular cuenta
y cuentas de barra en el móvil (entrega 3). Eventos en vivo, NSD, chips de
impresora en el móvil y reparto de la app y sus actualizaciones desde la caja
(entrega 4). Pasar líneas de una mesa a otra. Pestañas de Gestión deslizables.
