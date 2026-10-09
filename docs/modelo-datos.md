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

## Esquema local (Room v1)

```
products          11 columnas, 1 índice
  id TEXT PK · name · category · price_cents · cost_cents
  stock · min_stock_alert · barcode (único) · qr_code
  vat_rate · is_active

sales             16 columnas, 3 índices
  id TEXT PK · ticket_number (único) · ts · subtotal_cents
  vat_cents · total_cents · payment_method · status · operator_id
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

## Dos decisiones estructurales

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