# Fase 5, entrega 1: productos de stock y libro de movimientos — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** tener en Gestión › Stock los productos que el bar compra y gasta, con existencias que son la suma de un libro de movimientos (existencia inicial, entradas de mercancía y correcciones), su coste y el valor del almacén.

**Architecture:** un dominio puro (`domain/inventario/`) con cantidades en milésimas enteras (`Milesimas`), unidades cerradas y el cálculo de existencias y valor a partir de los movimientos. Dos tablas nuevas, `stock_products` y `stock_movements` (solo inserciones), y casos de uso que escriben cada movimiento con su apunte del Registro en una transacción. Una pestaña de Gestión con lista, ficha y diálogos.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 12 a la 13), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-12-fase5-inventario-1-productos-design.md`

**Referencia (no copiar tal cual):** la rama `feat/inventario` tiene una versión anterior de esta entrega (`git show feat/inventario:<ruta>`), con los defectos de `.superpowers/sdd/revision-retroactiva-2026-11-11/inventario-review.md`. Sirve para ver cómo se cableó la pestaña; el modelo de datos es el de esta spec.

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 12 a la 13 con `MIGRACION_12_13`, que no borra nada; exportar `13.json` y copiar de él el SQL. Sin dependencias nuevas.
- Unidades: lista cerrada **ud**, **kg** y **L** (`UD`, `KG`, `L`). Sin gramos ni mililitros.
- Cantidades en **milésimas enteras** (`Long`); costes e importes en `Cents`. Ningún `Double` ni `Float` en dominio, datos ni casos de uso (regla de `domain/money/Cents.kt`).
- Las existencias son la **suma de los movimientos**; no hay columna de existencias. `stock_movements` solo admite inserciones: nada se edita ni se borra.
- Tipos de movimiento de esta entrega: `INICIAL`, `ENTRADA`, `CORRECCION`. Motivos de corrección (lista fija): «Error al apuntar», «Otro» (nota obligatoria).
- La unidad de un producto no se cambia. El coste del producto pasa a ser el de la última entrada.
- Solo el encargado (`exigirEncargado` / sesión de Gestión, como las demás pestañas). Las ventas no descuentan existencias en esta entrega. Las comanderas no cambian.
- Todo va al Registro, en la misma transacción que lo que apunta: alta, cambios (con antes y después), baja, recuperar y cada movimiento.
- Sin IP real, MAC, SSID, número de serie, huella, PIN ni datos del titular en código, documentos, commits o PR.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. `ComanderaViewModelTest > un fallo al cargar los empleados…` es intermitente conocida: si falla solo esa, relanzar una vez.
- Commits con el pie exacto `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Review Focus

1. **Cantidades escritas a mano:** «1,5», «1.5», «0,250», «,5», «1,2345», vacío, negativo y texto → milésimas exactas o un error claro, nunca un redondeo silencioso. (Task 1)
2. **«ud» con decimales** («2,5 ud») → rechazado con su mensaje. (Task 1)
3. **Valor con cantidades fraccionarias y costes pequeños** (0,330 L × 1,05 €/L; 1250 milésimas × 80 céntimos) → redondeo al céntimo sin perder ni inventar dinero; existencias negativas valen 0 en el total. (Task 1)
4. **Alta que falla a medias** (el movimiento inicial no se guarda) → no queda el producto sin su movimiento. (Task 3)
5. **Doble pulsación en Guardar** de una entrada → un solo movimiento. (Task 4)

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Dinero:** `Cents` (`P/domain/money/Cents.kt:23`, `value class Cents(val value: Long)`), con su regla de no usar `Double`.
- **Base:** `P/data/db/PosDatabase.kt:96` (`version = 12`, `addMigrations(...)` en la 151); `P/data/db/Migraciones.kt` (`MIGRACION_11_12` en la 304); esquemas en `app/schemas/.../12.json`. `T/data/MigracionTest.kt` tiene la prueba de la cadena 9 → 12 con empleados, ventas, turno y Z: se amplía hasta la 13.
- **Patrón de casos de Gestión:** `P/application/cuenta/Clientes.kt` (alta, baja, recuperar, renombrar con `exigirEncargado`, `Transaccion`, `nuevoEvento(ids, ts, actor, TipoEvento.X, TipoEntidad.Y, id, datos)`); `TipoEvento` y `TipoEntidad` en `P/application/Puertos.kt:154,241`. La `Transaccion` falsa de `T/application/Fakes.kt` deshace de verdad lo que participa en ella: el falso nuevo debe participar.
- **Jornada:** `JornadaDeNegocio` en `P/application/personal/Empleados.kt:63`.
- **Gestión:** `enum class Pestana` en `P/ui/core/gestion/GestionPantalla.kt:40` y su `when` en la 115; `CasosGestion` en `GestionViewModel.kt:97`; `ClientesPantalla.kt`/`ClientesViewModel.kt` como ejemplo reciente de lista + ficha + diálogos (la lista es observable y no carga hasta abrirse); `RegistroViewModel.kt` (`queEs`, con una prueba que exige texto para cada `TipoEvento`); diálogos con `dialogoDeTablet` y `verticalScroll`.

