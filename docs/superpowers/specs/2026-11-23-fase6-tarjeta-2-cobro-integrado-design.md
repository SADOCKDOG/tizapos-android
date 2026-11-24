# Fase 6, entrega 2: cobro con tarjeta integrado (sandbox de SumUp)

## 0. Dónde encaja

Fase 6 en tres entregas (ver la spec de la entrega 1, §0). La 1, número de operación en «Tarjeta (manual)», está
fusionada e instalada (esquema 16). Esta es la **2**: el cobro integrado de [ADR 0003](../../adr/0003-cobro-con-tarjeta.md)
(`CardPaymentPort`, intentos, la regla contra cobrar dos veces, pantalla de espera, recuperación al arrancar)
probado contra el **sandbox de SumUp**. La 3 será el adaptador de Comercia, cuando Comercia conteste.

## 1. Objetivo

Que la caja mande el importe al datáfono y, si se aprueba, la cuenta se cierre sola, **sin que se pueda cobrar dos
veces** aunque se corte la red o se cierre la app a mitad. Todo lo que no depende del proveedor (puerto,
intentos, pantallas, recuperación, resolución a mano) se construye ahora, para que Comercia sea solo un adaptador.

**Para quién, hoy:** solo la tablet de pruebas, contra el lector virtual Solo del sandbox. El dueño no tiene ni
quiere cuenta de SumUp.

Antigoals:
- Que la **caja real cambie** en algo: tras instalar esta entrega el personal ve lo mismo que hoy (decisión del
  usuario).
- **Cobrar dos veces** al mismo cliente, o cerrar una cuenta que no se cobró.
- Que un fallo de la integración **impida cobrar**: «Tarjeta (manual)» sigue siempre ahí.
- Guardar datos de tarjeta: ni número, ni caducidad, ni últimos dígitos.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Qué ve la caja real | **Nada nuevo**: solo «Tarjeta (manual)» como hasta ahora (decisión del usuario) |
| 2 | Cómo se activa | **Solo en la app de pruebas** (`es.laterraza.tpv.debug`): el adaptador de SumUp y su clave van solo en la variante debug; la release no lleva adaptador. La configuración de producción (pantalla en Gestión, clave cifrada) se diseña con Comercia en la entrega 3 (decisión del usuario, opción C) |
| 3 | Resultado desconocido que no se aclara | **El encargado mira el datáfono y marca «Sí se cobró» o «No se cobró»** (decisión del usuario) |
| 4 | Alcance | Cobrar una **cuenta** en la caja (tablet). Saldar fiados y los móviles siguen como hoy (decisión del asistente) |
| 5 | Esquema | De la versión 16 a la 17, con una migración que no borra nada |

## 3. Cuándo sale el botón «Tarjeta»

- Hilt da un `CardPaymentPort?` (o un equivalente «sin datáfono»):
  - **release** (`src/release`): sin datáfono, siempre.
  - **debug** (`src/debug`): `SumUpCloudAdapter` si `local.properties` tiene `sumup.apiKey`, `sumup.merchantCode` y
    `sumup.readerId` (pasan a `BuildConfig` **solo en debug**); si falta alguno, sin datáfono.
- Sin datáfono, la pantalla de cobro es **idéntica a la de hoy**. Con datáfono, aparece **«Tarjeta»** junto a
  «Tarjeta (manual)».
- La clave secreta del sandbox queda dentro del APK de pruebas: se acepta porque es de pruebas y ese APK solo
  va a la tablet de pruebas. Nunca en git ni en la release (una prueba lo comprueba, §8.1).

## 4. Al cobrar con «Tarjeta»

```
┌──────────────────────────────────────┐
│  Tarjeta · 12,50 €                   │
│  Esperando al datáfono…              │
│  Pide al cliente que pase la tarjeta │
│                          [Cancelar]  │
└──────────────────────────────────────┘
```

Flujo (mismo permiso `COBRAR` y PIN del encargado si hace falta, comprobado **antes** de llamar al datáfono; caja
abierta de hoy, como el resto de cobros):

1. Se **guarda el intento** (`IN_PROGRESS`, con el importe de la cuenta y su versión) en su propia transacción,
   **antes** de llamar al proveedor. Si la cuenta ya tiene un intento `IN_PROGRESS` o `UNKNOWN`, no se empieza
   otro.
