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
  id · name · role (GERENTE | CAMARERO | COCINA) · pin_hash · is_active

devices           Dispositivos emparejados
  id · name ("Móvil Ana") · role (CORE | COMANDERA)
  token_hash · cert_fingerprint · default_employee_id
  paired_ts · last_seen_ts · revoked_ts
```

El PIN y el token nunca se guardan en claro: solo su hash.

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
  gastado aunque la cuenta se anule.
- Un producto sin escandallo (por ejemplo, un refresco) se configura con un único
  `stock_item` de 1 unidad.
- La columna `products.stock` de la v1 queda sustituida por este modelo.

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
  [ADR 0003](adr/0003-cobro-con-tarjeta.md).
- **`TARJETA_MANUAL`:** el cobro hecho directamente en el datáfono cuando falla la
  integración. Lleva el número de operación en `provider_tx_id` y se revisa en el
  cierre.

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