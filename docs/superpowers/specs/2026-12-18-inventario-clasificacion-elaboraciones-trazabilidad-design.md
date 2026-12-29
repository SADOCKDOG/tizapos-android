# Inventario y carta: clasificación, elaboraciones, trazabilidad y cuadre (integridad)

Fecha: 2026-12-18. Estado: **v3, revisada y lista para el plan**; decisiones del §14 tomadas el 18/12 (por delegación del titular). Documento de diseño
previo al plan; no toca código. Parte del diagnóstico del inventario actual (`stock_products`, `stock_movements`,
`recipe_lines`) y de la base de trabajo real `C:\BARLATERRAZA\inventario-la-terraza.sqlite`. Incorpora las
correcciones del titular sobre la v1.

## 1. Intención

Convertir el inventario en un inventario de hostelería con la lógica de negocio general, de forma **definitiva**
y **aditiva**, y hacer que la **carta y el stock sean íntegros y trazables** entre sí. A diferencia de la v1, la
carta también se toca: **nada en la carta puede existir sin su referencia a inventario**, el alta de producto se
rehace desde el inventario, y el **cuadre de ventas con salidas** pasa a ser el objetivo principal que demuestra
que el inventario cuadra.

La propuesta cubre tres planos:

1. **Clasificación** del catálogo de stock (familias, tipo de artículo, proveedor, ubicación).
2. **Reglas de negocio** carta↔stock: referencia obligatoria, mercadería (1 ud), recetas/escandallos (N:M) y
   elaboraciones propias (producción), con coste por precio medio ponderado y consumo trazable por línea.
3. **Verificación** del negocio: cuadre de ventas con salidas por género y por familia.

Todo es **aditivo** y no recrea el libro de movimientos en la tablet real (ver §9).

## 2. Diagnóstico (qué hay y qué falta)

### 2.1 Lo que ya está bien (se conserva)

- `stock_movements` es un libro solo-insertar; existencias = suma con signo de `qty_milli`.
- Cantidades en milésimas enteras (`Milesimas`), nunca `Double`.
- Baja lógica en productos de stock y en la carta; nada se borra.
- Escrituras transaccionales (alta, entrada, corrección, venta, merma, recuento).
- El vínculo carta↔stock existe vía `recipe_lines` (escandallo por formato) y la venta descuenta sus componentes.

### 2.2 Lo que falta (y motiva este documento)

**En stock:**

- **Familias:** `stock_products` es una lista plana (sin familia). La carta sí tiene `families`.
- **Tipo de artículo:** no se distingue materia prima, elaboración propia y mercadería. La base de trabajo lo
  advierte en `control_de_elaborados`: *"Evitar descontar simultáneamente el preparado y las materias primas"*.
- **Atributos de negocio:** no se guardan proveedor ni ubicación. La base ya trae `categoria`, `origen`, `estado`,
  `marca` y `proveedor`.
- **Coste:** un único "coste actual"; no hay precio medio ponderado (PMP) ni regla para existencias ≤ 0.
- **Rendimiento de receta:** `recipe_lines` no contempla merma de elaboración.
- **Trazabilidad:** el consumo de una venta se agrega por producto y guarda solo `sale_id`; no queda desglosado
  por línea ni congela el coste.
- **Integridad:** no hay índice único que impida descontar dos veces la misma venta.

**En la carta (la v1 apenas la tocaba):**

- **Sin referencia obligatoria:** hoy un producto de la carta puede existir sin ningún vínculo a stock.
- **Alta de producto no integrada:** se crea la ficha y, para vincular el inventario, hay que guardar y volver a
  abrirla. No hay "crear desde inventario" con formatos y precios después.
- **Sin lista de pendientes:** no se ve qué productos actuales siguen sin referencia.
- **Sin cuadre:** no hay un informe de "lo esperado frente a lo contado" por género y familia.

## 3. Objetivos y no objetivos

**Objetivos**

- Clasificar el stock por familias (15, ver §5.1) y por tipo de artículo.
- Guardar proveedor y ubicación como **listas editables** en Gestión.
- **Nada en la carta sin referencia a inventario** (obligatorio en el alta; los actuales se marcan y se listan).
- **Rehacer el alta de producto** desde el inventario (formatos y precios después; referencia integrada).
- Soportar **elaboraciones propias** con un movimiento `PRODUCCION`.
- Valorar por **PMP**, con **coste de referencia** cuando las existencias son ≤ 0, y **congelar el coste** de cada
  consumo.
