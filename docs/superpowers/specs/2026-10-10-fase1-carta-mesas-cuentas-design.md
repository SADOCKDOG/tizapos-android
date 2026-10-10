# Fase 1: carta, mesas y cuentas

| | |
|---|---|
| **Fecha** | 2026-10-10 |
| **Rama** | `fase/1-carta-mesas-cuentas` |
| **Estado** | Diseño aprobado por secciones; pendiente de revisión del documento |
| **Entregable** | Se abre una mesa, se pide y se cobra en efectivo en la tablet, sin hardware |
| **Depende de** | Fase 0 (hecha) |

## 1. Objetivo y alcance

Al terminar la fase 1, el Core (la tablet de barra) gestiona solo, sin red ni
impresoras, el ciclo completo de una cuenta. Las cuentas pueden ser de mesa
(Interior y Terraza) o de barra (una por cliente, con su nombre). El ciclo es:
abrir, pedir, enviar, marchar pases, anular, invitar, pedir la precuenta, cobrar
en efectivo y ver el ticket en pantalla.

**Dentro:**

- Esquema de hostelería en Room v1, incorporado sin migración porque no hay
  instalaciones.
- Inyección de dependencias con Hilt. Con esto queda cerrada la fase 0.
- Dominio y casos de uso con pruebas.
- Cuatro pantallas: Sala, Cuenta, Cobro y Ticket.
- Semilla de ejemplo, **solo en debug**.

**Fuera, con su fase:**

| Qué | Fase |
|---|---|
| Impresión de comandas, precuenta y ticket | 2 |
| Comanderas y servidor LAN | 3 |
| Turnos, arqueo, empleados con PIN, clientes fiados, fichajes | 4 |
| Inventario y escandallos | 5 |
| Cobro con tarjeta | 6 |
| Registro fiscal (RRSIF) | 8 |
| Dividir la cuenta, traspasar mesas, descuentos, gestión de la carta | Sin fase; más adelante |

## 2. Principios

1. **No se borra nada.** Las líneas, las cuentas y las ventas se anulan con
   motivo, con quién y con cuándo. Ningún DAO expone un `DELETE` sobre datos de
   negocio. La base es la LGT, art. 29.2.j (integridad e inalterabilidad), y el
   art. 201 bis, que sanciona el software que permite alterar ventas
   registradas.
2. **Una venta cobrada es inmutable.** Se corrige con una rectificativa, en serie
   aparte y en una fase futura (RD 1619/2012, arts. 6 y 15).
3. **Instantáneas en cada línea:** nombre, formato, precio, IVA y coste. Si la
   carta cambia después, lo ya pedido o vendido no cambia.
4. **El contador de la serie no se puede editar.** Ningún ajuste de la app lo
   expone.
5. **Las reglas viven en el dominio**, nunca en un `ViewModel` ni en Compose
   (ver `docs/desarrollo.md`).

## 3. Datos

### 3.1 Carta

```
families          Familias de la carta (Bebidas, Tostas, Montaos, Carnes…)
  id · name · sort_order · is_active

products          Lo que se vende
  id · family_id FK → families · name · vat_rate
  station_id FK → prep_stations · default_course_id FK → courses
  barcode (único, nulo) · qr_code (nulo) · sort_order · is_active
  − price_cents · cost_cents · category · stock · min_stock_alert   (se quitan)

product_formats   Formas de servir un producto (tapa, plato, ración, caña…)
  id · product_id FK → products · name · price_cents · cost_cents (nulo)
  stock_ratio_milli (nulo) · sort_order · is_active

product_allergens Alérgenos de un producto (los 14 del anexo II del Reglamento 1169/2011)
  product_id FK → products · allergen   PK (product_id, allergen)

note_presets      Notas rápidas para las líneas
  id · family_id FK → families (nulo = todas) · text · sort_order · is_active
```

- **Todo producto tiene al menos un formato.** Si solo tiene uno, por ejemplo
  «Unidad», la pantalla no pregunta y lo añade directamente.
- **El precio está en el formato, con IVA incluido.** El IVA está en el producto.
- **`cost_cents`** se introduce a mano y es opcional en la fase 1. En la fase 5
  lo calculará el escandallo.
- **`stock_ratio_milli`** es la fracción de la unidad de stock que gasta el
  formato, en milésimas: con un barril de 1 L, la caña es 200 y la jarra 500.
  No se usa hasta la fase 5. Se guarda como entero para no meter decimales en
  la base.
