# Carta e inventario, fase 2: coste real — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que el coste y el margen de cada producto de la carta salgan de lo que de verdad cuesta lo que hay en el almacén:
coste medio de compra, rendimiento de lo que se limpia o se pela, y el coste guardado en cada salida.

**Architecture:** El coste medio se calcula con una función pura que recorre el libro de un producto. Como cada salida
guarda el coste con el que salió, basta leer desde la última salida: no hay columna nueva ni se recorre el libro entero. Todo
lo que hoy lee `ProductoStock.coste` para valorar pasa a leer un único **coste actual** (medio si hay existencias; si no, el de
la última compra). **Sin cambio de esquema**: la base sigue en la 18.

**Tech Stack:** Kotlin, Room + SQLCipher, Hilt, Jetpack Compose (M3), JUnit + Robolectric (sdk 34).

**Spec:** `docs/superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md` (v3), §5.4 y §5.5.

## Global Constraints

- Base en la **versión 18**: ni migración ni cambios en `@Entity`, ni índices nuevos (Room los compara al abrir).
- El libro solo se inserta: ni se edita ni se rellena hacia atrás. Lo apuntado antes de esta fase se queda como está.
- **Nada de esto puede impedir cobrar ni anular.** Las existencias pueden seguir en negativo.
- Cantidades en `Milesimas`, dinero en `Cents`, enteros siempre; nunca `Double`. Se redondea una vez, la mitad hacia arriba.
- Con existencias ≤ 0 el coste es el **de la última compra** (`stock_products.cost_cents`).
- Textos visibles: «producto», «referencia a inventario», «producto de inventario», «coste medio», «última compra»,
  «rendimiento». Nunca «PMP», «escandallo», «plato» ni «ingrediente».
- Todo cambio, **solo del encargado** y en el Registro. Español con tildes; ficheros con LF; sin datos reales del bar en git.
- Nunca dos Gradle a la vez. Versión **0.6.0**, `versionCode` siguiente al de `main`.

## Decisiones de este plan

1. **Un coste 0 es «no se sabe», salvo en una entrada.** Los géneros se cargaron a 0 € y se van a contar antes de poner
   costes. Si ese 0 entrara en la media, 50 ud contadas a 0 € y 24 compradas a 0,45 € darían 0,15 €. Mientras no se sepa el
   coste, ni haya última compra (decisión 8), lo que hay toma el de la primera compra con precio. Una **entrada** a 0 € sí cuenta: es un regalo y baja la media.
2. **Cambiar el coste a mano fija el coste de lo que hay.** Hoy es la forma de poner costes y la de arreglar una entrada mal
   escrita (4,50 por 0,45), que si no estropearía la media hasta agotar el producto. Se apunta en el libro como **«Coste
   cambiado»**: un movimiento de cantidad 0. *Es un añadido a la especificación*, que no decía cómo se corrige la media.
3. **El coste medio se guarda en céntimos por unidad**, redondeado en cada entrada. El error es de medio céntimo por unidad y
   no se acumula: entre dos entradas la media no cambia.
4. **El rendimiento se pone en % y solo en kg y L**, de 1 a 100. En «ud» no tiene sentido: no se gasta 1,25 latas.
5. **El consumo bruto se redondea por unidad vendida**, a la milésima, y después se multiplica: así el coste de la ficha y lo
   que baja en Stock salen de la misma cifra.
6. **Dos costes, cada uno para lo suyo.** La línea de la cuenta guarda el coste del momento de **pedir** (margen); el libro, el
   del momento de **cobrar** (valor del almacén). Pueden diferir en céntimos si entra mercancía entre medias. No se tocan.
7. **Una entrada a 0 € no cambia la última compra**: un regalo no es una compra. Con existencias y media, la baja; si no, el producto se queda con su última compra.
8. **Antes de una entrada se fija el coste de lo que hay, si la media no se sabe y la última compra sí** (añadida tras la
   revisión final). Con existencias (> 0), `EntradaDeMercancia` apunta un `COSTE` con la última compra y después la entrada, en
   la misma transacción, con el mismo autor y jornada y un solo apunte en el Registro, el de la entrada. Hasta la 0.5.1 un coste
   puesto a mano no quedaba en el libro: sin esto, 50 ud contadas a 0 € con 0,45 € a mano y 24 que entran a 0,60 € darían
   0,60 € y no 0,50 €. Vale también para un regalo, y para lo que llegó de regalo sin existencias. El libro ordena por hora e
   id, y los ids son al azar: el `COSTE` va una milésima antes que la entrada y siempre después del último movimiento; si este
   es de esa misma milésima o posterior, la entrada se retrasa lo justo. El aviso y la pregunta usan la misma regla
   (`trasEntrada`).

