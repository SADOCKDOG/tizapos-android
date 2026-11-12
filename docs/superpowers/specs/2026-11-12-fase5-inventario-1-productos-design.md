# Fase 5, entrega 1: productos de stock y su libro de movimientos

Fecha: 2026-11-12. Primera entrega de la fase 5 (inventario) de `docs/planificacion.md`. Sustituye a
`2026-11-09-fase5-inventario-1-productos-design.md` (rama `feat/inventario`, sin fusionar), que se
rehace tras su revisión (`.superpowers/sdd/revision-retroactiva-2026-11-11/inventario-review.md`).

Esta spec es una **propuesta del asistente**: el usuario pidió arrancar con ella sin preguntas previas.
Todo lo que sigue son decisiones propuestas, pendientes de su revisión.

## 1. Objetivo

Tener en el TPV la lista de lo que el bar compra, cuenta y gasta, con unas existencias que salen siempre
de un **libro de movimientos** y nunca de un número que se pueda reescribir. Es la base sobre la que las
entregas siguientes descontarán las ventas, apuntarán mermas y cuadrarán con un recuento real.

## 2. Reparto de la fase 5

| Entrega | Contenido |
|---|---|
| **1. Productos y libro** (esta) | Productos de stock, existencia inicial, entradas de mercancía, correcciones, existencias y valor |
| 2. Escandallos | Qué gasta cada plato o bebida de la carta; las ventas descuentan existencias; coste calculado |
| 3. Mermas y recuentos | Mermas con motivo; recuento físico y su ajuste |
| 4. Avisos y agotado | Aviso de mínimos; agotado automático en la carta |

## 3. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Unidades | Lista cerrada: **ud**, **kg** y **L**. Sin gramos ni mililitros: se escribe 0,250 kg o 0,330 L |
| 2 | Cantidades | En **milésimas enteras** (1,250 kg = 1250). Ningún decimal de coma flotante en datos ni en dominio |
| 3 | Coste | En **céntimos por unidad** (€/ud, €/kg, €/L), a mano. Cada entrada apunta su coste, y el coste del producto pasa a ser el de la **última entrada** |
| 4 | Existencias | **Suma de los movimientos** del producto. No hay columna de existencias que se edite |
| 5 | Existencia inicial | Es el **primer movimiento** del producto, hecho al darlo de alta (puede ser 0) |
| 6 | Errores | No se edita ni se borra un movimiento: se apunta una **corrección** con motivo |
| 7 | Valor | Existencias × coste actual, redondeado al céntimo; total del almacén |
| 8 | Mínimo | Cantidad mínima opcional por producto; la lista marca «Bajo mínimos». El aviso llega en la entrega 4 |
| 9 | Quién | Solo el **encargado**, en Gestión › Stock |
| 10 | Ventas | En esta entrega **no descuentan** existencias (entrega 2) |
| 11 | Esquema | De la versión 12 a la 13, con una migración que no borra nada |
| 12 | Comanderas | No cambian |

## 4. Productos de stock

- **Gestión › Stock** (pestaña nueva, solo encargado): lista con nombre, unidad, existencias, coste, valor y
  la marca «Bajo mínimos»; buscador por nombre; total del valor del almacén al pie. La pestaña no consulta
  nada hasta que se abre.
- **Alta:** nombre, unidad, coste por unidad, existencia inicial y mínimo (opcional). La existencia inicial
  queda como primer movimiento («Existencia inicial»).
- **Ficha:** datos del producto, existencias y valor, y su **libro**: cada movimiento con fecha, tipo,
  cantidad con signo, coste si lo lleva, motivo o nota y quién lo hizo.
- **Cambiar** el nombre, el coste o el mínimo: desde la ficha, con el antes y el después en el Registro.
  La **unidad no se cambia** una vez dado de alta (cambiaría el sentido de todo su libro): si se eligió
  mal, se da de baja y se crea otro.
- **Baja** lógica y **recuperar**: nada se borra; un producto de baja no admite movimientos y va al final
  de la lista, que lo puede ocultar. Quedan en el Registro.
- **Validaciones:** nombre no vacío y único entre los activos (sin distinguir mayúsculas), unidad de la
  lista, coste ≥ 0, existencia inicial ≥ 0, mínimo ≥ 0; cantidades con tres decimales como mucho y, en
  «ud», enteras. Si algo no cuadra, no se guarda y se dice por qué.