## Estructura de ficheros

- `P/domain/inventario/Cantidad.kt`: `Milesimas`, `UnidadStock`, leer y escribir cantidades.
- `P/domain/inventario/Stock.kt`: `ProductoStock`, `MovimientoStock`, existencias, valor, validaciones.
- `P/data/db/StockEntities.kt`: entidades y DAO; `P/data/repo/RoomStockRepository.kt`.
- `P/application/inventario/Stock.kt`: puerto y casos de uso.
- `P/ui/core/gestion/StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt`.

---

### Task 1: Dominio del inventario

**Files:**
- Create: `P/domain/inventario/Cantidad.kt`, `P/domain/inventario/Stock.kt`
- Test: `T/domain/inventario/CantidadTest.kt`, `T/domain/inventario/StockTest.kt`

**Interfaces:**
- Produces:

```kotlin
@JvmInline value class Milesimas(val value: Long) : Comparable<Milesimas>   // suma, resta, signo
enum class UnidadStock(val texto: String, val admiteDecimales: Boolean) { UD("ud", false), KG("kg", true), L("L", true) }

/** «1,5», «1.5», «0,250», «,5» → milésimas. Null si no es un número, tiene más de tres decimales, o decimales en UD. */
fun leerCantidad(texto: String, unidad: UnidadStock): Milesimas?
/** «1,250 kg», «3 ud», «-0,5 L»: sin ceros de más a la derecha; coma decimal. */
fun textoCantidad(cantidad: Milesimas, unidad: UnidadStock): String

enum class TipoMovimientoStock { INICIAL, ENTRADA, CORRECCION }
enum class MotivoCorreccionStock(val texto: String, val pideNota: Boolean = false) { ERROR("Error al apuntar"), OTRO("Otro", pideNota = true) }

data class ProductoStock(val id: String, val nombre: String, val unidad: UnidadStock, val coste: Cents, val minimo: Milesimas?, val activo: Boolean, val creadoTs: Long)
data class MovimientoStock(val id: String, val productoId: String, val ts: Long, val jornada: LocalDate, val tipo: TipoMovimientoStock,
    val cantidad: Milesimas, val costeUnitario: Cents?, val motivo: MotivoCorreccionStock?, val nota: String?, val porId: String)

fun existencias(movimientos: List<MovimientoStock>): Milesimas
/** existencias × coste / 1000, redondeado al céntimo (mitad hacia arriba); 0 si las existencias son negativas. */
fun valor(existencias: Milesimas, coste: Cents): Cents
fun bajoMinimos(existencias: Milesimas, minimo: Milesimas?): Boolean          // false sin mínimo; true si existencias < mínimo

const val NOMBRE_STOCK_MAXIMO = 60
sealed interface ErrorStock { val mensaje: String }   // NombreVacio, NombreLargo, NombreRepetido, CantidadNoValida, CosteNegativo, MinimoNegativo, NotaObligatoria, CantidadCero
fun erroresProducto(nombre: String, coste: Cents, inicial: Milesimas, minimo: Milesimas?, activos: List<ProductoStock>, ignorarId: String? = null): List<ErrorStock>
```

