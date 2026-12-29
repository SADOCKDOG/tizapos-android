# Carta e inventario, fase 3: elaboraciones propias — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que una salsa, un fondo o un guiso hecho en casa tenga existencias y coste propios: al hacerlo baja lo que lleva, y
al vender lo que lo usa baja la salsa, nunca las dos cosas.

**Architecture:** Un lote es un grupo de movimientos `PRODUCCION` en una transacción: uno positivo sobre lo elaborado, con el
coste que sale de lo gastado, y uno negativo por cada producto gastado, con su coste del momento. Lo que llevó el lote queda en
`stock_movement_details`, tabla que ya existe y está vacía, colgado del movimiento positivo. De ahí sale la receta: **la del
último lote**. **Sin cambio de esquema**: la base sigue en la 18.

**Tech Stack:** Kotlin, Room + SQLCipher, Hilt, Jetpack Compose (M3), JUnit + Robolectric (sdk 34).

**Spec:** `docs/superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md` (v3), §5.2, §5.3,
§5.4 y §14.1.

## Global Constraints

- Base en la **versión 18**: ni migración ni cambios en `@Entity`, ni índices nuevos (Room los compara al abrir).
- El libro y sus detalles solo se insertan: nada se edita ni se borra.
- **Nada de esto puede impedir cobrar ni anular.** Elaborar tampoco se bloquea por falta de existencias: pueden quedar en negativo.
- Cantidades en `Milesimas`, dinero en `Cents`, enteros siempre; nunca `Double`. Se redondea una vez, la mitad hacia arriba.
- Textos visibles: «elaboración», «elaborar», «lote», «producto de inventario», «referencia a inventario», «coste medio».
  Nunca «producción», «PMP», «escandallo», «plato» ni «ingrediente».
- **Solo el encargado**, y todo en el Registro. Español con tildes; ficheros con LF; sin datos reales del bar en git.
- Nunca dos Gradle a la vez. Versión **0.7.0**, `versionCode` 15.

## Decisiones de este plan

1. **La receta es la del último lote.** La primera vez se escribe lo que lleva; las siguientes sale ya puesto y se cambia lo que
   haga falta. No hay ficha aparte que mantener ni tabla nueva. Precisa §5.3 y §14.1, que hablaban de una «ficha de producción».
2. **Se escribe lo que sale del almacén**, sin rendimiento: si se pelan 2 kg de patata para la receta, son 2 kg.
3. **El coste del lote es lo gastado entre lo que ha salido.** Ejemplo: 1 L de aceite a 4,00 €, 0,1 kg de ajo a 5,00 €/kg y 6
   huevos a 0,20 € son 5,70 €; si salen 1,2 kg, 4,75 €/kg.
4. **Si a algo le falta el coste, el del lote no se sabe** y se apunta como 0: un coste a medias sería más bajo que el real. Se
   avisa diciendo cuál falta. Lo que no cuesta, como el agua, no se pone.
5. **Un lote hace media como una compra** si su coste se sabe, y pasa a ser también «el de la última compra», que en estos
   productos se llama **«Último lote»**. Con coste 0 no baja la media: aquí 0 nunca es un regalo.
6. **Un coste que redondea a 0 se guarda como 1 céntimo**, porque 0 significa «no se sabe».
7. **«Elaborar» sale solo en los productos de tipo «Elaboración propia».** El tipo se pone en «Cambiar datos», como ahora. Siguen
   admitiendo entradas, por si un día se compra hecho.
8. **Un producto no puede llevarse a sí mismo**, ni repetirse. Una elaboración sí puede llevar otra.
9. **Se puede deshacer el último lote** si lo elaborado no se ha movido después. Vuelve todo a su sitio y el coste medio queda
   como estaba. *Es un añadido a la especificación*: sin él, escribir 4 kg por 0,4 obligaría a corregir cada producto a mano.
   Si ya se ha movido, se usa «Corrección».
10. **Dar de baja no se bloquea** por haber estado en un lote (§7.1 lo pedía). La receta no es una configuración viva: al
    repetir, lo que esté de baja no se carga y se dice.

