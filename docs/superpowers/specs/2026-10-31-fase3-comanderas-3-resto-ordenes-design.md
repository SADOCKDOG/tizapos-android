# Fase 3, entrega 3: el resto de órdenes desde el móvil — diseño

- **Fecha:** 2026-10-31
- **Estado:** propuesto, pendiente de revisión
- **Parte de:** [diseño de la fase 3](2026-10-23-fase3-comanderas-design.md) (§3, entrega 3)
- **Sigue a:** la [entrega 2](2026-10-27-fase3-comanderas-2-mesas-comanda-design.md) (mesas y comanda), fusionada en `main` (PR #18)

## 1. Objetivo y entregable

Todo lo que la pantalla de cuenta de la tablet hace, salvo cobrar, se puede
hacer desde el móvil. La tablet (Core) sigue siendo la única fuente de verdad:
ejecuta las órdenes con los mismos casos de uso y decide permisos y PIN.

Entregable verificable: **todo lo de la pantalla de cuenta funciona desde el móvil**.

## 2. Decisiones tomadas

| # | Decisión | Respuesta |
|---|---|---|
| 1 | Órdenes que llegan al móvil | Marchar pases, precuenta, servir, anular línea, invitar, anular cuenta, cuentas de barra, aviso de alérgenos y marcar o quitar agotados |
| 2 | Autorización | **PIN del encargado escrito en el móvil**, con el mismo diálogo de la tablet; la caja lo comprueba con su contador de fallos y bloqueo. Si el empleado de la sesión es **ENCARGADO**, no se le pide |
| 3 | Agotados | Solo un empleado **ENCARGADO** los marca o quita desde el móvil |
| 4 | Cómo viajan las órdenes | **Una ruta por orden, con la versión de la cuenta.** Los casos de uso de la tablet ya comprueban la versión: un cambio desde otro sitio o un reintento tras perder la respuesta da `409 cuenta_cambiada`, así que nada se marcha ni se invita dos veces |
| 5 | Sin red | Las órdenes directas **no van al borrador**: tienen que llegar a la caja en el momento. Sin conexión sus botones se desactivan; añadir platos al borrador sigue funcionando |
| 6 | Cobro | **No se cobra en el móvil** (ADR 0002) |
| 7 | Menores aplazados | Entran los de la entrega 2 que tocan lo que cambia (§9) |

Descartado: **una sola ruta `/ordenes` con la orden dentro**. Ahorra rutas, pero
mezcla validación, errores y documentación de todas las órdenes en un sitio y
complica las pruebas de cada una.

## 3. Rutas

En `/lan/v1`, todas con el token del dispositivo y la sesión del empleado, como
las de la entrega 2. Todas devuelven la **cuenta resultante** (`CuentaDto`),
salvo las de agotados, que devuelven `OkDto`.

| Ruta | Cuerpo | Caso de uso |
|---|---|---|
| `POST /barra/abrir` | `nombre` | `AbrirCuentaBarra` |
| `POST /cuentas/{id}/marchar` | `version`, `paseId` | `MarcharPase` |
| `POST /cuentas/{id}/precuenta` | `version` | `PedirPrecuenta` |
| `POST /cuentas/{id}/lineas/{lineaId}/servir` | `version` | `MarcarServida` |
| `POST /cuentas/{id}/lineas/{lineaId}/anular` | `version`, `motivoId`, `nota?`, `pin?` | `AnularLinea` |
| `POST /cuentas/{id}/lineas/{lineaId}/invitar` | `version`, `motivo`, `pin?` | `Invitar` |
| `POST /cuentas/{id}/anular` | `version`, `motivoId`, `nota?`, `pin?` | `AnularCuenta` |
| `POST /productos/{id}/agotado` | — | `MarcarAgotado` |
| `DELETE /productos/{id}/agotado` | — | `QuitarAgotado` |

El tope de cuerpo de 32 KiB de `/enviar` se aplica a todas. La nota de anular
tiene el mismo tope de 140 caracteres que las notas de línea.

### 3.1 Errores nuevos

| Error de dominio | HTTP | `error` | El móvil |
|---|---|---|---|
| `CuentaModificada` | 409 | `cuenta_cambiada` | Vuelve a pedir la cuenta y avisa: «La cuenta ha cambiado desde otro sitio; revisa los cambios y repite» |
| `PinNecesario` | 403 | `pin_necesario` | Deja el diálogo abierto con el campo del PIN |
| `PinSinCrear` | 409 | `pin_sin_crear` | Muestra «Crea antes el PIN del encargado en Gestión» |
| `SinPermiso` | 403 | `sin_permiso` | Muestra el mensaje del dominio |

Siguen igual: `pin` (403), `bloqueado`, `cuenta_cerrada`, `no_disponible`,
`no_encontrado` y `conflicto`.

### 3.2 PIN

- Va **solo en el cuerpo**, por TLS. Nunca en la URL, en los registros ni en la
  auditoría.
- Lo comprueba `AutorizarEncargado` de la caja: mismo contador y mismo bloqueo
  que en la tablet. Fallar desde el móvil también bloquea Gestión en la tablet,
  como fallar en la propia tablet.
- **ENCARGADO sin PIN:** si el empleado de la sesión LAN tiene rol ENCARGADO, la
  caja lo da por autorizado y apunta su id en `autorizadoPor`. La caja lo
  decide por la sesión, nunca por lo que mande el móvil.

## 4. Casos de uso: actor por llamada

`AnularLinea`, `Invitar`, `AnularCuenta`, `MarcharPase`, `MarcarServida`,
`PedirPrecuenta`, `AbrirCuentaBarra`, `MarcarAgotado`,
`QuitarAgotado` y `AutorizarEncargado` reciben hoy el `Actor` en el
constructor. Ganan un parámetro `actor` que por defecto es el de la tablet: las
llamadas de la tablet no cambian y su lógica tampoco.

- `CasosComanda` (caja) les pasa el actor de la sesión LAN, como ya hace
  `EnviarDesdeComandera`.
- Un fallo de PIN desde el móvil queda en la auditoría a nombre del empleado
  del móvil.
- `MarcarAgotado` y `QuitarAgotado` desde la LAN exigen rol ENCARGADO
  (`SinPermiso` si no).
- **Esquema:** sin cambios. Actor y `autorizadoPor` ya se guardan en la
  auditoría.

## 5. Puertos

`PuertoCuenta` y `PuertoSala` ya tienen una función por orden. En el móvil,
`PuertoCuentaRemoto` y `PuertoSalaRemoto` dejan de lanzar «no disponible en el
móvil» y llaman a las rutas de §3. Se añaden a `PuertoCuenta`:

- **`autorizaSinPin(): Boolean`**: en el móvil, verdadero si el empleado de la
  sesión es ENCARGADO; en la tablet, siempre falso.
- **`conectado: StateFlow<Boolean>`**: en el móvil sale del último sondeo; en la
  tablet, siempre verdadero.
- **`puedeMarcarAgotado`** de `CartaVigente`: en el móvil, verdadero solo para
  ENCARGADO.

Tras cada orden, `PuertoCuentaRemoto` publica la cuenta devuelta en su caché
(`publicar`, como tras enviar): la hoja cambia al momento, sin esperar al
sondeo de 5 s. Con `409 cuenta_cambiada` pide la cuenta otra vez antes de
lanzar el error.

## 6. Pantallas del móvil

Se reutilizan los diálogos de la tablet (`DialogoLinea`, motivos de anulación,
invitar, PIN, nombre de la cuenta de barra), adaptados al ancho del móvil donde
haga falta. Textos y lógica son los mismos: el mismo `CuentaViewModel`.

### 6.1 Sala

- Aparece la **pestaña Barra**: las cuentas de barra abiertas en tarjetas con
  nombre, total y minutos.
- Debajo, **«Nueva cuenta de barra»** abre el diálogo de nombre o apodo y entra
  en la cuenta.

### 6.2 Cuenta

- **Carta:** el icono ⚠ en los platos con alérgenos, como en la tablet.
- **Barra de abajo:** sin cambios («N sin enviar · total · Enviar»).
- **Hoja de la cuenta:**
  - Arriba, **«Marchar <pase>»**: un botón por pase con algo en espera.
  - Líneas sin enviar: como ahora (− / +, nota y quitar).
  - Líneas enviadas: al tocarlas se abre **`DialogoLinea`**, con los alérgenos
    en rojo y Servida, Invitar y Anular, según lo que permita el estado de la
    línea (mismas reglas que la tablet). Lo enviado no cambia de cantidad: se
    anula, como en la tablet.
  - Abajo, el menú **«⋮ Cuenta»** con **Precuenta** y **Anular cuenta**.
- **El PIN:** `pideEncargado(linea)` decide en el móvil si el diálogo lleva el
  campo, igual que en la tablet; con `autorizaSinPin()` no sale. Si la caja
  contesta `pin_necesario` (se envió algo mientras tanto), el diálogo sigue
  abierto y enseña el campo (`errorPin`, como hoy en la tablet).
- **Agotados:** con `puedeMarcarAgotado`, una pulsación larga en un plato ofrece
  «Marcar agotado» o «Quitar agotado». El móvil que lo marca lo ve al momento;
  los demás, en la siguiente actualización de la carta (60 s como mucho).
- **Precuenta:** la caja la imprime como desde la tablet; en el móvil sale
  «Precuenta enviada a la impresora».
- **Sin cobro.**

### 6.3 Mientras se envía una orden y sin red

- Mientras una orden directa está en camino se muestra el mismo indicador de
  espera que al enviar.
- Con `conectado` falso, los botones de las órdenes directas (marchar, los de
  `DialogoLinea`, el menú «⋮ Cuenta», nueva cuenta de barra) salen
  desactivados. Añadir platos al borrador sigue funcionando.
- Las órdenes que fallan por red muestran el mensaje de red de siempre y no se
  reintentan solas.

### 6.4 Atrás

Sin cambios: en la Sala no hace nada; en una cuenta pregunta «¿Volver a la
sala?» y vuelve a la pestaña de su zona, también a Barra.

## 7. Pruebas

### 7.1 Automáticas (JVM)

- **Casos de uso:** con un actor del móvil, el empleado queda como actor y como
  `autorizadoPor` en la auditoría; con el actor por defecto, la tablet sigue
  igual.
- **Rutas** (una prueba por ruta): camino bueno con la cuenta devuelta;
  `cuenta_cambiada` al repetir con la versión vieja; `pin_necesario`, `pin`,
  `bloqueado`, `pin_sin_crear` y `sin_permiso`; un ENCARGADO autoriza sin PIN y
  un CAMARERO no; el PIN no aparece en la auditoría; la precuenta deja trabajo
  de impresión; agotados solo con ENCARGADO.
- **Puerto remoto:** cada orden publica la cuenta devuelta; con 409 vuelve a
  pedirla; sin red, `conectado` pasa a falso.
- **ViewModel:** sin campo de PIN con `autorizaSinPin()`; con `pin_necesario` el
  diálogo sigue abierto; sin conexión, órdenes directas desactivadas.
- **Pantallas (Robolectric):** pestaña Barra y nueva cuenta de barra; marchar en
  la hoja; `DialogoLinea` con alérgenos; menú «⋮ Cuenta» sin cobrar; pulsación
  larga solo para ENCARGADO.

### 7.2 En el bar

Tablet como caja y Xiaomi en release:

1. Abrir una cuenta de barra desde el móvil, pedir y enviar.
2. Marchar los Segundos desde el móvil: sale la comanda.
3. Precuenta desde el móvil: se imprime y la mesa pasa a precuenta.
4. Marcar servida una línea enviada.
5. Anular una línea enviada con PIN; con PIN incorrecto, el aviso; invitar.
6. Anular una cuenta con algo enviado.
7. Con un empleado ENCARGADO: anular sin PIN y marcar un agotado (lo ven la
   tablet y, al minuto como mucho, otro móvil).
8. Tocar la misma mesa a la vez en la tablet y en el móvil: «La cuenta ha
   cambiado…».
9. Sin Wi-Fi: las órdenes directas salen desactivadas y añadir sigue
   funcionando.
10. Atrás desde una cuenta de barra: vuelve a la pestaña Barra.

## 8. Documentación que se actualiza

- `docs/api.md`: las rutas de §3 y los errores de §3.1.
- `docs/runbook.md`: el PIN en el móvil, qué órdenes no funcionan sin red y qué
  hacer ante «La cuenta ha cambiado».
- `docs/planificacion.md`: entrega 3 hecha, al terminar.

## 9. Menores aplazados que entran

De las revisiones de la entrega 2:

1. «Enviada ✓» sin haber enviado nada si la cuenta desaparece a mitad del envío.
2. Un «Fallo» o «Enviada» se queda en el ViewModel y sale al entrar en otra mesa.
3. Sin red, el diálogo repite «No se ha podido enviar» y el runbook promete
   otro texto: se igualan.
4. La caché de `PuertoCuentaRemoto` no se borra al revocar.
5. El degradado izquierdo de `BarraFamilias` tapa la familia elegida.
6. La espera de 400 ms empieza con «Cargando» y no cuando sale la carta.
7. «Emparejar de nuevo» borra los pedidos sin enviar sin decirlo: el diálogo
   añade «Los pedidos sin enviar de este móvil se borran».
8. La spec de la entrega 1 (§7.1 y §7.2) dice huella de 8 hex: pasa a 16
   (`XXXX-XXXX-XXXX-XXXX`), con la razón.
9. Código muerto: `LineaBorrador.aDto()` en `MapeosLan.kt`.

Los demás menores siguen aplazados: son cosméticos o defensivos y no pierden
datos.

## 10. Fuera de esta entrega

Eventos en vivo, NSD, chips de impresora en el móvil y reparto de la app y sus
actualizaciones desde la caja (entrega 4). Cobrar en el móvil. Pasar líneas de
una mesa a otra. Pestañas de Gestión deslizables.