- [ ] **Step 1: Pruebas.**
  - **`CantidadTest`:**
    - `leerCantidad` acepta «1,5», «1.5», «0,250», «,5» y «12» en KG y L. Da 1500, 1500, 250, 500 y 12000.
    - Rechaza «1,2345», «», «abc», «-1» y «1,5,2».
    - En UD acepta «3» y rechaza «2,5».
    - `textoCantidad` da «1,25 kg», «3 ud», «0,33 L», «-0,5 L», «0 ud» y «1000 kg» (sin separador de miles).
  - **`StockTest`:**
    - `existencias` suma con signo; la lista vacía da 0.
    - `valor(1250, 80)` = 100; `valor(330, 105)` = 35 (34,65 → 35); `valor(-500, 80)` = 0; `valor(1, 1)` = 0.
    - `bajoMinimos` en sus tres casos.
    - `erroresProducto`: nombre vacío; nombre de más de 60; repetido sin distinguir mayúsculas ni espacios, y solo entre los activos; `ignorarId` excluye el propio; coste, inicial o mínimo negativos.
    - Los textos exactos de `MotivoCorreccionStock` y de `UnidadStock`.
- [ ] **Step 2:** ejecutar `--tests '*inventario*'` y ver que falla por no compilar.
- [ ] **Step 3: Implementar** con aritmética entera (`Long`); `leerCantidad` no pasa por `Double` ni `BigDecimal.toDouble()`.
- [ ] **Step 4:** pasar la prueba, la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Inventario: cantidades en milésimas, productos y movimientos».

---

### Task 2: Esquema 13 y repositorio

**Files:**
- Create: `P/data/db/StockEntities.kt`, `P/data/repo/RoomStockRepository.kt`
- Modify: `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`, el módulo Hilt de repositorios, `P/application/inventario/Stock.kt` (solo el puerto), `T/application/Fakes.kt` (falso del puerto, que participa en la transacción falsa)
- Test: `T/data/MigracionTest.kt`, `T/data/RoomStockRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces:

```kotlin
data class ProductoConExistencias(val producto: ProductoStock, val existencias: Milesimas)