## Review Focus

1. Un producto de baja que estaba en el último lote: se avisa y el resto se carga (Task 2 y 4).
2. Elaborar en «ud» con «Ajustar cantidades» que da decimales: no se guardan medias unidades (Task 1).
3. Lote de coste tan bajo que por unidad redondea a 0 (Task 1).
4. Deshacer el primer lote de un producto, sin media anterior (Task 3).
5. Tocar «Guardar» dos veces: un solo lote (Task 4).

## File Structure

| Fichero | Qué hace |
|---|---|
| `domain/inventario/Elaboracion.kt` (nuevo) | Coste del lote, ajuste de cantidades y validación. Sin Android |
| `domain/inventario/Stock.kt`, `CosteMedio.kt` | Tipo `PRODUCCION` y cómo afecta a la media |
| `application/inventario/Elaboraciones.kt` (nuevo) | `Elaborar`, `ConsultarElaboracion`, `DeshacerLote` |
| `application/inventario/Stock.kt`, `data/repo/RoomStockRepository.kt`, `data/db/StockEntities.kt` | Puerto, repositorio y DAO de los detalles |
| `ui/core/gestion/ElaborarDialogo.kt` (nuevo), `StockViewModel.kt`, `StockDialogos.kt` | Ventana de elaborar y ficha |
| `ui/core/gestion/RegistroViewModel.kt`, `ResumenRegistro.kt` | Textos del Registro |

---

### Task 1: Coste y reglas de un lote

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/inventario/Elaboracion.kt`
- Modify: `domain/inventario/Stock.kt` (enumerado), `domain/inventario/CosteMedio.kt` (`tras`)
- Test: `app/src/test/java/es/laterraza/tpv/domain/inventario/ElaboracionTest.kt`, `CosteMedioTest.kt`

**Interfaces — Produces:**
- `TipoMovimientoStock.PRODUCCION`
- `data class Gasto(val productoId: String, val cantidad: Milesimas)`
- `fun costeLote(gastos: List<Gasto>, costeDe: (String) -> Cents, salen: Milesimas): Cents`
- `fun ajustar(gastos: List<Gasto>, antes: Milesimas, ahora: Milesimas, unidadDe: (String) -> UnidadStock): List<Gasto>`
- `enum class ErrorElaboracion(val mensaje: String)`: `SIN_GASTOS`, `CANTIDAD`, `REPETIDO`, `A_SI_MISMO`
- `fun erroresElaboracion(elaboradoId: String, salen: Milesimas, gastos: List<Gasto>): List<ErrorElaboracion>`

- [ ] **Step 1: Pruebas que fallan**

```kotlin
private val aceite = Gasto("aceite", Milesimas(1_000)); private val ajo = Gasto("ajo", Milesimas(100)); private val huevo = Gasto("huevo", Milesimas(6_000))
private val costes = mapOf("aceite" to Cents(400), "ajo" to Cents(500), "huevo" to Cents(20))

@Test fun `el coste del lote es lo gastado entre lo que sale`() =
    assertEquals(Cents(475), costeLote(listOf(aceite, ajo, huevo), costes::getValue, Milesimas(1_200)))

@Test fun `si a algo le falta el coste el del lote no se sabe`() =
    assertEquals(Cents.ZERO, costeLote(listOf(aceite, ajo), { if (it == "ajo") Cents.ZERO else Cents(400) }, Milesimas(1_000)))

@Test fun `un coste que redondea a cero se queda en un céntimo`() =
    assertEquals(Cents(1), costeLote(listOf(Gasto("ajo", Milesimas(1))), { Cents(500) }, Milesimas(100_000)))

@Test fun `ajustar al doble dobla lo gastado y en unidades redondea a enteras`() {
    val r = ajustar(listOf(aceite, Gasto("huevo", Milesimas(3_000))), Milesimas(1_000), Milesimas(1_500)) { if (it == "huevo") UnidadStock.UD else UnidadStock.L }
    assertEquals(listOf(Milesimas(1_500), Milesimas(5_000)), r.map { it.cantidad }) // 4,5 huevos → 5
}