- **Los alérgenos** se introducen a mano en la fase 1. En la fase 5 se
  calcularán a partir de los ingredientes del escandallo. Los códigos son
  constantes de un `value class` (`GLUTEN`, `CRUSTACEOS`, `HUEVOS`, `PESCADO`,
  `CACAHUETES`, `SOJA`, `LACTEOS`, `FRUTOS_CASCARA`, `APIO`, `MOSTAZA`,
  `SESAMO`, `SULFITOS`, `ALTRAMUCES`, `MOLUSCOS`).

### 3.2 Sala, pases y puestos

```
dining_areas      id · name · has_tables · sort_order · is_active
tables            id · area_id FK · name ("I1", "T4") · seats · sort_order · is_active
courses           id · name · sort_order · fire_on_send · hold_warning_minutes (nulo)
prep_stations     id · name · printer_id (nulo) · backup_printer_id (nulo)
                  · notify_bar_orders
employees         id · name · role · pin_hash (nulo) · is_active
```

- **`dining_areas.has_tables`** es falso en Barra. Las cuentas de Barra no
  tienen mesa.
- **`prep_stations.notify_bar_orders`:** si es falso, las líneas de una cuenta
  de barra destinadas a ese puesto **no generan comanda** y pasan directamente a
  `SERVIDA`. Es el caso de la bebida que el barman sirve en el momento. La
  comida siempre va a cocina, porque Cocina lo tiene a verdadero.
- **`employees`:** en la fase 1 solo existe «Encargado», con el `pin_hash` nulo.
  El PIN y los roles reales llegan en la fase 4.

### 3.3 Cuentas

```
orders
  id · kind (MESA | BARRA) · table_id FK (nulo en barra) · area_id FK
  label (nombre de pila o apodo; obligatorio en barra, nulo en mesa)
  guests (nulo) · status · version
  opened_ts · opened_by_employee_id · opened_by_device_id
  first_sent_ts (nulo) · precheck_ts (nulo) · closed_ts (nulo)
  sale_id (nulo) · void_reason_id (nulo) · void_note (nulo)
  · voided_by_employee_id (nulo)

order_lines
  id · order_id FK · product_id · format_id
  name_snapshot · format_name_snapshot · qty
  unit_price_cents · unit_cost_cents (nulo) · vat_rate
  notes (nulo) · course_id · station_id
  is_invitation · invitation_reason (nulo)
  status · created_ts · created_by_employee_id · created_by_device_id
  sent_ts (nulo) · fired_ts (nulo)
  voided_ts (nulo) · void_reason_id (nulo) · void_note (nulo)
  · voided_by_employee_id (nulo)

void_reasons      Motivos de anulación (lista cerrada)
  id · text · consumed (SI | NO | SEGUN_ESTADO) · requires_note
  · sort_order · is_active
```

**Motivos de anulación.** Indican si el producto se llegó a gastar. Hasta la
fase 1 la anulación solo queda registrada. En la fase 5 se convertirá en una
**merma**: las existencias bajan, se valora a coste, no se factura y aparece en
los informes de pérdidas.

| Motivo | `consumed` |
|---|---|
| Rotura o caída (por ejemplo, se cae una bandeja) | SI |
| Devuelto por el cliente (mal hecho, frío…) | SI |
| Error de cocina o de barra | SI |
| Error al pedir | NO |
| El cliente cambió de idea | SEGUN_ESTADO (gastado si la línea ya estaba `MARCHADA`) |
| Producto agotado | NO |
| Otro (nota obligatoria) | SEGUN_ESTADO |

Lo que se cae o se devuelve se vuelve a pedir como **línea nueva**. El cliente
paga una sola vez, porque las líneas anuladas no entran en la venta.

**Estados de la cuenta**

```
ABIERTA ↔ PRECUENTA → COBRADA
   └────────┴───────→ ANULADA (con motivo)
```

- Si se añade una línea a una cuenta en `PRECUENTA`, vuelve a `ABIERTA`.
- **Una mesa no puede tener más de una cuenta en `ABIERTA` o `PRECUENTA`.** Lo
  comprueba el caso de uso.
- La barra admite cualquier número de cuentas abiertas.
- **Al cobrar una cuenta de barra se pone `label = null`.** El nombre del
  cliente es un dato personal que deja de hacer falta en ese momento. Nunca
  aparece en el ticket.

**Estados de la línea**

```
PENDIENTE → EN_ESPERA → MARCHADA → SERVIDA
    │           │           │
    └───────────┴───────────┴──→ ANULADA (con motivo)
```

- **`PENDIENTE`:** está en la pantalla, pero todavía no se ha enviado.
- **Al enviar**, cada línea pasa a uno de tres estados:
  - `MARCHADA`, si su pase tiene `fire_on_send`;
  - `EN_ESPERA`, si su pase no lo tiene;
  - `SERVIDA` directamente, en una cuenta de barra cuyo puesto tiene
    `notify_bar_orders = false`.