- Consumo **trazable por línea** y **sin doble descuento**.
- Añadir **rendimiento** a las líneas de receta.
- **Cuadre de ventas con salidas** (esperado frente a contado) por género y agregado por familia.
- **Uso práctico**: buscador y lista agrupada por familia al elegir la referencia, «Refresco» separado por marcas,
  exportar la carta actual, y mantener los nombres de pantalla de la 0.3.4.
- Poblar el inventario desde la carta y la base de trabajo (§8), no a mano.

**No objetivos (fuera de esta entrega, ver §13)**

- Lotes, caducidad y FIFO/FEFO.
- Unidades de compra con conversión (caja → ud).
- Subfamilias e informes avanzados de margen/beneficio por periodo y alérgenos calculados.
- Guardar `origen`, `estado`, `marca`, `referencia_proveedor` y `observaciones` como columnas propias.
- Devolver existencias al rectificar/anular una venta fiscal ya emitida (fase fiscal).

**Sería un fracaso aunque funcionara**

- Perder o descuadrar el libro de stock existente en la migración.
- Recrear el libro de movimientos en la tablet real.
- Romper los módulos que ya leen stock o carta (avisos de stock, agotados, recuentos, mermas, caja/cierre,
  comanderas, copias, importación de géneros).
- Que una venta se descuente dos veces, o que un elaborado y sus ingredientes descuenten a la vez.
- Que la carta pueda seguir teniendo productos sin referencia.

## 4. Decisiones (resumen)

| # | Tema | Decisión |
|---|---|---|
| 1 | Clasificación | `stock_products` gana `family_id`; maestros `stock_families` (15), `suppliers`, `locations` (4) |
| 2 | Tipo de artículo | `kind` ∈ `MATERIA_PRIMA`, `ELABORACION_PROPIA`, `MERCANCIA` (guardado por nombre) |
| 3 | Mercadería | Sin vínculo 1:1 aparte: un envase/unidad es una referencia a inventario de **1 ud**; «mercadería» es solo el tipo |
| 4 | Referencia obligatoria | Nada en la carta sin referencia a inventario; los actuales siguen vendiéndose marcados «sin referencia» con lista de pendientes |
| 5 | Alta rehecha | El producto se crea **desde inventario**; formatos y precios van después; la referencia queda integrada en el alta |
| 6 | Elaboración | Movimiento `PRODUCCION` (resta ingredientes y suma el elaborado, en una transacción) |
| 7 | Coste | **PMP desde el libro**; con existencias ≤ 0 se usa el **coste de referencia** (última compra) |
| 8 | Coste del consumo | `VENTA`, `MERMA`, `RECUENTO` y `PRODUCCION` guardan `unit_cost_cents` congelado |
| 9 | Rendimiento | `recipe_lines.rendimiento_milli` (1000 = 100 %); consumo = `qty_milli ÷ rendimiento_milli` |
| 10 | Trazabilidad | Tabla nueva inmutable `stock_movement_details` (desglose por línea, formato y coste) |
| 11 | Integridad | Índice único parcial anti-doble-descuento; **sin FK nuevas en `stock_movements`** (no recrear el libro); comprobaciones en código |
| 12 | Cuadre | Módulo de **cuadre de ventas con salidas**: esperado vs contado, por género y familia |
| 13 | Uso práctico | Buscador y lista agrupada por familia al elegir referencia; «Refresco» por marcas; exportar carta; nombres de pantalla de la 0.3.4 |
| 14 | Esquema | Inventario = **versión 18 única**; las fases son funcionales y no vuelven a subir versión; VERI*FACTU se renumera a 19/20 |
| 15 | Poblado | Importador v2 desde la base de trabajo; las bebidas de 18/12 se emparejan por nombre; 405 cantidades se miden poco a poco |

## 5. Modelo de datos y reglas de negocio

### 5.1 Catálogo de stock clasificado

```
stock_families     Familias del almacén (maestros, baja lógica)
  id · name · sort_order · is_active

suppliers          Proveedores (maestros, lista editable; puede empezar vacía)
  id · name · sort_order · is_active

locations          Ubicaciones (maestros, lista editable; se siembran Almacén, Cámara, Congelador y Barra)
  id · name · sort_order · is_active

stock_products     + family_id · kind · supplier_id · location_id
```

`stock_families` se siembra con **15 familias**, agrupadas como se compra y se cuenta (barra, cocina y no comida):

`Cervezas`, `Bebidas sin alcohol`, `Vinos`, `Licores y destilados`, `Cafetería`, `Aperitivos y snacks`,
`Carnicería y casquería`, `Charcutería`, `Pescadería y marisco`, `Huerta`, `Huevos y lácteos`, `Panadería`,
`Despensa y salsas`, `Congelados y elaborados`, `Consumibles y limpieza`.