@Test fun `ajustar nunca deja nada a cero`() =
    assertEquals(Milesimas(1_000), ajustar(listOf(Gasto("huevo", Milesimas(1_000))), Milesimas(10_000), Milesimas(1_000)) { UnidadStock.UD }.single().cantidad)

@Test fun `no se lleva a sí mismo ni repite ni va vacío`() {
    assertEquals(listOf(ErrorElaboracion.SIN_GASTOS), erroresElaboracion("alioli", Milesimas(1_000), emptyList()))
    assertEquals(listOf(ErrorElaboracion.A_SI_MISMO), erroresElaboracion("alioli", Milesimas(1_000), listOf(Gasto("alioli", Milesimas(1)))))
    assertEquals(listOf(ErrorElaboracion.REPETIDO), erroresElaboracion("alioli", Milesimas(1_000), listOf(ajo, ajo)))
    assertEquals(listOf(ErrorElaboracion.CANTIDAD), erroresElaboracion("alioli", Milesimas.CERO, listOf(ajo)))
}
```

En `CosteMedioTest`:

```kotlin
@Test fun `un lote con coste hace media como una entrada`() =
    assertEquals(Cents(450), EstadoCoste(Milesimas(1_000), Cents(400)).tras(TipoMovimientoStock.PRODUCCION, Milesimas(1_000), Cents(500)).medio)

@Test fun `un lote sin coste no baja la media`() =
    assertEquals(Cents(400), EstadoCoste(Milesimas(1_000), Cents(400)).tras(TipoMovimientoStock.PRODUCCION, Milesimas(1_000), Cents.ZERO).medio)

@Test fun `lo gastado en un lote deja la media como estaba`() =
    assertEquals(Cents(400), EstadoCoste(Milesimas(1_000), Cents(400)).tras(TipoMovimientoStock.PRODUCCION, Milesimas(-300), Cents(400)).medio)
```

- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests '*ElaboracionTest' --tests '*CosteMedioTest'` → no compila: falta `Elaboracion.kt`.
- [ ] **Step 3: Implementar.** `costeLote`: con algún coste ≤ 0 o `salen` ≤ 0, `Cents.ZERO`; si no, `S = Σ cantidad × coste` y
  `floorDiv(2·S + salen, 2·salen)`, mínimo 1. `ajustar`: regla de tres a la milésima, mitad hacia arriba; en unidades sin
  decimales, al entero más cercano (mitad hacia arriba) y mínimo 1. En `tras`, un `PRODUCCION` positivo con coste > 0 entra en la
  rama que promedia y en la de «sin media»; con coste 0 o null, como un recuento. Mensajes: «Añade lo que lleva.», «Escribe
  cuánto ha salido.», «Ese producto ya está.», «Un producto no puede llevarse a sí mismo.» Una cantidad gastada ≤ 0 es `CANTIDAD`.
- [ ] **Step 4:** Las mismas pruebas pasan, y `'*domain.inventario*'` entero. Los `when` sobre el enumerado que no compilen
  (`StockViewModel`) toman aquí «Elaboración», sin más.
- [ ] **Step 5: Commit** «Elaboraciones: coste del lote y reglas».

### Task 2: Apuntar un lote y recordar lo que llevó

**Files:**
- Create: `application/inventario/Elaboraciones.kt`
- Modify: `application/inventario/Stock.kt` (puerto), `data/repo/RoomStockRepository.kt`, `data/db/StockEntities.kt` (DAO),
  `application/Puertos.kt` (`TipoEvento`), el repositorio de stock en memoria de `app/src/test/.../application/Fakes.kt` o donde esté
- Test: `application/inventario/ElaboracionesCasosTest.kt`, `data/RoomStockRepositoryTest.kt`, `data/SinBorradosTest.kt`

