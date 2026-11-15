# Fase 5, entrega 2: escandallos — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que cada formato de la carta tenga su escandallo, que su coste salga calculado del stock con su margen, y que cada venta descuente existencias al cobrar.

**Architecture:** un dominio puro (`domain/inventario/Escandallo.kt`) calcula coste, margen y el consumo agregado de una venta. Una tabla `recipe_lines` guarda el escandallo de cada formato; `stock_movements` gana `sale_id` y el tipo `VENTA`. Un servicio `DescontarVenta` se llama dentro de la transacción de **cada** forma de cobro. El coste calculado se resuelve al construir la carta, de modo que las líneas nuevas lo fotografían como hasta ahora.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 13 a la 14), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-15-fase5-inventario-2-escandallos-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 13 a la 14 con `MIGRACION_13_14`, que no borra nada; exportar `14.json` y copiar de él el SQL. Sin dependencias nuevas.
- Cantidades en **milésimas enteras** (`Milesimas`) y dinero en `Cents`. Ningún `Double`, `Float` ni `BigDecimal` en dominio, datos ni casos de uso nuevos.
- Se descuenta **al cobrar**, en la **misma transacción** que la venta, con **cualquier forma de cobro** (efectivo, tarjeta manual, a cuenta). Un movimiento `VENTA` por producto de stock y venta, en negativo, con `sale_id`.
- Descuentan todas las líneas no anuladas, **también las invitaciones**. Saldar un fiado no descuenta.
- **Una venta nunca falla por el stock**: existencias negativas permitidas; producto de stock de baja → el movimiento se apunta igual.
- Con escandallo, el coste del formato es calculado (Σ cantidad × coste actual / 1000, redondeado al céntimo con la mitad hacia arriba) y el coste manual no se usa; sin escandallo, coste manual y no descuenta.
- El escandallo vigente es el del momento de cobrar. Lo ya pedido conserva su foto de coste.
- Escandallo: solo productos de stock activos, cantidad > 0 con las reglas de `leerCantidad`, sin repetir producto. Solo el encargado lo cambia, con antes y después en el Registro.
- Un producto de stock usado en algún escandallo no se puede dar de baja: «Quítalo antes de: …».
- Libro de la ficha de stock: 50 movimientos más recientes y **Ver más**.
- Las comanderas no cambian.
- Sin IP real, MAC, SSID, número de serie, huella, PIN ni datos del titular en código, documentos, commits o PR.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. Si falla solo una prueba ya conocida como intermitente, relanzar una vez y decirlo.
- Commits con el pie exacto `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Review Focus

1. **Venta con varias líneas del mismo ingrediente** (dos cañas y una jarra de la misma cerveza, una de ellas invitación) → un solo movimiento con la suma exacta. (Task 1 y Task 3)
2. **Venta que falla después de descontar** (por ejemplo, la cuenta cambió de versión) → no queda ningún movimiento `VENTA`. (Task 3)
3. **Formato con escandallo cuyo ingrediente cambia de coste** → las líneas nuevas fotografían el coste nuevo; las ya pedidas, no. (Task 2)
4. **Coste calculado con cantidades fraccionarias** (0,015 kg × 12,40 €/kg) → redondeo al céntimo sin perder dinero. (Task 1)
5. **Cobro «a cuenta»** → también descuenta; **saldar** → no. (Task 3)

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Carta:** `Formato(id, productoId, nombre, precio, coste: Cents?, orden, nombreId)` y `Producto` en `P/domain/carta/Carta.kt:46,57`; tabla `product_formats` (`P/data/db/CartaEntities.kt:29`); edición en `P/domain/carta/EdicionCarta.kt` (`BorradorFormato(id, nombreId, precio, coste)`), `GestionCartaRepository` (`P/application/Puertos.kt:336`) y `P/ui/core/gestion/CartaGestionPantalla.kt`/`CartaGestionViewModel.kt` (campo «Coste» del formato en la línea ~237).
- **Líneas:** `LineaCuenta` (`P/domain/cuenta/LineaCuenta.kt`) y `LineaVenta` (`P/domain/venta/Venta.kt`) guardan `costeUnitario` como foto al pedir, `esInvitacion` y la anulación.
- **Cobros:** `CobrarEnEfectivo` y `CobrarConTarjetaManual` en `P/application/cuenta/Cobrar.kt:41,106`, que comparten `cerrarConVenta(...)` (:163); `CobrarACuenta` en `P/application/cuenta/Clientes.kt:308`. Las tres cierran la cuenta y crean la venta dentro de su `Transaccion`.
- **Stock (entrega 1):** `P/domain/inventario/Cantidad.kt` y `Stock.kt` (`Milesimas`, `UnidadStock`, `MovimientoStock`, `TipoMovimientoStock { INICIAL, ENTRADA, CORRECCION }`, `valor`, `textoCantidad`, `leerCantidad`); `StockRepository` y casos en `P/application/inventario/Stock.kt` (`BajaProductoStock` en la :221, `ConsultarStock.libro`); entidades en `P/data/db/StockEntities.kt` (el DAO de movimientos debe seguir sin `@Update`/`@Delete`: hay una prueba que lo comprueba leyendo el fichero desde su declaración hasta el final); pantalla `P/ui/core/gestion/StockPantalla.kt`/`StockViewModel.kt`/`StockDialogos.kt`.
- **Migraciones:** `MIGRACION_12_13` en `P/data/db/Migraciones.kt:321`; `PosDatabase.kt:100` (`version = 13`); prueba de la cadena 9 → 13 en `T/data/MigracionTest.kt`.
- **Transacción falsa:** `T/application/Fakes.kt` deshace ventas, cuentas, libro de clientes, trabajos y stock; el falso de escandallos debe participar igual.

## Estructura de ficheros

- `P/domain/inventario/Escandallo.kt` (nuevo): líneas de escandallo, coste, margen, consumo de una venta.
- `P/data/db/StockEntities.kt`: `RecipeLineEntity` y su DAO; `sale_id` en movimientos.
- `P/application/inventario/Escandallos.kt` (nuevo): puerto, `GuardarEscandallo`, `DescontarVenta`, consultas.
- Cobros: `Cobrar.kt` y `Clientes.kt` llaman a `DescontarVenta`.
- Carta: el coste calculado se resuelve donde se construye `Formato` para la sala y Gestión.
- Pantallas: apartado Escandallo en la ficha del formato; «Se usa en» y «Ver más» en Stock.

---

### Task 1: Dominio del escandallo

**Files:**
- Create: `P/domain/inventario/Escandallo.kt`
- Modify: `P/domain/inventario/Stock.kt` (`TipoMovimientoStock.VENTA`; `MovimientoStock.ventaId: String? = null`)
- Test: `T/domain/inventario/EscandalloTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class LineaEscandallo(val productoStockId: String, val cantidad: Milesimas)