Traducción desde las 16 categorías de la base de trabajo: `Aperitivos y destilados` → `Licores y destilados` (el
vermut incluido); `Aperitivos` → `Aperitivos y snacks`; `Barra` (hielo) → `Consumibles y limpieza`; `Postres`:
cobertura de chocolate → `Despensa y salsas`, gofre preparado y helado → `Congelados y elaborados`; el resto, con el
mismo nombre.

`locations` se siembra con **4 ubicaciones** para contar por zonas: `Almacén` (seco), `Cámara` (refrigerado),
`Congelador` y `Barra`. Cada familia tiene una ubicación por defecto al importar (congelados → Congelador; carne,
charcutería, pescado, huerta y lácteos → Cámara; bebidas, cafetería y aperitivos → Barra; despensa, panadería y
consumibles → Almacén), que se puede cambiar producto a producto.

Reglas:

- Un producto de stock tiene **una** familia; la familia es solo clasificación, no cambia el libro.
- `supplier_id` y `location_id` son opcionales; sin ubicación, la de su familia por defecto.
- `kind` por defecto es `MATERIA_PRIMA` para no romper los géneros ya importados.
- Proveedor y ubicación son **listas editables en Gestión** (maestros), no texto libre.
- Nada se borra: familia, proveedor y ubicación se dan de baja con `is_active`.

### 5.2 Tipo de artículo

| Tipo | Qué es | Ejemplo en La Terraza | Cómo descuenta |
|---|---|---|---|
| `MATERIA_PRIMA` | Se compra y se transforma | café, leche, harina, patatas | La consume una receta/escandallo |
| `ELABORACION_PROPIA` | Se elabora en casa y se guarda | las salsas, un fondo, una base | Se produce con `PRODUCCION` y luego lo consumen otras recetas |
| `MERCANCIA` | Se compra y se vende sin transformar | cerveza embotellada, agua, bolsa de patatas | Se descuenta **1 ud por cada venta**, como cualquier referencia de inventario |

**Mercadería sin vínculo aparte:** no se añade `product_formats.stock_product_id` ni una segunda vía de
descuento. Una lata o un envase es simplemente un producto de stock de tipo `MERCANCIA` referenciado por su
formato con **1 ud** en la receta. Así hay **un solo camino** de descuento (el escandallo/receta) y «mercadería»
es únicamente una etiqueta del artículo.

### 5.3 Elaboraciones y movimiento `PRODUCCION`

Un `ELABORACION_PROPIA` se fabrica por lotes:

1. El encargado elige el elaborado, la cantidad producida y los ingredientes con sus cantidades (materias primas
   y/u otras elaboraciones).
2. Al confirmar, **en una sola transacción**:
   - por cada ingrediente, un movimiento `PRODUCCION` **negativo** con su coste PMP (o de referencia);
   - un movimiento `PRODUCCION` **positivo** sobre el elaborado con `unit_cost_cents` =
     (coste total de ingredientes) ÷ cantidad producida.

Así las salsas dejan de "contar dos veces": la salsa es un `ELABORACION_PROPIA`; al producirla descuenta sus
ingredientes, y al vender un plato que la lleva, la receta referencia la **salsa**, no sus ingredientes. Es lo
que pide `control_de_elaborados`. `PRODUCCION` es un valor nuevo del enumerado `TipoMovimientoStock` (hoy
`INICIAL, ENTRADA, CORRECCION, VENTA, MERMA, RECUENTO`); `stock_movements.kind` es `TEXT`, así que **no cambia el
esquema**.

> **Nota (29/12/2026), cómo quedó en la 0.7.0.** El [plan de la fase 3](../plans/2026-12-29-inventario-3-elaboraciones.md)
> precisa este apartado:
>
> 1. **La receta es la del último lote.** No hay ficha de producción ni tabla nueva: lo gastado se guarda en
>    `stock_movement_details` y sale ya puesto en el lote siguiente, con «Ajustar cantidades» para ponerlo en proporción.
> 2. **Se escribe lo que sale del almacén**, sin rendimiento.
> 3. **Si a algo le falta el coste, el del lote no se sabe**: se guarda 0, que ni baja la media ni cambia el último coste. Un
>    coste que redondea a 0 se guarda como 1 céntimo.
> 4. **Un lote con coste hace media como una compra** y pasa a ser el último («Último lote» en la ficha).
> 5. **Se puede deshacer el último lote**, que aquí no estaba, si lo elaborado no se ha movido ni ha cambiado de coste
>    después. Se insertan los movimientos contrarios. El último coste vuelve al que conste en el libro; si no consta, a 0.
> 6. En pantalla se dice «elaboración», «elaborar» y «lote». La falta de existencias no impide elaborar.