**Interfaces:**
- Consumes: `Gasto`, `costeLote`, `erroresElaboracion` (Task 1); `costeParaApuntar`, `costePorFijar`, `ultimaCompraTras`.
- Produces:
  - `data class DetalleMovimiento(val id: String, val movimientoId: String, val productoId: String, val cantidad: Milesimas, val costeUnitario: Cents?)`
  - En `StockRepository`: `suspend fun insertarDetalles(detalles: List<DetalleMovimiento>)`,
    `suspend fun detalles(movimientoIds: Collection<String>): Map<String, List<DetalleMovimiento>>`,
    `suspend fun ultimoLote(productoId: String): MovimientoStock?` (el último `PRODUCCION` con cantidad > 0 **y con detalles**)
  - `class Elaborar`: `suspend operator fun invoke(productoId: String, salen: Milesimas, gastos: List<Gasto>, nota: String?): String` (id del movimiento positivo)
  - `data class LoteAnterior(val salen: Milesimas, val gastos: List<Gasto>, val deBaja: List<String>)` (nombres de los de baja)
  - `class ConsultarElaboracion`: `suspend fun ultimo(productoId: String): LoteAnterior?`
  - `TipoEvento.STOCK_ELABORACION`

- [ ] **Step 1: Pruebas que fallan** (con el `Escenario` de siempre: aceite 5 L a 4,00 €, ajo 1 kg a 5,00 €/kg, huevo 30 ud a
  0,20 €, alioli de tipo elaboración propia, en kg)