2. Se llama a `charge()` y la pantalla espera.
3. Según el resultado:
   - **Aprobado** → en una transacción: intento `APPROVED`, venta con `MetodoPago.TARJETA`, ticket en la cola
     (sin cajón), cuenta cerrada, evento en el Registro. Pasa a la pantalla del ticket, como hoy.
   - **Denegado** → intento `DECLINED`, aviso «Tarjeta denegada» con el motivo si lo hay; la cuenta sigue abierta y
     se puede cobrar de otra forma.
   - **Cancelado** → intento `CANCELLED`, aviso «Cobro cancelado»; la cuenta sigue abierta.
   - **Desconocido** → intento `UNKNOWN` y se pasa a §5.
- **«Cancelar»** pide al proveedor que cancele (`cancel()`). Solo surte efecto si el cliente aún no ha pasado la
  tarjeta; si el proveedor dice que no, la pantalla sigue esperando el resultado. Nunca se da por cancelado sin
  que lo confirme el proveedor.
- Ticket: «Pagado con tarjeta · Op. <código del proveedor>» (el `transaction_code` de SumUp). La reimpresión
  igual.
- **El cobro no depende de la pantalla.** `charge()` y su espera corren en un ámbito del Core (como la cola de
  impresión), no en el ViewModel: si el camarero sale de la pantalla, el cobro sigue y se aplica solo al acabar. La
  pantalla solo observa el estado del intento. Si Android mata la app, la recuperación al arrancar (§5) lo retoma.

### 4.2 Casos raros del intento

- **Aprobado con la cuenta ya no abierta o con otra versión** (no debería pasar por §4.1, pero puede tras una
  reparación de datos): no se crea venta. El intento queda `APPROVED` **sin venta**, con evento en el Registro, y
  el cierre de caja lo enseña como «Cobro con tarjeta sin venta: revisa y devuelve en el datáfono» (no bloquea).
  La `order_version` del intento se compara siempre al cerrar.
- **Se pierde la respuesta del `checkout`** (red caída justo al mandarlo): el intento queda `UNKNOWN` sin
  `provider_ref`. Si el proveedor no deja buscarlo por nuestra referencia (§7.4), no hay consulta automática
  posible y solo queda «Resolver a mano».

### 4.1 Mientras hay un intento pendiente

Mientras la cuenta tenga un intento `IN_PROGRESS` o `UNKNOWN`:
- **No se puede cambiar la cuenta**: añadir, quitar, anular, invitar, mover o cobrar de cualquier forma (tablet y
  órdenes del móvil). Error: «Hay un cobro con tarjeta en curso en esta cuenta». Así el importe cobrado es
  siempre el total de la cuenta al cerrarla.
  - Es un `ErrorCuenta.TransicionInvalida` con ese mensaje: por la red viaja como el conflicto genérico que ya
    existe (`RutasLan`), así que **no cambia `PROTOCOLO_LAN`** y los móviles instalados lo enseñan sin
    actualizarse.
- Al abrir la cuenta o su cobro en la tablet se vuelve a la pantalla de espera o a la de §5, según el estado.
- En la sala la mesa se ve como hoy (decisión del asistente: no hay sitio para más señales y es raro).

## 5. Resultado desconocido

```
┌───────────────────────────────────────────────┐
│  Tarjeta · 12,50 €                            │
│  No sabemos si se ha cobrado.                 │
│  Comprobando con el datáfono…                 │
│                                               │
│  [Comprobar ahora]      [Resolver a mano]     │
└───────────────────────────────────────────────┘
```

- La app consulta sola (`queryStatus`) mientras la pantalla está abierta, y también **al arrancar el Core**, para
  todos los intentos `IN_PROGRESS` o `UNKNOWN` (un `IN_PROGRESS` al arrancar es un cobro cortado: se trata como
  `UNKNOWN`). Si la consulta da un resultado definitivo, se aplica como en §4.3 (aprobado cierra la cuenta con su
  venta y ticket).