- **«Marchar pase»** pasa a `MARCHADA` todas las líneas `EN_ESPERA` de ese pase.
- **`SERVIDA`:** en la fase 1 la marca a mano el Core. En la fase 3 lo hará el
  camarero desde la comandera.
- **Una línea `PENDIENTE` también se anula y se conserva**, igual que las
  enviadas. Así queda registrado lo que se pidió y se corrigió.
- **Invitación:** el precio se pone a 0 y se guardan `is_invitation = true` y el
  motivo. El precio original no se pierde: queda en el evento de auditoría.

**`version`:** cada cambio en la cuenta o en sus líneas suma 1. Todo caso de uso
que modifica recibe la versión esperada. Si no coincide, lanza
`CuentaModificada` sin escribir nada.

### 3.4 Comandas por puesto

```
station_tickets         Una comanda, una marcha o una anulación para un puesto
  id · order_id FK · station_id FK · kind (COMANDA | MARCHA | ANULACION)
  seq (correlativo por puesto y día) · created_ts · created_by_employee_id
  printed_ts (nulo)

station_ticket_lines
  station_ticket_id FK · order_line_id FK · qty · notes
```

En la fase 1 estos registros se crean pero no se imprimen. Dejan constancia de
qué se mandó a cada puesto, y la fase 2 imprimirá a partir de ellos:

- Las líneas con el mismo producto, formato y nota se agrupan.
- La anulación de una línea que ya estaba enviada genera un ticket `ANULACION`,
  que se imprimirá con un «NO PREPARAR» bien visible.

### 3.5 Ventas y pagos

```
invoice_series    id ("T") · description · next_number · is_rectifying

sales             + order_id · employee_id · device_id · series_id · number
                  − payment_method · psp_tx_id · psp_auth_code · card_last4
                  − cash_given_cents · cash_change_cents
                  (ticket_number = "T-000123", único; se mantiene)

sale_lines        + format_id · format_name_snapshot · unit_cost_cents (nulo)
                  + is_invitation
                  FK a sales: onDelete pasa de CASCADE a NO_ACTION

sale_payments     id · sale_id FK · method · amount_cents
                  · cash_given_cents (nulo) · cash_change_cents (nulo)
                  · provider (nulo) · provider_tx_id (nulo) · auth_code (nulo)
                  · card_last4 (nulo) · attempt_id (nulo)

audit_events      id · ts · employee_id · device_id · kind
                  · entity_type · entity_id · reason (nulo) · payload_json
```

- **Numeración de las ventas:**
  - `invoice_series.next_number` se lee y se incrementa **dentro de la misma
    transacción** que crea la venta. No puede haber huecos ni duplicados.
  - En la fase 1 solo existe la serie `T`, de facturas simplificadas. La serie
    de rectificativas se creará cuando haga falta.
- **`sale_payments.method`** admite `EFECTIVO`, `TARJETA`, `TARJETA_MANUAL` y
  `A_CUENTA`. En la fase 1 solo se usa `EFECTIVO`. `A_CUENTA` queda reservado
  para el fiado de la fase 4.
- **`audit_events`** solo admite añadir filas. En la fase 1 lo escriben:
  - las anulaciones de línea y de cuenta;
  - las invitaciones;
  - el paso de `PRECUENTA` a `ABIERTA`.
- **El cobro se hace en una sola transacción**, que:
  - crea la venta y sus líneas;
  - crea el pago y el evento de `outbox`;
  - pone la cuenta en `COBRADA` y su `sale_id`;
  - pone `label = null` si la cuenta era de barra.

  Las líneas anuladas no pasan a la venta.
- **`shift_id` sigue nulo** hasta la fase 4.

### 3.6 Semilla (solo en debug)

Vive en `src/debug/` y se carga en el primer arranque si la base está vacía. En
`release` no existe. Contiene:

- **Zonas:** Interior (I1–I5), Terraza (T1–T8) y Barra, sin mesas.
- **Puestos:**
  - Cocina, con `notify_bar_orders = true`;
  - Barra, con `notify_bar_orders = false`.
- **Pases:**
  - Bebidas y Primeros, con `fire_on_send`;
  - Segundos y Postres, en espera.

  Es provisional hasta la decisión abierta 6.
- **Carta:**
  - una carta genérica de ejemplo (la real está en `PRIVATE/` y no va a git),
    con familias y formatos de tapa, plato y ración;
  - bebidas genéricas: caña, refresco, agua, café, vino y copa.