## Review Focus

1. Recuento de un producto a coste 0 y después una compra con precio: la media es la de la compra, no un promedio con 0 (Task 1).
2. Vender por debajo de 0 y reponer: la media es la de la reposición, sin arrastrar lo vendido en negativo (Task 1).
3. Cambiar solo el nombre de un producto no toca su coste ni apunta nada en el libro (Task 4).
4. Cambiar el coste con un recuento a medias: no debe decir que el producto «se movió después de contarlo» (Task 4).
5. Una venta de algo recién entrado en negativo o sin coste se cobra igual (Task 3).
6. Un año de libro: la lista de Stock, la carta y el cobro no se notan más lentos (Task 2).

---

### Task 1: El coste medio, en el dominio

**Files:**
- Create: `domain/inventario/CosteMedio.kt`; `test/.../domain/inventario/CosteMedioTest.kt`
- Modify: `domain/inventario/Stock.kt` (`TipoMovimientoStock` gana `COSTE`) y los `when` que el compilador señale, con el texto
  provisional «Coste cambiado» en la ficha

**Interfaces:**
- Produces:
  - `data class EstadoCoste(val existencias: Milesimas, val medio: Cents?)`; `medio` nulo = no se sabe. `VACIO = EstadoCoste(0, null)`.
  - `fun EstadoCoste.tras(m: MovimientoStock): EstadoCoste`
  - `fun estadoCoste(partida: EstadoCoste, movimientos: List<MovimientoStock>): EstadoCoste`, del más antiguo al más reciente.
  - `fun costeActual(estado: EstadoCoste, ultimaCompra: Cents): Cents`: `medio` si hay existencias (> 0) y se sabe; si no,
    `ultimaCompra`.

Reglas de `tras`, con `q` = existencias antes, `n` = cantidad, `c` = `costeUnitario` y «sin coste» = nulo o ≤ 0:

| Movimiento | Existencias | Medio |
|---|---|---|
| `COSTE` (cantidad 0) | igual | `c`; sin coste → nulo |
| `ENTRADA`, con `q ≤ 0` o medio nulo | `q + n` | `c`; sin coste → nulo |
| `ENTRADA`, con `q > 0` y medio | `q + n` | `(q × medio + n × c) / (q + n)`, redondeado; aquí 0 € cuenta como 0 y un `c` nulo conserva el medio |
| `INICIAL`, y `RECUENTO` o `CORRECCION` que suman | `q + n` | el que había si `q > 0`; si no, `c` (sin coste → nulo) |
| Cualquier salida (`n < 0`) | `q + n` | `c` si trae coste; si no, el que había |

- [ ] **Step 1: Pruebas que fallan:**
  - 10 ud a 1,00 € y 10 a 2,00 € → 1,50 €; vender 5 no cambia la media; entrar después 5 a 3,00 € → 1,88 € (de 1,875);
  - recuento de 50 ud a 0 € y entrada de 24 a 0,45 € → 0,45 €; sin la entrada, `costeActual` es la última compra;
  - entrada de regalo: 10 ud a 1,00 € y 10 a 0 € → 0,50 €; regalo sin nada antes → nulo;
  - existencias en −5 y entrada de 10 a 1,20 € → 5 ud a 1,20 €; entrada que no llega a positivo → `costeActual` = última compra;
  - `COSTE` fija la media con existencias; la entrada siguiente promedia desde ella;
  - una corrección que suma entra a la media sin cambiarla; una que resta, tampoco la cambia;
  - `estadoCoste` da lo mismo recorriendo todo el libro que partiendo de la última salida con coste (100 libros al azar con
    semilla fija, donde cada salida guarda el `costeActual` del momento);
  - 1.000.000 de kg a 9.999,99 € no desborda.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CosteMedioTest"` → fallan.
- [ ] **Step 3: Implementar.** `existencias × coste` cabe en `Long`; el redondeo, con `Math.floorDiv(2 × a + b, 2 × b)`.
- [ ] **Step 4:** pasan. **Step 5: Commit** «Inventario: coste medio de compra calculado desde el libro».