interface StockRepository {
    suspend fun insertar(p: ProductoStock)
    /** Nombre, coste, mínimo y activo. La unidad no se cambia. */
    suspend fun actualizar(p: ProductoStock)
    suspend fun producto(id: String): ProductoStock?
    suspend fun todos(): List<ProductoStock>
    suspend fun insertarMovimiento(m: MovimientoStock)
    suspend fun movimientos(productoId: String): List<MovimientoStock>      // del más reciente al más antiguo
    suspend fun existencias(productoId: String): Milesimas
    /** Todos los productos con sus existencias (suma en SQL); se reemite al cambiar productos o movimientos. */
    fun observar(): Flow<List<ProductoConExistencias>>
}
```

- [ ] **Step 1: Pruebas.**
  - **`MigracionTest`, migración 12 → 13:** parte de una base 12 con clientes, pagos y fichajes. Las tablas `stock_products` y `stock_movements` existen y están vacías, y nada de lo anterior cambia.
  - **`MigracionTest`, cadena 9 → 13:** amplía la prueba de la cadena existente, con Room validando y el Z legible.
  - **`RoomStockRepositoryTest` (base en memoria):**
    - `existencias` suma con signo y da 0 sin movimientos.
    - `observar` trae las existencias de varios productos, también del que no tiene movimientos, y reemite al insertar un movimiento.
    - `actualizar` no cambia la unidad.
    - `movimientos` devuelve del más reciente al más antiguo.
    - El DAO de movimientos no tiene `@Update` ni `@Delete`. Se comprueba por reflexión o con una prueba de que la interfaz solo expone insertar y leer.
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar.**
  - **`stock_products`:** `id` PK, `name`, `unit`, `cost_cents`, `min_milli` nullable, `is_active`, `created_ts`.
  - **`stock_movements`:** `id` PK, `product_id` (FK a `stock_products`, con índice), `ts`, `business_date` (con índice), `kind`, `qty_milli`, `unit_cost_cents` nullable, `reason` nullable, `note` nullable, `by_id`.
  - **Migración:** `MIGRACION_12_13` con el SQL de `13.json`. `version = 13`.
- [ ] **Step 4:** suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Inventario: esquema 13 con productos de stock y su libro».

---

### Task 3: Casos de uso

**Files:**
- Modify: `P/application/inventario/Stock.kt`, `P/application/Puertos.kt` (`TipoEvento`, `TipoEntidad`), `P/ui/core/gestion/RegistroViewModel.kt` (texto de los eventos nuevos, que la prueba de cobertura exige)
- Test: `T/application/inventario/StockCasosTest.kt`, `T/ui/core/gestion/RegistroViewModelTest.kt`

**Interfaces:**
- Consumes: Tasks 1 y 2; `exigirEncargado`, `Transaccion`, `JornadaDeNegocio`, `nuevoEvento`.
- Produces:

```kotlin
class AltaProductoStock   { suspend operator fun invoke(nombre: String, unidad: UnidadStock, coste: Cents, inicial: Milesimas, minimo: Milesimas?): String }
class CambiarProductoStock{ suspend operator fun invoke(id: String, nombre: String, coste: Cents, minimo: Milesimas?) }
class BajaProductoStock   { suspend operator fun invoke(id: String) }
class RecuperarProductoStock { suspend operator fun invoke(id: String) }
class EntradaDeMercancia  { suspend operator fun invoke(productoId: String, cantidad: Milesimas, costeUnitario: Cents, nota: String?): String }
class CorregirStock       { suspend operator fun invoke(productoId: String, cantidad: Milesimas, motivo: MotivoCorreccionStock, nota: String?): String }
class ConsultarStock      { fun observar(): Flow<List<ProductoConExistencias>>; suspend fun libro(productoId: String): List<MovimientoStock> }
```

Eventos nuevos y su texto en el Registro:

| Evento | Texto |
|---|---|
| `STOCK_ALTA` | «Producto de stock dado de alta» |
| `STOCK_CAMBIADO` | «Producto de stock cambiado» |
| `STOCK_BAJA` | «Producto de stock dado de baja» |
| `STOCK_RECUPERADO` | «Producto de stock recuperado» |
| `STOCK_ENTRADA` | «Entrada de mercancía» |
| `STOCK_CORRECCION` | «Corrección de existencias» |

`TipoEntidad.PRODUCTO_STOCK`.

- [ ] **Step 1: Pruebas.**
  - **Alta:**
    - Guarda el producto y su movimiento `INICIAL` (también con 0), con el coste del alta, y su evento, en una transacción.
    - Si falla el movimiento, no queda el producto (la transacción falsa deshace).
    - Rechaza lo que marque `erroresProducto`.
  - **Entrada:**
    - Cantidad > 0 (cero o negativa → `CantidadCero` o `CantidadNoValida`); suma existencias.
    - El coste del producto pasa al de la entrada; el evento lleva cantidad, coste y nota.
    - Sobre un producto de baja se rechaza.
  - **Corrección:**
    - Cantidad ≠ 0 con signo; con «Otro», nota obligatoria.
    - No cambia el coste.
    - Puede dejar las existencias en negativo.
  - **Cambiar:**
    - Nombre, coste y mínimo, con el antes y el después en el evento.
    - Sin cambios no escribe nada.
    - Nombre repetido con otro activo, rechazado.
  - **Baja y recuperar:**
    - Solo escriben si el estado cambia, y dejan su evento.
    - Recuperar con un nombre que ya usa otro activo → error «Ya hay un producto activo llamado X: cámbiale el nombre antes».
  - **Encargado:** todos exigen al encargado. La jornada del movimiento es la de negocio.
  - **Registro:** los seis textos de la tabla; la línea muestra el producto y, en los movimientos, la cantidad con su unidad («+12 ud», «-0,5 kg»).
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Inventario: alta, entradas y correcciones con su Registro».

---

### Task 4: Gestión › Stock

**Files:**
- Create: `P/ui/core/gestion/StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt`
- Modify: `P/ui/core/gestion/GestionPantalla.kt` (`Pestana.STOCK("Stock")`, entre Clientes y Dispositivos), `GestionViewModel.kt` (`CasosGestion`), `MainActivity.kt` si hace falta
- Test: `T/ui/core/gestion/StockViewModelTest.kt`, `T/ui/core/gestion/StockPantallaTest.kt`, `T/ui/core/gestion/CasosDePrueba.kt`

**Interfaces:**
- Consumes: Task 3 y `leerCantidad` / `textoCantidad` / `valor` / `bajoMinimos` (Task 1).

- [ ] **Step 1: Pruebas.**
  - **Lista:**
    - Columnas: nombre, existencias con unidad («1,25 kg»), coste («0,80 €/kg»), valor y la marca «Bajo mínimos».
    - Las existencias negativas van en rojo.
    - Los productos de baja van al final, y «Ocultar los de baja» los esconde.
    - Al pie: «Valor del almacén: X €», la suma de los activos.
    - Buscador por nombre, sin distinguir mayúsculas ni tildes.
    - La pestaña no consulta nada hasta abrirse y se refresca sola tras cada movimiento.
  - **Alta («Añadir producto»):**
    - Nombre, unidad (tres opciones), «Coste por unidad (€)», «Existencia inicial» y «Mínimo (opcional)».
    - Los errores del dominio se muestran en el diálogo y no se guarda nada.
  - **Ficha:**
    - Datos, existencias y valor.
    - El libro: fecha, tipo («Existencia inicial», «Entrada», «Corrección»), cantidad con signo y unidad, coste si lo lleva, motivo o nota y quién.
    - Botones **Entrada de mercancía**, **Corrección**, **Cambiar datos** y **Dar de baja** / **Recuperar**. En un producto de baja, solo **Recuperar**.
  - **Entrada:**
    - Cantidad, coste (rellenado con el actual) y nota.
    - Con coste 0 pregunta «¿Entrada sin coste? El coste del producto pasará a 0,00 €» antes de guardar.
    - Guardar se desactiva mientras trabaja: dos llamadas seguidas dejan un solo movimiento.
  - **Corrección:**
    - Signo con dos opciones, «Sumar» y «Restar».
    - Cantidad y motivo; la nota es obligatoria con «Otro».
  - **Cantidades:** una cantidad mal escrita (por ejemplo «2,5» en ud, o «1,2345») muestra «Cantidad no válida» y no guarda.
  - **Diálogos:** usan `dialogoDeTablet` y `verticalScroll`.
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar,** siguiendo el patrón de `ClientesPantalla`/`ClientesViewModel`.
- [ ] **Step 4:** suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Gestión: stock con su libro, entradas y correcciones».

---

### Task 5: Documentación

**Files:** `docs/modelo-datos.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`.

- [ ] **Step 1:** Poner en `modelo-datos.md` el esquema 13 con las dos tablas, las milésimas y la regla de solo inserciones.
- [ ] **Step 2:** Escribir en `runbook.md`, según lo que hace el código:
  - cómo dar de alta un producto;
  - las unidades (cómo escribir 250 g o 33 cl);
  - las entradas de mercancía;
  - cómo corregir un apunte;
  - bajo mínimos, baja y recuperar;
  - qué no hace todavía: las ventas no descuentan.
- [ ] **Step 3:** Actualizar `funciones.md` (inventario) y `planificacion.md`: la fase 5 queda en cuatro entregas, esta en curso, y se quita la referencia a la entrega antigua de `feat/inventario`.
- [ ] **Step 4:** Commit «Documentación: inventario, entrega 1».

---

### Task 6: Pruebas en el bar (controlador)

La lleva el controlador con el usuario, siguiendo la tabla del §8.2 de la spec, en la caja de pruebas. No imprime ni abre el cajón. La caja de pruebas tiene el esquema 12 de main desde el 2026-11-12, así que se instala encima (prueba 6).