- **Notas:** «Poco hecho», «Al punto», «Muy hecho», «Sin sal», «Sin cebolla»,
  «Para compartir».
- **Motivos de anulación:** los de la tabla del punto 3.3.
- **Empleado:** «Encargado».
- **Serie:** `T`, empezando en 1.

El lunes 12 de octubre se sustituirá por la carta, las mesas y el inventario
reales.

## 4. Dominio y casos de uso

**Paquetes**

| Paquete | Contenido |
|---|---|
| `domain/carta` | `Familia`, `Producto`, `Formato`, `Alergeno`, `NotaRapida` |
| `domain/sala` | `Zona`, `Mesa`, `Pase`, `Puesto` |
| `domain/cuenta` | `Cuenta` (inmutable; cada cambio devuelve una nueva con `version + 1`), `LineaCuenta`, estados y transiciones válidas, `ComandaPuesto` |
| `domain/venta` | `Venta`, `Pago` y el cálculo de totales e IVA reutilizando `Cents` y `VatRate` |

**Puertos** (en `application/`):

- `CatalogRepository`
- `OrderRepository`
- `SaleRepository`, que hace el cobro en una sola transacción como en el
  punto 3.5
- `AuditLog`
- `Clock`
- `IdGenerator`

**Casos de uso**

| Caso de uso | Regla principal |
|---|---|
| `AbrirCuentaMesa(mesa, comensales?)` | Falla con `MesaOcupada` si la mesa ya tiene una cuenta abierta |
| `AbrirCuentaBarra(nombre)` | El nombre es obligatorio, se recortan los espacios y se limita a 20 caracteres |
| `AnadirLinea(cuenta, formato, cantidad, nota?)` | Guarda las instantáneas. Si la cuenta estaba en `PRECUENTA`, vuelve a `ABIERTA` |
| `EnviarComanda(cuenta)` | Pasa las líneas `PENDIENTE` a su estado según el punto 3.3 y crea un `station_ticket` por puesto. Si es el primer envío, anota `first_sent_ts` |
| `MarcharPase(cuenta, pase)` | Pasa a `MARCHADA` las líneas `EN_ESPERA` del pase y crea los tickets `MARCHA` |
| `MarcarServida(línea)` | Solo funciona sobre una línea `MARCHADA` |
| `AnularLinea(línea, motivo, nota?)` | El motivo es obligatorio y sale de la lista `void_reasons`. Si el motivo lo exige, también la nota. Si la línea ya se había enviado, crea un ticket `ANULACION`, y siempre registra un evento de auditoría |
| `Invitar(línea, motivo)` | El motivo es obligatorio. Guarda el precio original en el evento de auditoría |
| `AnularCuenta(cuenta, motivo, nota?)` | Anula la cuenta y todas sus líneas vivas, con el mismo motivo |
| `PedirPrecuenta(cuenta)` | Pasa a `PRECUENTA` y anota `precheck_ts`. Devuelve el resumen con la leyenda «NO ES FACTURA» y sin número |
| `CobrarEnEfectivo(cuenta, entregado)` | Exige que lo entregado sea mayor o igual que el total y que no queden líneas `PENDIENTE` (hay que enviarlas o anularlas antes). Avisa si el total supera 3.000 € |

**Todos los casos de uso que modifican** comprueban la `version` esperada y
reciben quién lo hace (empleado y dispositivo).

**Errores** como tipos sellados, no como excepciones genéricas:

- `MesaOcupada`
- `CuentaModificada`
- `MotivoObligatorio`
- `TransicionInvalida`
- `ImporteInsuficiente`
- `LineasSinEnviar`
- `NombreObligatorio` (cuenta de barra sin nombre ni apodo)
- `NoEncontrado` (línea, puesto o pase que no existe)

**Aviso de los 3.000 €:** es el límite de la factura simplificada en hostelería
(RD 1619/2012, art. 4.2; pendiente de verificar en el BOE). El aviso no impide
cobrar, pero recomienda emitir una factura completa, que llegará en una fase
posterior.

## 5. Pantallas del Core

1. **Sala:** pestañas Interior, Terraza y Barra.
   - **Mesas:** cada una muestra su estado por color. Gris es libre; azul,
     abierta, con importe, comensales y minutos; naranja, precuenta pedida.
   - **Barra:** lista de cuentas con el nombre del cliente y un botón
     «+ Nueva cuenta».
   - **Al abrir una mesa** se piden los comensales: botones del 1 al 8 y «Más».
     Se puede saltar.
