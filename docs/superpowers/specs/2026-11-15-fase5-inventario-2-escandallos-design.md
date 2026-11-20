# Fase 5, entrega 2: escandallos

Fecha: 2026-11-15. Segunda entrega de la fase 5 (inventario) de `docs/planificacion.md`. Sigue a
`2026-11-12-fase5-inventario-1-productos-design.md` (productos de stock y libro de movimientos, esquema 13).

## 1. Objetivo

Decir qué gasta cada formato de la carta («una caña gasta 0,2 L de cerveza de barril») para que:
- las **ventas descuenten existencias** solas, al cobrar;
- el **coste** de cada formato salga **calculado** del stock, y con él el margen.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Cuándo se descuenta | **Al cobrar**: cada venta apunta sus movimientos en la misma transacción que la venta |
| 2 | Qué descuenta | Todas las líneas de la venta, **también las invitaciones** (se sirvieron). Lo anulado no descuenta (si se tiró, es merma: entrega 3) |
| 3 | Escandallo | **Por formato** de la carta: lista de productos de stock con su cantidad por unidad vendida |
| 4 | Coste | Con escandallo, el coste del formato es **calculado** (Σ cantidad × coste actual del producto) y no se escribe a mano. Sin escandallo, sigue el coste manual y no descuenta nada |
| 5 | Qué escandallo vale | El **vigente al cobrar** |
| 6 | Lo ya vendido | No cambia: las líneas guardan la foto del coste del momento de pedir |
| 7 | Existencias | Pueden quedar negativas; **una venta nunca se bloquea** por el stock |
| 8 | Esquema | De la versión 13 a la 14, con una migración que no borra nada |
| 9 | Comanderas | No cambian (no cobran) |

## 3. Escandallo de un formato

- **Dónde:** Gestión › Carta, en la ficha de cada formato, apartado **Escandallo**: filas de producto de stock
  (elegido de la lista de productos activos) y cantidad en su unidad («0,2 L», «1 ud», «0,15 kg»), con
  **Añadir ingrediente** y quitar fila. Solo el encargado.
- **Validaciones:** cantidad > 0 con las reglas de la entrega 1 (hasta tres decimales; en «ud», enteras);
  un producto no se repite dentro del mismo escandallo; solo productos activos.
- **Coste calculado:** el formato muestra «Coste: 0,24 € (calculado)» y su **margen**: «Margen: 1,26 € ·
  84 %» (ver §3.1). El campo de coste manual se
  oculta mientras haya escandallo; al vaciar el escandallo vuelve el coste manual que tenía.
- **Registro:** cada cambio de escandallo, con el antes y el después.

### 3.1 Margen

Margen = precio con IVA quitado el IVA − coste. Porcentaje = margen / precio sin IVA, redondeado a
entero. Con coste desconocido (sin escandallo ni coste manual), no se muestra margen.

## 4. Descontar al cobrar

- Al cerrar una venta por **cualquier forma de cobro** (efectivo, tarjeta manual, a cuenta), para cada
  línea no anulada con escandallo se calcula cantidad vendida × cantidad del ingrediente, se **suma por
  producto de stock** y se apunta **un movimiento `VENTA` por producto y venta**, en negativo, con el id de
  la venta, en la misma transacción.
- Si un producto del escandallo está **de baja**, su movimiento se apunta igualmente (la venta ya ocurrió);
  ver §5 para evitarlo.
- Saldar un fiado no descuenta nada: no es una venta.
- En la ficha del producto de stock, el movimiento se lee «Venta · T-000123 · −0,4 L».

## 5. Productos de stock en escandallos

- Un producto de stock **usado en algún escandallo no se puede dar de baja**: se dice en qué formatos está
  («Quítalo antes de: Caña, Jarra»).
- Su ficha muestra **Se usa en**: los formatos cuyo escandallo lo incluye.
- La entrada que cambia su coste cambia el coste calculado de esos formatos para lo que se pida a partir de
  entonces.

## 6. Libro de movimientos

Con las ventas, el libro crece rápido: la ficha muestra los **50 movimientos más recientes** y **Ver más**
para cargar los siguientes. Las existencias siguen siendo la suma de todos.

## 7. Datos

Esquema de la versión 13 a la 14, sin borrar nada:
- Tabla nueva `recipe_lines`: `format_id` (formato de la carta), `stock_product_id`, `qty_milli`; clave
  primaria (`format_id`, `stock_product_id`); claves ajenas a los formatos y a `stock_products`.
- `stock_movements`: columna nueva `sale_id` (opcional) y el tipo `VENTA`.
- Sin columna de coste calculado: se calcula al cargar la carta.

## 8. Casos raros

| Caso | Qué pasa |
|---|---|
| Venta de un formato sin escandallo | No descuenta; usa el coste manual si lo tiene |
| Ingrediente con existencias a 0 | La venta se hace; las existencias quedan negativas, en rojo |
| Escandallo cambiado con mesas abiertas | Descuenta según el escandallo vigente al cobrar |
| Coste del producto de stock cambiado | El coste calculado cambia para lo que se pida después; lo pedido no |
| Formato de baja o plato de baja | Su escandallo se conserva y no molesta |
| Producto de stock usado en escandallos | No se puede dar de baja hasta quitarlo de ellos |
| Venta con varias líneas del mismo ingrediente | Un solo movimiento por producto y venta, con la suma |

## 9. Pruebas

### 9.1 Automáticas

- Dominio: coste calculado y su redondeo; margen y porcentaje; consumo de una venta agregado por producto,
  con cantidades, invitaciones y líneas anuladas.
- Casos de uso: guardar un escandallo con sus validaciones y su Registro; cada forma de cobro apunta sus
  movimientos `VENTA` en la misma transacción (la venta falla → no hay movimientos); baja bloqueada de un
  producto en uso; libro paginado.
- Datos: migración 13 → 14 y la cadena 9 → 14.
- Pantallas: apartado Escandallo del formato, coste calculado y margen, «Se usa en», «Ver más».

### 9.2 En el bar

Con la caja de pruebas y su impresora. **Imprime tickets y abre el cajón**: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Escandallo de una caña (0,2 L de cerveza de barril) y de una tapa con dos ingredientes; coste y margen |
| 2 | Cobrar una mesa con dos cañas y una invitación: el libro muestra las ventas y bajan las existencias |
| 3 | Cobrar con tarjeta manual y a cuenta: también descuentan |
| 4 | Línea anulada: no descuenta |
| 5 | Intentar dar de baja un producto en uso: lo impide y dice dónde |
| 6 | Instalar encima de una caja con esquema 13 |

## 10. Documentación

`docs/modelo-datos.md` (esquema 14), `docs/runbook.md` (escandallos, coste y margen, qué descuenta),
`docs/funciones.md` y `docs/planificacion.md` (entrega 2 en curso).

## 11. Fuera de esta entrega

Escandallos anidados (elaboraciones con otros productos), mermas y recuentos (entrega 3), avisos y agotado
automático (entrega 4), alérgenos calculados desde el escandallo, informes de consumo y de margen por
periodo, y devolver existencias al rectificar una venta (fase fiscal).
