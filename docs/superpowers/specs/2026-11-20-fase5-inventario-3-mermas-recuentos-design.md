# Fase 5, entrega 3: mermas y recuentos

Fecha: 2026-11-20. Tercera entrega de la fase 5 (inventario) de `docs/planificacion.md`. Sigue a
`2026-11-15-fase5-inventario-2-escandallos-design.md` (escandallos y descuento al cobrar, esquema 14).

## 1. Objetivo

Que las existencias del TPV **cuadren con lo que hay de verdad** en la barra y el almacén:

- **Mermas:** apuntar lo que se pierde sin venderse (rotura, caducado, consumo del personal…), con su
  motivo y su valor, para saber cuánto cuesta. Las anulaciones de lo que ya se gastó apuntan su merma solas.
- **Recuentos:** contar el almacén entero a ciegas, ver las diferencias con lo que dice el TPV y ajustarlas
  con apuntes nuevos, sin reescribir nunca el libro.

Antigoal: un recuento o una merma que **edite o borre** movimientos, o que ponga un producto a cero por un
olvido.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Anulaciones gastadas | **Apuntan su merma solas** al anular (decisión del usuario, opción A) |
| 2 | Merma a mano | Desde la ficha del producto de stock, con motivo de una lista fija |
| 3 | Valor de la merma | Cantidad × coste del producto **en el momento** de apuntarla, guardado en el movimiento |
| 4 | Recuento | **Del almacén entero, a ciegas** (decisión del usuario, opción A) |
| 5 | Ajuste | Un movimiento `RECUENTO` por cada producto que no cuadra, al confirmar |
| 6 | Recuento a medias | Se guarda como borrador; uno abierto a la vez; se puede descartar |
| 7 | Producto sin escribir | «No contado»: no se ajusta. Para decir que no queda nada, se escribe 0 |
| 8 | Teórico | El del TPV **al confirmar**, no al empezar |
| 9 | Quién | Merma a mano, recuento e informe: solo el **encargado**. Merma automática: quien anula |
| 10 | Informe | «Mermas» en Gestión › Stock, entre dos fechas, solo en pantalla |
| 11 | Esquema | De la versión 14 a la 15, con una migración que no borra nada |
| 12 | Comanderas | No cambian sus pantallas; sus anulaciones también apuntan merma (el caso de uso es el mismo) |

## 3. Mermas

### 3.1 Automáticas, al anular

- Al **anular una línea** (`AnularLinea`) o **una cuenta** (`AnularCuenta`, cada línea viva), si el motivo de
  anulación dice que el producto **se gastó** (`MotivoAnulacion.seGasto(estado)`: «Sí», o «Según el estado»
  con la línea marchada o servida) y el formato **tiene escandallo**, se apunta un movimiento `MERMA` por
  cada producto de stock del escandallo:
  - cantidad = cantidad de la línea × cantidad del ingrediente, en negativo; si el mismo producto sale
    varias veces en una misma anulación de cuenta, un solo movimiento con la suma;
  - motivo «Anulación», con el **id del motivo de anulación** en su propia columna (para agrupar el
    informe) y en la nota el texto del motivo y la cuenta de origen (por ejemplo «Rotura o caída · Mesa I1»);
  - en la **misma transacción** que la anulación: si la anulación falla, no hay merma.
- Vale el **escandallo vigente al anular**.
- Sin escandallo, o motivo que no se gastó: no apunta nada.
- Ingrediente de baja: se apunta igualmente (la pérdida ocurrió), como en las ventas.
- Una línea invitada que luego se anula sigue la misma regla.
- Solo se anula en **cuentas abiertas**, y las ventas descuentan al cobrar: una misma línea nunca apunta a
  la vez `VENTA` y `MERMA`. Una cuenta cobrada no se anula (la rectificación es de la fase fiscal).
- Las comanderas anulan con los mismos casos de uso, así que también apuntan la merma.

### 3.2 A mano

- En la ficha del producto (activo), botón **Merma**, junto a Entrada y Corrección: cantidad (> 0, con las
  reglas de cantidad de la entrega 1) y motivo de una **lista fija**:
  - «Rotura»
  - «Caducado o en mal estado»
  - «Consumo del personal»
  - «Otro» (nota obligatoria)