2. **Cuenta.**
   - **Izquierda:** familias y productos. Si el producto tiene varios formatos,
     se elige uno.
   - **Derecha:** las líneas, con su estado. Al tocar una se puede añadir una
     nota, anularla o invitarla. Un icono avisa de los alérgenos.
   - **Botones:** Enviar, Marchar pase, Precuenta y Cobrar.
3. **Cobro.**
   - Muestra el total en grande con el IVA desglosado.
   - Se teclea lo entregado o se usan los billetes rápidos de 5, 10, 20 y 50 €,
     y aparece el cambio.
   - Muestra el aviso de los 3.000 € cuando corresponde.
4. **Ticket o precuenta en pantalla:** con la maqueta de la impresión de la
   fase 2. La precuenta lleva «NO ES FACTURA» y no tiene número.

Cada pantalla tiene un `ViewModel` que expone un estado inmutable y solo llama a
los casos de uso.

## 6. Inyección de dependencias

Hilt:

- `@HiltAndroidApp` en la `Application`.
- **`DatabaseModule`:** `PosDatabase` cifrada y los DAO.
- **`RepositoryModule`:** enlaza los puertos con sus implementaciones Room.
- **`ClockModule`:** el reloj del sistema y los UUID.

Las pruebas del dominio no usan Hilt.

## 7. Pruebas

- **Dominio, en la JVM:**
  - transiciones de la cuenta y de la línea, incluidas las inválidas;
  - control de versión;
  - totales con líneas anuladas e invitadas;
  - cambio en el cobro;
  - aviso de los 3.000 €;
  - agrupación de la comanda.
- **DAO**, con Room en memoria:
  - una sola cuenta abierta por mesa;
  - la numeración correlativa sin huecos, también bajo concurrencia;
  - que una transacción de cobro fallida no deja nada a medias;
  - que no hay métodos de borrado.
- **Casos de uso**, con repositorios falsos en memoria.
- **Prueba de aceptación**, que es el entregable: abrir I1 con 2 comensales,
  pedir, enviar, marchar segundos, anular una línea con motivo, pedir la
  precuenta, cobrar 50 € y comprobar el ticket `T-000001`, la mesa libre y la
  auditoría.

## 8. Decisiones abiertas que afectan a esta fase

| # | Pregunta | Mientras tanto |
|---|---|---|
| 2 | ¿Es válida la precuenta «NO ES FACTURA»? | Se implementa así; pregunta para el asesor |
| 3 | NIF y datos fiscales | El ticket muestra unos datos de ejemplo en debug |
| 4, 5 | Carta y mesas reales | Semilla de ejemplo; las reales llegan el 12 de octubre |
| 6 | Pases por defecto | Semilla provisional |
| 9 | Alérgenos | **Cerrada:** se gestionan en el TPV y se introducen a mano |
| — | ¿Una invitación tiene consecuencias de IVA? | Pregunta para el asesor. El TPV registra las invitaciones aparte, así que sirve con cualquier respuesta |

**Límite conocido: la devolución después de pagar.** Una venta cobrada no se
toca. Si el cliente devuelve algo ya pagado, hace falta una **factura
rectificativa** en serie aparte (RD 1619/2012, art. 15), que llega en la fase 4.
Hasta entonces, si ocurre, se anota a mano y se resuelve en caja.

## 9. Previsiones para fases posteriores

No se implementan ahora, pero el esquema de la fase 1 no debe impedirlas:

- **Fase 4:**
  - factura rectificativa en serie aparte, para las devoluciones después de
    pagar;
  - fecha de negocio en el turno, entradas y salidas de caja, arqueo con motivo
    del descuadre, informes X y Z, y resumen fiscal diario;
  - perfiles Administrador, Encargado y Camarero, con PIN;
  - fiado: ficha de cliente y movimientos de deuda solo añadibles, con pagos
    `A_CUENTA`;
  - fichajes de los empleados temporales, con fechas de contrato y PIN;
    correcciones con motivo y exportables (RD-ley 8/2019).
- **Fase 5:**
  - artículos de stock separados del producto;
  - proveedores y albaranes (borrador y confirmado);
  - libro único de movimientos, escandallo por formato con merma, y copeo;
  - recuento con ajuste compensatorio, que nunca deshace nada;
  - cierre mensual del almacén;
  - alérgenos calculados a partir del escandallo;
  - las anulaciones con producto gastado se convierten en merma, valorada a
    coste;
  - informe de mermas por motivo y por producto.
- **Fase 6:** referencia de pago en la precuenta y pago parcial.

Lo que **no** se copia de los TPV comerciales:

- el contador de serie editable;
- el borrado de tickets y de movimientos de caja;
- los datos de formación que se borran al cerrar;
- deshacer un inventario;
- restaurar una copia de seguridad sobre los datos vivos.