/** Σ cantidad × coste / 1000, redondeado al céntimo (mitad hacia arriba); null si el escandallo está vacío. */
fun costeEscandallo(lineas: List<LineaEscandallo>, costeDe: (String) -> Cents?): Cents?

data class Margen(val importe: Cents, val porcentaje: Int)
/** Sobre el precio sin IVA (precio con IVA / (1 + tipo)), redondeado al céntimo; porcentaje entero redondeado. Null si no hay coste. */
fun margen(precioConIva: Cents, iva: VatRate, coste: Cents?): Margen?

data class LineaVendida(val formatoId: String, val cantidad: Int, val anulada: Boolean)
/** Consumo total por producto de stock de una venta: cantidad vendida × cantidad del ingrediente, sumado por producto; las anuladas no cuentan. */
fun consumoDeVenta(lineas: List<LineaVendida>, escandalloDe: (String) -> List<LineaEscandallo>): Map<String, Milesimas>

sealed interface ErrorEscandallo { val mensaje: String }   // CantidadNoValida, ProductoRepetido, ProductoDeBaja
fun erroresEscandallo(lineas: List<LineaEscandallo>, productos: Map<String, ProductoStock>): List<ErrorEscandallo>
```

- [ ] **Step 1: Pruebas.**
  - **`costeEscandallo`:**
    - 200 milésimas (0,2 L) × 300 céntimos por litro = 60 céntimos.
    - 15 milésimas (0,015 kg) × 1240 céntimos por kilo = 18,6 → 19 céntimos.
    - Con varios ingredientes, suma y redondea una sola vez al final. Hay que fijar en la prueba qué pasa con 0,015 kg × 12,40 € más 0,005 kg × 12,40 € = 0,25 €.
    - Un ingrediente sin coste cuenta como 0.
    - Un escandallo vacío da null.
  - **`margen`:** 150 céntimos con IVA del 10 % y coste de 24 céntimos dan 136 sin IVA, margen de 112 y un 82 %. Sin coste da null.
  - **`consumoDeVenta`:**
    - Dos cañas de 0,2 L y una jarra de 0,5 L del mismo barril suman 0,9 L.
    - La invitación cuenta.
    - La línea anulada no cuenta.
    - Un formato sin escandallo no aporta nada.
  - **`erroresEscandallo`:** rechaza una cantidad de 0, un producto repetido, un producto de baja y decimales en «ud».
- [ ] **Step 2:** ejecutar `--tests '*EscandalloTest*'` y ver que falla.
- [ ] **Step 3: Implementar** con aritmética entera. El precio sin IVA se calcula igual que ya lo hace el resto de la app; buscar la función existente en `domain/money` o `domain/venta` y reutilizarla.
- [ ] **Step 4:** pasar la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Escandallos: coste, margen y consumo de una venta».

---

### Task 2: Esquema 14, repositorio y coste calculado en la carta

**Files:**
- Modify: `P/data/db/StockEntities.kt` (`RecipeLineEntity` y su DAO; `sale_id` en `StockMovementEntity`), `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`, el repositorio Room de stock, el módulo Hilt, el sitio donde se construyen los `Formato` de la carta (el implementador lo localiza: `CargaCarta`, el repositorio de la carta o `GestionCartaRepository`), `T/application/Fakes.kt`
- Create: `P/application/inventario/Escandallos.kt` (solo el puerto)
- Test: `T/data/MigracionTest.kt`, `T/data/RoomEscandallosTest.kt`, prueba de la carta con coste calculado

**Interfaces:**
- Consumes: Task 1.
- Produces:

```kotlin
interface EscandallosRepository {
    suspend fun escandallo(formatoId: String): List<LineaEscandallo>
    suspend fun todos(): Map<String, List<LineaEscandallo>>          // por formato
    /** Sustituye el escandallo entero de un formato (borra sus filas y escribe las nuevas). */
    suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>)
    /** Formatos cuyo escandallo incluye el producto de stock. */
    suspend fun formatosQueUsan(productoStockId: String): List<String>
    fun observar(): Flow<Map<String, List<LineaEscandallo>>>
}
// StockRepository gana: suspend fun movimientos(productoId: String, limite: Int, antesDeTs: Long?): List<MovimientoStock>
```

- [ ] **Step 1: Pruebas.**
  - **Migración 13 → 14:** parte de una base 13 con productos de stock y sus movimientos. Al terminar existe `recipe_lines` y `sale_id` vale null en lo anterior, sin pérdida. La cadena llega de 9 a 14, sin duplicarla.
  - **Repositorio de escandallos:** guardar sustituye el escandallo entero, `formatosQueUsan` devuelve los formatos correctos y `observar` reemite al guardar.
  - **Paginación de movimientos:** 120 movimientos se leen en 3 páginas de 50, 50 y 20, sin repetir ninguno ni perder ninguno, con el orden por `ts` desempatado por `id`.
  - **Carta:** un formato con escandallo trae como `coste` el calculado y no el manual. Al cambiar el coste del producto de stock, la siguiente lectura trae el coste nuevo. Un formato sin escandallo conserva su coste manual.
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar.**
  - **`recipe_lines`:** `format_id`, `stock_product_id` y `qty_milli`, con clave primaria (`format_id`, `stock_product_id`) y claves ajenas a `product_formats` y `stock_products`.
  - **`stock_movements`:** `ALTER TABLE` para añadir `sale_id TEXT`, con su índice.
  - **El DAO de `recipe_lines`** puede borrar, porque el escandallo es configuración y no un libro. El de movimientos sigue sin `@Update` ni `@Delete`, y sigue al final de `StockEntities.kt`.
  - **Versión de la base:** `MIGRACION_13_14` y `version = 14`.
- [ ] **Step 4:** pasar la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Escandallos: esquema 14 y coste calculado en la carta».

---

### Task 3: Guardar escandallos y descontar al cobrar

**Files:**
- Modify: `P/application/inventario/Escandallos.kt` (casos), `P/application/inventario/Stock.kt` (`BajaProductoStock` bloqueada si hay escandallos; `ConsultarStock.libro` paginado y `usadoEn`), `P/application/cuenta/Cobrar.kt` (`cerrarConVenta`), `P/application/cuenta/Clientes.kt` (`CobrarACuenta`), `P/application/Puertos.kt` (`TipoEvento.ESCANDALLO_CAMBIADO`), `P/ui/core/gestion/RegistroViewModel.kt` (texto «Escandallo cambiado»)
- Test: `T/application/inventario/EscandallosCasosTest.kt`, `T/application/cuenta/` (las tres formas de cobro), `T/application/inventario/StockCasosTest.kt`

**Interfaces:**
- Consumes: Tasks 1 y 2.
- Produces:

```kotlin
class GuardarEscandallo { suspend operator fun invoke(formatoId: String, lineas: List<LineaEscandallo>) }   // exige encargado; valida; Registro con antes y después
class DescontarVenta { suspend operator fun invoke(venta: Venta, lineas: List<LineaVendida>, ts: Long, jornada: LocalDate, porId: String) }  // llamar DENTRO de la transacción del cobro
class ConsultarEscandallos { suspend fun de(formatoId: String): List<LineaEscandallo>; fun observar(): Flow<Map<String, List<LineaEscandallo>>> }
// ConsultarStock gana: suspend fun libro(productoId: String, limite: Int = 50, antesDeTs: Long? = null): List<MovimientoStock>; suspend fun usadoEn(productoId: String): List<String>  // nombres «Plato · Formato»
```

- [ ] **Step 1: Pruebas.**
  - **Cobros:**
    - Cobrar en efectivo, con tarjeta manual y «a cuenta» apunta un `VENTA` por producto de stock, con `ventaId`, en negativo y con la suma correcta. Probar con dos cañas, una jarra invitada y una línea anulada.
    - Si el cobro falla después de descontar, no queda ningún movimiento, porque la transacción falsa deshace.
    - Saldar un fiado no apunta ningún movimiento.
    - Un ingrediente de baja apunta su movimiento igualmente.
    - Las existencias pueden quedar negativas.
  - **`GuardarEscandallo`:**
    - Solo el encargado.
    - Rechaza los `erroresEscandallo`.
    - Deja el evento `ESCANDALLO_CAMBIADO` con antes y después, legible en el Registro («0,2 L Cerveza barril»).
    - Sin cambios, no escribe.
  - **`BajaProductoStock`:** con el producto en un escandallo, `TransicionInvalida("Quítalo antes de: Caña, Jarra")`, con los nombres de los formatos.
  - **`libro`:** devuelve páginas de 50 en 50.
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar.**
  - Llamar a `DescontarVenta` desde `cerrarConVenta` y desde `CobrarACuenta`, dentro de su `tx.ejecutar`.
  - El escandallo de cada formato se lee al cobrar.
- [ ] **Step 4:** pasar la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Escandallos: guardar y descontar al cobrar».

---

### Task 4: Pantallas

**Files:**
- Modify: `P/ui/core/gestion/CartaGestionPantalla.kt`, `CartaGestionViewModel.kt` (apartado Escandallo en la ficha del formato), `StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt` («Se usa en», «Ver más», texto «Venta · T-…»), `GestionViewModel.kt` (`CasosGestion`)
- Test: pruebas de `CartaGestion*`, `StockPantallaTest`, `StockViewModelTest`

**Interfaces:**
- Consumes: Task 3, y `costeEscandallo`, `margen` y `textoCantidad`.

- [ ] **Step 1: Pruebas.**
  - **Apartado «Escandallo» del formato:**
    - Muestra las filas «producto de stock · cantidad con su unidad» y el botón **Añadir ingrediente**. El selector ofrece solo los productos activos y no repite los ya puestos. Cada fila se puede quitar.
    - Con escandallo, el formato muestra «Coste: X (calculado)» y «Margen: Y · Z %», y el campo de coste manual se oculta. Al vaciar el escandallo vuelve el campo con el coste manual que tenía.
    - Los errores salen en la fila y no se guarda nada.
    - Guardar se desactiva mientras trabaja.
  - **Ficha de stock:**
    - Sección «Se usa en» con «Plato · Formato».
    - El libro carga 50 movimientos y el botón **Ver más** trae los siguientes. El botón desaparece cuando no quedan.
    - Un movimiento de venta se lee «Venta · T-000123 · −0,4 L».
  - **Baja bloqueada:** si el producto está en uso, al darlo de baja sale el mensaje del caso de uso.
  - **Diálogos:** usan `dialogoDeTablet` y `verticalScroll`.
- [ ] **Step 2: Implementar,** siguiendo los patrones de `CartaGestionPantalla` y de `StockPantalla`.
- [ ] **Step 3:** pasar la suite entera y `assembleDebug`.
- [ ] **Step 4: Commit** «Gestión: escandallo del formato, coste calculado y margen».

---

### Task 5: Documentación

**Files:** `docs/modelo-datos.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`.

- [ ] **Step 1:** En `modelo-datos.md`, el esquema 14: `recipe_lines`, `sale_id` y `VENTA`.
- [ ] **Step 2:** En `runbook.md`, todo según lo que hace el código:
  - cómo hacer un escandallo;
  - el coste calculado y el margen;
  - qué descuenta y cuándo, y qué no (anulado, saldar);
  - las existencias negativas;
  - por qué no deja dar de baja un producto en uso;
  - la nota de instalación 13 → 14.
- [ ] **Step 3:** En `funciones.md`, los escandallos. En `planificacion.md`, la entrega 2 de la fase 5 queda en curso.
- [ ] **Step 4: Commit** «Documentación: escandallos».

---

### Task 6: Pruebas en el bar (controlador)

La lleva el controlador con el usuario, siguiendo la tabla del §9.2 de la spec, en la caja de pruebas y con su impresora. **Imprime tickets y abre el cajón**: hay que avisar antes. La caja de pruebas está en el esquema 13 y se instala encima.
