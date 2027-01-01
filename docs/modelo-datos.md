# Modelo de datos

## El dinero se guarda en céntimos enteros

Es la corrección más importante respecto al prototipo, que usaba `Double` para
todo importe. `Double` no representa `0.10` de forma exacta: con una bebida de
1,15 € y otra de 4,90 € en la misma venta, la suma acumula error de céntimo. En
una caja que cuadra al día, el descuadre aparece a mitad de semana y nadie sabe
de dónde salió.

```kotlin
@JvmInline
value class Cents(val value: Long) : Comparable<Cents>
```

El tipo `value class` no tiene coste de boxing en el camino caliente, así que el
tipado fuerte no cuesta rendimiento.

En base de datos, **nunca `REAL` ni `FLOAT`**: enteros en el cliente,
`NUMERIC(12,2)` en PostgreSQL.

## IVA: en España el precio mostrado lo incluye

```
Precio mostrado: 5,00 €  (IVA 21 % incluido)
  → Base imponible = 5,00 / 1,21 = 4,13 €
  → Cuota IVA      = 5,00 − 4,13   = 0,87 €
```

Con enteros: `500 * 100 / 121 = 413` céntimos. Nunca `4.132231...`. El redondeo
es explícito y siempre HALF_UP.

| Tipo | Uso típico en hostelería |
|---|---|
| 21 % | General: bebidas, cerveza, comida preparada |
| 10 % | Reducida: ciertos alimentos, agua embotellada |
| 4 % | Superreducida: pan, leche, productos frescos sin elaborar |

**La tabla de tipos de IVA es configurable, no un enum fijo.** Un TPV que exige
recompilar para subirlos no es operable.

## Esquema local de la fase 0 (sustituido)