- **«Resolver a mano»**: lo hace el **encargado** (permiso nuevo `RESOLVER_COBRO_TARJETA`: encargado sí, camarero
  con el PIN del encargado). Pregunta «Mira el datáfono: ¿se cobró este importe?»:
  - **«Sí se cobró»** → pide el **número de operación del recibo** (mismo campo de la entrega 1, con «Sin
    recibo») y cierra la cuenta: venta `TARJETA`, ticket, intento `APPROVED` con resolución `MANUAL` y el número en
    `card_op_refs`.
  - **«No se cobró»** → intento `FAILED` con resolución `MANUAL`; la cuenta queda libre.
  - Ambas dejan su evento en el Registro con quién resolvió.
- Un intento resuelto a mano **no se vuelve a consultar**. Si después el proveedor dijera lo contrario, no se
  cambia nada: el encargado lo vio en el datáfono (riesgo aceptado).

## 6. Al cerrar caja

- El paso «Cobros con tarjeta del turno» (entrega 1) incluye también los cobros con `TARJETA`: salen en «Con
  número» con su «Op. <código>», y cuentan en «N cobros · total». Los resueltos a mano con «Sin recibo» salen en
  «Sin recibo» y se completan igual con «Añadir nº».
- Si hay **intentos sin resolver** en alguna cuenta, «Cerrar caja» no deja seguir hasta resolverlos: aviso
  «Hay un cobro con tarjeta sin resolver en la mesa X» con **«Resolver a mano»** directamente en el aviso (sin
  tener que abrir la mesa; funciona sin red) (decisión del asistente: cerrar con un cobro en el aire
  descuadraría el Z).
- Los intentos `APPROVED` sin venta (§4.2) salen como aviso en ese paso, sin bloquear.
- Z y X: el total de tarjeta suma `TARJETA` y `TARJETA_MANUAL`, como hoy.

## 7. Datos y adaptadores

### 7.1 Esquema 16 → 17

Tabla nueva `card_payment_attempts` (sin borrados; sí se actualiza el estado):
`id`, `order_id`, `order_version`, `amount` (céntimos), `provider` (`SUMUP`, `FAKE`), `client_ref` (el id que
mandamos al proveedor, único), `provider_ref` (nulo hasta que lo dé), `status` (`IN_PROGRESS`, `APPROVED`,
`DECLINED`, `CANCELLED`, `UNKNOWN`, `FAILED`), `transaction_code`, `decline_reason`, `resolution` (`AUTO` o
`MANUAL`, nulo mientras no se resuelve), `sale_id`, `created_ts`, `updated_ts`, `employee_id`, `resolved_by`.
Índices: (`order_id`, `status`) y `client_ref` único.

Sin datos de tarjeta. `SinBorradosTest` no admite borrados nuevos.

### 7.2 Puerto

El de ADR 0003 (`charge`, `queryStatus`, `cancel`; `Approved`, `Declined`, `Cancelled`, `Unknown`), en
`application/`, sin Android. `Approved` lleva la referencia y el código de transacción; se quita `cardLast4` del
ADR (antigoal de datos de tarjeta). El ADR se actualiza con esto.

### 7.3 `FakeCardPayment`

Solo para pruebas: se programa el resultado de cada llamada (aprobado, denegado, cancelado, desconocido, error de
red, tarda) para cubrir todos los caminos sin red.

### 7.4 `SumUpCloudAdapter` (solo debug)

Con el cliente Ktor que ya tiene el proyecto (sin dependencias nuevas), las mismas llamadas que
`tools/sumup_sandbox.py`:
- `charge`: `POST /v0.1/merchants/{mc}/readers/{reader}/checkout` con el importe en céntimos; después consulta la
  transacción por su `client_transaction_id` cada ~2 s hasta un resultado (`SUCCESSFUL` → aprobado, `FAILED` →
  denegado, `CANCELLED` → cancelado). Sin resultado en ~90 s, o error de red → `Unknown`.
- `queryStatus`: `GET /v2.1/merchants/{mc}/transactions?client_transaction_id=…`; si aún no existe la
  transacción o hay error de red, sigue `Unknown`.
- `cancel`: `POST /v0.1/merchants/{mc}/readers/{reader}/terminate`.
- **Referencia propia:** el plan comprueba en la documentación de SumUp (y en el sandbox) si el `checkout` del
  lector acepta un identificador nuestro o una clave de idempotencia. Si lo acepta, se manda el `client_ref` del
  intento, para poder buscarlo aunque se pierda la respuesta; si no, se guarda el `client_transaction_id` que
  devuelve y se aplica §4.2.