### Task 2: El coste actual en el repositorio, y su velocidad

**Files:**
- Modify: `application/inventario/Stock.kt` (`StockRepository`, `ProductoConExistencias`), `data/repo/RoomStockRepository.kt`,
  `data/db/StockEntities.kt` (solo consultas), `test/.../application/Fakes.kt`
- Test: `test/.../data/RoomStockRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `suspend fun StockRepository.costeActual(productoId: String): Cents?` (nulo si el producto no existe).
  - `ProductoConExistencias` gana `costeActual: Cents`; `observar()` lo trae.

Punto de partida de la lectura («ancla»): el último movimiento del producto, por `ts` e `id`, que es `COSTE` o salida **con
coste**. Se parte de sus existencias acumuladas y su coste y se aplican solo los posteriores. Sin ancla, desde el principio.

- [ ] **Step 1: Pruebas que fallan**, con Room:
  - `costeActual` coincide con recorrer el libro entero en un libro con entradas, ventas antiguas **sin** coste, mermas y negativos;
  - dos movimientos con la misma hora se ordenan por `id`, como en `movimientos()`;
  - `observar()` da el mismo coste que `costeActual` para cada producto, y se reemite al entrar mercancía;
  - el repositorio falso y el de Room pasan **las mismas** pruebas.
- [ ] **Step 2:** fallan. **Step 3: Implementar** con dos consultas para todos los productos, no una por producto.
- [ ] **Step 4: Medir** con 100 productos y 200.000 movimientos: `observar()` completo y `costeActual` de uno, frente a la suma de
  existencias de hoy. Los números van al informe. Si `observar()` pasa del **doble** de lo que tarda hoy, o `costeActual` de 50 ms,
  **parar y devolver BLOCKED**: guardar el coste medio en una columna pediría cambiar el esquema, y eso se decide aparte.
- [ ] **Step 5: Commit** «Inventario: el coste actual de cada producto, desde su última salida».

### Task 3: Cada salida guarda su coste, y todo valora con el coste actual

**Files:**
- Modify: `application/inventario/Escandallos.kt` (`DescontarVenta`, `MermaDeAnulacion`), `Stock.kt` (`CorregirStock`,
  `MermaDeStock`), `Recuentos.kt` (`resumenDe`, `ConfirmarRecuento`), `CosteCalculado.kt`, `gestion/ExportarCarta.kt`,
  `ui/core/gestion/StockViewModel.kt` (valor de cada fila y del almacén), `CartaGestionViewModel.kt` (`costeStock`)
- Test: `EscandallosCasosTest`, `StockCasosTest`, `MermasCasosTest`, `RecuentosCasosTest`, `CatalogoConCostesTest`,
  `ExportarCartaTest`, `StockViewModelTest`, `CartaGestionViewModelTest`, y la prueba de cobro que ya exista

**Interfaces:**
- Consumes: `StockRepository.costeActual`, `ProductoConExistencias.costeActual`.
- Produces: `VENTA`, `MERMA`, `RECUENTO` y `CORRECCION` llevan siempre `costeUnitario` = coste actual **antes** del movimiento.

- [ ] **Step 1: Pruebas que fallan**, con un producto de 10 ud a 1,00 € y 10 a 2,00 € (media 1,50 €, última compra 2,00 €):
  - la venta, la merma a mano, la de anulación, la corrección y el recuento guardan 1,50 €;
  - vender lo que está a 0 o en negativo guarda 2,00 €; un producto sin coste guarda 0 y **se cobra igual**;
  - la línea que se pide lleva en su coste 1,50 € por unidad; la ficha de la carta y su margen, también;
  - el valor del almacén es existencias × 1,50 €; el del recuento y el de las mermas, con el mismo coste;
  - una venta normal **no** reemite la carta a las comanderas; una entrada que cambia la media, sí;
  - el CSV de la carta lleva el coste actual en «Coste por unidad».
- [ ] **Step 2–4.** Al acabar, `git grep "\.coste\b"` solo deja lecturas de la última compra que lo sean de verdad (alta, entrada,
  cambio de datos, importación); la lista razonada va al informe.
- [ ] **Step 5: Commit** «Inventario: cada salida guarda su coste y todo se valora al coste medio».

### Task 4: Ver el coste medio y corregirlo

**Files:**
- Modify: `application/inventario/Stock.kt` (`CambiarProductoStock`), `ImportarGeneros.kt`, `data/db/StockEntities.kt` (`lastTsOf`),
  `ui/core/gestion/StockViewModel.kt`, `StockPantalla.kt`, `StockDialogos.kt`, `RegistroViewModel.kt`
- Test: `StockCasosTest`, `RecuentosCasosTest`, `StockViewModelTest`, `StockPantallaTest`, `RegistroViewModelTest`

**Interfaces:**
- `CambiarProductoStock.invoke(…, coste: Cents?, …)`: **`null` = no se toca**. Con un valor: es la nueva última compra y, si hay
  existencias, apunta además un `COSTE` de cantidad 0 con ese valor.

- [ ] **Step 1: Pruebas que fallan:**
  - la lista enseña el coste actual; la ficha, «Coste medio: 1,50 €/ud · Última compra: 2,00 €/ud», o solo «Coste: 2,00 €/ud» si
    coinciden, y «Sin coste» si es 0;
  - «Cambiar datos» trae el coste actual; guardar sin tocarlo manda `null`, y ni el libro ni la última compra cambian;
  - cambiarlo a 0,45 € con existencias fija la media, deja «Coste cambiado» en el libro (sin cantidad, con «0,45 €/ud») y el antes y
    el después en el Registro; sin existencias, solo cambia la última compra;
  - ponerlo a 0 € deja el producto «Sin coste»;
  - con un recuento abierto, un `COSTE` **no** cuenta como movimiento posterior al conteo;
  - al apuntar una entrada, el diálogo dice cómo queda: «El coste medio pasará de 1,00 € a 1,50 €/ud»;
  - reimportar géneros no cambia costes ni apunta nada.
- [ ] **Step 2–4.** **Step 5: Commit** «Stock: el coste medio a la vista, y cambiarlo a mano lo corrige».

### Task 5: Rendimiento en la referencia

**Files:**
- Modify: `domain/inventario/Escandallo.kt`, `data/repo/RoomEscandallosRepository.kt`, `application/inventario/Escandallos.kt`
  (Registro), `gestion/ExportarCarta.kt`, `CartaGestionViewModel.kt`, `CartaGestionPantalla.kt`, `RegistroViewModel.kt`
- Test: las de cada uno y `RepositoriosGestionTest`

**Interfaces:**
- Produces:
  - `LineaEscandallo` gana `rendimientoMilli: Int = 1000` y `val bruta: Milesimas` (`cantidad × 1000 / rendimientoMilli`,
    redondeada a la milésima). `costeEscandallo`, `consumoDeVenta` y `consumoDeAnulacion` usan `bruta`.
  - `ErrorEscandallo.RendimientoNoValido`: fuera de 10..1000, o distinto de 1000 en «ud». Mensaje: «El rendimiento de «X» tiene
    que estar entre 1 y 100 %.»
  - En el Registro, `id=250@800`; sin `@` si es 1000, así que lo ya guardado se sigue leyendo.

- [ ] **Step 1: Pruebas que fallan:**
  - 0,25 kg al 80 % gastan 0,313 kg por unidad y 0,626 kg por dos; el coste sale de esos 0,313 kg;
  - guardar y releer conserva el rendimiento; las referencias de hoy se leen al 100 %;
  - cambiar solo el rendimiento es un cambio: se guarda y queda en el Registro con el antes y el después;
  - en la ventana, en kg y L sale «Rendimiento %» con 100 puesto, y no sale en ud; con menos de 100 dice «Gasta 0,313 kg»; fuera de
    1 a 100, el error en su fila y no cierra;
  - el resumen de la ficha: «Patata 0,25 kg (80 %)»; sin paréntesis si es 100;
  - el CSV añade **al final** «Rendimiento»; el resto de columnas no se mueve;
  - una anulación de algo ya preparado gasta la misma cantidad bruta que la venta.
- [ ] **Step 2–4.** Con letra grande la fila no puede quedar aplastada: el rendimiento va en su propia línea.
- [ ] **Step 5: Commit** «Carta: rendimiento de lo que se limpia o se pela».

### Task 6: Márgenes de toda la carta

Pedida por el titular el 2026-12-22, al revisar este plan.

**Files:**
- Create: `domain/inventario/Margenes.kt`, `ui/core/gestion/MargenesDialogo.kt`
- Modify: `CartaGestionViewModel.kt`, `CartaGestionPantalla.kt` (opción en «Más»)
- Test: `test/.../domain/inventario/MargenesTest.kt`, `CartaGestionViewModelTest.kt`, `CartaGestionPantallaTest.kt`

**Interfaces:**
- Consumes: `margen()`, `costeEscandallo()`, `sinCoste()` y el coste actual (Tasks 3 y 5); los productos vigentes de la 1b.
- Produces: `data class FilaMargen(val productoId: String, val producto: String, val formato: String, val precio: Cents, val coste: Cents?, val margen: Margen?, val costeAMano: Boolean, val falta: List<String>)`
  y `fun filasDeMargen(...)`: primero las que tienen margen, de menor a mayor porcentaje (a igualdad, de menor a mayor importe y luego por nombre); después las
  que no, por nombre. Sale de lo **guardado**, no de la ficha abierta.

- [ ] **Step 1: Pruebas que fallan:**
  - una fila por formato activo de cada producto activo; nada de baja;
  - 2,20 € al 10 % con coste 0,45 € → 1,55 € y 78 %, la misma cifra que la ficha; un coste mayor que el precio, en negativo y la
    primera;
  - con un componente sin coste no hay margen: «Falta el coste de Pan»; sin referencia ni coste a mano, «Sin referencia»;
  - sin referencia y con coste a mano, su margen con la marca «coste a mano»;
  - **«Más › Márgenes»** abre la lista con Producto y formato, Precio, Coste y Margen («1,55 € · 78 %»), y un buscador; lo negativo,
    en rojo; lo que no tiene margen, detrás, bajo la cabecera «Sin margen todavía»;
  - tocar una fila abre su ficha y al cerrarla se vuelve a la lista, con las cifras nuevas si se ha guardado;
  - la lista y «Sin referencia (n)» no se abren a la vez.
- [ ] **Step 2–4.** Con letra grande, los importes no se parten: si no caben, van debajo del nombre.
- [ ] **Step 5: Commit** «Carta: márgenes de todos los productos, de menor a mayor».

### Task 7: Versión, manuales y comprobaciones

**Files:** `app/build.gradle.kts` (0.6.0), `docs/versiones.md`, `runbook.md`, `funciones.md`, `modelo-datos.md`, `planificacion.md`,
y una nota con fecha en §5.4 de la especificación con las decisiones 1 y 2.

- [ ] **Step 1:** runbook: qué es el coste medio con un ejemplo de refrescos, orden recomendado (recuento, costes, referencias), cómo
  se corrige una entrada mal escrita, y el rendimiento con el ejemplo de la patata. Avisar de que una copia hecha con la 0.6.0
  **no se debe importar en una versión anterior**: no conoce los apuntes «Coste cambiado».
- [ ] **Step 2:** enlaces y pruebas de Python en verde.
- [ ] **Step 3:** suites completas de debug y release, con 0 fallos en los XML.
- [ ] **Step 4:** capturas a 1280 dp con letra normal y grande: lista y ficha de Stock, entrada, cambiar datos, referencia y márgenes.
- [ ] **Step 5:** importar una copia de la 0.5.1 en la 0.6.0, en el emulador: mismos valores de existencias, y costes iguales a los de
  antes en los productos con un solo precio de compra.
- [ ] **Step 6: Commit** «Versión 0.6.0: coste real (fase 2)» y PR en borrador contra `main`.

---

## En el bar, después de instalar

1. Un refresco con existencias: apuntar una entrada a otro precio y ver la media en su ficha y en el margen de la carta.
2. «Más › Márgenes»: que las cifras cuadren con la ficha de un par de productos.
3. Venderlo: el libro enseña la venta con su coste. Los cobros de prueba, con el titular.
4. Una patata o una verdura con rendimiento: comprobar lo que baja al venderla.

## Fuera de esta fase

- Márgenes por periodo o por ventas: la lista de márgenes es la de la carta de ahora.
- Producir elaboraciones propias (fase 3); desglose del consumo por línea y cuadre (fase 4).
- Comprar por cajas y convertir a unidades; IVA y descuentos de las facturas de proveedores (fase de compras).
- Recalcular ventas y mermas anteriores a esta versión.