### 5.4 Coste: precio medio ponderado (PMP)

El coste deja de ser un número fijo y pasa a calcularse desde el libro:

- Movimiento que **suma** con coste propio (`INICIAL`, `ENTRADA`, `PRODUCCION` en destino):
  `valor += qty_milli × unit_cost_cents`.
- Movimiento que **resta** (`VENTA`, `MERMA`, `RECUENTO` negativo, `CORRECCION` negativa, `PRODUCCION` en origen):
  `valor −= |qty_milli| × PMP_actual`.
- Movimiento que **suma sin coste propio** (`RECUENTO` positivo, `CORRECCION` positiva: se contó más de lo esperado
  o se corrigió una entrada): entra **al PMP actual** o, si no lo hay, al **coste de referencia**, y guarda ese
  `unit_cost_cents`. No cambia el PMP.
- `PMP = valor_actual / qty_actual` (en milésimas de céntimo, redondeo una sola vez al final).

**Regla para existencias ≤ 0:** si `qty_actual <= 0` (no hay entradas apuntadas o el saldo está en negativo, que
es lo habitual hoy), **no hay PMP** y el consumo usa el **coste de referencia** (`stock_products.cost_cents`,
última compra). El PMP solo manda cuando hay existencias positivas y valor positivo.

Para que el valor histórico sea estable, **todo movimiento que resta guarda `unit_cost_cents`** (decisión 8).
`stock_products.cost_cents` se conserva como "coste de referencia" para mostrar y para la regla anterior.

> **Nota (23/12/2026), cómo quedó en la 0.6.0.** El [plan de la fase 2](../plans/2026-12-22-inventario-2-coste-real.md)
> precisa cuatro cosas que aquí no se decían:
>
> 1. **Un coste 0 es «no se sabe», salvo en una entrada.** Lo contado a 0 € no entra en la media: sin última compra, toma el
>    coste de la primera entrada con precio. Si entrara, 50 ud contadas a 0 € y 24 compradas a 0,45 € darían 0,15 €.
> 2. **Cambiar el coste a mano fija el de todo lo que hay.** Se apunta en el libro como «Coste cambiado», un movimiento `COSTE`
>    de cantidad 0. Es la forma de poner los costes y de corregir una entrada con el precio mal escrito. Tampoco cambia el
>    esquema.
> 3. **Una entrada a 0 € es un regalo**: con existencias y media, la baja, pero no cambia la última compra
>    (`stock_products.cost_cents`), porque no es una compra.
> 4. **Una entrada fija antes el coste de lo que hay si la media no se sabe pero la última compra sí.** Lo apunta un `COSTE` con
>    la última compra, justo antes de la entrada y en la misma transacción. Así cuentan los costes puestos a mano antes de la
>    0.6.0, que no están en el libro (50 ud a 0,45 € y 24 a 0,60 € dan 0,50 €), y los regalos que llegaron sin existencias.

### 5.5 Rendimiento de receta

`recipe_lines` gana `rendimiento_milli` (por defecto `1000`). El consumo efectivo por unidad vendida es
`qty_milli ÷ rendimiento_milli`; con esa cantidad bruta se descuenta stock y se calcula el coste.

Ejemplo: una receta necesita 250 g **netos** de patata y pelar rinde 80 % (`rendimiento_milli = 800`); el
consumo bruto es `250 ÷ 0,8 = 312,5 g`. Quien no quiera gestionar rendimiento deja `1000` y apunta la cantidad
bruta directamente.

### 5.6 Trazabilidad del consumo

Tabla nueva inmutable `stock_movement_details` (libro: solo inserciones):

```
stock_movement_details
  id · movement_id (FK a stock_movements) · sale_line_id (nulo) · order_line_id (nulo)
  format_id (nulo) · stock_product_id (FK a stock_products)
  qty_milli (con signo) · unit_cost_cents (nulo, coste congelado)
  índices: movement_id · sale_line_id · order_line_id · stock_product_id
```

- `VENTA`: una fila por (línea de venta × producto de stock) consumido, con su coste PMP/referencia del momento.
- `MERMA` por anulación: una fila por (línea de cuenta × producto de stock) gastado.
- `PRODUCCION`: una fila por ingrediente consumido (y, si se quiere, una para el elaborado).

El movimiento agregado de `stock_movements` se mantiene para lecturas rápidas; el detalle aporta la trazabilidad
sin reescribir la receta viva.

## 6. Carta: referencia obligatoria, alta rehecha y pendientes

### 6.1 Regla de oro