- La clave nunca se escribe en el log; los logs no llevan datos de tarjeta.
- Tiempos y reintentos exactos: del constructor del plan.

## 8. Pruebas

### 8.1 Automáticas

- Dominio: transiciones de estado del intento; no se empieza un intento con otro pendiente.
- Casos de uso con `FakeCardPayment`: aprobado (venta, ticket, cuenta cerrada, una sola transacción), denegado,
  cancelado, desconocido y su consulta posterior, cortado al arrancar, resolver a mano en los dos sentidos (con
  permiso y PIN), la cuenta bloqueada para cambios y para otros cobros, el cierre bloqueado con intentos sin
  resolver, el paso del cierre con cobros `TARJETA`.
- Adaptador SumUp con un motor HTTP falso de Ktor: cada respuesta del sandbox a su resultado; error de red →
  `Unknown`; la clave no sale en el log.
- Variantes: la release no tiene adaptador ni `sumup.*` en su `BuildConfig`.
- Datos: migración 16 → 17 y la cadena completa; ninguna sentencia de borrado nueva.
- Pantallas: botón solo con datáfono, espera, cancelar, desconocido, resolver a mano.

### 8.2 En el bar (tablet de pruebas, con el Virtual Solo abierto en el navegador)

Cobrar imprime el ticket (sin cajón); el cierre imprime el Z: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Cobrar una cuenta con «Tarjeta» y aprobar en el Virtual Solo: ticket con «Op. …» |
| 2 | Cobrar y denegar o cancelar en el lector: la cuenta sigue abierta |
| 3 | «Cancelar» en la tablet antes de pasar la tarjeta |
| 4 | Cortar la wifi de la tablet a mitad: «No sabemos si se ha cobrado»; volver la wifi y «Comprobar ahora» |
| 5 | Cerrar la app a mitad de un cobro y volver a abrirla: retoma el intento |
| 6 | Resolver a mano «Sí se cobró» y «No se cobró» |
| 7 | Cerrar caja con un intento sin resolver (bloquea) y después resuelto; el paso de tarjeta enseña los integrados |
| 8 | Instalar la release encima en la tablet real: no cambia nada a la vista, y su base (con datos reales) pasa del esquema 16 al 17 al arrancar (la app de pruebas tiene otra base: esta es la prueba de la migración en la release) |

## 9. Documentación

`docs/adr/0003-cobro-con-tarjeta.md` (sin `cardLast4`, resolución a mano, activación solo en debug hasta
Comercia), `docs/runbook.md` (cobro integrado en pruebas y resolución a mano), `docs/modelo-datos.md` (esquema
17), `docs/desarrollo.md` (claves `sumup.*` en `local.properties`), `docs/funciones.md`, `docs/planificacion.md`.

## 10. Fuera de esta entrega

Comercia; la configuración de producción del datáfono en Gestión; saldar fiados con tarjeta integrada; cobrar en
el móvil; devoluciones por el datáfono; cobro parcial o dividido con tarjeta; elegir entre varios datáfonos.

## 11. Decisiones del asistente

- Solo cuentas, no fiados: el fiado ya tiene «Tarjeta (manual)» y meterlo dobla los caminos sin ganar nada en
  pruebas.
- La cuenta queda bloqueada mientras hay un intento pendiente: es la forma más simple de que lo cobrado sea
  siempre el total al cerrar.
- No hay venta `PENDIENTE_DE_CONFIRMAR`: la venta se crea solo al saber que se cobró (la cuenta espera
  bloqueada), que cumple la regla del diseño (sin cobro no hay venta ni baja de stock).
- Resolver a mano es del encargado (camarero con su PIN), porque decide sobre dinero.
- El cierre de caja no deja seguir con intentos sin resolver.
- Sin últimos dígitos de la tarjeta en ningún sitio.
- En la sala la mesa con intento pendiente no se marca distinto.
- El cobro corre en un ámbito del Core, no en la pantalla: salir de ella no lo deja a medias.
- El bloqueo viaja a los móviles como el error de conflicto que ya existe: sin cambio de protocolo.
- Un aprobado que llega con la cuenta ya cerrada no crea venta: queda avisado en el cierre para devolverlo.
- «Resolver a mano» también desde el aviso del cierre de caja.