- Resta existencias. No cambia el coste.
- La corrección queda solo para errores al apuntar: el runbook deja de recomendarla para las roturas.

### 3.3 En el libro

- Cada `MERMA` guarda el **coste unitario** del producto en ese momento, para que su valor no cambie
  aunque luego cambie el coste.
- En la ficha se lee «Merma · Rotura · −0,2 L · 0,60 €» o «Merma · Anulación · Rotura o caída · Mesa I1 ·
  −0,2 L · 0,60 €».

## 4. Recuentos

### 4.1 Contar

- Gestión › Stock, botón **Recuento** (solo encargado). Abre el recuento en curso o empieza uno nuevo.
- Lista de **todos los productos activos** con su unidad y un campo de cantidad, **sin** las existencias del
  TPV (ciego). Buscador por nombre, como la lista de stock.
- Lo escrito **se guarda al momento** como borrador: un reinicio de la tablet o un cambio de pantalla no lo
  pierde.
- Solo hay **un recuento abierto** a la vez. Se puede **descartar** (con confirmación); queda como
  descartado, no se borra.
- Cada línea guarda la **hora en que se escribió** su cantidad; volver a escribirla la actualiza.
- Un producto dado de alta mientras hay un recuento abierto aparece en la lista; uno dado de baja deja de
  contarse (su línea, si la tenía, no se ajusta).

### 4.2 Diferencias

- **Ver diferencias**: por cada producto contado, lo contado, lo que dice el TPV **en ese momento**, la
  diferencia y su valor (diferencia × coste actual), y el total de la diferencia en euros. Los no contados
  salen aparte, como «No contados», y no se ajustan.
- Si un producto ha tenido **movimientos después de escribir su cantidad** (ventas, entradas…), se marca
  con un aviso: «Ha cambiado mientras contabas: cuéntalo otra vez o confirma».
- Desde aquí se puede **volver a contar** (vuelve a la lista con lo escrito, ciega otra vez) o **confirmar**.

### 4.3 Confirmar

- En una transacción:
  - se toma el teórico de cada producto contado, se guarda la línea del recuento (contado, teórico, coste);
  - por cada producto con diferencia ≠ 0 se apunta un movimiento `RECUENTO` con la diferencia (con signo),
    el coste de ese momento y el id del recuento;
  - el recuento pasa a **confirmado** con la hora y quién; se apunta en el Registro con el número de
    productos contados, ajustados y el valor total de la diferencia.
- Un recuento confirmado **no se cambia**. Si algo se contó mal, se hace otro recuento o una corrección.
- En la ficha del producto se lee «Recuento · +0,4 L · 1,20 €».

### 4.4 Recuentos pasados

- En Gestión › Stock, **Recuentos**: lista de los confirmados (fecha, quién, productos ajustados, valor de
  la diferencia) y, al abrir uno, su detalle con contado, teórico y diferencia por producto.

## 5. Informe de mermas

- Gestión › Stock, **Mermas** (solo encargado): entre dos fechas de jornada (por defecto, la del mes en
  curso), el **total en euros**, el total **por motivo** y el total **por producto**, con cantidades.
- Las mermas automáticas cuentan bajo «Anulación» y, dentro, por el motivo de anulación.
- Los ajustes de recuento **no** son mermas y no salen en este informe (salen en Recuentos).
- Solo en pantalla: sin imprimir ni CSV en esta entrega.

## 6. Datos

Esquema de la versión 14 a la 15, sin borrar nada:

- `stock_movements`: tipos nuevos `MERMA` y `RECUENTO`; columnas nuevas opcionales `count_id` (recuento que
  originó el ajuste), `void_reason_id` (motivo de anulación de una merma automática) y `order_id` (cuenta
  anulada de donde sale). `unit_cost_cents` también en
  `MERMA` y `RECUENTO`. `reason` guarda el código del motivo de merma.
- Tabla nueva `stock_counts`: `id`, `state` (ABIERTO, CONFIRMADO, DESCARTADO), `started_ts`, `started_by`,
  `closed_ts`, `closed_by`, `business_date`.