**Nada en la carta sin su referencia a inventario.** Todo producto de la carta referencia uno o más productos de
stock (vía receta/escandallo). El coste fluye de abajo a arriba: formato → componentes → PMP/referencia de cada
componente. La referencia se elige con un **buscador agrupado por familia** (decisión 13) para no perderse entre
cientos de productos.

### 6.2 Alta de producto rehecha

El alta de un producto de la carta parte del inventario y lleva la referencia integrada:

1. **Datos del producto**: nombre, familia de carta, puesto, pase e IVA (como hoy).
2. **Formatos y precios**: cada formato, con su precio, lleva **en la misma ficha** sus referencias a inventario
   (componentes y cantidades), elegidas con el buscador agrupado por familia. Si falta un producto de inventario,
   se **crea en el momento** (nombre, familia, tipo, unidad y coste de referencia) sin salir del alta.
3. **No se puede guardar** un producto nuevo con algún formato sin referencia.

La referencia va **por formato**, no por producto: una caña normal y una de tubo gastan cantidades distintas, y
una tosta usa varios productos de inventario (pan, aceite, jamón) sin tener uno propio.

**Atajo para la mercadería** («crear desde inventario»): se elige un producto de inventario de tipo `MERCANCIA`
(p. ej. «Aquarius lata») y el alta propone el producto de carta con ese nombre y un formato con su referencia de
**1 ud**; solo falta familia de carta, precio, puesto y pase.

Desaparece el "guardar y volver a abrir la ficha" de la 0.3.4.

### 6.3 Pendientes actuales (productos sin referencia)

Los productos de la carta que ya existen **siguen vendiéndose** y no se bloquean, pero se marcan «sin referencia»
y aparecen en una **lista de pendientes** en Gestión › Carta, para ir completándolos. Hasta que tengan referencia
no descuentan stock (igual que hoy), pero la lista hace visible el trabajo pendiente.

- Un producto pendiente **se puede editar** (precio, nombre, puesto…) sin completar la referencia.
- Pero un **formato nuevo** que se le añada **sí exige** su referencia, igual que en el alta.
- Recuperar un producto dado de baja no exige la referencia (vuelve como estaba, «sin referencia» si no la tenía).

### 6.4 Exportar la carta

Se añade **exportar la carta actual** (productos, formatos, familia de carta, referencia de stock y estado de la
referencia) para revisarla/completarla fuera de la tablet y para el cuadre. Reutiliza el criterio de casa: fichero
generado, sin leer la base de la app desde fuera.

> **Nota (22/12/2026), cómo quedó en la 0.5.0:** una referencia ya puesta se puede cambiar, pero no vaciar (si no, la regla
> de §6.1 se saltaría quitándola después). El producto de inventario creado desde el alta se guarda en el momento, aunque
> luego se descarte la ficha. El atajo desde inventario propone también familia, puesto y pase: solo falta el precio. La
> exportación añade precio, IVA, puesto, pase y el coste por unidad.

## 7. Integridad y cuadre

### 7.1 Integridad sin recrear el libro

- **Disparador que rechaza una segunda `VENTA`** de la misma venta y producto (sin recrear la tabla):
  `tr_stock_movements_venta_unica`, `BEFORE INSERT ON stock_movements`. Solo mira los apuntes nuevos; si hubiera
  duplicados anteriores, se conservan. *Corregido el 18/12/2026:* iba a ser un índice único parcial, pero Room compara
  los índices con los de `@Entity`, que no admite parciales, y la app no abría tras migrar. Donde esta especificación
  dice «índice único», léase este disparador.
- **Sin FKs nuevas en `stock_movements`**: añadir una FK en SQLite obliga a recrear la tabla, y recrear el libro en
  la tablet real es el riesgo que esta propuesta evita. `sale_id`, `count_id`, `void_reason_id` y `order_id`
  siguen como columnas de texto; la integridad la garantizan el código y las escrituras transaccionales (igual que
  hoy). Las tablas **nuevas** (`stock_movement_details`) sí llevan sus FKs (se crean de cero).
- Un `MERCANCIA` en uso, un producto de stock en una receta o en un `ELABORACION_PROPIA`, no se dan de baja sin
  quitarlos antes (regla ya existente, extendida a elaboraciones).

> **Nota (29/12/2026), cómo quedó en la 0.7.0.** Haber estado en un lote **no impide** la baja: la receta es la del último lote,
> no una configuración viva. Al repetirlo, lo que esté de baja no se carga y la ventana lo dice («Ya no está en el
> inventario: …»). Lo que está en la referencia de un formato activo, también una elaboración propia, sigue sin poder darse de baja.

### 7.2 Cuadre de ventas con salidas

Es el **objetivo principal** y deja de estar fuera de alcance. Para un recuento (o un periodo entre recuentos):