```kotlin
@Test fun `un lote baja lo gastado, sube lo elaborado y le pone su coste`() = runTest {
    elaborar(alioli, Milesimas(1_200), listOf(Gasto(aceite, Milesimas(1_000)), Gasto(ajo, Milesimas(100)), Gasto(huevo, Milesimas(6_000))), null)
    assertEquals(Milesimas(1_200), e.stock.existencias(alioli)); assertEquals(Cents(475), e.stock.costeActual(alioli))
    assertEquals(Milesimas(4_000), e.stock.existencias(aceite)); assertEquals(Milesimas(24_000), e.stock.existencias(huevo))
    assertEquals(Cents(475), e.stock.producto(alioli)!!.coste)
}
@Test fun `vender lo que lleva la salsa baja la salsa y no lo que llevaba`()      // referencia 0,05 kg de alioli; vender 1: alioli 1.150, aceite sigue en 4.000
@Test fun `sin existencias se elabora igual y quedan en negativo`()
@Test fun `si a algo le falta el coste el lote se apunta sin coste y no baja la media`()
@Test fun `solo el encargado, solo elaboración propia y solo productos activos`()   // SinPermiso; TransicionInvalida «… no es una elaboración propia»; TransicionInvalida de baja
@Test fun `con un error no queda ningún movimiento ni apunte en el Registro`()
@Test fun `el último lote se recuerda, y lo que está de baja se dice y no se carga`()
@Test fun `el Registro guarda lo que salió, su coste y lo gastado`()
```

  Cada una con sus aserciones sobre existencias, coste y eventos, como la primera. En `RoomStockRepositoryTest`: los detalles
  vuelven con su movimiento; `ultimoLote` no cuenta un `PRODUCCION` sin detalles; `costeActual` tras un lote coincide con
  `estadoCoste` del libro entero. En `SinBorradosTest`, `stock_movement_details` es libro: ninguna consulta la borra ni edita.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests '*ElaboracionesCasosTest'` → no compila.
- [ ] **Step 3: Implementar.** En una transacción: comprobar; leer el coste de cada gasto **antes** de insertar nada; fijar el
  coste de lo que hay si hace falta, igual que `EntradaDeMercancia` (sacar esa parte a una función `internal` común, con su regla
  de las milésimas de hora); un `PRODUCCION` negativo por gasto, con su coste y el nombre de lo elaborado en `nota`; el positivo,
  con `costeLote` y la nota escrita; un detalle por gasto, con cantidad negativa, colgado del positivo; `cost_cents` del
  elaborado con `ultimaCompraTras`; y **un** evento `STOCK_ELABORACION` con `movimientoId`, `cantidad`, `unidad`, `coste`,
  `gastos` (formato de `datosEscandallo`) y `nota`. Errores con campos `salen`, `gastos` y `gasto-<id>`. En «ud», enteros.
- [ ] **Step 4:** Pasan las nuevas y `'*Stock*' '*Escandall*' '*SinBorrados*'`.
- [ ] **Step 5: Commit** «Elaboraciones: apuntar un lote y recordar lo que llevó».

### Task 3: Deshacer el último lote

**Files:**
- Modify: `application/inventario/Elaboraciones.kt`, `application/Puertos.kt`
- Test: `application/inventario/ElaboracionesCasosTest.kt`

**Interfaces — Produces:**
- `ConsultarElaboracion.sePuedeDeshacer(productoId: String): Boolean`: el último movimiento del producto que no es `COSTE` es un
  `PRODUCCION` positivo con detalles.
- `class DeshacerLote`: `suspend operator fun invoke(productoId: String)`; `TipoEvento.STOCK_ELABORACION_DESHECHA`

- [ ] **Step 1: Pruebas que fallan**

```kotlin
@Test fun `deshacer devuelve lo gastado y deja el coste medio como estaba`()   // 1 kg a 4,75 €, segundo lote a 9,00 €; deshacer: 1 kg, 4,75 €, y aceite, ajo y huevos como antes
@Test fun `deshacer el primer lote deja el producto a cero y sin existencias`()
@Test fun `si la salsa ya se ha vendido o contado no se puede deshacer`()      // TransicionInvalida; no cambia nada
@Test fun `que se haya movido lo gastado no impide deshacer`()
@Test fun `no se deshace dos veces el mismo lote`()
@Test fun `tras deshacer, el lote deshecho sigue saliendo para repetirlo corregido`()
```

- [ ] **Step 2:** Fallan por no existir `DeshacerLote`.
- [ ] **Step 3: Implementar.** Movimientos `PRODUCCION` contrarios: el del elaborado en negativo, con **la media que había antes
  del lote** como coste (una salida deja como media el coste que guarda, así que la restaura); se saca con `estadoCoste` sobre
  su libro sin ese último lote. Si no se sabía, 0. Cada gasto vuelve en positivo con el coste con el que salió. `cost_cents`
  vuelve al del último movimiento anterior que lo fijó (lote, entrada o `COSTE` con coste > 0); si no hay, se queda. El movimiento
  contrario lleva sus detalles, en positivo. Un evento en el Registro.
- [ ] **Step 4:** Pasan, y todas las de la Task 2.
- [ ] **Step 5: Commit** «Elaboraciones: deshacer el último lote».

### Task 4: «Elaborar» en la ficha del producto

**Files:**
- Create: `ui/core/gestion/ElaborarDialogo.kt`
- Modify: `StockViewModel.kt`, `StockDialogos.kt` (`FichaDialogo`), `CartaGestionPantalla.kt` (`SelectorProductoInventario` pasa a
  `internal` y sin depender de su ViewModel, si hace falta), `GestionViewModel.kt` (`CasosGestion`)
- Test: `ui/core/gestion/ElaborarPantallaTest.kt`, `StockViewModelTest.kt`

**Interfaces — Produces:**
- `data class ElaborarStockDialogo(val salen: String, val lineas: List<LineaElaborar>, val nota: String, val anterior: LoteAnterior?, val eligiendo: Boolean, val errores: List<ErrorCampo>, val guardando: Boolean)`
- `data class LineaElaborar(val productoId: String, val nombre: String, val unidad: UnidadStock, val cantidad: String)`

- [ ] **Step 1: Pruebas que fallan**, una por cada punto:
  - «Elaborar» sale en una elaboración propia, el primero de los botones, y no sale en los otros tipos.
  - Con un lote anterior, la ventana se abre con sus cantidades; sin él, vacía y con «Añade lo que lleva».
  - Al cambiar «Cantidad que ha salido» con un lote anterior sale **«Ajustar cantidades»**; al tocarlo, cambian en proporción.
  - Debajo: «Coste del lote: 5,70 € · 4,75 €/kg», o «Coste sin completar: falta el de Ajo».
  - Lo que vaya a quedar en negativo se dice: «Quedará en negativo: Aceite (-0,4 L)». Se puede guardar igual.
  - Lo de baja: «Ya no está en el inventario: Mostaza».
  - Dos toques en «Guardar» apuntan un solo lote.
  - El selector no ofrece el propio producto ni los ya puestos.
  - En la ficha, «Último lote» en lugar de «Última compra», y «Deshacer el último lote» solo cuando se puede, con su pregunta:
    «¿Deshacer el último lote? Se quitan 1,2 kg de Alioli y vuelve al inventario lo que se gastó.»
  - En el libro de la salsa: «Elaboración · +1,2 kg · 4,75 €/kg» y debajo «Con: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud». En el del
    aceite: «Elaboración · -1 L · 4,00 €/L» y debajo «Alioli».
- [ ] **Step 2:** Fallan por no existir la ventana.
- [ ] **Step 3: Implementar**, siguiendo `EntradaDialogo` para el estado, los errores y el guardado, y
  `EscandalloDialogo` para las líneas. Todo diálogo lleva `dialogoDeTablet()`.
- [ ] **Step 4:** Pasan, y `'*StockPantallaTest' '*StockViewModelTest' '*CartaGestion*'`. Capturas a 1280 × 690 dp con letra 1 y 1,5.
- [ ] **Step 5: Commit** «Stock: elaborar un lote desde la ficha».

### Task 5: Registro y avisos

**Files:** Modify `ui/core/gestion/RegistroViewModel.kt`, `ResumenRegistro.kt`, `ui/core/avisos/AvisosStock.kt`; Test
`RegistroViewModelTest.kt`, `AvisosStockPantallaTest.kt`

- [ ] **Step 1: Pruebas que fallan:** el Registro dice «Elaboración: Alioli · 1,2 kg · 4,75 €/kg» y «Elaboración deshecha: Alioli ·
  1,2 kg», con los nombres de ahora; un aviso «Sin existencias» o «Bajo mínimo» de una elaboración propia añade «Hay que elaborarlo».
- [ ] **Step 2–4:** Verlas fallar, implementar, verlas pasar con `'*Registro*' '*Avisos*'`.
- [ ] **Step 5: Commit** «Registro y avisos de las elaboraciones».

### Task 6: Documentos, manual y versión 0.7.0

**Files:** `app/build.gradle.kts`, `docs/versiones.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/modelo-datos.md`,
`docs/planificacion.md`, `docs/manual-tecnico.md`, `docs/manuales/encargado.md` con sus capturas y PDF, la especificación (nota de cómo quedó)

- [ ] **Step 1:** `versionCode` 15, `versionName` "0.7.0", nota de versión y fila del runbook.
- [ ] **Step 2:** En el manual del encargado, apartado **Elaboraciones** en «Stock»: poner el tipo, el primer lote, repetir, ajustar y
  deshacer; y **qué hacer con lo que ya tiene referencia**: si un producto de la carta llevaba aceite, ajo y huevo para el
  alioli, cambiarlos por el alioli, o se restarán dos veces. Recomendar **kg o L**: en unidades pequeñas el céntimo redondea mucho.
- [ ] **Step 3:** Avisar de que una copia hecha con la 0.7.0 **no se debe importar en una versión anterior**, que no conoce este movimiento.
- [ ] **Step 4:** Capturas en el emulador con el bar inventado; `python tools/manuales/generar_pdf.py` y `python tools/check_enlaces.py`.
- [ ] **Step 5:** Suites de debug y release en un solo Gradle, 0 fallos. Instalable firmado, actualizado sobre la 0.6.0 en el emulador.
- [ ] **Step 6: Commit** «Elaboraciones: documentos y versión 0.7.0».

## Fuera de esta fase

El desglose por línea de cada venta y el cuadre de ventas con salidas (fase 4), la caducidad de los lotes, y que elabore alguien
que no sea el encargado.