Es el esquema de la fase 0, pensado para un TPV de mostrador. Se conserva como
referencia: la fase 1 lo cambió según la sección
[Esquema de hostelería](#esquema-de-hostelería-implementado-en-la-fase-1), sin
subir la versión, porque no había ninguna instalación en producción.

```
products          11 columnas, 1 índice
  id TEXT PK · name · category · price_cents · cost_cents
  stock · min_stock_alert · barcode (único) · qr_code
  vat_rate · is_active

sales             17 columnas, 4 índices, 1 FK
  id TEXT PK · ticket_number (único) · ts · subtotal_cents
  vat_cents · total_cents · payment_method · status · operator_id
  shift_id FK → cash_shifts(id)
  cash_given_cents · cash_change_cents · psp_tx_id · psp_auth_code
  card_last4 · fiscal_record_id · sync_state

sale_lines         9 columnas, 2 índices, 1 FK
  id TEXT PK · sale_id TEXT FK → sales(id) ON DELETE CASCADE
  product_id · name_snapshot · qty · unit_price_cents
  discount_pct · vat_rate · line_total_cents

cash_shifts       12 columnas, 1 índice
  id TEXT PK · opened_ts · closed_ts · initial_cents
  cash_sales_cents · card_sales_cents · qr_sales_cents
  cash_in_cents · cash_out_cents · counted_cents
  discrepancy_cents · notes

fiscal_records     9 columnas, 2 índices
  id TEXT PK · invoice_id (único) · huella · prev_huella
  payload_json · qr_payload · signature · sent_at · aeat_status

outbox             8 columnas, 2 índices
  id TEXT PK · entity_type · entity_id · payload_json
  created_ts · attempts · next_attempt_ts · last_error
```

## Esquema de hostelería (implementado en la fase 1)

Lo exige el paso a mesas, comanderas y puestos de preparación
([ADR 0002](adr/0002-core-y-comanderas.md)) y el cobro con varios proveedores
([ADR 0003](adr/0003-cobro-con-tarjeta.md)). **Está en el código desde la fase
1**, en `version = 1` y sin migración, porque no había ninguna instalación en
producción. A partir de la primera instalación real, cada cambio sube la versión
con su `Migration` probada.

Todos los identificadores son UUID en texto. Los que nacen en una comandera
(cuentas y líneas) **se generan en la comandera**, para que un reintento no
duplique nada.

### Sala y cuentas

```
dining_areas      Zonas del local
  id · name ("Interior", "Terraza") · sort_order · is_active

tables            Mesas
  id · area_id FK → dining_areas · name ("T4") · seats · sort_order · is_active

orders            Cuentas abiertas (de mesa o de barra)
  id · kind (MESA | BARRA) · table_id FK → tables (nulo en barra)
  guests · status · version
  opened_ts · opened_by_employee_id · opened_by_device_id
  closed_ts · sale_id (nulo hasta cobrar)

order_lines       Lo que se ha pedido
  id · order_id FK → orders · product_id · name_snapshot
  qty · unit_price_cents · vat_rate · notes ("sin cebolla")
  course_id FK → courses · station_id FK → prep_stations
  status · created_ts · created_by_employee_id · created_by_device_id
  fired_ts · voided_ts · void_reason · sale_id
```

**Estados de `orders`:** `ABIERTA` → `PRECUENTA` → `COBRADA`, o `ANULADA`. La
precuenta no cierra la cuenta: se pueden añadir líneas y vuelve a `ABIERTA`.

**Estados de `order_lines`:** `PENDIENTE` (pedida, sin marchar) → `MARCHADA`
(impresa en su puesto) → `SERVIDA`, o `ANULADA`. Una línea marchada no se borra:
se anula con motivo, y la anulación se imprime en el puesto.

**`version`:** cada cambio en la cuenta o en sus líneas incrementa la versión. La
comandera envía la versión que conoce; si no coincide, el Core rechaza el cambio y
le devuelve el estado actual.

### Pases y puestos de preparación

```
courses           Pases configurables
  id · name ("Primeros", "Segundos", "Postres") · sort_order
  fire_on_send (bool) · hold_warning_minutes (nulo = sin aviso)

prep_stations     Puestos
  id · name ("Cocina", "Barra") · printer_id · backup_printer_id

print_jobs        Cola de impresión del Core
  id · printer_id · kind (COMANDA | ANULACION | PRECUENTA | TICKET | PRUEBA)
  payload (bytes ESC/POS) · status · attempts · last_error
  created_ts · printed_ts · source_id
```

- **`fire_on_send`:** el pase se marcha al enviar la comanda. Lo normal es que lo
  tengan las bebidas y los primeros; los segundos esperan a que el camarero los
  marche.
- **`hold_warning_minutes`:** si un pase lleva más de esos minutos sin marchar, el
  Core avisa al camarero. Es opcional.
- El puesto de cada línea sale del producto (`products.station_id`), pero se
  guarda en la línea para que un cambio en la carta no redirija comandas ya
  enviadas.

### Personal y dispositivos

```
employees         Empleados
  id · name · role (ENCARGADO | CAMARERO) · pin_hash · is_active

                  El encargado tiene pin_hash NULL: su PIN va aparte (AlmacenPin).

devices           Comanderas emparejadas (versión 8 de la base)
  id · name ("Móvil Ana") · default_employee_id
  token_hash · created_ts · last_seen_ts · revoked_ts
  índice único en token_hash
```

El PIN y el token nunca se guardan en claro: solo su hash. `pin_hash` guarda
`pbkdf2$<iteraciones>$<sal>$<hash>` (Base64) desde la fase 3. De `devices` solo
se guarda el **SHA-256 del token** del dispositivo; el token se entrega una vez, al
aceptar el emparejamiento. Un dispositivo revocado conserva su fila con
`revoked_ts`. La huella del certificado no se guarda: es la del Core y la fija la
comandera. El Core no se registra en `devices`; solo las comanderas.

### Inventario

```
stock_items       Lo que se compra y se gasta
  id · name · base_unit (UD | ML | G) · location (COCINA | BARRA)
  min_qty · is_active

recipes           Escandallos: qué gasta cada producto vendido
  product_id · stock_item_id · qty_per_unit

stock_movements   Todo cambio de existencias
  id · stock_item_id · kind (VENTA | MERMA | COMPRA | AJUSTE | INVENTARIO)
  qty (con signo) · ts · employee_id · source_id · notes

stock_counts      Recuentos físicos
  id · location · ts · employee_id · status
```

- **El stock es la suma de los movimientos**, no un número que se sobrescribe. Así
  se puede saber por qué ha cambiado.
- **Se descuenta al marchar**, no al cobrar: lo que sale de cocina ya se ha
  gastado aunque la cuenta se anule. *(Superado en la entrega 2 de la fase 5: se descuenta al
  cobrar y lo anulado no descuenta; ver
  [escandallos](#inventario-escandallos-versión-14-de-la-base).)*
- Un producto sin escandallo (por ejemplo, un refresco) se configura con un único
  `stock_item` de 1 unidad.
- La columna `products.stock` de la v1 queda sustituida por este modelo.
- **Es el diseño de la fase 5 completa.** Lo que implementa la entrega 1 es más
  sencillo y tiene otros nombres: ver
  [Inventario: productos de stock](#inventario-productos-de-stock-versión-13-de-la-base),
  [Inventario: escandallos](#inventario-escandallos-versión-14-de-la-base) y
  [Inventario: mermas y recuentos](#inventario-mermas-y-recuentos-versión-15-de-la-base) y
  [Inventario: clasificación del stock](#inventario-clasificación-del-stock-versión-18-de-la-base).

### Cambios en la carta, las ventas y los pagos

```
products          + station_id FK → prep_stations · default_course_id FK → courses
                  + alérgenos en product_allergens (product_id, allergen),
                    los 14 del Reglamento (UE) 1169/2011, anexo II
                  − stock · min_stock_alert (pasan a stock_items)

sales             + order_id · device_id · employee_id (el Encargado en la fase 1)
                  − operator_id (lo sustituye employee_id)
                  − payment_method · psp_tx_id · psp_auth_code · card_last4
                    · cash_given_cents · cash_change_cents (pasan a sale_payments)

sale_payments     Pagos de una venta (uno o varios)
  id · sale_id FK → sales · method (EFECTIVO | TARJETA | TARJETA_MANUAL)
  amount_cents · provider (COMERCIA | SUMUP | nulo) · provider_tx_id
  auth_code · card_last4 · attempt_id · cash_given_cents · cash_change_cents

card_payment_attempts   Intentos de cobro con tarjeta
  id · order_id · amount_cents · provider · provider_ref
  status (IN_PROGRESS | APPROVED | DECLINED | CANCELLED | UNKNOWN)
  created_ts · resolved_ts · raw_response · employee_id · device_id
```

- **`card_payment_attempts` se escribe antes de llamar al proveedor.** Es lo que
  permite retomar un cobro tras un cierre inesperado y lo que impide lanzar un
  segundo cobro mientras otro está sin resolver. Ver
  [ADR 0003](adr/0003-cobro-con-tarjeta.md). **Las columnas de arriba son el diseño
  inicial:** la tabla real, sin `card_last4` ni datos de tarjeta, es la de la
  [versión 17](#cobro-con-tarjeta-integrado-intentos-de-cobro-versión-17-de-la-base).
- **`TARJETA_MANUAL`:** el cobro hecho directamente en el datáfono cuando falla la
  integración. Hasta la fase 6 es la única tarjeta que ofrece la app y se cobra así
  siempre. Se revisa en el cierre, comparándolo
  con el del terminal.

### Dividir la cuenta

| Caso | Resultado |
|---|---|
| **Por platos** (cada uno paga lo suyo) | Varias ventas, cada una con sus líneas. Cada una lleva su ticket y su registro fiscal |
| **A partes iguales** | Una venta con varios `sale_payments` |
| **Pago mixto** (parte en efectivo, parte con tarjeta) | Una venta con varios `sale_payments` |

### Precuenta

Es un resumen impreso para que el cliente revise la cuenta. Lleva la leyenda
**"NO ES FACTURA"** y no genera registro fiscal. **Pendiente de validar con el
asesor fiscal** que este tratamiento es correcto bajo Veri*Factu.

## Gestión de la carta (versión 2 de la base)

Añadida el 2026-10-11 ([especificación](superpowers/specs/2026-10-11-gestion-carta-franjas-agotados-design.md)).
La base pasa a `version = 2` y es la **primera migración real** (1 → 2,
`MIGRACION_1_2`), probada con datos. Su esquema exportado es `app/schemas/.../2.json`.

```
service_slots     Franjas del calendario
  id · name ("Comidas", "Cenas", "Fuera de servicio")
  days_mask (lunes = bit 0; 127 = todos los días, 0 = ninguno)
  start_min · end_min (minutos desde las 0:00; 0 como fin = medianoche)
  has_kitchen (bool) · is_default (bool, solo «Fuera de servicio») · sort_order

slot_unavailable  Platos no disponibles en una franja
  slot_id · product_id (clave primaria compuesta) · is_active

sold_out          Agotados
  id · product_id · from_ts · until_ts
  marked_by · cleared_ts · cleared_by

settings          Ajustes clave-valor
  key · value
```

```
prep_stations     + is_kitchen (bool, por defecto 0): el puesto de cocina
product_allergens + is_active (bool, por defecto 1)
```

- **Nada de esto se borra.** Quitar un plato de los no disponibles pone
  `slot_unavailable.is_active = 0`; desmarcar un agotado rellena `cleared_ts` y
  `cleared_by`; quitar un alérgeno pone `product_allergens.is_active = 0`. Un
  plato se «borra» con `products.is_active = 0`. `SinBorradosTest` lo vigila.
- **`slot_unavailable` y `sold_out` no llevan claves foráneas**, porque nada se
  borra y así la migración es más simple.
- **Franja en curso:** sale del calendario y de la hora; la marcada con
  `is_default` («Fuera de servicio») es la de partida cuando no toca ninguna
  otra. En una franja sin cocina (`has_kitchen = 0`) no se pueden pedir los
  platos cuyo puesto tiene `is_kitchen`.
- **Agotado:** dura hasta las 6:00 siguientes a la marca, en la zona
  `Europe/Madrid` (`until_ts`). `marked_by` dice quién lo marcó (siempre un empleado).
  **El agotado lo marca siempre una persona**: los avisos de stock (fase 5,
  entrega 4) solo lo proponen y se marca al pulsar su botón, con el mismo
  camino que la cuenta de la tablet. El sistema no escribe nunca en `sold_out`.
- **Los avisos de stock no se guardan.** Se calculan al momento con las
  existencias, los mínimos, los escandallos y los agotados vigentes. Sin
  esquema nuevo: la base sigue en la versión 15.
- **Ajustes:** `waiters_can_mark_sold_out` (en el código,
  `CAMAREROS_MARCAN_AGOTADO`), por defecto `"1"`: los camareros pueden marcar
  agotado.
- **Datos de partida de la migración:** las franjas Comidas (todos los días,
  13:00–16:30, con cocina), Cenas (todos los días, 20:30–0:00, con cocina) y
  Fuera de servicio (sin días, sin cocina); el puesto `puesto-cocina` con
  `is_kitchen = 1`; y el ajuste anterior en `"1"`.
- **Auditoría:** los cambios de la carta, el calendario, los agotados y el PIN
  quedan en `audit_events`. El borrado del PIN por `adb` firma con el empleado
  `adb` (ver [runbook](runbook.md#olvido-del-pin-del-encargado)). El PIN no está
  en la base: se guarda derivado (PBKDF2 con sal) y cifrado con el Keystore.

## Turno y arqueo (versión 9 de la base)

Añadido el 2026-11-05 ([especificación](superpowers/specs/2026-11-05-fase4-caja-1-turno-arqueo-design.md)).
La base pasa a `version = 9` con `MIGRACION_8_9`, que no borra nada y se prueba en
`MigracionTest` sobre una base con ventas. Su esquema exportado es
`app/schemas/.../9.json`.

```
cash_shifts       Turno de caja; uno por jornada. + 9 columnas
  (ya existían) id · opened_ts · closed_ts · initial_cents
                cash_sales_cents · card_sales_cents · qr_sales_cents
                cash_in_cents · cash_out_cents · counted_cents
                discrepancy_cents · notes
  business_date        Jornada de negocio (ISO, «2026-11-05»); '' en turnos anteriores
  opened_by            Id del empleado que abre; '' en turnos anteriores
  closed_by            Id del empleado que cierra (nulo mientras está abierto)
  expected_float_cents El fondo fijo vigente al abrir (siempre que hubiera uno fijado)
  float_reason         Motivo escrito de esa diferencia
  expected_cents       Lo que debía haber: fondo + ventas en efectivo + entradas − salidas
  discrepancy_reason   Nombre del motivo de descuadre (lista fija)
  discrepancy_note     Nota del descuadre; obligatoria con «Otro»
  z_number             Número correlativo del Z (índice único; nulo si está abierto)

cash_movements    Entradas y salidas de efectivo
  id · shift_id FK → cash_shifts · ts · kind (ENTRADA | SALIDA)
  reason (nombre del motivo) · amount_cents · note · by_id

cash_counts       Recuento del cierre, por denominación
  shift_id FK → cash_shifts · denomination_cents · quantity
  (clave primaria compuesta; un recuento escrito solo por total no tiene filas)

z_reports         El Z guardado, para reimprimirlo igual
  shift_id FK → cash_shifts (clave primaria) · number (único)
  created_ts · content_json
```

- **`sales.shift_id` ya está en uso.** La columna existía desde la fase 0; desde
  la versión 9 cada venta nueva apunta al turno en el que se cobra. Las ventas
  anteriores siguen sin turno y no entran en ningún Z.
- **La foto del cierre.** Las columnas de totales de `cash_shifts`
  (`cash_sales_cents`, `card_sales_cents`, `cash_in_cents`, `cash_out_cents`,
  `counted_cents`, `discrepancy_cents`, `expected_cents`) se rellenan una sola vez, al
  cerrar, y ya no cambian. Mientras el turno está abierto, lo esperado **se calcula**
  de las ventas y los movimientos; no se guarda.
- **Los cobros «a cuenta» no tienen columna en la foto del cierre.** Solo hay
  efectivo, tarjeta (la normal y la manual, sumadas) y QR (siempre 0 por ahora); un
  cobro «a cuenta» no suma en ninguna. Sí sale en el Z, en «Por forma de pago».
- **Inalterables.** No hay `@Update` ni borrado para movimientos, recuento ni Z, y
  las claves foráneas son `NO ACTION`. Un movimiento mal apuntado se contrarresta
  con otro. El cierre (turno, recuento y Z) se escribe en **una sola transacción**:
  se guarda entero o no se guarda.
- **El Z guarda el resumen** en `content_json` (incluido el id de los datos del bar
  vigentes al cerrar, `emisorId`). Reimprimir nunca recalcula: lee ese JSON. Desde la
  entrega 2 de la fase 4 lleva también `porCamarero` y `nombres` (ver más abajo).
- **Los motivos son listas fijas del código**, guardadas por nombre: entradas
  (Cambio, Reposición de fondo, Otro), salidas (Pago a proveedor, Retirada a caja
  fuerte, Otro) y descuadre (Cambio mal dado, Venta sin cobrar, Entrada o salida sin
  apuntar, Error al contar, Otro).
- **Ajustes nuevos** en `settings`: `cash_float_cents` (fondo fijo, en céntimos; sin
  valor hasta que el encargado lo fija) y `business_day_start` (hora de inicio de
  jornada; la migración la deja en `06:00`).
- **Registro:** abrir la caja, cada movimiento, el informe X, el cierre, la
  reimpresión del cierre y los cambios de los dos ajustes quedan en `audit_events`.
  Cada apertura del cajón sin cobro guarda también el id del turno.

## Roles y permisos (sin cambio de esquema)

Añadido el 2026-11-06 ([especificación](superpowers/specs/2026-11-06-fase4-caja-2-roles-permisos-design.md)).
La base **sigue en `version = 9`**: no hay migración ni columnas nuevas.

- **Ajustes nuevos** en `settings`, siempre `"1"` (sí) o `"0"` (no); sin valor se
  entiende que sí:
  - `waiters_can_charge` (en el código, `CAMAREROS_COBRAN`): los camareros pueden cobrar.
  - `waiters_can_open_drawer` (`CAMAREROS_ABREN_CAJON`): los camareros pueden abrir el
    cajón sin cobrar.
  - `tablet_session_minutes` (`MINUTOS_SESION_TABLET`): minutos sin uso antes de que la
    tablet pida otra vez «¿Quién eres?». Solo vale 2, 5, 10, 15 o 30; sin valor, 10.
  Los tres cambios quedan en `audit_events` (`AJUSTE_CAMBIADO`) con el valor de antes y
  el de después.
- **Quién abrió la cuenta** ya estaba en `orders.opened_by_employee_id`; las ventas por
  camarero salen de ahí, de las ventas completadas. Cuentan para `emp-encargado` las
  cuentas del camarero genérico anteriores a esta versión, las que no tienen autor y las
  que ya no existen.
- **El resumen del Z** (`content_json` de `z_reports`) gana dos campos, ambos opcionales al
  leerlos, de modo que un Z guardado antes se lee igual y se reimprime sin cambios:
  - `porCamarero`: lista de líneas (id del empleado, tickets, importe), de mayor a menor
    importe. Sin ella, el Z no lleva el bloque «Por camarero».
  - `nombres`: mapa de id a nombre con los de quien abrió, quien cerró y cada camarero, tal
    como estaban al cerrar. La copia sale con esos nombres aunque se renombre una ficha.
    Sin él, se usan los nombres de partida («Encargado», «Camarero»).
- **Registro:** nuevos tipos de evento: entrada y salida de la tablet (`TABLET_SIGN_IN`,
  `TABLET_SIGN_OUT`, esta con el motivo `salida`, `cambio`, `inactividad` o `baja`) y cobro
  con PIN del encargado (`CHARGE_AUTHORIZED`, con ticket, cuenta y `autorizadoPor`). La
  apertura del cajón guarda además el motivo de la lista y la nota.

## Fichaje (versión 10 de la base)

Añadido el 2026-11-08 ([especificación](superpowers/specs/2026-11-08-fase4-caja-3-fichaje-design.md)).
La base pasa a `version = 10` con `MIGRACION_9_10`, que no borra nada y se prueba en
`MigracionTest` sobre una base con empleados y ventas. Su esquema exportado es
`app/schemas/.../10.json`.

```
employees         + valid_from (TEXT, ISO yyyy-MM-dd) · valid_to (TEXT, nulo = indefinido)
                  Las filas anteriores quedan con valid_from = jornada de negocio en curso
                  al migrar (el día anterior si se instala antes de la hora de inicio de
                  la jornada) y valid_to nulo, de modo que los empleados ya existentes
                  quedan indefinidos. valid_from = '' (la columna es TEXT NOT NULL
                  DEFAULT '') significa «sin fecha de inicio».

work_periods      Tramos de trabajo, como versiones
  id · employee_id FK → employees · business_date (jornada de negocio, ISO)
  clock_in · clock_out (nulo = abierto)
  origin (FICHADO | ANADIDO) · clock_suspect (bool)
  replaces_id (nulo en la original) · superseded (bool)
  status (VIGENTE | ANULADO) · reason (nombre del motivo) · note
  corrected_by · corrected_ts
  índices por employee_id y por business_date
```

- **Los fichajes no se borran nunca.** Corregir o anular un tramo inserta una fila
  nueva y marca la anterior como sustituida; nada se borra. La única escritura sobre
  una fila existente es rellenar `clock_out` al cerrar un tramo abierto y marcar
  `superseded` al sustituirlo.
- **La vigencia se cuenta por jornada de negocio**, con «Desde» por defecto hoy y
  «Hasta» opcional (vacío = indefinido). Fuera de ella no aparece en «¿Quién eres?»,
  ni en Fichar, ni en la lista del móvil, y pierde la sesión de la tablet y del móvil.
- **Los motivos son una lista fija del código**, guardada por nombre: «Olvidó
  fichar», «Fichó a otra hora», «Fichaje por error», «Otro» (nota obligatoria).
- **Conservación 4 años (RD-ley 8/2019).** Los fichajes no se borran nunca, lo que
  cubre la conservación de 4 años. La referencia legal hay que comprobarla en el BOE
  (anotado en el runbook).

## Fiado (versión 11 de la base)

Añadido el 2026-11-09 ([especificación](superpowers/specs/2026-11-09-fase4-caja-4-fiado-design.md)).
La base pasa a `version = 11` con `MIGRACION_10_11`, que no borra nada y se prueba
en `MigracionTest`. Su esquema exportado es `app/schemas/.../11.json`.

```
client_accounts     La ficha del cliente «a cuenta»
  id (PK) · name · nickname (opcional) · active (0/1)
  · created_ts (instante del alta) · created_by (empleado que lo dio de alta)

account_movements   Los movimientos de la cuenta de cliente
  id (PK) · client_id FK → client_accounts · type (ALTA | PAGO)
  · amount_cents (siempre > 0) · sale_id FK → sales (nulo en el alta sin venta,
    con venta para el ALTA y el PAGO de deuda) · ts
  · employee_id · device_id
  índices por client_id y por sale_id
```

- **La cuenta de cliente no es la `Cuenta` de mesa del día.** Es una ficha
  persistente que vive de unos días a otros y no se cierra nunca: su saldo baja al
  saldar. La **baja es lógica** (`active = 0`): la ficha y sus movimientos no se
  borran nunca, y un cliente de baja no puede recibir cobros «a cuenta» nuevos,
  pero sí saldar su saldo y consultar su historial.
- **El saldo no se guarda:** se calcula de los movimientos (suma de altas menos
  pagos), como el esperado del turno. Un pago mayor que el saldo pendiente se
  rechaza: no se regala ni genera saldo a favor, y un saldo negativo no puede
  existir (el dominio lo impide por construcción).
- **Los movimientos son inalterables:** un error se corrige con otro movimiento,
  no editando uno antiguo. Las claves foráneas son `NO ACTION`.
- **Cobrar «a cuenta»** crea la venta con `MetodoPago.A_CUENTA` y el movimiento
  **ALTA** vinculado a ella, en la misma transacción que cierra la cuenta de
  mesa. **Saldar ya no crea una venta** (corregido en el esquema 12, ver
  [Correcciones de la fase 4](#correcciones-de-la-fase-4-versión-12-de-la-base)): es un
  **PAGO** sin venta, con su forma de pago, su turno y su número de justificante.
  Las ventas de liquidación y sus pagos de antes (solo en la caja de pruebas) se
  quedan como están, sin turno ni forma, y no entran en ningún X ni Z nuevo.
- **En el Z:** «A cuenta» sale en «Por forma de pago» con su importe, como ya lo
  hace `ResumenCaja`. **No tiene columna en la foto del cierre**: no suma en
  efectivo ni en tarjeta del recuento.
- **Registro:** el alta del cliente (`CLIENTE_DADO_DE_ALTA`), cada cobro «a
  cuenta» (`COBRO_A_CUENTA`, con ticket, cuenta y cliente) y cada pago del saldo
  (`PAGO_FIADO`), con el actor y, si hubo autorización del encargado, quién
  autorizó. Desde el esquema 12 solo llevan el **id** del cliente, no el nombre.

## Correcciones de la fase 4 (versión 12 de la base)

Añadido el 2026-11-11 ([especificación](superpowers/specs/2026-11-11-fase4-correcciones-design.md)).
La base pasa a `version = 12` con `MIGRACION_11_12`, que **no borra nada**: solo cinco
`ALTER TABLE ... ADD COLUMN`, que dejan las columnas a NULL en lo que ya había, y dos
`CREATE INDEX`. Se prueba en `MigracionTest` sobre una base con fiado y su esquema
exportado es `app/schemas/.../12.json`. La fase 5 (inventario) pasa a la versión 13
([ver más abajo](#inventario-productos-de-stock-versión-13-de-la-base)).

```
account_movements   + payment_method (TEXT, nulo) · shift_id (TEXT, nulo)
                    + receipt_number (INTEGER, nulo)
                    índice por shift_id · índice ÚNICO por receipt_number

sales               + client_id (TEXT, nulo): el id del cliente de una venta «a cuenta»

print_jobs          + extra_text (TEXT, nulo): texto que el original dejó fijado
                    para las copias

settings            clave nueva last_payment_receipt: el último número de justificante
```

- **Pagos de fiado.** Un `PAGO` nuevo lleva `payment_method` (`EFECTIVO` o
  `TARJETA_MANUAL`; nunca `A_CUENTA` ni `TARJETA`), `shift_id` (el turno abierto de
  hoy, sin clave foránea: lo garantiza el caso de uso, que escribe siempre un turno
  real) y `receipt_number` (`P-000001` se guarda como 1). `sale_id` queda nulo. Los
  `ALTA` y los `PAGO` anteriores tienen las tres columnas nulas, y se siguen leyendo.
- **El contador de justificantes** es el ajuste `last_payment_receipt` de `settings`,
  como la serie T. Se pide **dentro de la misma transacción que el pago**: el
  número queda reservado y, si la transacción falla, vuelve a quedar libre. Calcula
  `max(contador, MAX(receipt_number) del libro) + 1` y el índice único impide que se
  repita. Sin ajuste y sin pagos, el primero es el 1. Una pantalla que liste o
  restaure todos los ajustes tiene que dejar fuera esta clave.
- **El saldo sigue sin guardarse**: se calcula de los movimientos **sin depender del
  orden** por hora (suma de altas menos pagos). Si el total sale negativo, el estado
  es **«por revisar»** y no se lanza ninguna excepción: no se puede fiar ni saldar a
  ese cliente. Los movimientos se leen por `ts` y, si coinciden, por `rowid`.
- **Cliente en la venta.** `sales.client_id` guarda el id del cliente de las ventas
  «a cuenta». El nombre ya no se guarda en ninguna venta ni en el Registro.
- **Texto extra del trabajo de impresión.** `print_jobs.extra_text` guarda lo que el
  original dejó fijado para que la **copia salga igual**: el nombre del cliente del
  ticket «a cuenta» («A cuenta: NOMBRE») y, en un justificante, todos sus datos
  (número, cliente, importe, forma, saldo pendiente, quién cobró y el emisor vigente)
  en JSON. Por eso anonimizar a un cliente **no limpia esos trabajos**: las copias ya
  impresas o encoladas conservan el nombre. Si algún día hay que borrarlo también de
  ahí, habrá que decidir qué pone la copia.
- **Tipo de trabajo nuevo:** `JUSTIFICANTE`, al final del enum (se guarda por
  nombre); sale por la impresora de caja.
- **Forma de pago.** `MetodoPago.TARJETA_MANUAL` es la que ofrece la app; `TARJETA` no
  se ofrece en ninguna pantalla hasta la fase 6.
- **En el X y el Z** (sin cambio de esquema en `cash_shifts`): el bloque «Cobros de
  fiado» sale de los `PAGO` del turno (por `shift_id`) y solo aparece si hay cobros;
  el efectivo de fiado suma al esperado (también el guardado en `expected_cents`) y no
  tiene columna propia en la foto del cierre. «Tarjeta (manual)» sale en su línea de
  «Por forma de pago», fuera del esperado. `ResumenCaja` gana campos con valor por
  defecto, así que los Z guardados antes se leen y se reimprimen igual.
- **Eventos nuevos del Registro** (los tipos se guardan por nombre): `COBRO_TARJETA_MANUAL`
  («Cobro con tarjeta (manual)»), `CLIENTE_BAJA`, `CLIENTE_RECUPERADO`,
  `CLIENTE_RENOMBRADO`, `CLIENTE_ANONIMIZADO` y `JUSTIFICANTE_REIMPRESO`.
  `PAGO_FIADO` ahora guarda el justificante, el movimiento, el turno, el importe, la
  forma y, con efectivo, lo entregado y el cambio. Los eventos de cliente guardan solo
  el id; el Registro enseña el nombre **actual** de la ficha.
- **Anonimizar** (`CLIENTE_ANONIMIZADO`) cambia el nombre a «Cliente NNNN», borra el apodo
  y exige saldo 0. Es la **única escritura sobre `audit_events`**: quita las claves
  `nombre` y `apodo` del payload de los eventos de alta antiguos de ese cliente (los
  eventos siguen existiendo; el id, la fecha, el autor y el tipo no cambian), y el
  evento guarda cuántos limpió. Confirmada por el usuario el 2026-11-11 para poder
  atender un borrado de datos. La marca de «ya anonimizada» es ese evento.
- **Fichaje (sin cambio de esquema):** `FICHAJES_EXPORTADOS` guarda el formato, las
  fechas y el fichero de cada exportación.

## Inventario: productos de stock (versión 13 de la base)

Fase 5, entrega 1 ([especificación](superpowers/specs/2026-11-12-fase5-inventario-1-productos-design.md),
[plan](superpowers/plans/2026-11-12-fase5-inventario-1-productos.md)). La base pasa a
`version = 13` con `MIGRACION_12_13`, que **no borra nada**: solo dos `CREATE TABLE` y dos
`CREATE INDEX`, copiados del `createSql` de `app/schemas/.../13.json`. Se prueba en
`MigracionTest` sobre una base 12 con datos. Esta entrega solo crea las dos tablas
siguientes; los escandallos llegaron en la versión 14 y las mermas y los recuentos, en la 15.

```
stock_products    Productos de stock (lo que se compra y se gasta)
  id (PK) · name · unit (UD | KG | L, por nombre) · cost_cents
  min_milli (nulo = sin mínimo) · is_active · created_ts

stock_movements   El libro de movimientos: solo inserciones
  id (PK) · product_id (FK a stock_products) · ts · business_date (ISO)
  kind (INICIAL | ENTRADA | CORRECCION, por nombre)
  qty_milli (con signo) · unit_cost_cents (nulo) · reason (ERROR | OTRO, nulo)
  note (nulo) · by_id
  índices por product_id y por business_date
```

- **Milésimas enteras.** Las cantidades (`qty_milli`, `min_milli`) se guardan como `Long`
  en milésimas de la unidad: 1,25 kg son 1250. Ningún `Double` ni `Float` en dominio,
  datos ni casos de uso. Los costes (`cost_cents`, `unit_cost_cents`) son céntimos por
  unidad (`Cents`).
- **Unidades: lista cerrada** `UD`, `KG` y `L`. No hay gramos ni mililitros: 250 g se
  guarda como 250 milésimas de kg. En `UD` las cantidades son siempre enteras (múltiplos
  de 1000).
- **Las existencias no se guardan.** Son `SUM(qty_milli)` de los movimientos del
  producto (una sola consulta con subconsulta, así Room vigila las dos tablas); sin
  movimientos son 0. Pueden salir negativas.
- **`stock_movements` solo admite inserciones.** Su DAO tiene únicamente `insertMovement`,
  `movements` y `stockOf`: ni `@Update`, ni `@Delete`, ni `@Upsert`, ni `REPLACE`, y una
  prueba lo comprueba. Corregir un apunte es insertar otro con signo contrario. Los
  movimientos se leen del más reciente al más antiguo (`ts` y, si coinciden, `rowid`).
  La FK no tiene borrado en cascada y los productos tampoco se borran: la baja es
  `is_active = 0`.
- **Movimientos de esta entrega:** `INICIAL` (existencia del alta, también con 0, al coste
  del alta), `ENTRADA` (cantidad positiva y coste de esa entrada) y `CORRECCION` (cantidad
  con signo, distinta de 0, con `reason`: `ERROR` «Error al apuntar» u `OTRO` «Otro», este
  con `note` obligatoria). `business_date` es la jornada de negocio del `ts`.
- **`stock_products.cost_cents` es el coste de la última compra.** Una `ENTRADA` pone ahí su coste (desde la 0.6.0, salvo a
  0 €, que es un regalo); una `CORRECCION` no lo toca. El coste 0 se admite. Hasta la 0.5.1 era también el coste con el que se
  valoraba todo; desde la 0.6.0 se valora con el [coste actual](#inventario-coste-real-versión-060-sin-cambio-de-esquema).
- **La unidad no cambia nunca**: la consulta `UPDATE` del DAO cambia nombre, coste, mínimo y
  activo, y ni la unidad ni el alta.
- **Nombre único** entre los productos **activos**, sin distinguir mayúsculas; uno de baja
  puede repetir nombre, pero no se recupera si ya hay otro activo con él.
- **Valor del almacén** (no se guarda, se calcula): existencias × coste actual / 1000, redondeado
  al céntimo, con las existencias negativas contadas como 0; solo suma los activos.
- **Eventos nuevos del Registro** (los tipos se guardan por nombre) y entidad
  `stock_product`: `STOCK_ALTA` («Producto de stock dado de alta»), `STOCK_CAMBIADO`
  («Producto de stock cambiado», con antes y después), `STOCK_BAJA`, `STOCK_RECUPERADO`,
  `STOCK_ENTRADA` («Entrada de mercancía») y `STOCK_CORRECCION` («Corrección de
  existencias»). Todos llevan el id del producto y se escriben **en la misma transacción**
  que lo que apuntan; el Registro enseña el nombre **actual**. Alta, entrada y corrección
  guardan además el id del movimiento, la cantidad en milésimas con signo, la unidad y, si
  los hay, el coste, el motivo y la nota.
- **Las ventas no descuentan existencias** en esta versión, y no hay tablas de escandallos,
  mermas ni recuentos. Los escandallos y el descuento al cobrar llegan en la
  [versión 14](#inventario-escandallos-versión-14-de-la-base) y las mermas y los recuentos, en la
  [versión 15](#inventario-mermas-y-recuentos-versión-15-de-la-base).

## Inventario: escandallos (versión 14 de la base)

Fase 5, entrega 2 ([especificación](superpowers/specs/2026-11-15-fase5-inventario-2-escandallos-design.md),
[plan](superpowers/plans/2026-11-15-fase5-inventario-2-escandallos.md)). La base pasa a
`version = 14` con `MIGRACION_13_14`, que **no borra nada**: un `CREATE TABLE`, un `ALTER TABLE ... ADD
COLUMN` y dos `CREATE INDEX`, copiados del `createSql` de `app/schemas/.../14.json`. Se prueba en
`MigracionTest` sobre una base 13 con datos y sobre la cadena 9 → 14.

```
recipe_lines      Escandallo: lo que lleva una unidad de cada formato de la carta
  format_id (FK a product_formats) · stock_product_id (FK a stock_products)
  qty_milli
  PK (format_id, stock_product_id) · índice por stock_product_id

stock_movements   (una columna nueva y un tipo nuevo)
  sale_id (nulo, sin clave ajena) · índice por sale_id
  kind admite además VENTA
```

- **`recipe_lines` es configuración, no un libro.** Guardar un escandallo **borra sus filas y
  escribe las nuevas** (un formato sin filas no tiene escandallo), así que la tabla sí admite
  borrados: por eso `EscandalloEntities.kt` es una excepción declarada en `SinBorradosTest`, que
  vigila los libros (`stock_movements` sigue sin `@Update` ni `@Delete`). La clave primaria impide
  repetir un producto de stock en el mismo formato. Las cantidades son milésimas enteras de la unidad
  del producto de stock (`qty_milli` > 0); ningún `Double`.
- **Sin coste calculado guardado.** Con escandallo, el coste de un formato es Σ `qty_milli` (en bruto desde la
  0.6.0, según el [rendimiento](#inventario-coste-real-versión-060-sin-cambio-de-esquema)) × coste
  actual del producto de stock / 1000, redondeado al céntimo (mitad hacia arriba) **una sola vez**, al
  final. Se calcula en un único sitio (`conCosteCalculado`) al leer la carta de la sala.
  `product_formats.cost_cents` sigue guardando el **coste manual**, que no se usa mientras haya escandallo
  (desde la 0.5.0, un escandallo puesto se cambia pero no se vacía). Las líneas de las cuentas guardan la foto del coste del
  momento de pedir (`unit_cost_cents`), así que lo ya pedido no cambia aunque cambie el escandallo o el
  coste del producto de stock.
- **Margen (no se guarda).** Precio sin IVA (con la misma regla del desglose del ticket) menos coste;
  el porcentaje es margen / precio sin IVA, entero y con la mitad hacia arriba. Se calcula también con
  el coste manual si no hay escandallo; sin coste conocido no hay margen (un coste manual de 0 tampoco lo es, desde la
  0.6.0).
- **`VENTA` en `stock_movements`.** Al cobrar, en la misma transacción que la venta, se inserta
  **un movimiento `VENTA` por producto de stock y venta**: `qty_milli` negativa (la suma de todas las
  líneas no anuladas de la venta que llevan ese producto), `sale_id` con el id de la venta,
  `reason` y `note` nulos, `unit_cost_cents` con el coste actual del producto (desde la 0.6.0; nulo en las
  anteriores), `by_id`
  quien cobra y `business_date` la jornada del turno. Vale para efectivo, tarjeta manual y a cuenta.
  Las líneas anuladas no cuentan; las invitaciones sí. Saldar un fiado no es una venta y no descuenta.
  El escandallo que se lee es el **vigente en el momento de cobrar**. Si la transacción falla, no queda
  ningún movimiento.
- **Nada bloquea la venta.** Las existencias pueden quedar negativas, y un producto de stock de baja
  recibe su movimiento igual.
- **El libro se lee paginado.** La ficha trae 50 movimientos por página, del más reciente al más
  antiguo, con un cursor `(ts, id)` para que los movimientos con la misma hora no se pierdan. No hay lectura del
  libro entero: solo páginas.
- **Baja de un producto de stock en uso.** Una consulta sobre `recipe_lines` da los formatos que lo
  llevan; si alguno es **activo y de un plato activo**, la baja se rechaza con «Quítalo antes de: Plato ·
  Formato, …». Un formato o un plato de baja conserva su escandallo y no cuenta.
- **Evento nuevo del Registro:** `ESCANDALLO_CAMBIADO` (valor guardado `RECIPE_UPDATED`: las fases 1 a
  4.3 guardan el valor en inglés), sobre la entidad `product_format`. Lo escribe el encargado al
  guardar, **solo si el escandallo cambia**, en la misma transacción. Lleva el id del plato
  (`productoId`) y el antes y el después (`antes`, `despues`) como `id=milésimas` separados por comas
  (desde la 0.6.0, `id=250@800` si el rendimiento no es 1000),
  con el id del producto de stock y no su nombre; el Registro enseña el nombre de ahora.

## Inventario: mermas y recuentos (versión 15 de la base)

Fase 5, entrega 3 ([especificación](superpowers/specs/2026-11-20-fase5-inventario-3-mermas-recuentos-design.md),
[plan](superpowers/plans/2026-11-20-fase5-inventario-3-mermas-recuentos.md)). La base pasa a
`version = 15` con `MIGRACION_14_15`, que **no borra nada**: tres `ALTER TABLE ... ADD COLUMN`, dos
`CREATE TABLE` y un `CREATE INDEX`, copiados del `createSql` de `app/schemas/.../15.json`. Se prueba en
`MigracionTest` sobre una base 14 con datos y sobre la cadena 9 → 15.

```
stock_movements   (tres columnas nuevas y dos tipos nuevos)
  count_id (nulo, recuento que originó el ajuste) · void_reason_id (nulo, motivo de anulación
  de una merma automática) · order_id (nulo, cuenta anulada de donde sale)
  kind admite además MERMA y RECUENTO
  reason (nulo): en MERMA guarda el motivo (ROTURA | CADUCADO | PERSONAL | OTRO | ANULACION, por nombre)

stock_counts      Recuentos del almacén
  id (PK) · state (ABIERTO | CONFIRMADO | DESCARTADO, por nombre)
  started_ts · started_by · closed_ts (nulo) · closed_by (nulo) · business_date (ISO, de cuando empezó)

stock_count_lines Lo contado de cada producto en un recuento
  count_id (FK a stock_counts) · product_id (FK a stock_products)
  counted_milli (nulo = no contado) · counted_ts (nulo, cuándo se escribió)
  expected_milli (nulo, teórico al confirmar) · unit_cost_cents (nulo, coste al confirmar)
  PK (count_id, product_id) · índice por product_id
```

- **El libro sigue siendo solo de inserciones.** `MERMA` y `RECUENTO` son movimientos nuevos: no hay
  `UPDATE` ni `DELETE` sobre `stock_movements`, y `SinBorradosTest` no admite ningún borrado nuevo.
  Una merma o un ajuste mal apuntados se compensan con otro movimiento. Las existencias siguen siendo la
  suma de `qty_milli`.
- **Mermas.** `qty_milli` es negativa y `unit_cost_cents` guarda el coste del producto **en ese momento**,
  así que su valor no cambia aunque luego cambie el coste. El valor es |cantidad| × coste / 1000, al céntimo
  con la mitad hacia arriba (`valorMovimiento`); no se guarda. Coste 0 → valor 0,00 €.
  - **A mano** (solo el encargado, producto activo, cantidad > 0): `reason` es `ROTURA`, `CADUCADO`,
    `PERSONAL` u `OTRO` (este con `note` obligatoria). No cambia `stock_products.cost_cents`.
  - **Automáticas**, al anular una línea o una cuenta con un motivo que dice que se gastó y un formato con
    escandallo: **un `MERMA` por producto de stock y anulación** (si el mismo producto sale varias veces,
    la suma), con `reason = ANULACION`, `void_reason_id` (el motivo de anulación), `order_id` (la cuenta) y
    `note` con el texto del motivo y la mesa («Rotura o caída · I1»), o «Barra» si la cuenta no tiene mesa:
    **nunca el nombre del cliente**. Se escribe **en la misma transacción** que la anulación: si falla, no
    queda merma. Vale el escandallo vigente al anular, y un ingrediente de baja se apunta igual. Una línea
    nunca apunta a la vez `VENTA` y `MERMA`: se anula en cuentas abiertas y se descuenta al cobrar.
- **Recuentos.** Uno solo `ABIERTO` a la vez (lo garantiza el caso de uso en una transacción). Las líneas
  se guardan al momento, con `counted_milli` y `counted_ts`; una línea sin cantidad es «no contado» y no se
  ajusta. Al **confirmar**, en una sola transacción: se guardan `expected_milli` (existencias en ese
  momento) y `unit_cost_cents` de cada línea contada, se inserta un `RECUENTO` por cada producto con
  diferencia ≠ 0 (cantidad con signo = contado − teórico, `count_id`, coste de ese momento) y el recuento
  pasa a `CONFIRMADO` con `closed_ts` y `closed_by`. Si todo cuadra, no hay movimientos y queda la foto.
- **Un recuento cerrado no se cambia.** Las dos escrituras llevan la condición en el propio SQL:
  cerrar es un `UPDATE ... WHERE state = 'ABIERTO'` y guardar una línea solo escribe si el recuento está
  `ABIERTO` (un `UPDATE` y un `INSERT OR IGNORE ... SELECT`, sin `REPLACE` ni `ON CONFLICT DO UPDATE`).
  Un recuento `CONFIRMADO` o `DESCARTADO` no cambia de estado ni de líneas; ninguno se borra.
- **Aviso de cambios.** Para cada producto contado se compara `counted_ts` con la hora de su último
  movimiento (`MAX(ts)`); si hay uno posterior, la pantalla avisa. No se guarda.
- **Informe de mermas** (no se guarda): suma los `MERMA` entre dos jornadas (`business_date`, ambas
  inclusivas) por motivo y por producto; las automáticas cuentan bajo «Anulación» y, dentro, por
  `void_reason_id`. Los `RECUENTO` no son mermas y no salen. Un producto con coste 0 se cuenta en
  cantidad y se marca «sin coste».
- **Eventos nuevos del Registro** (por nombre): `STOCK_MERMA` («Merma», solo las de a mano; las
  automáticas no tienen evento propio: se ven en el libro del producto, con su nota y su `order_id`, y el
  Registro guarda la anulación, `LINEA_ANULADA` o `CUENTA_ANULADA`; solo el de la línea lleva `gastado`),
  `STOCK_RECUENTO_ABIERTO` («Recuento abierto», solo al crearlo), `STOCK_RECUENTO_DESCARTADO`
  («Recuento descartado») y `STOCK_RECUENTO` («Recuento», con productos contados, ajustados y valor total de la diferencia en
  céntimos, con signo). Entidad nueva `stock_count` para el id del recuento. Todos van en la misma
  transacción que lo que apuntan.

## Tarjeta manual: números de operación (versión 16 de la base)

Fase 6, entrega 1 ([especificación](superpowers/specs/2026-11-21-fase6-tarjeta-1-numero-operacion-design.md),
[plan](superpowers/plans/2026-11-21-fase6-tarjeta-1-numero-operacion.md)). La base pasa a `version = 16`
con `MIGRACION_15_16`, que **no borra nada**: un `CREATE TABLE` y un `CREATE INDEX` (por `origin` y `origin_id`) copiados del `createSql` de
`app/schemas/.../16.json`. Se prueba en `MigracionTest` sobre una base 15 con datos y sobre la cadena
completa.

```
card_op_refs   Número de operación del recibo del datáfono de un cobro con «Tarjeta (manual)»
  id (PK) · origin (SALE | FIADO_PAYMENT, por nombre)
  origin_id (id de la venta o del movimiento de fiado)
  op_ref (nulo = «Sin recibo») · ts · employee_id
```

- **Solo inserciones.** `sales` y los movimientos de fiado **no cambian nunca**; el número vive en esta
  tabla aparte. No hay `UPDATE` ni `DELETE` sobre `card_op_refs` y `SinBorradosTest` no admite ningún
  borrado nuevo.
- **Al cobrar** (o al saldar un fiado con tarjeta manual) se inserta **una fila en la misma transacción**
  que la venta o el pago: con el número, o con `op_ref` nulo si se tocó «Sin recibo».
- **Número vigente** de un cobro: el de la **última fila con `op_ref` no nulo**. Si no hay ninguna, es
  «Sin recibo». «Añadir nº» en el cierre inserta **otra fila** con el número (con `employee_id` y `ts`
  de quien lo añade).
- **Un número ya puesto no se cambia:** el caso de uso no inserta una fila con número para un origen que
  ya tiene uno, dentro de la transacción; si dos intentos coinciden, gana el primero.
- **Formato:** solo dígitos, de 1 a 20, sin espacios (se quitan al escribir; cualquier otro carácter lo
  invalida).
- **Cobros anteriores a la versión 16:** un cobro con tarjeta manual **sin ninguna fila** cuenta como
  «Sin recibo» en la lista del cierre si es del turno abierto al instalar. Los de turnos cerrados no se
  tocan.
- **La lista del cierre no se guarda:** se calcula al momento (número y total de cobros del turno, «Sin
  recibo» y «Con número»). El X y el Z llevan «Sin nº de operación: N» si N > 0; el Z guardado no cambia.
- **Registro:** el evento del cobro con tarjeta manual y el del pago de fiado llevan el número o «sin
  recibo». Evento nuevo `NUMERO_OPERACION_ANADIDO` («Nº de operación añadido»), sobre la venta o
  el cliente, con el número, en la misma transacción que la fila.

## Cobro con tarjeta integrado: intentos de cobro (versión 17 de la base)

Fase 6, entrega 2 ([especificación](superpowers/specs/2026-11-23-fase6-tarjeta-2-cobro-integrado-design.md)).
La base pasa a `version = 17` con `MIGRACION_16_17`, que **no borra nada**: un `CREATE TABLE` y dos
`CREATE INDEX` copiados del `createSql` de `app/schemas/.../17.json`. Se prueba en `MigracionTest` sobre una
base 16 con datos y sobre la cadena completa. La release hace esta migración al arrancar sobre la base real,
aunque no use la tabla.

```
card_payment_attempts   Intentos de cobro con tarjeta integrada (sin claves foráneas, como card_op_refs)
  id (PK) · order_id · order_version · amount_cents
  provider (SUMUP | FAKE, por nombre) · client_ref (único) · provider_ref (nulo hasta que lo da el proveedor)
  status (IN_PROGRESS | APPROVED | DECLINED | CANCELLED | UNKNOWN | FAILED, por nombre)
  transaction_code · decline_reason · resolution (AUTO | MANUAL, nulo mientras no se resuelve)
  sale_id (nulo si no hay venta) · created_ts · updated_ts · employee_id · resolved_by
  Índices: (order_id, status) y client_ref único
```

- **Sin datos de tarjeta:** ni número, ni caducidad, ni últimos dígitos. Solo el importe, las referencias y el
  `transaction_code` del proveedor (el «Op. <código>» del ticket).
- **Se inserta antes de llamar al proveedor**, con `IN_PROGRESS`, en su propia transacción. Después solo se
  **actualiza el estado**; no hay `DELETE` y `SinBorradosTest` no admite ningún borrado nuevo. Los estados
  finales (`APPROVED`, `DECLINED`, `CANCELLED`, `FAILED`) no cambian; `UNKNOWN` solo pasa a un final. Otra
  transición falla en el dominio.
- **Pendiente** es `IN_PROGRESS` o `UNKNOWN`. Con un intento pendiente en la cuenta no se empieza otro y la
  cuenta no se puede cambiar ni cobrar de ninguna forma: es un `ErrorCuenta.TransicionInvalida` con «Hay un
  cobro con tarjeta en curso en esta cuenta», que por la red viaja como el conflicto genérico ya existente
  (`PROTOCOLO_LAN` no cambia).
- **`order_version`** es la versión de la cuenta al empezar: se compara al cerrar. Si el cobro se aprueba y la
  cuenta ya no está abierta o es otra versión, no se crea venta: el intento queda `APPROVED` con `sale_id` nulo
  y el cierre de caja lo enseña («Cobro con tarjeta sin venta: revisa y devuelve en el datáfono»).
- **Un aprobado cierra la cuenta en una sola transacción:** intento `APPROVED`, venta con `TARJETA`, ticket en
  la cola (sin cajón), cuenta cerrada y evento. Si algo falla, todo vuelve atrás y el intento pasa a `UNKNOWN`.
- **`client_ref`** es el id que mandamos al proveedor. SumUp no lo admite en el `checkout` del lector, así que
  hoy no sirve para buscar el cobro allí; sigue siendo único en la tabla.
- **Resolución a mano:** `resolution = MANUAL` y `resolved_by` (quien autorizó: el encargado). «Sí se cobró»
  deja `APPROVED` con venta y una fila en `card_op_refs` (número del recibo o «Sin recibo»); «No se cobró» deja
  `FAILED` y no toca la cuenta. `DECLINED` y `CANCELLED` llevan `resolution = AUTO`. No se resuelve a mano
  un intento cuyo cobro aún espera al datáfono en el proceso. Si después llega un aprobado para un `FAILED`/`MANUAL`,
  el intento no cambia: queda el evento `COBRO_TARJETA_SIN_VENTA` (motivo «resuelto a mano como no cobrado», con
  el `intentoId`, el importe y el código), que el aviso del cierre también enseña. «Sí se cobró» usa la caja
  abierta aunque sea de otro día, como el aprobado automático.
- **Ventas `TARJETA`:** con `resolution = AUTO` su número de operación es el `transaction_code` del intento;
  con `MANUAL`, el número vigente de `card_op_refs`, y «Añadir nº» del cierre las completa igual que las de
  «Tarjeta (manual)». Una `TARJETA` automática no admite «Añadir nº».
- **Cierre de caja:** `CerrarTurno` no deja cerrar si hay **cualquier** intento pendiente (el dinero puede
  estar cobrado aunque sea de un turno anterior). El total de tarjeta de X y Z suma `TARJETA` y
  `TARJETA_MANUAL`; el paso «Cobros con tarjeta del turno» incluye las `TARJETA`.
- **Registro:** eventos nuevos (por nombre) `COBRO_TARJETA` («Cobro con tarjeta», sobre la venta, con el
  importe y «Op. <código>»), `COBRO_TARJETA_SIN_VENTA` («Cobro con tarjeta sin venta») y
  `COBRO_TARJETA_RESUELTO` («Cobro con tarjeta resuelto a mano», con «Sí se cobró» o «No se cobró»). Al empezar
  un cobro que pidió el PIN del encargado queda además `COBRO_AUTORIZADO`.
- **Permiso nuevo** `RESOLVER_COBRO_TARJETA`: encargado sí, camarero con el PIN del encargado.

## Inventario: clasificación del stock (versión 18 de la base)

Fase 1a de la revisión de carta e inventario ([especificación](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md),
[plan](superpowers/plans/2026-12-18-inventario-1a-clasificacion.md)). La base pasa a `version = 18` con
`MIGRACION_17_18`, que **no borra ni recrea nada**: solo `CREATE TABLE`, `ALTER TABLE ... ADD COLUMN` y
`CREATE INDEX`, copiados del `createSql` de `app/schemas/.../18.json`. Se prueba en `MigracionTest` (17 → 18 y 9 → 18).
Una base nueva (no migrada) trae los mismos maestros sembrados.

```
stock_families    Familias del stock (no son las de la carta). Sembradas: 15, ids fam-stock-01..15
suppliers         Proveedores (sin sembrar)
locations         Ubicaciones. Sembradas: loc-almacen, loc-camara, loc-congelador, loc-barra
  (las tres) id (PK) · name · sort_order · is_active      -- baja lógica, nunca se borran

stock_products    gana: family_id · kind (MATERIA_PRIMA | ELABORACION_PROPIA | MERCANCIA, por nombre,
                  por defecto MATERIA_PRIMA) · supplier_id · location_id   -- los tres ids, nulos, SIN clave foránea
                  (índices simples en los tres ids)
recipe_lines      gana: rendimiento_milli (por defecto 1000 = 100 %)
stock_movement_details   Desglose de lo que consumió un movimiento (solo inserciones)
  id (PK) · movement_id (FK) · sale_line_id · order_line_id · format_id
  stock_product_id (FK) · qty_milli · unit_cost_cents (nulo)
  Índices: movement_id, sale_line_id, order_line_id, stock_product_id
```

- **Disparador `tr_stock_movements_venta_unica`** sobre `stock_movements`: rechaza una segunda `VENTA` de la misma
  venta (`sale_id`) y el mismo producto, así que no se descuenta dos veces. Solo mira los apuntes nuevos: si la base ya
  tuviera dos iguales, se conservan y la migración termina igual. Lo crean la migración y el `onCreate` de una base nueva.
  **No puede ser un índice único parcial**: `@Entity` no los admite, Room compara los índices de la tabla con los
  declarados y la app no abriría tras migrar.
- **Sin claves foráneas** en las columnas nuevas de `stock_products` (como `sale_id` de los movimientos): la
  clasificación se guarda por id y el nombre se resuelve en la lectura. Las tablas nuevas sí pueden llevarlas
  (`stock_movement_details`).
- **`stock_movement_details`** se usa desde la 0.7.0 para lo gastado en cada lote (ver
  [Elaboraciones propias](#inventario-elaboraciones-propias-versión-070-sin-cambio-de-esquema)); el detalle de las ventas es de
  una fase posterior (trazabilidad del consumo).
  `recipe_lines.rendimiento_milli` se usa desde la 0.6.0 (ver
  [Coste real](#inventario-coste-real-versión-060-sin-cambio-de-esquema)).
- **Nada se borra**: familias, proveedores y ubicaciones solo se dan de baja (`is_active = 0`), y no se puede
  dar de baja uno que usa un producto de stock activo. `SinBorradosTest` los cubre.
- **Registro**: eventos `MAESTRO_STOCK_*` (alta, cambiado —nombre u orden—, baja y recuperado) sobre la entidad
  `stock_master`; el alta y el cambio de un producto de stock llevan la familia, el tipo, el proveedor y la
  ubicación (la familia, el proveedor y la ubicación, por su nombre).
- Los productos existentes quedan con `family_id` nulo («Sin familia») y `kind = MATERIA_PRIMA` hasta clasificarlos.

## Inventario: coste real (versión 0.6.0, sin cambio de esquema)

Fase 2 de la revisión de carta e inventario ([especificación](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md),
§5.4 y §5.5; [plan](superpowers/plans/2026-12-22-inventario-2-coste-real.md)). La base sigue en `version = 18`: ni
migración ni columnas nuevas.

- **Coste actual (no se guarda).** El coste medio de compra si hay existencias (> 0) y se sabe; si no,
  `stock_products.cost_cents`, la última compra. Lo calcula una función pura (`CosteMedio.kt`) recorriendo el libro por `ts` e
  `id`, en céntimos por unidad y con la mitad hacia arriba. Como cada salida guarda su coste, se lee solo desde el último
  `COSTE` o la última salida con coste, no el libro entero.
- **`kind` admite además `COSTE`** («Coste cambiado»): `qty_milli = 0` y `unit_cost_cents` con el coste nuevo de todo lo que
  hay. Se inserta al cambiar el coste a mano con existencias, en la misma transacción que `cost_cents` y el Registro. También lo
  inserta una `ENTRADA`, justo antes de ella y con `cost_cents`, si hay existencias, la media no se sabe y `cost_cents` es mayor
  que 0; en ese caso el Registro solo guarda la entrada. No cuenta
  como movimiento posterior a un conteo. Las versiones anteriores no conocen este valor y fallan al leer ese libro: una copia de
  la 0.6.0 no se importa en ellas.
- **Todos los movimientos nuevos llevan `unit_cost_cents`.** `VENTA`, `MERMA`, `RECUENTO` y `CORRECCION` guardan el coste
  actual de antes del movimiento; `INICIAL` y `ENTRADA`, el suyo. El 0 es «no se sabe», salvo en una `ENTRADA`, que es un regalo:
  baja la media y no cambia `cost_cents`. Las `VENTA` y `CORRECCION` anteriores siguen con nulo: el libro no se rellena.
- **`recipe_lines.rendimiento_milli`** (de 10 a 1000; en `UD`, siempre 1000): `qty_milli` es la cantidad ya limpia, y lo que se
  descuenta y se valora es la bruta, `qty_milli × 1000 / rendimiento_milli`, redondeada a la milésima **por unidad vendida** y
  después multiplicada. 250 al 80 % son 313, y dos raciones, 626.
- **Dos costes, cada uno para lo suyo**: la línea de la cuenta guarda el del momento de pedir; el movimiento `VENTA`, el del
  momento de cobrar.

## Inventario: elaboraciones propias (versión 0.7.0, sin cambio de esquema)

Fase 3 de la revisión de carta e inventario ([especificación](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md),
§5.3; [plan](superpowers/plans/2026-12-29-inventario-3-elaboraciones.md)). La base sigue en `version = 18`: ni migración, ni
columnas, ni índices nuevos.

- **`kind` admite además `PRODUCCION`** («Elaboración»). Un lote son, en una transacción, un movimiento negativo por cada producto
  gastado, con su coste actual y el nombre de lo elaborado en `note`, y uno positivo en lo elaborado, con el coste del lote y la
  nota escrita.
- **`stock_movement_details`** guarda lo gastado: una fila por producto, colgada del movimiento de lo elaborado (`movement_id`),
  con `qty_milli` negativa y su `unit_cost_cents`; `sale_line_id`, `order_line_id` y `format_id` van nulos. Solo se inserta. Se lee
  por `rowid`, el orden en que se escribió.
- **La receta no se guarda aparte**: es la del último `PRODUCCION` positivo con detalles, por `ts` e `id`.
- **Coste del lote**: Σ(cantidad × coste) / cantidad que sale, en céntimos por unidad, redondeado una vez con la mitad hacia
  arriba. Si a algo le falta el coste, es 0 («no se sabe»). Si redondea a 0, se guarda 1.
- **Coste medio**: un `PRODUCCION` positivo con coste promedia como una `ENTRADA` y pone su coste en `cost_cents`. Con coste 0 no
  cambia ni la media ni `cost_cents`: aquí 0 nunca es un regalo. Igual que una entrada, puede llevar delante un `COSTE` que fija
  el de lo que había.
- **Deshacer** inserta los contrarios, también `PRODUCCION`: lo gastado vuelve en positivo, **sin detalles**, con el coste con el
  que salió; lo elaborado sale en negativo, **con detalles** en positivo y con la media de antes del lote. Así se distinguen
  de un lote. Solo se puede si el lote es el último movimiento del producto, contando los `COSTE`.
- **`cost_cents` al deshacer**: si seguía siendo el del lote, vuelve al último coste que conste en el libro; si no consta, a 0. Si
  había existencias sin coste conocido, se añade un `COSTE` a 0 para que no se queden con el del lote.
- **Registro**: `STOCK_ELABORACION` y `STOCK_ELABORACION_DESHECHA`, sobre lo elaborado, con el movimiento, la cantidad, la
  unidad, el coste, la nota y `gastos` (`id=milésimas,…`).
- **Copias**: las versiones anteriores no conocen `PRODUCCION` y fallan al leer el libro de esos productos. Una copia de la 0.7.0
  no se importa en ellas.

## Carta en la web y fuera de carta (versión 19 de la base)

Versión 0.11.0 ([diseño](superpowers/specs/2026-12-31-carta-en-la-web-design.md)). La base pasa a `version = 19` con
`MIGRACION_18_19`, que **no borra ni recrea nada**. Se prueba en `MigracionTest` y `CopiaAnteriorMigracionTest`.

```
products      gana: description (texto, por defecto '') · off_menu (bool, 0) · allergens_reviewed (bool, 0)
families      gana: web_visible (bool, por defecto 1)

daily_offers  Platos fuera de carta que se ofrecen hoy
  id (PK) · product_id · from_ts · until_ts
  marked_by · cleared_ts · cleared_by
  Índices: product_id, until_ts
```

- **`daily_offers` es igual que `sold_out`**: dura hasta las 6:00 siguientes, no se borra (al retirarla se rellenan `cleared_ts` y
  `cleared_by`) y no lleva claves foráneas.
- **La familia «Fuera de carta» de la pantalla de pedir no está en la base**: la calcula la caja.
- **La dirección, la clave y el número de envío de la web no están en la base**, así que tampoco en las copias.
- **Registro**: `OFFERED_TODAY` y `OFFER_WITHDRAWN`; al activar o apagar la web, `SETTING_CHANGED` con la dirección, nunca la clave.

## Decisiones estructurales

### 1. `sale_lines` en vez de un JSON

El prototipo serializaba las líneas del carrito a una cadena JSON dentro de
`SaleEntity`. Con eso, "¿cuánto se vendió de la cerveza X este mes?" obliga a leer
y parsear todas las ventas en memoria. Con la tabla es un `GROUP BY` sobre un
índice.

### 2. `name_snapshot` y precio congelado en cada línea

No es redundancia, es una **instantánea**. Si mañana sube el precio del café, los
tickets ya emitidos deben seguir diciendo lo que el cliente pagó ese día. Guardar
solo `product_id` haría que el histórico se reescribiera solo, y el histórico
fiscal no puede cambiar porque alguien editó la carta.

Lo mismo con `vat_rate`: el tipo de IVA se congela en la línea.

### 3. `fiscal_records` con tabla propia

La cadena de hash del RRSIF necesita acceder al registro anterior de forma fiable
y **ordenable**. Meterlo en el JSON de la venta lo haría frágil.

> `prev_huella` es la huella del registro **anterior**, no la propia. Guardar la
> propia ahí sería redundante y haría muy fácil invertir la cadena al escribir
> código. Los dos campos están separados a propósito.

## Sin `fallbackToDestructiveMigration()`

Esa opción hace que Room, si no encuentra migración para la versión nueva, **borre
la base entera**.

En un TPV eso significa que una actualización puede borrar el day's end, los
tickets emitidos y los registros fiscales encadenados. Ese registro fiscal borrado
**no se puede regenerar**: la cadena de hashes quedaría rota y los tickets
impresos apuntarían a algo que ya no existe. No es un bug recuperable, es pérdida
de información fiscal.

Cada cambio de esquema tiene que venir con su `Migration` escrita y probada. Si se
olvida una, la app no arranca — y eso es lo correcto.

## Estados como `String`, no como `enum`

Room mapea un `enum` por su `name` y **falla la compilación** si el valor guardado
ya no existe en el código. Añadir un estado obligaría a una migración que reescriba
filas ya guardadas.

Con un `value class` sobre `String`, añadir un estado es añadir una constante y
nada más; los estados antiguos siguen leyéndose bien.

## El esquema se versiona

Room exporta el esquema a `app/schemas/` y esos JSON **se commitean**. Son la
evidencia de las migraciones futuras y lo que permite probarlas.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §6.