- **Esperado** (por género) = existencias al cierre del recuento anterior + entradas + producciones(destino)
  − ventas × consumo por referencia − mermas − producciones(origen) ± correcciones.
- **Contado** (real) = recuento actual.
- **Desviación** = contado − esperado.

Las **invitaciones** (líneas a 0 €) **cuentan como venta para el consumo**: se sirven y descuentan stock igual
que una línea cobrada, así que entran en «ventas × consumo» y no aparecen como faltante. Las anulaciones de
líneas ya preparadas cuentan por su merma de anulación.

Se muestra **por género** y **agregado por familia de stock**. Sirve para ver de un vistazo qué familias cuadran y
qué géneros se descuadran (fallo de receta, merma sin apuntar, hurto o error de conteo). El recuento ya guarda
`expected_milli`; el módulo de cuadre lo generaliza en un informe por género y familia.

## 8. Poblado inicial y migración de datos

La clasificación no se rellena a mano: se parte de lo que existe y se reclasifica con una importación, igual que
hoy con `generos.json`, pero leyendo la base de trabajo real.

### 8.1 Lo que contiene la base de trabajo

`C:\BARLATERRAZA\inventario-la-terraza.sqlite` (solo lectura):

- **`productos_stock` (111):** `categoria` (16 categorías), `unidad` (62 KG, 29 UD, 20 L), `origen`, `estado`,
  `marca`, `proveedor`, `referencia_proveedor`, `existencias_iniciales_mil`, `minimo_mil`,
  `coste_unitario_centimos`, `observaciones`. Marca/proveedor/costes están vacíos hasta recuento o albaranes
  (`existencias_y_costes`).
- **`carta` (85):** `familia`, `nombre`, `estado`, `observaciones`, `producto_app_id` (enlace a la carta instalada
  cuando coincide).
- **`formatos_venta` (124):** `carta_id`, `formato_app_id`, `nombre`.
- **`escandallos` (421):** `formato_id → producto_stock_id`, `unidad`, `cantidad_mil`, `evidencia`,
  `estado_cantidad` (405 «Pendiente de medir» con `cantidad_mil` NULL, 16 «Una unidad por venta»).
- **`fuentes` (5)** y **`informacion` (13)**: referencias y criterios (`control_de_elaborados`, `unidades`, ...).

### 8.2 Tres flujos, uno por tipo de artículo

1. **Mercadería (desde la base).** Las 16 líneas «Una unidad por venta» (envases completos) son `MERCANCIA`: se
   importan como productos de stock y en la carta su formato referencia **1 ud** (sin vínculo aparte).
2. **Materia prima (desde la base).** El resto de `productos_stock` se importa como `MATERIA_PRIMA`, con
   `categoria → family_id` (traducción de §5.1). Se amplía `generar_generos.py` (o un script nuevo) para emitir un
   fichero de importación **v2** con `familia` y `tipo`, manteniendo el criterio: **JSON generado por script,
   nunca leer SQLite desde la tablet**.
3. **Elaboración propia (a mano, pocos).** Las salsas, fondos o bases que confirme el titular se crean como
   `ELABORACION_PROPIA` con su receta de producción.

### 8.3 Reclasificar lo ya importado y no duplicar

- La importación v2 empareja **por nombre** (recortado, sin distinguir mayúsculas ni espacios de los extremos);
  si el género ya existe **no se duplica**: se rellenan `family_id`, `kind`, `supplier_id` y `location_id` y se
  respeta su `unit` actual.
- Las bebidas dadas de alta el **18/12** no comparten `formato_app_id` con la base (se crearon con otros
  identificadores): se emparejan **por nombre** o a mano, no por identificador.
- Un género existente con **otra unidad** que la del fichero se marca en la vista previa y no se toca.
- Repetir es idempotente: no crea duplicados ni pisa coste o existencias ya apuntados.

### 8.4 Escandallos pendientes de medir

Las 405 líneas «Pendiente de medir» no se importan como receta (la app exige `qty_milli > 0`). Se traen como
**lista de trabajo** y se miden en Gestión › Carta, plato a plato. Las 16 «Una unidad por venta» sí entran
directamente (mercadería, §8.2.1).

### 8.5 Qué NO se importa todavía

Lote, caducidad, marca y observaciones siguen fuera (§13). La `categoria`, el `origen` y el `estado` se aprovechan
**solo** para deducir familia y tipo; no se guardan como columnas propias.

## 9. Esquema y versionado

**Inventario = versión 18, única.** Una sola migración `MIGRACION_17_18` con **todo** el esquema nuevo, aditivo y
sin recrear ninguna tabla existente. Las cuatro fases (§12) son **despliegues funcionales** dentro de la 18: no
vuelven a subir la versión de base.