## 5. Movimientos

Desde la ficha del producto (activo):

- **Entrada de mercancía:** cantidad (> 0), coste por unidad (por defecto el actual) y nota opcional (por
  ejemplo el proveedor o el albarán). Suma existencias y deja ese coste como el actual del producto.
- **Corrección:** cantidad con signo (± y ≠ 0) y motivo de una lista fija: «Error al apuntar», «Otro» (nota
  obligatoria). Sirve para deshacer una entrada mal apuntada. No cambia el coste.
- Las existencias **pueden quedar negativas** (una corrección de más, o más adelante una venta sin entrada
  apuntada): se muestran en rojo, no se bloquea nada.
- Cada movimiento guarda fecha y hora, jornada de negocio, quién y, en la misma transacción, su apunte en el
  Registro. No se editan ni se borran.

Mermas y recuentos no están en esta entrega: hasta la entrega 3, una rotura se apunta como corrección con
«Otro» y su nota.

## 6. Datos

Esquema de la versión 12 a la 13, sin borrar nada (las tablas de `feat/inventario` no llegaron a main):

- `stock_products`: `id`, `name`, `unit` (UD, KG, L), `cost_cents` (por unidad), `min_milli` (opcional),
  `is_active`, `created_ts`.
- `stock_movements`: `id`, `product_id`, `ts`, `business_date`, `kind` (INICIAL, ENTRADA, CORRECCION),
  `qty_milli` (con signo), `unit_cost_cents` (solo en INICIAL y ENTRADA), `reason`, `note`, `by_id`.
  Índices por producto y por jornada. Solo inserciones.
- Las existencias se leen con una consulta que suma `qty_milli` por producto.

`kind` queda abierto a los tipos de las entregas siguientes (VENTA, MERMA, RECUENTO).

## 7. Casos raros

| Caso | Qué pasa |
|---|---|
| Nombre repetido con uno de baja | Se permite el alta; al recuperar el antiguo, si choca, se pide renombrar |
| Entrada con coste 0 | Se admite (regalo o muestra); el coste del producto pasa a 0 y se avisa antes de guardar |
| Cantidad con más de tres decimales o «ud» con decimales | No se guarda; se dice por qué |
| Producto de baja | No admite movimientos; su libro se conserva y se puede consultar |
| Existencias negativas | Se muestran en rojo; el valor de ese producto cuenta como 0 en el total |
| Hora de la tablet cambiada | El movimiento se guarda con la hora de la tablet, como el resto |

## 8. Pruebas

### 8.1 Automáticas

- Dominio: milésimas y su texto («1,250 kg», «3 ud»), validaciones, existencias como suma, valor y
  redondeo, bajo mínimos.
- Casos de uso: alta con su movimiento inicial en una transacción; entrada que cambia el coste; corrección
  con motivo; cambios con su Registro; baja y recuperar; solo el encargado.
- Datos: migración 12 → 13 y la cadena 9 → 13 sobre una base con ventas, turnos, Z, fichajes y fiado;
  suma de existencias en Room.
- Pantallas: lista, buscador, alta, ficha con su libro, entrada y corrección; no carga hasta abrirse.

### 8.2 En el bar

Con la caja de pruebas. No imprime ni abre el cajón.

| # | Prueba |
|---|---|
| 1 | Alta de un producto en «ud», otro en «kg» y otro en «L», con existencia inicial |
| 2 | Entrada de mercancía con otro coste: existencias, coste y valor nuevos |
| 3 | Corrección de una entrada mal apuntada, con motivo; el libro muestra los tres movimientos |
| 4 | Mínimo y marca «Bajo mínimos»; baja y recuperar |
| 5 | Registro: alta, entrada, corrección, cambio de coste y baja |
| 6 | Instalar encima de una caja con esquema 12: todo lo anterior intacto |

## 9. Documentación

`docs/modelo-datos.md` (esquema 13), `docs/runbook.md` (dar de alta, entradas, correcciones),
`docs/funciones.md` (inventario) y `docs/planificacion.md` (fase 5 en cuatro entregas; esta, en curso).

## 10. Fuera de esta entrega

Escandallos y descuento por ventas, mermas, recuentos, avisos, agotado automático, alérgenos, categorías de
stock, formatos de compra (caja de 24), proveedores y pedidos, coste medio ponderado, e informes de consumo.