- Tabla nueva `stock_count_lines`: `count_id`, `product_id`, `counted_milli` (nulo = no contado),
  `counted_ts` (cuándo se escribió),
  `expected_milli` y `unit_cost_cents` (rellenas al confirmar); clave (`count_id`, `product_id`).
- Mientras el recuento está ABIERTO sus líneas se actualizan; una vez cerrado, no. No hay borrados:
  `SinBorradosTest` no admite ninguno nuevo.
- Las existencias siguen siendo la suma de `stock_movements`.

## 7. Casos raros

| Caso | Qué pasa |
|---|---|
| Anulación gastada de un formato sin escandallo | No apunta merma |
| Anulación que no se gastó («Error al pedir», línea pendiente) | No apunta merma |
| Anular una cuenta con varias líneas del mismo ingrediente | Un movimiento por producto con la suma |
| Se vende mientras se cuenta | El teórico es el del momento de confirmar; el producto sale con aviso |
| Producto no escrito en el recuento | No contado: no se ajusta |
| Producto de baja con recuento abierto | Deja de contarse |
| Recuento con todo cuadrado | Se confirma igual: queda la foto, sin movimientos |
| Empezar un recuento con otro abierto | No se crea otro: se abre el que hay. Lo garantiza el caso de uso en una transacción |
| Gestión en dos dispositivos | Gestión solo está en la tablet: no hay dos escribiendo a la vez; si lo hubiera, vale lo último guardado |
| Producto con coste 0 | La merma y el ajuste valen 0,00 €; el informe los cuenta en cantidad y los marca «sin coste» |
| Coste del producto cambiado después | El valor de mermas y ajustes ya apuntados no cambia |

## 8. Pruebas

### 8.1 Automáticas

- Dominio: merma de una anulación (gastado o no, con y sin escandallo, agregada por producto); valor con el
  coste guardado; diferencias de un recuento, no contados y aviso de cambios; informe por motivo y producto.
- Casos de uso: anular línea y cuenta con merma en la misma transacción (falla → nada); merma a mano con
  validaciones y Registro; recuento abierto único, borrador, descartar, confirmar con sus `RECUENTO` y su
  Registro, confirmado inalterable; solo el encargado.
- Datos: migración 14 → 15 y la cadena 9 → 15; ninguna sentencia de borrado nueva.
- Pantallas: botón Merma, lista ciega del recuento, diferencias con aviso, recuentos pasados, informe.

### 8.2 En el bar

Con la caja de pruebas. Anular no imprime ticket ni abre el cajón, pero las comandas anuladas pueden
imprimir «NO PREPARAR» en el puesto: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Anular una caña servida con «Rotura o caída»: merma −0,2 L en la ficha; con «Error al pedir» en una pendiente, nada |
| 2 | Anular una cuenta con dos cañas servidas: un solo movimiento −0,4 L |
| 3 | Merma a mano «Caducado» de un producto en kg |
| 4 | Recuento: contar a medias, salir y volver; ver diferencias; confirmar; el libro muestra los ajustes |
| 5 | Informe de mermas del mes: totales por motivo y producto |
| 6 | Instalar encima de una caja con esquema 14 |

## 9. Documentación

`docs/modelo-datos.md` (esquema 15), `docs/runbook.md` (mermas, recuento, informe; la corrección ya no es
para roturas), `docs/funciones.md` y `docs/planificacion.md` (entrega 2 hecha; esta, en curso).

## 10. Fuera de esta entrega

Recuento parcial o de un solo producto, imprimir o exportar el informe y los recuentos, cierre mensual de
almacén, valoración a coste medio, mermas previstas en el escandallo (% de merma), traspasos entre
almacenes, avisos de mínimos y agotado automático (entrega 4).

## 11. Decisiones del asistente

- Lista de motivos de merma **fija** en el código, como la de correcciones de la entrega 1, en vez de un
  maestro editable en Gestión: se usa para el informe y conviene que no cambie. Si el bar necesita otros,
  se pasa a maestro más adelante.
- El teórico se toma al confirmar y el aviso de cambios sustituye a bloquear la venta durante el recuento.
- Valor de la diferencia del recuento con el coste del momento de confirmar.