Cambios de la 18:

- **Nuevas tablas** `stock_families`, `suppliers`, `locations`, `stock_movement_details`.
- **`stock_products`**: `ALTER ADD COLUMN` `family_id`, `kind` (default `MATERIA_PRIMA`), `supplier_id`,
  `location_id`, **sin clave foránea** (un `ALTER ADD COLUMN ... REFERENCES` no deja el esquema como lo espera Room
  y obligaría a recrear la tabla). Llevan **índice** y la integridad se comprueba en el código, como en el libro.
- **`recipe_lines`**: `ALTER ADD COLUMN` `rendimiento_milli` (default `1000`).
- **`stock_movements`**: sin cambio de esquema; `kind = 'PRODUCCION'` es un valor nuevo (la columna es `TEXT`).
  Se añade el **disparador** de §7.1 (`CREATE TRIGGER`, no recrea la tabla).
- Siembra de `stock_families` (15) y de las 4 ubicaciones (Almacén, Cámara, Congelador, Barra).

Lo que **no** se hace:

- **No** se añade `product_formats.stock_product_id` (mercadería = tipo + referencia de 1 ud).
- **No** se añaden FKs a `stock_movements` (recrearía el libro) ni a las columnas nuevas de `stock_products`.
- **No** se toca `stock_ratio_milli` (columna muerta heredada de la fase 1; eliminarla recrearía `product_formats`).

