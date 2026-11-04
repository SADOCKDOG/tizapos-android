# Fase 3, entrega 4: en vivo y robustez — diseño

- **Fecha:** 2026-11-03
- **Estado:** implementada en la rama `feat/comanderas-en-vivo`; faltan las pruebas del bar (§8.3)
- **Parte de:** [diseño de la fase 3](2026-10-23-fase3-comanderas-design.md) (§3, entrega 4)
- **Sigue a:** la [entrega 3](2026-10-31-fase3-comanderas-3-resto-ordenes-design.md) (el resto de órdenes), fusionada en `main` (PR #19)

## 1. Objetivo y entregable

Lo que cambia en la caja o en un móvil se ve en los demás al momento, el móvil
encuentra la caja aunque cambie de IP, y el camarero sabe si hay conexión y si las
impresoras funcionan. La tablet sigue siendo la única fuente de verdad.

Entregable verificable: **un cambio en un móvil se ve en otro en menos de 1 s, y
cortar el Wi-Fi no pierde comandas**.

## 2. Decisiones tomadas

| # | Decisión | Respuesta |
|---|---|---|
| 1 | Alcance | **Solo en vivo y robustez.** El reparto de la app, sus actualizaciones y qué hacer con versiones distintas pasan a una **entrega 5** con su propia spec y su propia PR |
| 2 | Canal | **SSE** (`GET /lan/v1/eventos`). El motor `ktor-client-android` que ya usa el móvil soporta SSE y no soporta WebSocket (comprobado en la 3.2.3). Esto cambia lo que decía la spec de la fase 3 |
| 3 | Contenido de los eventos | **Solo el aviso** de qué ha cambiado (tipo e id), sin datos del negocio. El móvil relee por las rutas de siempre |
| 4 | Sondeo | **Se queda como red de seguridad:** 30 s con el canal abierto, 5 s sin canal. Si SSE falla, la app funciona como hoy |
| 5 | Encontrar la caja | **NSD** (`_laterraza._tcp`). El anuncio solo dice dónde probar; decide la huella fijada del certificado. El runbook sigue recomendando reservar la IP en el router |
| 6 | Impresoras en el móvil | **Solo lectura**, y solo se ven si hay un problema. Reintentar y reimprimir se quedan en la caja |
| 7 | Volver la conexión | **No se envía nada solo.** El camarero pulsa «Enviar» |

Descartados:
- **WebSocket:** obliga a cambiar de motor y rehacer la fijación de huella, y aporta un sentido móvil → caja que no se usa.
- **Petición larga:** no necesita nada nuevo, pero reconecta sin parar; SSE está hecho para esto.
- **Eventos con los datos dentro:** un evento perdido descuadraría el móvil; releer por las rutas de siempre lo evita y da el estado completo al reconectar sin código aparte.

## 3. Eventos

### 3.1 En la caja

`EventosLan` observa lo que la base y `SaludImpresoras` ya emiten y lo reparte a los
móviles conectados:

| Evento | Se lanza cuando | El móvil relee |
|---|---|---|
| `sala` | Cambian las cuentas abiertas o el plano de sala | `GET /sala` |
| `cuenta` (con `id`) | Una cuenta cambia de versión o se cierra | `GET /cuentas/{id}`, si la tiene abierta |
| `carta` | Cambian la carta, el calendario, la franja o los agotados | `GET /carta`, con su ETag |
| `impresoras` | Cambia el estado de las impresoras o sus trabajos | `GET /impresoras` |
| `sesion` | La sesión se ha revocado o ha caducado (la caja cierra después) | Vuelve a pedir el PIN |

Un cambio que no altera nada no lanza evento (por ejemplo, la misma lista de agotados).

### 3.2 La ruta

`GET /lan/v1/eventos`, con el token del dispositivo y la sesión del empleado:

- **Latido:** cada 15 s, un comentario SSE. En cada latido la caja vuelve a comprobar el token y la sesión; si no valen, manda `sesion` y cierra.
- **Un canal por dispositivo:** si el móvil reconecta, la caja cierra el anterior.
- El evento lleva solo `tipo` e `id`. Sin nombres, importes ni líneas.

### 3.3 En el móvil

`CanalEventos` mantiene el canal **mientras la app está en primer plano**:

- **Al llegar un evento:** relee lo que corresponda. Una ráfaga se agrupa en una lectura cada 200 ms como mucho.
- **Al conectar o reconectar:** relee sala, cuenta abierta, carta e impresoras una vez.
- **Reintentos:** a 1, 2, 4 y 8 s, y después cada 15 s.
- **Canal muerto:** 35 s sin recibir nada, ni evento ni latido, y reconecta.
- **Segundo plano:** cierra el canal; al volver, reconecta y relee.

### 3.4 Lo que no cambia

- Las órdenes siguen por sus rutas, con la versión de la cuenta.
- Las líneas del borrador del móvil no generan evento hasta enviarse. Las añadidas en la tablet sí, y otros móviles las ven como «Sin enviar (en la caja)».

## 4. Encontrar la caja

### 4.1 En la caja

Con el servidor en marcha, anuncia `_laterraza._tcp` con `NsdManager`: el puerto y, en
un atributo, los 16 primeros caracteres de la huella del certificado. El anuncio termina
con el proceso, sin un `retirar()` explícito: el servidor no se para mientras el proceso
vive. Un fallo del anuncio se reintenta y no afecta a las ventas ni a las comanderas ya
conectadas.

### 4.2 En el móvil

1. Intenta siempre la dirección guardada.
2. Tras dos intentos de canal fallidos seguidos, busca con NSD, sin dejar de intentar la dirección guardada. También busca antes de entrar, en las pantallas de empleado y PIN, donde no hay canal: al fallar por `SIN_CONEXION` la carga de empleados o la entrada con el PIN, una búsqueda a la vez. Si encuentra la caja, la carga de empleados se repite enseguida; el PIN nunca se reenvía solo, y el camarero lo vuelve a escribir. Si no la encuentra, no se avisa de nada más y se queda el error de siempre.
3. Ignora los anuncios cuya huella no coincide.
4. Prueba cada candidato con `/ping` y la **fijación completa de la huella**. Si responde, guarda la dirección y el puerto y reconecta.

### 4.3 Seguridad y límites

- El anuncio no es de fiar: solo dice dónde probar. Un impostor no pasa la fijación.
- Un reenviador TCP hacia la tablet de verdad sí la pasa, y su dirección puede quedar guardada. No lee ni cambia nada, porque el TLS va de extremo a extremo; solo puede cortar el tráfico, como cualquiera en la red. Si deja de reenviar, la búsqueda vuelve a encontrar la caja.
- Un candidato que falla la fijación se ignora **sin avisar**: un tercero en el Wi-Fi no debe asustar al camarero. El aviso «La caja no es la del QR» se queda para la dirección guardada.
- Un router con aislamiento de clientes bloquea NSD. Por eso el runbook sigue recomendando **reservar la IP de la tablet**.
- Emparejar sigue siendo con QR o código. Un móvil revocado tiene que emparejarse otra vez.

## 5. Impresoras en el móvil

- **`GET /lan/v1/impresoras`:** por impresora, nombre, estado en texto, pendientes y sin imprimir hoy. **No lleva la IP ni el último error técnico.**
- **Mismo cálculo que la tablet:** `avisos()` pasa de la capa de pantalla a `application/impresion`, y la usan la tablet y la ruta. La tablet se ve igual que hoy.
- **En pantalla:** con todo bien, nada. Con un problema, una banda bajo la barra superior, en Sala y Cuenta: «Cocina: sin papel» o «Barra: no responde · 2 sin imprimir».
- **Al tocarla:** el detalle y el texto «Avisa en la caja para reimprimir». Sin botones de reintentar ni reimprimir.

## 6. Aviso de conexión

Una sola fuente, `EstadoConexion`, en lugar de las dos de hoy (`SesionRemota` y
`ComanderaViewModel`):

- **Hay conexión** si el canal está abierto **o** la última llamada a la caja fue bien. Así, si SSE no funciona en una red, la app sigue como hoy con el sondeo de 5 s.
- **Se pierde** cuando fallan las dos cosas. No se muestra hasta pasados **3 s**, para no parpadear con cortes cortos del Wi-Fi.

| Estado | Cuándo | Banda (Sala y Cuenta) | Órdenes directas |
|---|---|---|---|
| Conectado | Hay conexión, o hace menos de 3 s que se perdió | Ninguna | Activas |
| Buscando | De 3 s a 15 s sin conexión | «Buscando la caja…» | Desactivadas |
| Sin conexión | Más de 15 s sin conexión | «Sin conexión con la caja. Lo que añadas se guarda en el móvil» | Desactivadas |

Una orden lanzada dentro de esos 3 s y que falle da su aviso normal. Añadir platos al
borrador funciona en todos los estados.

## 7. Aplazados de la entrega 3

1. **Borrador tras anular o cobrar:** al cerrarse la cuenta, el móvil borra su borrador. Si tenía líneas, avisa: «Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado». No hace falta tener esa Cuenta abierta: con cada lectura de la sala, el móvil pregunta a la caja por cada borrador cuya cuenta no sale en la lista, y solo la respuesta de la caja lo descarta. Una lectura que falla o una cuenta que aún no sale en la lista no lo tocan.
2. **Dos fuentes de conexión:** §6.
3. **Revocar:** `olvidarBorradores` borra también la carta y su ETag.
4. **Cuenta de barra duplicada al reintentar:** `AbrirBarraDto` gana el id, generado en el móvil. Si ya existe una cuenta con ese id, la caja la devuelve sin crear otra. El id ya es la clave: el esquema no cambia.
5. **Android 15 o superior, barra con la hoja a media altura:** primero se comprueba en un emulador con Android 15. Si se confirma, la franja se ancla al pie de la ventana de la hoja, no al de su contenido. La hoja se sigue abriendo igual.
6. **Dos órdenes solapadas:** `ocupado` pasa a ser un contador.

Los demás menores siguen aplazados: son cosméticos o de pruebas.

## 8. Pruebas

### 8.1 Primeras comprobaciones en dispositivo

Al principio de la implementación, porque el resto depende de ellas:

- Que el motor Android mantiene un canal SSE abierto, por TLS con la huella fijada, en el Xiaomi.
- Que el anuncio NSD de la tablet (Android 16) se ve desde el Xiaomi en el router real.

Si alguna falla, se avisa al usuario antes de seguir.

### 8.2 Automáticas (JVM)

- **Caja:** cada cambio lanza su evento y no otros; un cambio sin efecto no lanza nada; el latido; sesión revocada con evento y cierre; un canal por dispositivo; el evento sin datos del negocio; `GET /impresoras` sin IP y con el mismo resultado que la tablet; `/barra/abrir` repetido con el mismo id.
- **Móvil:** reconexión con espera creciente y relectura completa; canal muerto por falta de latido; agrupar ráfagas; el sondeo pasa de 30 s a 5 s y al revés; un candidato con otra huella se ignora sin aviso y con la correcta se guarda la dirección; los estados de §6 con su margen de 3 s; los aplazados.
- **Pantallas (Robolectric):** bandas de conexión y de impresora en Sala y en Cuenta.

### 8.3 En el bar

Tablet como caja y dos comanderas si se puede (el emulador sirve de segunda):

1. Enviar desde un móvil y verlo en el otro y en la tablet en menos de 1 s.
2. Un cambio en la tablet se ve en el móvil.
3. Un agotado marcado en la tablet se ve en el móvil al momento.
4. Apagar una impresora o quitarle el papel: banda en el móvil, que desaparece al recuperarla.
5. Cortar el Wi-Fi del móvil: banda; añadir; al volver, relectura y «Enviar».
6. Reiniciar la caja: el móvil reconecta solo y pide el PIN.
7. Cambiar la IP de la tablet: el móvil la encuentra sin volver a emparejar.
8. Revocar el móvil: sale al momento.
9. Canal abierto durante un servicio o 30 min, con y sin pantalla apagada.
10. Emulador con Android 15: barra con la hoja abierta.

## 9. Documentación que se actualiza

- `docs/api.md`: `/eventos`, `/impresoras` y el id en `/barra/abrir`.
- `docs/runbook.md`: bandas de conexión e impresora, reservar la IP y qué hacer si el router bloquea NSD.
- `docs/superpowers/specs/2026-10-23-fase3-comanderas-design.md`: WebSocket pasa a SSE, y una entrega 5 de reparto.
- `docs/planificacion.md`: entrega 4 hecha, al terminar, y la entrega 5 en la lista.

## 10. Fuera de esta entrega

Reparto de la app, sus actualizaciones y versiones distintas entre móvil y caja
(entrega 5). Pasar líneas de una mesa a otra. Pestañas de Gestión deslizables.