Versionado posterior: al retomar **VERI*FACTU** (PR #54), sus cambios de base se reenumeran a **19 y 20**, después
de la 18 de inventario. Si VERI*FACTU llegara a integrarse antes, se renumera en ese orden.

Nota de proceso (PR): la PR de inventario **parte de `main`** (que ya lleva la 0.3.5), no de
`codex/fase8-verifactu-directo`.

## 10. Impacto en módulos existentes

Principio: **no romper nada**. Cambios aditivos, columnas nuevas con valor por defecto, tablas nuevas vacías.

- **Avisos de stock / agotados** (`AvisosStock`, `Agotados`): siguen leyendo existencias y escandallos; no cambian
  de firma.
- **Recuentos y mermas** (`Recuentos`, `Mermas`): siguen igual; solo pasan a guardar coste (PMP/referencia) en el
  movimiento.
- **Cobro y anulación** (`Cobrar`, `Anular` → `DescontarVenta`, `MermaDeAnulacion`): escriben
  `stock_movement_details` además del movimiento agregado, en la misma transacción; el índice único impide el doble
  descuento.
- **Carta de sala y coste calculado** (`CosteCalculado`): el coste pasa de "coste actual" a PMP (con regla ≤ 0); el
  contrato `costeDe: (String) -> Cents?` se mantiene, cambia lo que devuelve.
- **Alta de producto** (`AltaProducto` de carta): se rehace para crear desde inventario y con referencia integrada
  (§6.2).
- **Gestión › Stock / Carta**: pantallas nuevas de familia/tipo/proveedor/ubicación, producción, lista de
  pendientes, exportar carta y cuadre; las existentes solo añaden campos. Se mantienen los nombres de pantalla de
  la 0.3.4 («producto», «referencia a inventario», «producto de inventario»).
- **Selector de referencia**: buscador y lista **agrupada por familia**, con «Refresco» separado por marcas.
- **Importación de géneros** (`ImportarGeneros`): pasa a la importación v2 con familia/tipo; el alta por
  `AltaProductoStock` se conserva.
- **Copias de seguridad / importar base** (`data/copias/*`): la copia incluye las tablas nuevas; `SinBorradosTest`
  añade `stock_movement_details` como libro y mantiene `recipe_lines` y los maestros como excepción de borrado.
- **Comanderas (LAN):** no cobran, no tocan stock; la carta que reciben sigue igual salvo el coste calculado.
- **Caja/cierre, fiado, fiscal:** no tocan stock; no cambian.

## 11. Pruebas

### 11.1 Automáticas

- Dominio: PMP (con y sin coste, redondeo, **existencias ≤ 0 → coste de referencia**), rendimiento de receta,
  consumo por línea, reglas de tipo de artículo, validación de elaboraciones.
- Casos de uso: alta/clasificación de producto, **alta de producto desde inventario con referencia integrada**,
  guardar receta con rendimiento, producción (resta ingredientes y suma elaborado, transacción), venta que escribe
  `stock_movement_details`, anulación que escribe merma trazable, baja bloqueada en uso, **cuadre** (esperado vs
  contado por género y familia).
- Datos: migración 17 → 18 y cadena 9 → 18; índice único rechaza un segundo `VENTA`; importación v2 desde un
  extracto de la base de trabajo (sin datos del bar en git); **importar una copia de seguridad hecha con la versión
  17** en una app con la 18 (restaurar una tablet rota).
- Pantallas: familia/tipo/proveedor/ubicación, selector agrupado por familia, producción, lista de pendientes,
  exportar carta, desglose de consumo y cuadre.

### 11.2 En el bar (caja de pruebas)

| # | Prueba |
|---|---|
| 1 | Clasificar un género en su familia y asignarle proveedor/ubicación desde las listas editables |
| 2 | Importar la base de trabajo y comprobar las 16 mercaderías (referencia 1 ud) y las 15 familias |
| 3 | Crear un producto de la carta **desde inventario** y comprobar que la referencia queda integrada |
| 4 | Ver la **lista de pendientes** y completar un producto actual sin referencia |
| 5 | Producir una salsa y ver que descuentan sus ingredientes y suma la salsa |
| 6 | Vender un plato con salsa y comprobar que descuenta la salsa (no sus ingredientes) |
| 7 | Ver en la ficha el desglose por línea de una venta (trazabilidad) |
| 8 | Abrir el **cuadre** y comprobar esperado vs contado por género y familia |
| 9 | Instalar sobre una caja con esquema 17 y comprobar que el libro sigue cuadrando |

## 12. Despliegue por fases

Todas dentro de la **versión 18** (una sola migración de esquema). Cada fase es revisable y desplegable por
separado sin volver a subir la versión de base:

1. **1a — Clasificación**: esquema 18 completo, familias, tipo, proveedor, ubicación, importación v2 y buscador
   agrupado por familia al elegir la referencia. No toca el descuento.
   **1b — Carta íntegra**: referencia obligatoria, alta rehecha con referencia por formato, lista de pendientes y
   exportar carta.
2. **Rendimiento + PMP + coste congelado**: cambio de valoración, con regla ≤ 0; revisando márgenes.
3. **Elaboraciones (`PRODUCCION`)**: incorpora las salsas sin doble descuento.
4. **Trazabilidad + integridad + cuadre**: `stock_movement_details`, índice único y cuadre de ventas con salidas.

## 13. Fuera de alcance (esta iteración)

- Lote y caducidad (FIFO/FEFO): recomendable solo si hay perecederos con fecha gestionada.
- Unidad de compra con conversión (caja → ud): se sigue comprando/gastando en `UD`, `KG` y `L`.
- Subfamilias, informes de margen/beneficio por periodo, alérgenos calculados desde la receta.
- Guardar `origen`, `estado`, `marca`, `referencia_proveedor` y `observaciones` como columnas propias.
- Eliminar `stock_ratio_milli` (recrearía `product_formats`).
- FKs reales en `stock_movements` (recrearían el libro).

## 14. Decisiones tomadas (18/12, por delegación del titular)

El titular delegó estas decisiones en el estándar de inventario de hostelería:

1. **Elaboraciones propias:** al importar **ninguna** se marca. Algo es elaboración propia cuando tiene su **ficha de
   producción** (fase 3); hasta entonces es materia prima y funciona como hoy. Candidatas señaladas: alioli,
   salmorejo, guacamole, cebolla caramelizada, salsa especial de hamburguesa y caldo para salsas y guisos (si se
   compran hechas, siguen como materia prima).

   > **Nota (29/12/2026), cómo quedó en la 0.7.0.** No hay ficha de producción: algo es elaboración propia cuando el encargado
   > le pone ese **tipo** en «Cambiar datos» o al darlo de alta, y su receta es la del último lote (§5.3).

2. **Ubicaciones:** cuatro, editables: Almacén, Cámara, Congelador y Barra, con ubicación por defecto por familia
   (§5.1).
3. **Reparto de `Barra` y `Postres`:** hielo → Consumibles y limpieza; cobertura de chocolate → Despensa y salsas;
   gofre preparado y helado → Congelados y elaborados.
4. **Familias:** 15 (§5.1). No se fusiona `Aperitivos` con los destilados: `Licores y destilados` y `Aperitivos y
   snacks` van separadas.
5. **Separar por marcas:** una referencia de stock **por cada artículo que se compra y se cuenta por separado** (marca
   y sabor o tamaño). Se aplica a refrescos, cervezas envasadas, aguas y zumos. En la carta, el producto («Refresco»)
   lleva **un formato por referencia** (Coca-Cola, Fanta naranja…), cada uno con 1 ud de la suya. Los **combinados**
   llevan un formato por destilado («Ginebra nacional», «Ron especial»…) que gasta su destilado y su refresco.
