# Fase 1: carta, mesas y cuentas. Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** el Core (la tablet de barra) abre una mesa o una cuenta de barra, pide, envía, marcha pases, anula, invita, pide la precuenta y cobra en efectivo, sin red ni impresoras, con el ticket `T-000001` en pantalla.

**Architecture:** dominio puro en Kotlin (`domain/`) con la cuenta inmutable y versionada; casos de uso en `application/` que hablan con puertos; adaptadores Room en `data/` y Hilt para cablearlo todo; cuatro pantallas Compose en `ui/core/`, con un `ViewModel` por pantalla que solo llama a casos de uso. Cada operación que modifica una cuenta se hace en una transacción y comprueba la versión esperada.

**Tech Stack:** Kotlin 2.2.20, AGP 8.13.0, Room 2.7.1 + SQLCipher 4.6.1, Hilt 2.56.2, Compose (BOM 2025.06.00), coroutines 1.10.2, kotlinx.serialization 1.9.0, JUnit 4.13.2, kotlinx-coroutines-test, Robolectric 4.14.1 (nuevo, solo pruebas).

**Spec:** [`docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md`](../specs/2026-10-10-fase1-carta-mesas-cuentas-design.md)

## Global Constraints

- Todo el texto en castellano con la ortografía correcta. `python tools/scan_texto.py .` sin avisos antes de cada commit.
- `domain/` y `application/` **sin imports de Android, Room ni Hilt**. La única excepción es `javax.inject.Inject` en los constructores de los casos de uso. El dominio tiene que poder moverse tal cual a un módulo Kotlin Multiplatform para el futuro Core de Windows.
- Dinero siempre en céntimos (`Cents`, `Long`). Nunca `Double`.
- Ningún DAO de datos de negocio tiene `@Delete` ni un `@Query` que empiece por `DELETE`. La única excepción es `OutboxDao`, que es una cola técnica.
- Sin `fallbackToDestructiveMigration()`. El esquema sigue en la `version = 1`, sin migración, porque no hay instalaciones. Se regenera `app/schemas/es.laterraza.tpv.data.db.PosDatabase/1.json`.
- Dependencias nuevas permitidas, y ninguna más: `org.robolectric:robolectric:4.14.1` (pruebas), `androidx.test:core:1.6.1` (pruebas), `androidx.lifecycle:lifecycle-runtime-compose:2.9.1` y `androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.1`. Robolectric es la única que no está en la caché de Gradle.
- Nada de `PRIVATE/` va a git. La semilla de debug no lleva dirección, teléfono ni NIF del bar.
- Pruebas con JUnit 4 y nombres entre comillas invertidas, en castellano. Las de Room usan Robolectric con `@Config(sdk = [34], application = Application::class)`, y la base en memoria va sin SQLCipher.
- Comandos con `./gradlew` (en Windows, `gradlew.bat`). Las pruebas se lanzan desde la raíz del repositorio.
- Los commits solo se hacen si el usuario ha autorizado la ejecución con commits. El mensaje termina en `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Las reglas viven en el dominio. Un `if` sobre precios, IVA o estados en un `ViewModel` o en Compose está en el sitio equivocado; la interfaz solo decide qué botones enseña.

## Ajustes a la especificación que introduce este plan

| Ajuste | Motivo |
|---|---|
| La serie `T`, los motivos de anulación y el empleado «Encargado» se crean en `main` (`Inicializador`), no en la semilla de debug | Sin ellos el cobro no funciona en `release`. Solo la carta y la sala de ejemplo van en `src/debug/` |
| `sales.operator_id` se sustituye por `sales.employee_id` | La especificación añade `employee_id`; tener las dos sería guardar lo mismo dos veces |
| Se añade el caso de uso `AnotarLinea` | La pantalla de la cuenta permite poner una nota a una línea (§5) y ningún caso de uso lo cubría. Solo vale antes de enviar |
| Al anular una cuenta de barra también se pone `label = null` | El mismo motivo que al cobrar: el nombre deja de hacer falta |
| `DatabaseModule` provee la base, no los DAO | Los repositorios necesitan la base para `withTransaction`; ningún otro sitio usa los DAO |

---

## Estructura de ficheros

```
app/src/main/java/es/laterraza/tpv/
  LaTerrazaApp.kt                         @HiltAndroidApp
  domain/carta/Carta.kt                   Familia, Producto, Formato, Alergeno, NotaRapida, Carta
  domain/sala/Sala.kt                     Zona, Mesa, Pase, Puesto, PlanoSala
  domain/cuenta/Estados.kt                TipoCuenta, EstadoCuenta, EstadoLinea, Gastado, TipoComanda
  domain/cuenta/ErrorCuenta.kt            errores de negocio sellados
  domain/cuenta/Actor.kt                  Actor, Anulacion
  domain/cuenta/MotivoAnulacion.kt
  domain/cuenta/LineaCuenta.kt
  domain/cuenta/Cuenta.kt                 la cuenta inmutable y sus transiciones
  domain/cuenta/ComandaPuesto.kt          ComandaPuesto, LineaComanda, FilaComanda, Cambio
  domain/venta/Venta.kt                   Venta, LineaVenta, Pago, MetodoPago
  domain/venta/Desglose.kt                DesgloseIva, desglosarIva, Cuenta.desgloseIva
  application/Puertos.kt                  Transaccion, Clock, IdGenerator, repositorios, AuditLog
  application/cuenta/EditorCuenta.kt      cargar, comprobar versión, guardar, en una transacción
  application/cuenta/AbrirCuenta.kt       AbrirCuentaMesa, AbrirCuentaBarra
  application/cuenta/Pedir.kt             AnadirLinea, AnotarLinea, EnviarComanda, MarcharPase, MarcarServida, PedirPrecuenta
  application/cuenta/Anular.kt            AnularLinea, Invitar, AnularCuenta
  application/cuenta/Cobrar.kt            CobrarEnEfectivo, Cobro, SERIE_TICKETS
  data/db/ProductEntity.kt                (reescrito)
  data/db/CartaEntities.kt                families, product_formats, product_allergens, note_presets
  data/db/SalaEntities.kt                 dining_areas, tables, courses, prep_stations, employees
  data/db/CuentaEntities.kt               orders, order_lines, void_reasons, station_tickets, station_ticket_lines
  data/db/VentaEntities.kt                invoice_series, sale_payments, audit_events
  data/db/SaleEntity.kt, SaleLineEntity.kt (modificados)
  data/db/States.kt                       (se quita PaymentMethod)
  data/db/CatalogDao.kt, OrderDao.kt, AuditDao.kt, OutboxDao.kt (nuevos)
  data/db/Daos.kt                         SaleDao reescrito; CashShiftDao y FiscalRecordDao sin cambios
  data/db/PosDatabase.kt                  (modificado)
  data/repo/Mapeos.kt                     entidad ↔ dominio
  data/repo/RoomTransaccion.kt, RoomCatalogRepository.kt, RoomOrderRepository.kt,
  data/repo/RoomSaleRepository.kt, RoomAuditLog.kt
  data/seed/DatosDeReferencia.kt          serie T, motivos, Encargado
  data/seed/Inicializador.kt              SemillaInicial, SemillaVacia, Inicializador
  data/sistema/RelojDelSistema.kt         RelojDelSistema, IdsAleatorios
  di/DatabaseModule.kt, RepositoryModule.kt, ClockModule.kt
  ui/core/Tema.kt, Comun.kt, MainActivity.kt
  ui/core/sala/SalaViewModel.kt, SalaPantalla.kt
  ui/core/cuenta/CuentaViewModel.kt, CuentaPantalla.kt
  ui/core/cobro/CobroViewModel.kt, CobroPantalla.kt
  ui/core/ticket/TicketViewModel.kt, TicketPantalla.kt
app/src/debug/java/es/laterraza/tpv/
  data/seed/SemillaDebug.kt               carta reciente y sala de ejemplo
  di/SemillaModule.kt                     enlaza SemillaDebug
app/src/release/java/es/laterraza/tpv/
  di/SemillaModule.kt                     enlaza SemillaVacia
app/src/test/java/es/laterraza/tpv/
  Errores.kt                              esperaError<T>
  domain/Ejemplos.kt                      datos de prueba del dominio
  domain/carta/CartaTest.kt, domain/sala/SalaTest.kt
  domain/cuenta/CuentaTest.kt, domain/cuenta/EnvioTest.kt
  domain/venta/VentaTest.kt
  application/Fakes.kt, application/PedirTest.kt, application/AnularYCobrarTest.kt
  data/BaseDePrueba.kt                    baseEnMemoria(), cargarFixture()
  data/BaseEnMemoriaTest.kt, data/SinBorradosTest.kt, data/CatalogDaoTest.kt
  data/RepositoriosRoomTest.kt, data/InicializadorTest.kt
  data/sistema/RelojDelSistemaTest.kt
app/src/testDebug/java/es/laterraza/tpv/
  SemillaDebugTest.kt, AceptacionFase1Test.kt
```

`domain/cart/Cart.kt` y sus pruebas no se tocan.

---

### Task 1: Rama, dependencias y Robolectric

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Create: `app/src/test/java/es/laterraza/tpv/Errores.kt`
- Create: `app/src/test/java/es/laterraza/tpv/data/BaseDePrueba.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/BaseEnMemoriaTest.kt`

**Interfaces:**
- Produces: `fun baseEnMemoria(): PosDatabase` (paquete `es.laterraza.tpv.data`, en pruebas); `inline fun <reified T : Throwable> esperaError(bloque: () -> Unit): T` (paquete `es.laterraza.tpv`, en pruebas).

- [ ] **Step 1: Crear la rama**

```bash
git checkout -b fase/1-carta-mesas-cuentas
```

- [ ] **Step 2: Añadir las versiones y librerías al catálogo**

En `gradle/libs.versions.toml`, dentro de `[versions]`, bajo `mockk = "1.13.17"`:

```toml
# Robolectric: la única descarga nueva de la fase 1. Permite probar Room en la
# JVM sin emulador. Ver docs/adr/0001-stack-tecnologico.md.
robolectric = "4.14.1"
androidxTestCore = "1.6.1"
```

Dentro de `[libraries]`, bajo `androidx-activity-compose`:

```toml
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-ktx = { module = "androidx.lifecycle:lifecycle-viewmodel-ktx", version.ref = "lifecycle" }
```

Dentro de `[libraries]`, al final de `# --- Pruebas ---`:

```toml
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
androidx-test-core = { module = "androidx.test:core", version.ref = "androidxTestCore" }
```

- [ ] **Step 3: Usarlas en el módulo**

En `app/build.gradle.kts`, sustituir el bloque `testOptions` por:

```kotlin
    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric necesita el manifiesto y los recursos fusionados.
        unitTests.isIncludeAndroidResources = true
    }
```

En `dependencies`, bajo `implementation(libs.androidx.activity.compose)`:

```kotlin
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
```

Y al final de `dependencies`:

```kotlin
    // Room en la JVM, sin emulador. Ver docs/adr/0001-stack-tecnologico.md.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
```

- [ ] **Step 4: Escribir el ayudante de errores de las pruebas**

`app/src/test/java/es/laterraza/tpv/Errores.kt`:

```kotlin
package es.laterraza.tpv

/**
 * Comprueba que [bloque] falla con un error del tipo [T] y lo devuelve.
 *
 * Es `inline` a propósito: así el bloque puede llamar a funciones `suspend`
 * cuando la prueba ya está dentro de `runTest` o `runBlocking`.
 */
inline fun <reified T : Throwable> esperaError(bloque: () -> Unit): T {
    try {
        bloque()
    } catch (e: Throwable) {
        if (e is T) return e
        throw AssertionError("Se esperaba ${T::class.simpleName} y salió $e", e)
    }
    throw AssertionError("Se esperaba ${T::class.simpleName} y no falló")
}
```

- [ ] **Step 5: Escribir la base en memoria de las pruebas**

`app/src/test/java/es/laterraza/tpv/data/BaseDePrueba.kt`:

```kotlin
package es.laterraza.tpv.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.db.PosDatabase

/**
 * Base Room en memoria y **sin SQLCipher**: lo que se prueba es el esquema y las
 * consultas, no el cifrado, que ya cubre PassphraseManager en el dispositivo.
 */
fun baseEnMemoria(): PosDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        PosDatabase::class.java,
    ).build()
```

- [ ] **Step 6: Escribir la prueba de humo**

`app/src/test/java/es/laterraza/tpv/data/BaseEnMemoriaTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `application = Application::class`: la app real lleva @HiltAndroidApp y aquí
// no hace falta Hilt, solo un Context.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BaseEnMemoriaTest {

    @Test
    fun `la base en memoria abre y está vacía`() = runBlocking<Unit> {
        val db = baseEnMemoria()
        assertEquals(0, db.outbox().count())
        db.close()
    }
}
```

- [ ] **Step 7: Ejecutar la prueba**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.BaseEnMemoriaTest"`
Expected: PASS. La primera vez Gradle descarga Robolectric y, al ejecutar, Robolectric descarga el `android-all` del SDK 34 (unos 150 MB, una sola vez).

Si falla al cargar la librería nativa de SQLite en Windows, añadir a la clase `@SQLiteMode(SQLiteMode.Mode.LEGACY)` (import `org.robolectric.annotation.SQLiteMode`) y apuntarlo en el ADR 0001 en la tarea 14.

- [ ] **Step 8: Ejecutar todas las pruebas**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS (las 28 de la fase 0 más la nueva).

- [ ] **Step 9: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/test/java/es/laterraza/tpv/Errores.kt app/src/test/java/es/laterraza/tpv/data/
git commit -m "Robolectric para probar Room en la JVM

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Carta y sala en el dominio

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/carta/Carta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/sala/Sala.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/carta/CartaTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/sala/SalaTest.kt`

**Interfaces:**
- Consumes: `Cents`, `VatRate` (`es.laterraza.tpv.domain.money`).
- Produces:
  - `@JvmInline value class Alergeno(val codigo: String)` con las 14 constantes y `Alergeno.TODOS: List<Alergeno>`.
  - `data class Familia(val id: String, val nombre: String, val orden: Int)`
  - `data class Formato(val id: String, val productoId: String, val nombre: String, val precio: Cents, val coste: Cents?, val orden: Int)`
  - `data class Producto(val id: String, val familiaId: String, val nombre: String, val iva: VatRate, val puestoId: String, val paseId: String, val formatos: List<Formato>, val alergenos: Set<Alergeno> = emptySet(), val orden: Int = 0)` con `val formatoUnico: Formato?`.
  - `data class NotaRapida(val id: String, val familiaId: String?, val texto: String, val orden: Int)`
  - `data class Carta(val familias: List<Familia>, val productos: List<Producto>, val notas: List<NotaRapida>)` con `productosDe(familiaId)`, `notasPara(familiaId)` y `Carta.VACIA`.
  - `data class Zona(val id: String, val nombre: String, val tieneMesas: Boolean, val orden: Int)`
  - `data class Mesa(val id: String, val zonaId: String, val nombre: String, val plazas: Int, val orden: Int)`
  - `data class Pase(val id: String, val nombre: String, val orden: Int, val marchaAlEnviar: Boolean)`
  - `data class Puesto(val id: String, val nombre: String, val avisaPedidosBarra: Boolean)`
  - `data class PlanoSala(val zonas: List<Zona>, val mesas: List<Mesa>)` con `mesasDe(zonaId)`, `val zonaBarra: Zona?` y `PlanoSala.VACIO`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`app/src/test/java/es/laterraza/tpv/domain/carta/CartaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CartaTest {

    private fun formato(id: String, nombre: String, euros: Long, orden: Int = 1) =
        Formato(id, "p", nombre, Cents.of(euros), coste = null, orden = orden)

    private fun producto(id: String, familia: String, nombre: String, orden: Int, vararg formatos: Formato) =
        Producto(
            id = id, familiaId = familia, nombre = nombre, iva = VatRate.REDUCED,
            puestoId = "cocina", paseId = "primeros", formatos = formatos.toList(), orden = orden,
        )

    @Test
    fun `un producto sin formatos no se puede crear`() {
        esperaError<IllegalArgumentException> { producto("p", "f", "Nada", 1) }
    }

    @Test
    fun `con un solo formato no hay que preguntar`() {
        val unidad = formato("u", "Unidad", 4)
        assertEquals(unidad, producto("p", "f", "Montao", 1, unidad).formatoUnico)
        assertNull(producto("p", "f", "Carne", 1, formato("t", "Tapa", 4), formato("r", "Ración", 16)).formatoUnico)
    }

    @Test
    fun `son los catorce alérgenos del reglamento`() {
        assertEquals(14, Alergeno.TODOS.size)
        assertEquals(14, Alergeno.TODOS.toSet().size)
    }

    @Test
    fun `las notas generales salen en todas las familias`() {
        val carta = Carta(
            familias = emptyList(),
            productos = emptyList(),
            notas = listOf(
                NotaRapida("n1", familiaId = null, texto = "Para compartir", orden = 2),
                NotaRapida("n2", familiaId = "carnes", texto = "Al punto", orden = 1),
                NotaRapida("n3", familiaId = "postres", texto = "Sin nata", orden = 1),
            ),
        )
        assertEquals(listOf("Al punto", "Para compartir"), carta.notasPara("carnes").map { it.texto })
    }

    @Test
    fun `los productos de una familia salen en su orden`() {
        val u = formato("u", "Unidad", 4)
        val carta = Carta(
            familias = listOf(Familia("montaos", "Montaos", 1)),
            productos = listOf(
                producto("b", "montaos", "Pollo", 2, u),
                producto("a", "montaos", "Lomo", 1, u),
                producto("c", "tostas", "Salmón", 1, u),
            ),
            notas = emptyList(),
        )
        assertEquals(listOf("Lomo", "Pollo"), carta.productosDe("montaos").map { it.nombre })
    }
}
```

`app/src/test/java/es/laterraza/tpv/domain/sala/SalaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.sala

import org.junit.Assert.assertEquals
import org.junit.Test

class SalaTest {

    private val interior = Zona("interior", "Interior", tieneMesas = true, orden = 1)
    private val barra = Zona("barra", "Barra", tieneMesas = false, orden = 3)
    private val plano = PlanoSala(
        zonas = listOf(interior, barra),
        mesas = listOf(
            Mesa("i2", "interior", "I2", plazas = 4, orden = 2),
            Mesa("t1", "terraza", "T1", plazas = 4, orden = 1),
            Mesa("i1", "interior", "I1", plazas = 2, orden = 1),
        ),
    )

    @Test
    fun `la zona de barra es la que no tiene mesas`() {
        assertEquals(barra, plano.zonaBarra)
    }

    @Test
    fun `las mesas de una zona salen en su orden`() {
        assertEquals(listOf("I1", "I2"), plano.mesasDe("interior").map { it.nombre })
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.*" --tests "es.laterraza.tpv.domain.sala.*"`
Expected: FAIL de compilación («Unresolved reference: Producto», «Unresolved reference: PlanoSala»).

- [ ] **Step 3: Escribir la carta**

`app/src/main/java/es/laterraza/tpv/domain/carta/Carta.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Uno de los 14 alérgenos de declaración obligatoria (Reglamento (UE)
 * 1169/2011, anexo II).
 *
 * `value class` sobre el código y no `enum`, por lo mismo que los estados de
 * la base: se guarda como texto y un código desconocido no rompe la lectura.
 */
@JvmInline
value class Alergeno(val codigo: String) {
    companion object {
        val GLUTEN = Alergeno("GLUTEN")
        val CRUSTACEOS = Alergeno("CRUSTACEOS")
        val HUEVOS = Alergeno("HUEVOS")
        val PESCADO = Alergeno("PESCADO")
        val CACAHUETES = Alergeno("CACAHUETES")
        val SOJA = Alergeno("SOJA")
        val LACTEOS = Alergeno("LACTEOS")
        val FRUTOS_CASCARA = Alergeno("FRUTOS_CASCARA")
        val APIO = Alergeno("APIO")
        val MOSTAZA = Alergeno("MOSTAZA")
        val SESAMO = Alergeno("SESAMO")
        val SULFITOS = Alergeno("SULFITOS")
        val ALTRAMUCES = Alergeno("ALTRAMUCES")
        val MOLUSCOS = Alergeno("MOLUSCOS")

        val TODOS = listOf(
            GLUTEN, CRUSTACEOS, HUEVOS, PESCADO, CACAHUETES, SOJA, LACTEOS,
            FRUTOS_CASCARA, APIO, MOSTAZA, SESAMO, SULFITOS, ALTRAMUCES, MOLUSCOS,
        )
    }
}

data class Familia(val id: String, val nombre: String, val orden: Int)

/**
 * Una forma de servir un producto: tapa, plato, ración, caña, jarra…
 *
 * El precio está aquí, con IVA incluido; el tipo de IVA está en el producto.
 * [coste] es opcional hasta la fase 5, en la que lo calculará el escandallo.
 */
data class Formato(
    val id: String,
    val productoId: String,
    val nombre: String,
    val precio: Cents,
    val coste: Cents?,
    val orden: Int,
)

data class Producto(
    val id: String,
    val familiaId: String,
    val nombre: String,
    val iva: VatRate,
    /** Puesto que lo prepara (cocina, barra). */
    val puestoId: String,
    /** Pase por defecto (bebidas, primeros, segundos, postres). */
    val paseId: String,
    val formatos: List<Formato>,
    val alergenos: Set<Alergeno> = emptySet(),
    val orden: Int = 0,
) {
    init {
        require(formatos.isNotEmpty()) { "El producto $nombre no tiene ningún formato" }
    }

    /** Si solo hay un formato, la pantalla lo añade sin preguntar. */
    val formatoUnico: Formato? get() = formatos.singleOrNull()
}

/** Nota rápida para una línea. Sin familia, vale para toda la carta. */
data class NotaRapida(val id: String, val familiaId: String?, val texto: String, val orden: Int)

data class Carta(
    val familias: List<Familia>,
    val productos: List<Producto>,
    val notas: List<NotaRapida>,
) {
    fun productosDe(familiaId: String): List<Producto> =
        productos.filter { it.familiaId == familiaId }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    fun notasPara(familiaId: String): List<NotaRapida> =
        notas.filter { it.familiaId == null || it.familiaId == familiaId }.sortedBy { it.orden }

    companion object {
        val VACIA = Carta(emptyList(), emptyList(), emptyList())
    }
}
```

- [ ] **Step 4: Escribir la sala**

`app/src/main/java/es/laterraza/tpv/domain/sala/Sala.kt`:

```kotlin
package es.laterraza.tpv.domain.sala

/** Zona del bar. Barra es la única sin mesas: sus cuentas llevan el nombre del cliente. */
data class Zona(val id: String, val nombre: String, val tieneMesas: Boolean, val orden: Int)

data class Mesa(val id: String, val zonaId: String, val nombre: String, val plazas: Int, val orden: Int)

/**
 * Pase de la comanda. Si [marchaAlEnviar] es falso, lo enviado queda EN_ESPERA
 * hasta que el camarero lo marcha.
 */
data class Pase(val id: String, val nombre: String, val orden: Int, val marchaAlEnviar: Boolean)

/**
 * Puesto de preparación. [avisaPedidosBarra] falso significa que, en una cuenta
 * de barra, lo de este puesto lo sirve el barman en el momento y no genera
 * comanda.
 */
data class Puesto(val id: String, val nombre: String, val avisaPedidosBarra: Boolean)

data class PlanoSala(val zonas: List<Zona>, val mesas: List<Mesa>) {

    fun mesasDe(zonaId: String): List<Mesa> = mesas.filter { it.zonaId == zonaId }.sortedBy { it.orden }

    val zonaBarra: Zona? get() = zonas.firstOrNull { !it.tieneMesas }

    companion object {
        val VACIO = PlanoSala(emptyList(), emptyList())
    }
}
```

- [ ] **Step 5: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.*" --tests "es.laterraza.tpv.domain.sala.*"`
Expected: PASS (7 pruebas).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/carta app/src/main/java/es/laterraza/tpv/domain/sala app/src/test/java/es/laterraza/tpv/domain/carta app/src/test/java/es/laterraza/tpv/domain/sala
git commit -m "Dominio de la carta y de la sala

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: La cuenta y sus líneas

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/Estados.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/ErrorCuenta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/Actor.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/MotivoAnulacion.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/LineaCuenta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/Cuenta.kt`
- Create: `app/src/test/java/es/laterraza/tpv/domain/Ejemplos.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/cuenta/CuentaTest.kt`

**Interfaces:**
- Consumes: `Producto`, `Formato` (tarea 2), `Mesa`, `Pase`, `Puesto`, `Zona` (tarea 2), `Cents`, `VatRate`.
- Produces:
  - `enum class TipoCuenta { MESA, BARRA }`, `enum class EstadoCuenta { ABIERTA, PRECUENTA, COBRADA, ANULADA }` con `val viva: Boolean`, `enum class EstadoLinea { PENDIENTE, EN_ESPERA, MARCHADA, SERVIDA, ANULADA }`, `enum class Gastado { SI, NO, SEGUN_ESTADO }`, `enum class TipoComanda { COMANDA, MARCHA, ANULACION }`.
  - `sealed class ErrorCuenta : Exception` con `MesaOcupada(mesa: String)`, `CuentaModificada(esperada: Long, actual: Long)`, `MotivoObligatorio(detalle: String)`, `TransicionInvalida(detalle: String)`, `ImporteInsuficiente(total: Cents, entregado: Cents)`, `LineasSinEnviar(cuantas: Int)`, `NombreObligatorio()`, `NoEncontrado(que: String)`.
  - `data class Actor(val empleadoId: String, val dispositivoId: String)`, `data class Anulacion(val ts: Long, val motivoId: String, val nota: String?, val empleadoId: String)`.
  - `data class MotivoAnulacion(val id: String, val texto: String, val gastado: Gastado, val exigeNota: Boolean, val orden: Int = 0)` con `seGasto(estado: EstadoLinea): Boolean` y `validarNota(nota: String?): String?`.
  - `data class LineaCuenta(...)` (campos en el código) con `val viva`, `val importe: Cents` y `LineaCuenta.nueva(id, producto, formato, cantidad, nota, ts, actor)`.
  - `data class Cuenta(...)` con `lineasVivas`, `total()`, `linea(id)`, `anadirLinea(linea)`, `anotar(lineaId, nota)`, `invitar(lineaId, motivo)`, `pedirPrecuenta(ts)`, `cobrar(ventaId, ts)`, `exigirVersion(esperada)`, `Cuenta.deMesa(id, mesa, comensales, ts, actor)`, `Cuenta.deBarra(id, zonaId, nombre, ts, actor)` y `Cuenta.LIMITE_NOMBRE = 20`.
  - En pruebas, `object Ejemplos` (paquete `es.laterraza.tpv.domain`), que usan las tareas 4 a 13.

- [ ] **Step 1: Escribir los datos de ejemplo de las pruebas**

`app/src/test/java/es/laterraza/tpv/domain/Ejemplos.kt`:

```kotlin
package es.laterraza.tpv.domain

import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.Gastado
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import java.util.concurrent.atomic.AtomicInteger

/** Datos de prueba compartidos. Los identificadores coinciden con el fixture de Room. */
object Ejemplos {
    const val T0 = 1_760_000_000_000L
    val ACTOR = Actor("emp-encargado", "core")

    val INTERIOR = Zona("zona-interior", "Interior", tieneMesas = true, orden = 1)
    val BARRA = Zona("zona-barra", "Barra", tieneMesas = false, orden = 3)
    val I1 = Mesa("mesa-i1", INTERIOR.id, "I1", plazas = 4, orden = 1)

    val BEBIDAS = Pase("pase-bebidas", "Bebidas", orden = 1, marchaAlEnviar = true)
    val PRIMEROS = Pase("pase-primeros", "Primeros", orden = 2, marchaAlEnviar = true)
    val SEGUNDOS = Pase("pase-segundos", "Segundos", orden = 3, marchaAlEnviar = false)
    val PASES = listOf(BEBIDAS, PRIMEROS, SEGUNDOS).associateBy { it.id }

    val COCINA = Puesto("puesto-cocina", "Cocina", avisaPedidosBarra = true)
    val PUESTO_BARRA = Puesto("puesto-barra", "Barra", avisaPedidosBarra = false)
    val PUESTOS = listOf(COCINA, PUESTO_BARRA).associateBy { it.id }

    val CANA = Producto(
        id = "prod-cana", familiaId = "fam-bebidas", nombre = "Caña", iva = VatRate.REDUCED,
        puestoId = PUESTO_BARRA.id, paseId = BEBIDAS.id,
        formatos = listOf(Formato("fmt-cana", "prod-cana", "Caña", Cents.of(1, 50), coste = null, orden = 1)),
        orden = 1,
    )
    val ENSALADA = Producto(
        id = "prod-ensalada", familiaId = "fam-varios", nombre = "Ensalada mixta", iva = VatRate.REDUCED,
        puestoId = COCINA.id, paseId = PRIMEROS.id,
        formatos = listOf(Formato("fmt-ensalada", "prod-ensalada", "Unidad", Cents.of(8), coste = Cents.of(2, 40), orden = 1)),
        orden = 1,
    )
    val SECRETO = Producto(
        id = "prod-secreto", familiaId = "fam-carnes", nombre = "Secreto ibérico", iva = VatRate.REDUCED,
        puestoId = COCINA.id, paseId = SEGUNDOS.id,
        formatos = listOf(
            Formato("fmt-secreto-plato", "prod-secreto", "Plato", Cents.of(9), coste = null, orden = 1),
            Formato("fmt-secreto-racion", "prod-secreto", "Ración", Cents.of(18), coste = null, orden = 2),
        ),
        orden = 1,
    )

    val ROTURA = MotivoAnulacion("vr-rotura", "Rotura o caída", Gastado.SI, exigeNota = false, orden = 1)
    val ERROR_AL_PEDIR = MotivoAnulacion("vr-error-pedir", "Error al pedir", Gastado.NO, exigeNota = false, orden = 4)
    val CAMBIO_DE_IDEA = MotivoAnulacion("vr-cambio-idea", "El cliente cambió de idea", Gastado.SEGUN_ESTADO, exigeNota = false, orden = 5)
    val OTRO = MotivoAnulacion("vr-otro", "Otro", Gastado.SEGUN_ESTADO, exigeNota = true, orden = 7)
    val MOTIVOS = listOf(ROTURA, ERROR_AL_PEDIR, CAMBIO_DE_IDEA, OTRO)

    private val contador = AtomicInteger()

    fun mesaI1(): Cuenta = Cuenta.deMesa("cuenta-1", I1, comensales = 2, ts = T0, actor = ACTOR)

    fun barra(nombre: String = "Paco"): Cuenta = Cuenta.deBarra("cuenta-b", BARRA.id, nombre, T0, ACTOR)

    fun linea(
        producto: Producto,
        formato: Formato = producto.formatos.first(),
        cantidad: Int = 1,
        nota: String? = null,
        id: String = "l-${contador.incrementAndGet()}",
    ): LineaCuenta = LineaCuenta.nueva(id, producto, formato, cantidad, nota, T0, ACTOR)

    /** Generador de identificadores para las operaciones que crean comandas. */
    fun ids(): () -> String {
        val n = AtomicInteger()
        return { "c-${n.incrementAndGet()}" }
    }
}
```

- [ ] **Step 2: Escribir las pruebas que fallan**

`app/src/test/java/es/laterraza/tpv/domain/cuenta/CuentaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CuentaTest {

    private fun servidas(c: Cuenta) = c.copy(lineas = c.lineas.map { it.copy(estado = EstadoLinea.SERVIDA) })

    @Test
    fun `una mesa se abre vacía, sin nombre y en la versión 0`() {
        val c = Ejemplos.mesaI1()
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertEquals(TipoCuenta.MESA, c.tipo)
        assertEquals(0L, c.version)
        assertNull(c.nombre)
        assertEquals(2, c.comensales)
        assertEquals("mesa-i1", c.mesaId)
        assertEquals(Cents.ZERO, c.total())
    }

    @Test
    fun `cero comensales no tiene sentido`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Cuenta.deMesa("c", Ejemplos.I1, comensales = 0, ts = T0, actor = Ejemplos.ACTOR)
        }
    }

    @Test
    fun `la cuenta de barra recorta el nombre y lo limita a 20 caracteres`() {
        assertEquals("Paco", Ejemplos.barra("  Paco  ").nombre)
        assertEquals(Cuenta.LIMITE_NOMBRE, Ejemplos.barra("x".repeat(30)).nombre!!.length)
        assertNull(Ejemplos.barra().mesaId)
    }

    @Test
    fun `la cuenta de barra sin nombre no se abre`() {
        esperaError<ErrorCuenta.NombreObligatorio> { Ejemplos.barra("   ") }
    }

    @Test
    fun `cada línea suma al total y a la versión`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA, cantidad = 2))
            .anadirLinea(Ejemplos.linea(SECRETO))
        assertEquals(Cents.of(12), c.total()) // 2 × 1,50 + 9,00
        assertEquals(2L, c.version)
    }

    @Test
    fun `una línea nueva tiene que llegar pendiente`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA).copy(estado = EstadoLinea.SERVIDA))
        }
    }

    @Test
    fun `añadir en precuenta la devuelve a abierta`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA))
            .pedirPrecuenta(T0 + 1)
            .anadirLinea(Ejemplos.linea(CANA))
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
    }

    @Test
    fun `la precuenta guarda cuándo se pidió`() {
        val c = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).pedirPrecuenta(T0 + 5)
        assertEquals(EstadoCuenta.PRECUENTA, c.estado)
        assertEquals(T0 + 5, c.precuentaTs)
    }

    @Test
    fun `la precuenta sin líneas no tiene sentido`() {
        esperaError<ErrorCuenta.TransicionInvalida> { Ejemplos.mesaI1().pedirPrecuenta(T0) }
    }

    @Test
    fun `invitar pone el precio a cero y guarda el motivo`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, " Cliente habitual ")
        val invitada = c.linea(l.id)
        assertTrue(invitada.esInvitacion)
        assertEquals(Cents.ZERO, invitada.precioUnitario)
        assertEquals("Cliente habitual", invitada.motivoInvitacion)
        assertEquals(Cents.ZERO, c.total())
    }

    @Test
    fun `invitar sin motivo falla`() {
        val l = Ejemplos.linea(SECRETO)
        esperaError<ErrorCuenta.MotivoObligatorio> { Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, "  ") }
    }

    @Test
    fun `no se invita dos veces`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, "Cumpleaños")
        esperaError<ErrorCuenta.TransicionInvalida> { c.invitar(l.id, "Otra vez") }
    }

    @Test
    fun `la nota solo se cambia antes de enviar`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l)
        assertEquals("Al punto", c.anotar(l.id, " Al punto ").linea(l.id).nota)
        esperaError<ErrorCuenta.TransicionInvalida> { servidas(c).anotar(l.id, "Muy hecho") }
    }

    @Test
    fun `no se cobra con líneas sin enviar`() {
        val e = esperaError<ErrorCuenta.LineasSinEnviar> {
            Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).cobrar("v1", T0)
        }
        assertEquals(1, e.cuantas)
    }

    @Test
    fun `al cobrar una cuenta de barra se olvida el nombre`() {
        val c = servidas(Ejemplos.barra("Paco").anadirLinea(Ejemplos.linea(CANA))).cobrar("v1", T0 + 9)
        assertEquals(EstadoCuenta.COBRADA, c.estado)
        assertNull(c.nombre)
        assertEquals("v1", c.ventaId)
        assertEquals(T0 + 9, c.cerradaTs)
    }

    @Test
    fun `una cuenta cobrada ya no admite cambios`() {
        val cobrada = servidas(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))).cobrar("v1", T0)
        esperaError<ErrorCuenta.TransicionInvalida> { cobrada.anadirLinea(Ejemplos.linea(CANA)) }
    }

    @Test
    fun `las líneas anuladas no suman`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA))
            .anadirLinea(Ejemplos.linea(SECRETO))
        val conAnulada = c.copy(lineas = c.lineas.map {
            if (it.productoId == SECRETO.id) it.copy(estado = EstadoLinea.ANULADA) else it
        })
        assertEquals(Cents.of(1, 50), conAnulada.total())
        assertEquals(1, conAnulada.lineasVivas.size)
    }

    @Test
    fun `la versión esperada tiene que coincidir`() {
        esperaError<ErrorCuenta.CuentaModificada> { Ejemplos.mesaI1().exigirVersion(3) }
    }
}
```

- [ ] **Step 3: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.cuenta.CuentaTest"`
Expected: FAIL de compilación («Unresolved reference: Cuenta»).

- [ ] **Step 4: Escribir los estados**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/Estados.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

// En el dominio son `enum` para que el compilador obligue a tratar todos los
// casos. En la base se guardan como texto (ver docs/modelo-datos.md, «Estados
// como String, no como enum»): la conversión está en data/repo/Mapeos.kt.

enum class TipoCuenta { MESA, BARRA }

enum class EstadoCuenta {
    ABIERTA, PRECUENTA, COBRADA, ANULADA;

    /** Una cuenta viva todavía admite cambios y ocupa su mesa. */
    val viva: Boolean get() = this == ABIERTA || this == PRECUENTA
}

enum class EstadoLinea { PENDIENTE, EN_ESPERA, MARCHADA, SERVIDA, ANULADA }

/** Si el producto de una línea anulada se llegó a gastar. En la fase 5 será una merma. */
enum class Gastado { SI, NO, SEGUN_ESTADO }

enum class TipoComanda { COMANDA, MARCHA, ANULACION }
```

- [ ] **Step 5: Escribir los errores**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/ErrorCuenta.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents

/**
 * Errores de negocio. Son excepciones, y no un `Result`, por una razón
 * concreta: dentro de una transacción de Room una excepción deshace todo lo
 * escrito. Un error de negocio a mitad de un cobro no puede dejar media venta.
 *
 * El mensaje es el que ve el camarero.
 */
sealed class ErrorCuenta(mensaje: String) : Exception(mensaje) {

    class MesaOcupada(val mesa: String) :
        ErrorCuenta("La mesa $mesa ya tiene una cuenta abierta")

    class CuentaModificada(val esperada: Long, val actual: Long) :
        ErrorCuenta("La cuenta ha cambiado desde otro sitio; revisa los cambios y repite")

    class MotivoObligatorio(detalle: String) : ErrorCuenta(detalle)

    class TransicionInvalida(detalle: String) : ErrorCuenta(detalle)

    class ImporteInsuficiente(val total: Cents, val entregado: Cents) :
        ErrorCuenta("Faltan ${(total - entregado).format()}: entregado ${entregado.format()}, total ${total.format()}")

    class LineasSinEnviar(val cuantas: Int) :
        ErrorCuenta("Quedan $cuantas líneas sin enviar: envíalas o anúlalas antes de cobrar")

    class NombreObligatorio : ErrorCuenta("La cuenta de barra necesita un nombre o un apodo")

    class NoEncontrado(que: String) : ErrorCuenta("No existe $que")
}
```

- [ ] **Step 6: Escribir el actor y la anulación**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/Actor.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

/** Quién hace algo y desde qué dispositivo. Todo cambio lo lleva. */
data class Actor(val empleadoId: String, val dispositivoId: String)

/** Datos de una anulación: nada se borra, se anula con motivo, con quién y con cuándo. */
data class Anulacion(val ts: Long, val motivoId: String, val nota: String?, val empleadoId: String)
```

- [ ] **Step 7: Escribir el motivo de anulación**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/MotivoAnulacion.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

/** Motivo de la lista cerrada `void_reasons`. */
data class MotivoAnulacion(
    val id: String,
    val texto: String,
    val gastado: Gastado,
    val exigeNota: Boolean,
    val orden: Int = 0,
) {
    /**
     * Si el producto se gastó. Con SEGUN_ESTADO, se gastó si la cocina o la
     * barra ya lo estaban preparando o lo habían servido.
     */
    fun seGasto(estado: EstadoLinea): Boolean = when (gastado) {
        Gastado.SI -> true
        Gastado.NO -> false
        Gastado.SEGUN_ESTADO -> estado == EstadoLinea.MARCHADA || estado == EstadoLinea.SERVIDA
    }

    /** Devuelve la nota limpia, o null; falla si el motivo la exige y no la hay. */
    fun validarNota(nota: String?): String? {
        val limpia = nota?.trim()?.takeIf { it.isNotEmpty() }
        if (exigeNota && limpia == null) {
            throw ErrorCuenta.MotivoObligatorio("El motivo «$texto» exige una nota")
        }
        return limpia
    }
}
```

- [ ] **Step 8: Escribir la línea**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/LineaCuenta.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Línea de una cuenta.
 *
 * Nombre, formato, precio, coste e IVA son **instantáneas**: si la carta cambia
 * después, lo ya pedido no cambia (ver la especificación, §2.3).
 */
data class LineaCuenta(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioUnitario: Cents,
    val costeUnitario: Cents?,
    val iva: VatRate,
    val nota: String?,
    val paseId: String,
    val puestoId: String,
    val creadaTs: Long,
    val creadaPor: Actor,
    val estado: EstadoLinea = EstadoLinea.PENDIENTE,
    val esInvitacion: Boolean = false,
    val motivoInvitacion: String? = null,
    val enviadaTs: Long? = null,
    val marchadaTs: Long? = null,
    val anulacion: Anulacion? = null,
) {
    init {
        require(cantidad > 0) { "La cantidad tiene que ser positiva: $cantidad" }
    }

    val viva: Boolean get() = estado != EstadoLinea.ANULADA

    /** Lo que suma a la cuenta. Una anulada no suma; una invitada suma 0 porque su precio ya es 0. */
    val importe: Cents get() = if (viva) precioUnitario * cantidad else Cents.ZERO

    companion object {
        fun nueva(
            id: String,
            producto: Producto,
            formato: Formato,
            cantidad: Int,
            nota: String?,
            ts: Long,
            actor: Actor,
        ) = LineaCuenta(
            id = id,
            productoId = producto.id,
            formatoId = formato.id,
            nombre = producto.nombre,
            nombreFormato = formato.nombre,
            cantidad = cantidad,
            precioUnitario = formato.precio,
            costeUnitario = formato.coste,
            iva = producto.iva,
            nota = nota?.trim()?.takeIf { it.isNotEmpty() },
            paseId = producto.paseId,
            puestoId = producto.puestoId,
            creadaTs = ts,
            creadaPor = actor,
        )
    }
}
```

- [ ] **Step 9: Escribir la cuenta**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/Cuenta.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.sala.Mesa

/**
 * Cuenta de una mesa o de un cliente de barra.
 *
 * Es inmutable: cada operación devuelve una cuenta nueva con `version + 1`. Los
 * casos de uso guardan comparando la versión que leyeron con la de la base, y
 * así dos dispositivos no se pisan los cambios sin enterarse.
 */
data class Cuenta(
    val id: String,
    val tipo: TipoCuenta,
    val mesaId: String?,
    val zonaId: String,
    /** Nombre de pila o apodo. Solo en barra; se borra al cerrar la cuenta. */
    val nombre: String?,
    val comensales: Int?,
    val estado: EstadoCuenta,
    val version: Long,
    val abiertaTs: Long,
    val abiertaPor: Actor,
    val primerEnvioTs: Long? = null,
    val precuentaTs: Long? = null,
    val cerradaTs: Long? = null,
    val ventaId: String? = null,
    val anulacion: Anulacion? = null,
    val lineas: List<LineaCuenta> = emptyList(),
) {
    val lineasVivas: List<LineaCuenta> get() = lineas.filter { it.viva }

    fun total(): Cents = lineas.fold(Cents.ZERO) { acc, l -> acc + l.importe }

    fun linea(id: String): LineaCuenta =
        lineas.firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("la línea $id")

    fun exigirVersion(esperada: Long) {
        if (version != esperada) throw ErrorCuenta.CuentaModificada(esperada, version)
    }

    /** Añade una línea. Si la cuenta estaba en PRECUENTA, vuelve a ABIERTA. */
    fun anadirLinea(linea: LineaCuenta): Cuenta {
        exigirViva("añadir una línea")
        if (linea.estado != EstadoLinea.PENDIENTE) {
            throw ErrorCuenta.TransicionInvalida("Una línea nueva empieza sin enviar")
        }
        return copy(estado = EstadoCuenta.ABIERTA, lineas = lineas + linea).siguienteVersion()
    }

    /** Cambia la nota de una línea. Solo antes de enviarla: lo enviado ya está en cocina. */
    fun anotar(lineaId: String, nota: String?): Cuenta {
        exigirViva("cambiar una nota")
        val l = linea(lineaId)
        if (l.estado != EstadoLinea.PENDIENTE) {
            throw ErrorCuenta.TransicionInvalida("La nota solo se cambia antes de enviar")
        }
        return copy(lineas = reemplazar(l.copy(nota = nota?.trim()?.takeIf { it.isNotEmpty() })))
            .siguienteVersion()
    }

    /**
     * Invita una línea: precio 0 y el motivo. El precio original no se pierde,
     * queda en el evento de auditoría que escribe el caso de uso.
     */
    fun invitar(lineaId: String, motivo: String): Cuenta {
        exigirViva("invitar")
        val limpio = motivo.trim()
        if (limpio.isEmpty()) throw ErrorCuenta.MotivoObligatorio("La invitación necesita un motivo")
        val l = linea(lineaId)
        if (!l.viva || l.esInvitacion) {
            throw ErrorCuenta.TransicionInvalida("La línea ${l.nombre} no se puede invitar")
        }
        val invitada = l.copy(precioUnitario = Cents.ZERO, esInvitacion = true, motivoInvitacion = limpio)
        return copy(lineas = reemplazar(invitada)).siguienteVersion()
    }

    fun pedirPrecuenta(ts: Long): Cuenta {
        exigirViva("pedir la precuenta")
        if (lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        return copy(estado = EstadoCuenta.PRECUENTA, precuentaTs = ts).siguienteVersion()
    }

    /**
     * Cierra la cuenta como cobrada. Exige que no quede nada sin enviar: lo
     * pendiente o se envía o se anula, para que la cocina y la venta cuadren.
     */
    fun cobrar(ventaId: String, ts: Long): Cuenta {
        exigirViva("cobrar")
        val pendientes = lineas.count { it.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        if (lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        // El nombre de barra es un dato personal que ya no hace falta: se
        // olvida al cerrar (RGPD, minimización de datos). Nunca va al ticket.
        return copy(estado = EstadoCuenta.COBRADA, cerradaTs = ts, ventaId = ventaId, nombre = null)
            .siguienteVersion()
    }

    private fun exigirViva(accion: String) {
        if (!estado.viva) throw ErrorCuenta.TransicionInvalida("No se puede $accion en una cuenta ${estado.name}")
    }

    private fun reemplazar(nueva: LineaCuenta) = lineas.map { if (it.id == nueva.id) nueva else it }

    private fun siguienteVersion() = copy(version = version + 1)

    companion object {
        const val LIMITE_NOMBRE = 20

        fun deMesa(id: String, mesa: Mesa, comensales: Int?, ts: Long, actor: Actor): Cuenta {
            if (comensales != null && comensales <= 0) {
                throw ErrorCuenta.TransicionInvalida("Los comensales tienen que ser al menos 1")
            }
            return Cuenta(
                id = id, tipo = TipoCuenta.MESA, mesaId = mesa.id, zonaId = mesa.zonaId,
                nombre = null, comensales = comensales, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor,
            )
        }

        fun deBarra(id: String, zonaId: String, nombre: String, ts: Long, actor: Actor): Cuenta {
            val limpio = nombre.trim().take(LIMITE_NOMBRE)
            if (limpio.isEmpty()) throw ErrorCuenta.NombreObligatorio()
            return Cuenta(
                id = id, tipo = TipoCuenta.BARRA, mesaId = null, zonaId = zonaId,
                nombre = limpio, comensales = null, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor,
            )
        }
    }
}
```

- [ ] **Step 10: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.cuenta.CuentaTest"`
Expected: PASS (18 pruebas).

- [ ] **Step 11: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/cuenta app/src/test/java/es/laterraza/tpv/domain/Ejemplos.kt app/src/test/java/es/laterraza/tpv/domain/cuenta
git commit -m "Cuenta inmutable con versión, líneas e invitaciones

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Envío, pases, anulaciones y comandas por puesto

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/cuenta/ComandaPuesto.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/domain/cuenta/Cuenta.kt` (métodos nuevos antes de `private fun exigirViva`)
- Test: `app/src/test/java/es/laterraza/tpv/domain/cuenta/EnvioTest.kt`

**Interfaces:**
- Consumes: `Cuenta`, `LineaCuenta`, `MotivoAnulacion`, `Actor`, `Anulacion` (tarea 3); `Pase`, `Puesto` (tarea 2).
- Produces:
  - `data class LineaComanda(val lineaId: String, val formatoId: String, val nombre: String, val nombreFormato: String, val cantidad: Int, val nota: String?)` con `LineaComanda.de(linea: LineaCuenta)`.
  - `data class FilaComanda(val nombre: String, val nombreFormato: String, val cantidad: Int, val nota: String?)`
  - `data class ComandaPuesto(val id: String, val cuentaId: String, val puestoId: String, val tipo: TipoComanda, val ts: Long, val empleadoId: String, val lineas: List<LineaComanda>)` con `agrupada(): List<FilaComanda>`.
  - `data class Cambio(val cuenta: Cuenta, val comandas: List<ComandaPuesto> = emptyList())`
  - En `Cuenta`: `enviar(pases: Map<String, Pase>, puestos: Map<String, Puesto>, ts: Long, actor: Actor, nuevoId: () -> String): Cambio`, `marcharPase(paseId: String, ts: Long, actor: Actor, nuevoId: () -> String): Cambio`, `marcarServida(lineaId: String): Cuenta`, `anularLinea(lineaId: String, motivo: MotivoAnulacion, nota: String?, ts: Long, actor: Actor, nuevoId: () -> String): Cambio`, `anular(motivo: MotivoAnulacion, nota: String?, ts: Long, actor: Actor, nuevoId: () -> String): Cambio`, `pasesEnEspera(): Set<String>`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`app/src/test/java/es/laterraza/tpv/domain/cuenta/EnvioTest.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.ACTOR
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.COCINA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.PUESTO_BARRA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.SEGUNDOS
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvioTest {

    private val ids = Ejemplos.ids()

    private fun enviar(c: Cuenta, ts: Long = T0 + 1) =
        c.enviar(Ejemplos.PASES, Ejemplos.PUESTOS, ts, ACTOR, ids)

    @Test
    fun `al enviar, cada línea pasa al estado que marca su pase`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val r = enviar(Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(secreto))
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(cana.id).estado)
        assertEquals(EstadoLinea.EN_ESPERA, r.cuenta.linea(secreto.id).estado)
        assertEquals(T0 + 1, r.cuenta.linea(secreto.id).enviadaTs)
        assertEquals(T0 + 1, r.cuenta.primerEnvioTs)
        assertEquals(setOf(SEGUNDOS.id), r.cuenta.pasesEnEspera())
    }

    @Test
    fun `se crea una comanda por puesto`() {
        val r = enviar(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).anadirLinea(Ejemplos.linea(SECRETO)))
        assertEquals(setOf(PUESTO_BARRA.id, COCINA.id), r.comandas.map { it.puestoId }.toSet())
        assertTrue(r.comandas.all { it.tipo == TipoComanda.COMANDA })
    }

    @Test
    fun `el primer envío no se sobrescribe`() {
        val primera = enviar(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)), ts = T0 + 1).cuenta
        val segunda = enviar(primera.anadirLinea(Ejemplos.linea(CANA)), ts = T0 + 50).cuenta
        assertEquals(T0 + 1, segunda.primerEnvioTs)
    }

    @Test
    fun `en barra, la bebida que sirve el barman no genera comanda`() {
        val cana = Ejemplos.linea(CANA)
        val ensalada = Ejemplos.linea(ENSALADA)
        val r = enviar(Ejemplos.barra().anadirLinea(cana).anadirLinea(ensalada))
        assertEquals(EstadoLinea.SERVIDA, r.cuenta.linea(cana.id).estado)
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(ensalada.id).estado)
        assertEquals(listOf(COCINA.id), r.comandas.map { it.puestoId })
    }

    @Test
    fun `sin nada pendiente no se envía`() {
        esperaError<ErrorCuenta.TransicionInvalida> { enviar(Ejemplos.mesaI1()) }
    }

    @Test
    fun `marchar un pase pasa a marchada lo que esperaba y avisa al puesto`() {
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(secreto)).cuenta
        val r = enviada.marcharPase(SEGUNDOS.id, T0 + 2, ACTOR, ids)
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(secreto.id).estado)
        assertEquals(T0 + 2, r.cuenta.linea(secreto.id).marchadaTs)
        assertEquals(TipoComanda.MARCHA, r.comandas.single().tipo)
        assertEquals(COCINA.id, r.comandas.single().puestoId)
        assertEquals(enviada.version + 1, r.cuenta.version)
    }

    @Test
    fun `marchar un pase sin nada en espera falla`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Ejemplos.mesaI1().marcharPase(SEGUNDOS.id, T0, ACTOR, ids)
        }
    }

    @Test
    fun `solo se sirve lo que está marchado`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(secreto)).cuenta
        assertEquals(EstadoLinea.SERVIDA, enviada.marcarServida(cana.id).linea(cana.id).estado)
        esperaError<ErrorCuenta.TransicionInvalida> { enviada.marcarServida(secreto.id) }
    }

    @Test
    fun `anular una línea pendiente no avisa a nadie y la conserva`() {
        val cana = Ejemplos.linea(CANA)
        val r = Ejemplos.mesaI1().anadirLinea(cana)
            .anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0 + 3, ACTOR, ids)
        val anulada = r.cuenta.linea(cana.id)
        assertEquals(EstadoLinea.ANULADA, anulada.estado)
        assertEquals(Anulacion(T0 + 3, "vr-error-pedir", null, ACTOR.empleadoId), anulada.anulacion)
        assertTrue(r.comandas.isEmpty())
        assertEquals(Cents.ZERO, r.cuenta.total())
    }

    @Test
    fun `anular una línea marchada manda un NO PREPARAR a su puesto`() {
        val cana = Ejemplos.linea(CANA)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(cana)).cuenta
        val r = enviada.anularLinea(cana.id, Ejemplos.ROTURA, null, T0 + 3, ACTOR, ids)
        val aviso = r.comandas.single()
        assertEquals(TipoComanda.ANULACION, aviso.tipo)
        assertEquals(PUESTO_BARRA.id, aviso.puestoId)
        assertEquals(cana.id, aviso.lineas.single().lineaId)
    }

    @Test
    fun `el motivo Otro exige nota`() {
        val cana = Ejemplos.linea(CANA)
        val c = Ejemplos.mesaI1().anadirLinea(cana)
        esperaError<ErrorCuenta.MotivoObligatorio> { c.anularLinea(cana.id, Ejemplos.OTRO, "  ", T0, ACTOR, ids) }
        val r = c.anularLinea(cana.id, Ejemplos.OTRO, " Se equivocó de mesa ", T0, ACTOR, ids)
        assertEquals("Se equivocó de mesa", r.cuenta.linea(cana.id).anulacion?.nota)
    }

    @Test
    fun `una línea anulada no se vuelve a anular`() {
        val cana = Ejemplos.linea(CANA)
        val c = Ejemplos.mesaI1().anadirLinea(cana)
            .anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0, ACTOR, ids).cuenta
        esperaError<ErrorCuenta.TransicionInvalida> {
            c.anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0, ACTOR, ids)
        }
    }

    @Test
    fun `anular la cuenta anula todas sus líneas vivas con el mismo motivo`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.barra().anadirLinea(cana).anadirLinea(secreto)).cuenta
        val r = enviada.anular(Ejemplos.CAMBIO_DE_IDEA, null, T0 + 9, ACTOR, ids)
        assertEquals(EstadoCuenta.ANULADA, r.cuenta.estado)
        assertEquals(T0 + 9, r.cuenta.cerradaTs)
        assertTrue(r.cuenta.lineas.all { it.estado == EstadoLinea.ANULADA && it.anulacion?.motivoId == "vr-cambio-idea" })
        assertEquals(null, r.cuenta.nombre)
        // La caña de barra se sirvió sin comanda; solo el secreto, en espera en cocina, recibe el NO PREPARAR.
        assertEquals(listOf(COCINA.id), r.comandas.map { it.puestoId })
        assertTrue(r.comandas.all { it.tipo == TipoComanda.ANULACION })
    }

    @Test
    fun `la comanda agrupa mismo producto, formato y nota`() {
        val comanda = ComandaPuesto(
            id = "c", cuentaId = "cuenta", puestoId = COCINA.id, tipo = TipoComanda.COMANDA,
            ts = T0, empleadoId = "e",
            lineas = listOf(
                LineaComanda("l1", "fmt-secreto-plato", "Secreto ibérico", "Plato", 1, null),
                LineaComanda("l2", "fmt-secreto-plato", "Secreto ibérico", "Plato", 2, null),
                LineaComanda("l3", "fmt-secreto-plato", "Secreto ibérico", "Plato", 1, "Poco hecho"),
                LineaComanda("l4", "fmt-secreto-racion", "Secreto ibérico", "Ración", 1, null),
            ),
        )
        assertEquals(
            listOf(
                FilaComanda("Secreto ibérico", "Plato", 3, null),
                FilaComanda("Secreto ibérico", "Plato", 1, "Poco hecho"),
                FilaComanda("Secreto ibérico", "Ración", 1, null),
            ),
            comanda.agrupada(),
        )
    }

    @Test
    fun `si se gastó depende del motivo y del estado de la línea`() {
        assertTrue(Ejemplos.ROTURA.seGasto(EstadoLinea.PENDIENTE))
        assertFalse(Ejemplos.ERROR_AL_PEDIR.seGasto(EstadoLinea.SERVIDA))
        assertFalse(Ejemplos.CAMBIO_DE_IDEA.seGasto(EstadoLinea.EN_ESPERA))
        assertTrue(Ejemplos.CAMBIO_DE_IDEA.seGasto(EstadoLinea.MARCHADA))
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.cuenta.EnvioTest"`
Expected: FAIL de compilación («Unresolved reference: enviar», «Unresolved reference: ComandaPuesto»).

- [ ] **Step 3: Escribir las comandas**

`app/src/main/java/es/laterraza/tpv/domain/cuenta/ComandaPuesto.kt`:

```kotlin
package es.laterraza.tpv.domain.cuenta

/**
 * Comanda, marcha o anulación para un puesto. En la fase 1 se guarda sin
 * imprimir; deja constancia de qué se mandó a cada puesto y la fase 2 imprimirá
 * a partir de ella.
 */
data class ComandaPuesto(
    val id: String,
    val cuentaId: String,
    val puestoId: String,
    val tipo: TipoComanda,
    val ts: Long,
    val empleadoId: String,
    val lineas: List<LineaComanda>,
) {
    init {
        require(lineas.isNotEmpty()) { "Una comanda sin líneas no se manda" }
    }

    /** Como se imprimirá: mismo producto, formato y nota en una sola fila, en el orden en que se pidió. */
    fun agrupada(): List<FilaComanda> =
        lineas.groupBy { it.formatoId to it.nota }.values.map { grupo ->
            val primera = grupo.first()
            FilaComanda(primera.nombre, primera.nombreFormato, grupo.sumOf { it.cantidad }, primera.nota)
        }
}

data class LineaComanda(
    val lineaId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val nota: String?,
) {
    companion object {
        fun de(l: LineaCuenta) = LineaComanda(l.id, l.formatoId, l.nombre, l.nombreFormato, l.cantidad, l.nota)
    }
}

data class FilaComanda(val nombre: String, val nombreFormato: String, val cantidad: Int, val nota: String?)

/** Resultado de una operación: la cuenta nueva y lo que hay que avisar a los puestos. */
data class Cambio(val cuenta: Cuenta, val comandas: List<ComandaPuesto> = emptyList())
```

- [ ] **Step 4: Añadir las operaciones a la cuenta**

En `app/src/main/java/es/laterraza/tpv/domain/cuenta/Cuenta.kt`, añadir el import:

```kotlin
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
```

E insertar justo antes de `private fun exigirViva(accion: String)`:

```kotlin
    /** Pases que tienen algo EN_ESPERA, para el botón «Marchar pase». */
    fun pasesEnEspera(): Set<String> =
        lineas.filter { it.estado == EstadoLinea.EN_ESPERA }.map { it.paseId }.toSet()

    /**
     * Envía lo PENDIENTE. Cada línea pasa a:
     * - SERVIDA, en una cuenta de barra cuyo puesto no avisa de los pedidos de
     *   barra (la bebida que sirve el barman en el momento);
     * - MARCHADA, si su pase marcha al enviar;
     * - EN_ESPERA, si no.
     *
     * Crea una comanda por puesto con todo lo enviado salvo lo servido en el acto.
     */
    fun enviar(
        pases: Map<String, Pase>,
        puestos: Map<String, Puesto>,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): Cambio {
        exigirViva("enviar")
        val pendientes = lineas.filter { it.estado == EstadoLinea.PENDIENTE }
        if (pendientes.isEmpty()) throw ErrorCuenta.TransicionInvalida("No hay nada pendiente de enviar")

        fun servidaEnElActo(l: LineaCuenta): Boolean {
            val puesto = puestos[l.puestoId] ?: throw ErrorCuenta.NoEncontrado("el puesto ${l.puestoId}")
            return tipo == TipoCuenta.BARRA && !puesto.avisaPedidosBarra
        }

        val enviadas = lineas.map { l ->
            when {
                l.estado != EstadoLinea.PENDIENTE -> l
                servidaEnElActo(l) -> l.copy(estado = EstadoLinea.SERVIDA, enviadaTs = ts)
                (pases[l.paseId] ?: throw ErrorCuenta.NoEncontrado("el pase ${l.paseId}")).marchaAlEnviar ->
                    l.copy(estado = EstadoLinea.MARCHADA, enviadaTs = ts, marchadaTs = ts)
                else -> l.copy(estado = EstadoLinea.EN_ESPERA, enviadaTs = ts)
            }
        }
        val comandas = comandasPorPuesto(pendientes.filterNot(::servidaEnElActo), TipoComanda.COMANDA, ts, actor, nuevoId)
        return Cambio(copy(lineas = enviadas, primerEnvioTs = primerEnvioTs ?: ts).siguienteVersion(), comandas)
    }

    /** Marcha un pase: lo EN_ESPERA de ese pase pasa a MARCHADA y se avisa a cada puesto. */
    fun marcharPase(paseId: String, ts: Long, actor: Actor, nuevoId: () -> String): Cambio {
        exigirViva("marchar un pase")
        val enEspera = lineas.filter { it.estado == EstadoLinea.EN_ESPERA && it.paseId == paseId }
        if (enEspera.isEmpty()) throw ErrorCuenta.TransicionInvalida("No hay nada en espera en ese pase")
        val ids = enEspera.map { it.id }.toSet()
        val marchadas = lineas.map {
            if (it.id in ids) it.copy(estado = EstadoLinea.MARCHADA, marchadaTs = ts) else it
        }
        return Cambio(
            copy(lineas = marchadas).siguienteVersion(),
            comandasPorPuesto(enEspera, TipoComanda.MARCHA, ts, actor, nuevoId),
        )
    }

    fun marcarServida(lineaId: String): Cuenta {
        exigirViva("servir")
        val l = linea(lineaId)
        if (l.estado != EstadoLinea.MARCHADA) {
            throw ErrorCuenta.TransicionInvalida("Solo se sirve lo que está marchado")
        }
        return copy(lineas = reemplazar(l.copy(estado = EstadoLinea.SERVIDA))).siguienteVersion()
    }

    /**
     * Anula una línea con motivo; nunca se borra. Si el puesto ya la estaba
     * esperando o preparando, se le manda una ANULACION («NO PREPARAR»).
     */
    fun anularLinea(
        lineaId: String,
        motivo: MotivoAnulacion,
        nota: String?,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): Cambio {
        exigirViva("anular una línea")
        val l = linea(lineaId)
        if (!l.viva) throw ErrorCuenta.TransicionInvalida("La línea ya está anulada")
        val anulada = l.copy(
            estado = EstadoLinea.ANULADA,
            anulacion = Anulacion(ts, motivo.id, motivo.validarNota(nota), actor.empleadoId),
        )
        val avisos = if (l.estado in AVISAN_AL_PUESTO) {
            comandasPorPuesto(listOf(l), TipoComanda.ANULACION, ts, actor, nuevoId)
        } else {
            emptyList()
        }
        return Cambio(copy(lineas = reemplazar(anulada)).siguienteVersion(), avisos)
    }

    /** Anula la cuenta entera y todas sus líneas vivas con el mismo motivo. */
    fun anular(motivo: MotivoAnulacion, nota: String?, ts: Long, actor: Actor, nuevoId: () -> String): Cambio {
        exigirViva("anular la cuenta")
        val anulacion = Anulacion(ts, motivo.id, motivo.validarNota(nota), actor.empleadoId)
        val avisar = lineas.filter { it.estado in AVISAN_AL_PUESTO }
        val anuladas = lineas.map {
            if (it.viva) it.copy(estado = EstadoLinea.ANULADA, anulacion = anulacion) else it
        }
        // También se olvida el nombre de barra, por lo mismo que al cobrar.
        val cuenta = copy(
            estado = EstadoCuenta.ANULADA, cerradaTs = ts, anulacion = anulacion,
            nombre = null, lineas = anuladas,
        ).siguienteVersion()
        return Cambio(cuenta, comandasPorPuesto(avisar, TipoComanda.ANULACION, ts, actor, nuevoId))
    }

    private fun comandasPorPuesto(
        de: List<LineaCuenta>,
        tipo: TipoComanda,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): List<ComandaPuesto> =
        de.groupBy { it.puestoId }.map { (puestoId, ls) ->
            ComandaPuesto(nuevoId(), id, puestoId, tipo, ts, actor.empleadoId, ls.map(LineaComanda::de))
        }
```

Y dentro de `companion object`, bajo `const val LIMITE_NOMBRE = 20`:

```kotlin
        /** Estados en los que el puesto ya tiene la línea y hay que avisarle si se anula. */
        private val AVISAN_AL_PUESTO = setOf(EstadoLinea.EN_ESPERA, EstadoLinea.MARCHADA)
```

- [ ] **Step 5: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.cuenta.*"`
Expected: PASS (las 18 de `CuentaTest` y las 15 de `EnvioTest`).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/cuenta app/src/test/java/es/laterraza/tpv/domain/cuenta/EnvioTest.kt
git commit -m "Envío por pases, anulaciones y comandas por puesto

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Venta, IVA, pago y aviso de los 3.000 €

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/venta/Desglose.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/venta/VentaTest.kt`

**Interfaces:**
- Consumes: `Cuenta`, `LineaCuenta`, `Actor`, `ErrorCuenta.ImporteInsuficiente` (tarea 3); `Cents`, `VatRate`.
- Produces:
  - `data class DesgloseIva(val iva: VatRate, val base: Cents, val cuota: Cents, val total: Cents)`
  - `fun desglosarIva(importes: List<Pair<VatRate, Cents>>): List<DesgloseIva>` y `fun Cuenta.desgloseIva(): List<DesgloseIva>`.
  - `enum class MetodoPago { EFECTIVO, TARJETA, TARJETA_MANUAL, A_CUENTA }`
  - `data class Pago(val metodo: MetodoPago, val importe: Cents, val entregado: Cents?, val cambio: Cents?)` con `Pago.efectivo(total, entregado)` y `Pago.cambio(total, entregado): Cents?`.
  - `data class LineaVenta(val id: String, val productoId: String, val formatoId: String, val nombre: String, val nombreFormato: String, val cantidad: Int, val precioUnitario: Cents, val costeUnitario: Cents?, val iva: VatRate, val esInvitacion: Boolean)` con `val importe`.
  - `data class Venta(val id: String, val serieId: String, val numero: Long, val cuentaId: String, val ts: Long, val empleadoId: String, val dispositivoId: String, val lineas: List<LineaVenta>, val pago: Pago)` con `ticket`, `total`, `desglose`, `base`, `cuota`, `superaLimiteSimplificada`, y en el `companion`: `LIMITE_SIMPLIFICADA`, `superaLimite(total)`, `numeroDeTicket(serie, numero)`, `deCuenta(cuenta, id, serieId, numero, ts, actor, pago, nuevoId)`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`app/src/test/java/es/laterraza/tpv/domain/venta/VentaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.ACTOR
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VentaTest {

    @Test
    fun `el número de ticket lleva la serie y seis cifras`() {
        assertEquals("T-000001", Venta.numeroDeTicket("T", 1))
        assertEquals("T-123456", Venta.numeroDeTicket("T", 123_456))
    }

    @Test
    fun `desglose de IVA con precios que ya lo incluyen`() {
        val d = desglosarIva(listOf(VatRate.REDUCED to Cents.of(21))).single()
        assertEquals(Cents(1909), d.base)
        assertEquals(Cents(191), d.cuota)
        assertEquals(Cents.of(21), d.total)
    }

    @Test
    fun `cada tipo de IVA se desglosa por separado, de mayor a menor`() {
        val d = desglosarIva(listOf(VatRate.REDUCED to Cents.of(11), VatRate.GENERAL to Cents.of(5)))
        assertEquals(listOf(21, 10), d.map { it.iva.percent })
        assertEquals(Cents(413), d[0].base)
        assertEquals(Cents(87), d[0].cuota)
        assertEquals(Cents(1000), d[1].base)
        assertEquals(Cents(100), d[1].cuota)
    }

    @Test
    fun `el IVA se calcula sobre la suma de cada tipo y no línea a línea`() {
        // Línea a línea: 3 × 136 = 408. Sobre la suma: 450 / 1,10 = 409,09 → 409.
        val d = desglosarIva(List(3) { VatRate.REDUCED to Cents.of(1, 50) }).single()
        assertEquals(Cents(409), d.base)
        assertEquals(Cents(41), d.cuota)
    }

    @Test
    fun `el cambio es lo entregado menos el total`() {
        val pago = Pago.efectivo(Cents.of(21), Cents.of(50))
        assertEquals(MetodoPago.EFECTIVO, pago.metodo)
        assertEquals(Cents.of(29), pago.cambio)
        assertEquals(Cents.of(29), Pago.cambio(Cents.of(21), Cents.of(50)))
        assertNull(Pago.cambio(Cents.of(21), Cents.of(20)))
    }

    @Test
    fun `con menos dinero que el total no se cobra`() {
        val e = esperaError<ErrorCuenta.ImporteInsuficiente> { Pago.efectivo(Cents.of(21), Cents.of(20)) }
        assertEquals(Cents.of(21), e.total)
    }

    @Test
    fun `el aviso de factura completa salta por encima de 3000 euros`() {
        assertFalse(Venta.superaLimite(Cents.of(3000)))
        assertTrue(Venta.superaLimite(Cents.of(3000, 1)))
    }

    @Test
    fun `la venta copia solo las líneas vivas y conserva las invitaciones`() {
        val cana = Ejemplos.linea(CANA, cantidad = 2)
        val ensalada = Ejemplos.linea(ENSALADA)
        val secreto = Ejemplos.linea(SECRETO)
        val base = Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(ensalada).anadirLinea(secreto)
            .invitar(secreto.id, "Cumpleaños")
        val cuenta = base.copy(lineas = base.lineas.map {
            if (it.id == ensalada.id) it.copy(estado = EstadoLinea.ANULADA) else it.copy(estado = EstadoLinea.SERVIDA)
        })
        val ids = Ejemplos.ids()
        val venta = Venta.deCuenta(
            cuenta, id = "v1", serieId = "T", numero = 1, ts = T0, actor = ACTOR,
            pago = Pago.efectivo(cuenta.total(), Cents.of(5)), nuevoId = ids,
        )
        assertEquals("T-000001", venta.ticket)
        assertEquals(2, venta.lineas.size)
        assertEquals(Cents.of(3), venta.total)
        assertTrue(venta.lineas.single { it.productoId == SECRETO.id }.esInvitacion)
        assertEquals(Cents.ZERO, venta.lineas.single { it.productoId == SECRETO.id }.importe)
        assertEquals(venta.total, venta.base + venta.cuota)
        assertEquals(cuenta.desgloseIva(), venta.desglose)
    }

    @Test
    fun `el pago tiene que cuadrar con el total`() {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))
        esperaError<IllegalArgumentException> {
            Venta.deCuenta(cuenta, "v", "T", 1, T0, ACTOR, Pago.efectivo(Cents.of(9), Cents.of(10)), Ejemplos.ids())
        }
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.venta.VentaTest"`
Expected: FAIL de compilación («Unresolved reference: Venta»).

- [ ] **Step 3: Escribir el desglose**

`app/src/main/java/es/laterraza/tpv/domain/venta/Desglose.kt`:

```kotlin
package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

data class DesgloseIva(val iva: VatRate, val base: Cents, val cuota: Cents, val total: Cents)

/**
 * Agrupa los importes (con IVA incluido) por tipo y descompone cada grupo.
 *
 * Se suma primero y se descompone después, no línea a línea: así el redondeo
 * se hace una vez por tipo y base + cuota cuadran con el total del ticket.
 */
fun desglosarIva(importes: List<Pair<VatRate, Cents>>): List<DesgloseIva> =
    importes
        .groupBy({ it.first }, { it.second })
        .map { (iva, cantidades) ->
            val d = iva.splitIncludingVat(cantidades.fold(Cents.ZERO) { acc, c -> acc + c })
            DesgloseIva(iva, d.net, d.tax, d.gross)
        }
        .sortedByDescending { it.iva.percent }

fun Cuenta.desgloseIva(): List<DesgloseIva> = desglosarIva(lineasVivas.map { it.iva to it.importe })
```

- [ ] **Step 4: Escribir la venta y el pago**

`app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt`:

```kotlin
package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import java.util.Locale

/** `A_CUENTA` queda reservado para el fiado de la fase 4. En la fase 1 solo se usa EFECTIVO. */
enum class MetodoPago { EFECTIVO, TARJETA, TARJETA_MANUAL, A_CUENTA }

data class Pago(val metodo: MetodoPago, val importe: Cents, val entregado: Cents?, val cambio: Cents?) {
    companion object {
        fun efectivo(total: Cents, entregado: Cents): Pago {
            if (entregado < total) throw ErrorCuenta.ImporteInsuficiente(total, entregado)
            return Pago(MetodoPago.EFECTIVO, total, entregado, entregado - total)
        }

        /** El cambio que hay que dar, o null si todavía falta dinero. */
        fun cambio(total: Cents, entregado: Cents): Cents? = if (entregado >= total) entregado - total else null
    }
}

data class LineaVenta(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioUnitario: Cents,
    val costeUnitario: Cents?,
    val iva: VatRate,
    val esInvitacion: Boolean,
) {
    val importe: Cents get() = precioUnitario * cantidad
}

/**
 * Venta cobrada. Es inmutable: una vez emitida no se toca, se rectifica en una
 * serie aparte (RD 1619/2012, arts. 6 y 15; fase 4).
 */
data class Venta(
    val id: String,
    val serieId: String,
    val numero: Long,
    val cuentaId: String,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val lineas: List<LineaVenta>,
    val pago: Pago,
) {
    val ticket: String get() = numeroDeTicket(serieId, numero)
    val total: Cents get() = lineas.fold(Cents.ZERO) { acc, l -> acc + l.importe }
    val desglose: List<DesgloseIva> get() = desglosarIva(lineas.map { it.iva to it.importe })
    val base: Cents get() = desglose.fold(Cents.ZERO) { acc, d -> acc + d.base }
    val cuota: Cents get() = desglose.fold(Cents.ZERO) { acc, d -> acc + d.cuota }
    val superaLimiteSimplificada: Boolean get() = superaLimite(total)

    companion object {
        /**
         * Límite de la factura simplificada en hostelería: RD 1619/2012, art.
         * 4.2 (pendiente de verificar en el BOE). Por encima se avisa de que
         * conviene una factura completa, pero no se impide cobrar.
         */
        val LIMITE_SIMPLIFICADA: Cents = Cents.of(3000)

        fun superaLimite(total: Cents): Boolean = total > LIMITE_SIMPLIFICADA

        fun numeroDeTicket(serie: String, numero: Long): String =
            String.format(Locale.ROOT, "%s-%06d", serie, numero)

        /** Crea la venta con las líneas vivas de la cuenta; las anuladas no se cobran. */
        fun deCuenta(
            cuenta: Cuenta,
            id: String,
            serieId: String,
            numero: Long,
            ts: Long,
            actor: Actor,
            pago: Pago,
            nuevoId: () -> String,
        ): Venta {
            val lineas = cuenta.lineasVivas.map { l ->
                LineaVenta(
                    id = nuevoId(), productoId = l.productoId, formatoId = l.formatoId,
                    nombre = l.nombre, nombreFormato = l.nombreFormato, cantidad = l.cantidad,
                    precioUnitario = l.precioUnitario, costeUnitario = l.costeUnitario,
                    iva = l.iva, esInvitacion = l.esInvitacion,
                )
            }
            val venta = Venta(id, serieId, numero, cuenta.id, ts, actor.empleadoId, actor.dispositivoId, lineas, pago)
            require(pago.importe == venta.total) {
                "El pago (${pago.importe.format()}) no cuadra con el total (${venta.total.format()})"
            }
            return venta
        }
    }
}
```

- [ ] **Step 5: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.*"`
Expected: PASS (todo el dominio, incluidas las 9 nuevas de `VentaTest`).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/venta app/src/test/java/es/laterraza/tpv/domain/venta
git commit -m "Venta con desglose de IVA, pago en efectivo y aviso de 3.000 euros

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---


---

### Task 6: Puertos y casos de uso

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt`
- Create: `app/src/main/java/es/laterraza/tpv/application/cuenta/EditorCuenta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/application/cuenta/AbrirCuenta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/application/cuenta/Pedir.kt`
- Create: `app/src/main/java/es/laterraza/tpv/application/cuenta/Anular.kt`
- Create: `app/src/main/java/es/laterraza/tpv/application/cuenta/Cobrar.kt`
- Create: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/PedirTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/AnularYCobrarTest.kt`

**Interfaces:**
- Consumes: todo el dominio de las tareas 2 a 5 (`Cuenta`, `LineaCuenta`, `Cambio`, `ComandaPuesto`, `MotivoAnulacion`, `ErrorCuenta`, `Actor`, `Venta`, `Pago`, `desgloseIva()`), y `Ejemplos` en las pruebas.
- Produces (paquete `es.laterraza.tpv.application`):
  - `interface Transaccion { suspend fun <T> ejecutar(bloque: suspend () -> T): T }`
  - `interface Clock { fun ahora(): Long; fun inicioDelDia(ts: Long): Long }`
  - `interface IdGenerator { fun nuevo(): String }`
  - `interface CatalogRepository { fun observarCarta(): Flow<Carta>; fun observarSala(): Flow<PlanoSala>; suspend fun mesa(id: String): Mesa?; suspend fun producto(id: String): Producto?; suspend fun pases(): Map<String, Pase>; suspend fun puestos(): Map<String, Puesto>; suspend fun motivoAnulacion(id: String): MotivoAnulacion?; suspend fun motivosAnulacion(): List<MotivoAnulacion>; suspend fun zonaBarra(): Zona? }`
  - `interface OrderRepository { fun observarAbiertas(): Flow<List<Cuenta>>; fun observarCuenta(id: String): Flow<Cuenta?>; suspend fun cuenta(id: String): Cuenta?; suspend fun abiertaDeMesa(mesaId: String): Cuenta?; suspend fun insertar(cuenta: Cuenta); suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long); suspend fun insertarComandas(comandas: List<ComandaPuesto>) }`
  - `interface SaleRepository { suspend fun siguienteNumero(serieId: String): Long; suspend fun registrar(venta: Venta); suspend fun venta(id: String): Venta? }`
  - `interface AuditLog { suspend fun registrar(evento: EventoAuditoria); suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria> }`
  - `data class EventoAuditoria(id, ts, empleadoId, dispositivoId, tipo, tipoEntidad, entidadId, motivo: String?, datos: Map<String, String>)` y `object TipoEvento { LINEA_ANULADA, CUENTA_ANULADA, INVITACION, PRECUENTA_REABIERTA }`, `object TipoEntidad { CUENTA }`.
  - Paquete `es.laterraza.tpv.application.cuenta`: `EditorCuenta.editar(cuentaId, versionEsperada, cambio: suspend (Cuenta) -> Cambio): Cuenta`; `AbrirCuentaMesa(mesaId, comensales: Int?): Cuenta`; `AbrirCuentaBarra(nombre): Cuenta`; `AnadirLinea(cuentaId, version, productoId, formatoId, cantidad = 1, nota = null): Cuenta`; `AnotarLinea(cuentaId, version, lineaId, nota): Cuenta`; `EnviarComanda(cuentaId, version): Cuenta`; `MarcharPase(cuentaId, version, paseId): Cuenta`; `MarcarServida(cuentaId, version, lineaId): Cuenta`; `PedirPrecuenta(cuentaId, version): Precuenta`; `AnularLinea(cuentaId, version, lineaId, motivoId, nota): Cuenta`; `Invitar(cuentaId, version, lineaId, motivo): Cuenta`; `AnularCuenta(cuentaId, version, motivoId, nota): Cuenta`; `CobrarEnEfectivo(cuentaId, version, entregado: Cents): Cobro`; `data class Cobro(venta: Venta, avisoFacturaCompleta: Boolean)`; `data class Precuenta(cuenta: Cuenta)`; `const val SERIE_TICKETS = "T"`. Todos se invocan con `operator fun invoke` y son `suspend`.
  - En pruebas (`es.laterraza.tpv.application`): `class Escenario` con los fakes y todos los casos de uso ya construidos.

Por qué los casos de uso reciben el `Actor` en el constructor: en la fase 1 solo hay un dispositivo (el Core) y un empleado (el Encargado). En la fase 3 el actor vendrá de la petición de cada comandera y pasará a ser un parámetro; cambiarlo entonces es mecánico.

- [ ] **Step 1: Escribir los puertos**

`app/src/main/java/es/laterraza/tpv/application/Puertos.kt`:

```kotlin
package es.laterraza.tpv.application

import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow

// Puertos de la aplicación. Los declara este paquete y los implementa data/:
// así application/ no sabe nada de Room y se puede llevar tal cual al Core de
// Windows. Flow es de kotlinx.coroutines, que también existe fuera de Android.

/**
 * Todo lo que se escribe dentro de [ejecutar] se guarda junto o no se guarda.
 * Una excepción dentro del bloque lo deshace todo.
 */
interface Transaccion {
    suspend fun <T> ejecutar(bloque: suspend () -> T): T
}

interface Clock {
    /** Epoch millis UTC. */
    fun ahora(): Long

    /** Comienzo del día natural de [ts] en la zona del bar. */
    fun inicioDelDia(ts: Long): Long
}

interface IdGenerator {
    fun nuevo(): String
}

interface CatalogRepository {
    fun observarCarta(): Flow<Carta>
    fun observarSala(): Flow<PlanoSala>
    suspend fun mesa(id: String): Mesa?
    suspend fun producto(id: String): Producto?
    suspend fun pases(): Map<String, Pase>
    suspend fun puestos(): Map<String, Puesto>
    suspend fun motivoAnulacion(id: String): MotivoAnulacion?
    suspend fun motivosAnulacion(): List<MotivoAnulacion>
    suspend fun zonaBarra(): Zona?
}

interface OrderRepository {
    /** Cuentas ABIERTA o PRECUENTA, con sus líneas. */
    fun observarAbiertas(): Flow<List<Cuenta>>
    fun observarCuenta(id: String): Flow<Cuenta?>
    suspend fun cuenta(id: String): Cuenta?
    suspend fun abiertaDeMesa(mesaId: String): Cuenta?

    /** Falla con `ErrorCuenta.MesaOcupada` si la mesa ya tiene una cuenta viva. */
    suspend fun insertar(cuenta: Cuenta)

    /**
     * Guarda la cuenta y sus líneas si en la base sigue en [versionEsperada].
     * Si no, falla con `ErrorCuenta.CuentaModificada`.
     */
    suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long)

    /** Guarda las comandas; el número del día por puesto lo pone el repositorio. */
    suspend fun insertarComandas(comandas: List<ComandaPuesto>)
}

interface SaleRepository {
    /**
     * Reserva el siguiente número de la serie. Solo tiene sentido dentro de una
     * [Transaccion]: si la venta no llega a guardarse, el número vuelve atrás y
     * la serie no tiene huecos.
     */
    suspend fun siguienteNumero(serieId: String): Long
    suspend fun registrar(venta: Venta)
    suspend fun venta(id: String): Venta?
}

interface AuditLog {
    suspend fun registrar(evento: EventoAuditoria)
    suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria>
}

/** Evento de auditoría. Solo se añaden; nunca se cambian ni se borran. */
data class EventoAuditoria(
    val id: String,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val tipo: String,
    val tipoEntidad: String,
    val entidadId: String,
    val motivo: String?,
    val datos: Map<String, String>,
)

object TipoEvento {
    const val LINEA_ANULADA = "LINEA_ANULADA"
    const val CUENTA_ANULADA = "CUENTA_ANULADA"
    const val INVITACION = "INVITACION"
    const val PRECUENTA_REABIERTA = "PRECUENTA_REABIERTA"
}

object TipoEntidad {
    const val CUENTA = "order"
}
```

- [ ] **Step 2: Escribir los fakes de las pruebas**

`app/src/test/java/es/laterraza/tpv/application/Fakes.kt`:

```kotlin
package es.laterraza.tpv.application

import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

// Fakes en memoria. No deshacen nada si falla una transacción: eso se prueba
// contra Room en RepositoriosRoomTest. Aquí se prueban las reglas.

class FakeTransaccion : Transaccion {
    override suspend fun <T> ejecutar(bloque: suspend () -> T): T = bloque()
}

class FakeReloj(var ts: Long = Ejemplos.T0) : Clock {
    override fun ahora(): Long = ts
    override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
}

class FakeIds : IdGenerator {
    private var n = 0
    override fun nuevo(): String = "id-${++n}"
}

class FakeCatalogo(
    productos: List<Producto> = listOf(Ejemplos.CANA, Ejemplos.ENSALADA, Ejemplos.SECRETO),
    private val zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA),
    private val mesas: List<Mesa> = listOf(Ejemplos.I1),
    private val pases: Map<String, Pase> = Ejemplos.PASES,
    private val puestos: Map<String, Puesto> = Ejemplos.PUESTOS,
    private val motivos: List<MotivoAnulacion> = Ejemplos.MOTIVOS,
) : CatalogRepository {
    private val carta = Carta(
        familias = productos.map { it.familiaId }.distinct().mapIndexed { i, f -> Familia(f, f, i) },
        productos = productos,
        notas = emptyList(),
    )

    override fun observarCarta(): Flow<Carta> = MutableStateFlow(carta)
    override fun observarSala(): Flow<PlanoSala> = MutableStateFlow(PlanoSala(zonas, mesas))
    override suspend fun mesa(id: String) = mesas.firstOrNull { it.id == id }
    override suspend fun producto(id: String) = carta.productos.firstOrNull { it.id == id }
    override suspend fun pases() = pases
    override suspend fun puestos() = puestos
    override suspend fun motivoAnulacion(id: String) = motivos.firstOrNull { it.id == id }
    override suspend fun motivosAnulacion() = motivos
    override suspend fun zonaBarra() = zonas.firstOrNull { !it.tieneMesas }
}

class FakeCuentas : OrderRepository {
    val cuentas = MutableStateFlow<Map<String, Cuenta>>(emptyMap())
    val comandas = mutableListOf<ComandaPuesto>()

    override fun observarAbiertas(): Flow<List<Cuenta>> =
        cuentas.map { m -> m.values.filter { it.estado.viva }.sortedBy { it.abiertaTs } }

    override fun observarCuenta(id: String): Flow<Cuenta?> = cuentas.map { it[id] }
    override suspend fun cuenta(id: String) = cuentas.value[id]
    override suspend fun abiertaDeMesa(mesaId: String) =
        cuentas.value.values.firstOrNull { it.mesaId == mesaId && it.estado.viva }

    override suspend fun insertar(cuenta: Cuenta) {
        val mesaId = cuenta.mesaId
        if (mesaId != null && abiertaDeMesa(mesaId) != null) throw ErrorCuenta.MesaOcupada(mesaId)
        cuentas.value = cuentas.value + (cuenta.id to cuenta)
    }

    override suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long) {
        val actual = cuentas.value[cuenta.id] ?: throw ErrorCuenta.NoEncontrado("la cuenta ${cuenta.id}")
        actual.exigirVersion(versionEsperada)
        cuentas.value = cuentas.value + (cuenta.id to cuenta)
    }

    override suspend fun insertarComandas(comandas: List<ComandaPuesto>) {
        this.comandas += comandas
    }
}

class FakeVentas : SaleRepository {
    val ventas = mutableMapOf<String, Venta>()
    private val siguiente = mutableMapOf("T" to 1L)

    override suspend fun siguienteNumero(serieId: String): Long {
        val n = siguiente[serieId] ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        siguiente[serieId] = n + 1
        return n
    }

    override suspend fun registrar(venta: Venta) {
        ventas[venta.id] = venta
    }

    override suspend fun venta(id: String) = ventas[id]
}

class FakeAuditoria : AuditLog {
    val eventos = mutableListOf<EventoAuditoria>()
    override suspend fun registrar(evento: EventoAuditoria) {
        eventos += evento
    }

    override suspend fun eventosDe(tipoEntidad: String, entidadId: String) =
        eventos.filter { it.tipoEntidad == tipoEntidad && it.entidadId == entidadId }
}

/** Todos los casos de uso cableados con los fakes, como lo hará Hilt con Room. */
class Escenario(val catalogo: FakeCatalogo = FakeCatalogo()) {
    val tx = FakeTransaccion()
    val reloj = FakeReloj()
    val ids = FakeIds()
    val cuentas = FakeCuentas()
    val ventas = FakeVentas()
    val auditoria = FakeAuditoria()
    val actor = Ejemplos.ACTOR
    val editor = EditorCuenta(tx, cuentas)

    val abrirMesa = AbrirCuentaMesa(tx, catalogo, cuentas, reloj, ids, actor)
    val abrirBarra = AbrirCuentaBarra(catalogo, cuentas, reloj, ids, actor)
    val anadir = AnadirLinea(editor, catalogo, auditoria, reloj, ids, actor)
    val anotar = AnotarLinea(editor)
    val enviar = EnviarComanda(editor, catalogo, reloj, ids, actor)
    val marchar = MarcharPase(editor, reloj, ids, actor)
    val servir = MarcarServida(editor)
    val precuenta = PedirPrecuenta(editor, reloj)
    val anularLinea = AnularLinea(editor, catalogo, auditoria, reloj, ids, actor)
    val invitar = Invitar(editor, auditoria, reloj, ids, actor)
    val anularCuenta = AnularCuenta(editor, catalogo, auditoria, reloj, ids, actor)
    val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, reloj, ids, actor)

    suspend fun cuenta(id: String): Cuenta = cuentas.cuenta(id)!!
}
```

- [ ] **Step 3: Escribir las pruebas de pedir**

`app/src/test/java/es/laterraza/tpv/application/PedirTest.kt`:

```kotlin
package es.laterraza.tpv.application

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PedirTest {

    private val e = Escenario()

    @Test
    fun `abrir una mesa la deja ocupada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        assertEquals(c, e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        val error = esperaError<ErrorCuenta.MesaOcupada> { e.abrirMesa(Ejemplos.I1.id, comensales = 3) }
        assertEquals("I1", error.mesa)
    }

    @Test
    fun `una mesa que no existe no se abre`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { e.abrirMesa("mesa-x", null) }
    }

    @Test
    fun `la cuenta de barra va a la zona sin mesas`() = runTest {
        val c = e.abrirBarra("Paco")
        assertEquals(Ejemplos.BARRA.id, c.zonaId)
        assertNull(c.mesaId)
    }

    @Test
    fun `añadir copia el formato elegido y sube la versión`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        val c1 = e.anadir(c0.id, c0.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 2)
        val l = c1.lineas.single()
        assertEquals("Ración", l.nombreFormato)
        assertEquals(Cents.of(36), c1.total())
        assertEquals(1L, c1.version)
        assertEquals(c1, e.cuenta(c0.id))
    }

    @Test
    fun `un formato de otro producto no se acepta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        esperaError<ErrorCuenta.NoEncontrado> { e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-secreto-plato") }
    }

    @Test
    fun `con una versión antigua no se guarda nada`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c0.id, c0.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.CuentaModificada> { e.anadir(c0.id, c0.version, Ejemplos.CANA.id, "fmt-cana") }
        assertEquals(1, e.cuenta(c0.id).lineas.size)
    }

    @Test
    fun `la nota se cambia antes de enviar`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        val c1 = e.anadir(c0.id, c0.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        val c2 = e.anotar(c1.id, c1.version, c1.lineas.single().id, "Al punto")
        assertEquals("Al punto", c2.lineas.single().nota)
    }

    @Test
    fun `enviar guarda una comanda por puesto y deja segundos en espera`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)

        assertEquals(setOf(Ejemplos.PUESTO_BARRA.id, Ejemplos.COCINA.id), e.cuentas.comandas.map { it.puestoId }.toSet())
        assertEquals(EstadoLinea.MARCHADA, c.lineas.first { it.productoId == Ejemplos.CANA.id }.estado)
        assertEquals(EstadoLinea.EN_ESPERA, c.lineas.first { it.productoId == Ejemplos.SECRETO.id }.estado)
        assertEquals(setOf(Ejemplos.SEGUNDOS.id), c.pasesEnEspera())
    }

    @Test
    fun `marchar segundos avisa a cocina`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)
        c = e.marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)

        assertEquals(TipoComanda.MARCHA, e.cuentas.comandas.last().tipo)
        assertEquals(EstadoLinea.MARCHADA, c.lineas.single().estado)
        c = e.servir(c.id, c.version, c.lineas.single().id)
        assertEquals(EstadoLinea.SERVIDA, c.lineas.single().estado)
    }

    @Test
    fun `añadir con la precuenta pedida la reabre y queda registrado`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = e.precuenta(c.id, c.version)
        assertEquals(EstadoCuenta.PRECUENTA, p.cuenta.estado)
        assertEquals(Cents.of(1, 50), p.total)

        c = e.anadir(c.id, p.cuenta.version, Ejemplos.CANA.id, "fmt-cana")
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertEquals(listOf(TipoEvento.PRECUENTA_REABIERTA), e.auditoria.eventos.map { it.tipo })
    }
}
```

- [ ] **Step 4: Escribir las pruebas de anular y cobrar**

`app/src/test/java/es/laterraza/tpv/application/AnularYCobrarTest.kt`:

```kotlin
package es.laterraza.tpv.application

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnularYCobrarTest {

    private val e = Escenario()

    /** Mesa I1 con 2 cañas y una ensalada, ya enviadas. */
    private suspend fun mesaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        return e.enviar(c.id, c.version)
    }

    @Test
    fun `anular una línea enviada avisa a cocina y queda en la auditoría`() = runTest {
        val c0 = mesaEnviada()
        val ensalada = c0.lineas.first { it.productoId == Ejemplos.ENSALADA.id }
        val c1 = e.anularLinea(c0.id, c0.version, ensalada.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null)

        assertEquals(Cents.of(3), c1.total())
        val aviso = e.cuentas.comandas.last()
        assertEquals(TipoComanda.ANULACION, aviso.tipo)
        assertEquals(Ejemplos.COCINA.id, aviso.puestoId)

        val evento = e.auditoria.eventos.single()
        assertEquals(TipoEvento.LINEA_ANULADA, evento.tipo)
        assertEquals(Ejemplos.ERROR_AL_PEDIR.id, evento.motivo)
        assertEquals(ensalada.id, evento.datos["lineaId"])
        assertEquals("800", evento.datos["importeCents"])
        assertEquals("MARCHADA", evento.datos["estadoPrevio"])
        assertEquals("false", evento.datos["gastado"])
    }

    @Test
    fun `un motivo que no existe no anula nada`() = runTest {
        val c = mesaEnviada()
        esperaError<ErrorCuenta.NoEncontrado> { e.anularLinea(c.id, c.version, c.lineas.first().id, "vr-x", null) }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `invitar guarda el precio original en la auditoría`() = runTest {
        val c0 = mesaEnviada()
        val ensalada = c0.lineas.first { it.productoId == Ejemplos.ENSALADA.id }
        val c1 = e.invitar(c0.id, c0.version, ensalada.id, "Cliente habitual")

        assertEquals(Cents.of(3), c1.total())
        val evento = e.auditoria.eventos.single()
        assertEquals(TipoEvento.INVITACION, evento.tipo)
        assertEquals("Cliente habitual", evento.motivo)
        assertEquals("800", evento.datos["precioUnitarioCents"])
    }

    @Test
    fun `anular la cuenta libera la mesa`() = runTest {
        val c0 = mesaEnviada()
        val c1 = e.anularCuenta(c0.id, c0.version, Ejemplos.OTRO.id, "Se fueron sin pedir más")
        assertEquals(EstadoCuenta.ANULADA, c1.estado)
        assertNull(e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertEquals(TipoEvento.CUENTA_ANULADA, e.auditoria.eventos.single().tipo)
    }

    @Test
    fun `cobrar crea el ticket T-000001, da el cambio y libera la mesa`() = runTest {
        val c = mesaEnviada()
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(20))

        assertEquals("T-000001", cobro.venta.ticket)
        assertEquals(Cents.of(11), cobro.venta.total)
        assertEquals(Cents.of(9), cobro.venta.pago.cambio)
        assertFalse(cobro.avisoFacturaCompleta)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(cobro.venta.id, e.cuenta(c.id).ventaId)
        assertNull(e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertEquals(cobro.venta, e.ventas.venta(cobro.venta.id))
    }

    @Test
    fun `si falta dinero no se gasta número ni se cierra la cuenta`() = runTest {
        val c = mesaEnviada()
        esperaError<ErrorCuenta.ImporteInsuficiente> { e.cobrar(c.id, c.version, entregado = Cents.of(10)) }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertEquals(1L, e.ventas.siguienteNumero("T"))
    }

    @Test
    fun `con líneas sin enviar no se cobra`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.LineasSinEnviar> { e.cobrar(c.id, c.version, Cents.of(5)) }
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `por encima de 3000 euros avisa pero cobra`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 170)
        c = e.enviar(c.id, c.version)
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(3100))
        assertTrue(cobro.avisoFacturaCompleta)
    }
}
```

- [ ] **Step 5: Ejecutar las pruebas y ver que no compilan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.*"`
Expected: FAIL de compilación: `Unresolved reference: EditorCuenta` (y el resto de casos de uso).

- [ ] **Step 6: Escribir el editor de cuentas**

`app/src/main/java/es/laterraza/tpv/application/cuenta/EditorCuenta.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

/**
 * El patrón de todas las operaciones sobre una cuenta: leer, comprobar que
 * nadie la ha cambiado desde que la pantalla la leyó, aplicar el cambio del
 * dominio y guardar la cuenta y sus comandas. Todo en una transacción.
 *
 * El bloque [cambio] corre dentro de la transacción, así que lo que escriba
 * (un evento de auditoría, por ejemplo) se deshace con lo demás si algo falla.
 */
class EditorCuenta @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
) {
    suspend fun editar(cuentaId: String, versionEsperada: Long, cambio: suspend (Cuenta) -> Cambio): Cuenta =
        tx.ejecutar {
            val actual = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
            actual.exigirVersion(versionEsperada)
            val resultado = cambio(actual)
            // Primero la cuenta y sus líneas: las comandas apuntan a ellas.
            cuentas.actualizar(resultado.cuenta, versionEsperada)
            if (resultado.comandas.isNotEmpty()) cuentas.insertarComandas(resultado.comandas)
            resultado.cuenta
        }
}
```

- [ ] **Step 7: Escribir abrir cuenta**

`app/src/main/java/es/laterraza/tpv/application/cuenta/AbrirCuenta.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

class AbrirCuentaMesa @Inject constructor(
    private val tx: Transaccion,
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    /**
     * Abre la cuenta de una mesa libre. La comprobación de que está libre y el
     * alta van en la misma transacción: dos camareros que abren la misma mesa a
     * la vez no pueden crear dos cuentas.
     */
    suspend operator fun invoke(mesaId: String, comensales: Int?): Cuenta = tx.ejecutar {
        val mesa = catalogo.mesa(mesaId) ?: throw ErrorCuenta.NoEncontrado("la mesa $mesaId")
        if (cuentas.abiertaDeMesa(mesaId) != null) throw ErrorCuenta.MesaOcupada(mesa.nombre)
        Cuenta.deMesa(ids.nuevo(), mesa, comensales, reloj.ahora(), actor).also { cuentas.insertar(it) }
    }
}

class AbrirCuentaBarra @Inject constructor(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(nombre: String): Cuenta {
        val zona = catalogo.zonaBarra() ?: throw ErrorCuenta.NoEncontrado("la zona de barra")
        return Cuenta.deBarra(ids.nuevo(), zona.id, nombre, reloj.ahora(), actor).also { cuentas.insertar(it) }
    }
}
```

- [ ] **Step 8: Escribir pedir, enviar, marchar y precuenta**

`app/src/main/java/es/laterraza/tpv/application/cuenta/Pedir.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.desgloseIva
import javax.inject.Inject

class AnadirLinea @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(
        cuentaId: String,
        version: Long,
        productoId: String,
        formatoId: String,
        cantidad: Int = 1,
        nota: String? = null,
    ): Cuenta {
        val producto = catalogo.producto(productoId) ?: throw ErrorCuenta.NoEncontrado("el producto $productoId")
        val formato = producto.formatos.firstOrNull { it.id == formatoId }
            ?: throw ErrorCuenta.NoEncontrado("el formato $formatoId de ${producto.nombre}")
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            // Pedir algo con la precuenta ya entregada la invalida: queda
            // constancia, porque es la forma de cobrar de más sin que se note.
            if (cuenta.estado == EstadoCuenta.PRECUENTA) {
                auditoria.registrar(
                    EventoAuditoria(
                        id = ids.nuevo(), ts = ts, empleadoId = actor.empleadoId,
                        dispositivoId = actor.dispositivoId, tipo = TipoEvento.PRECUENTA_REABIERTA,
                        tipoEntidad = TipoEntidad.CUENTA, entidadId = cuenta.id, motivo = null,
                        datos = mapOf("totalPrecuentaCents" to cuenta.total().value.toString()),
                    ),
                )
            }
            val linea = LineaCuenta.nueva(ids.nuevo(), producto, formato, cantidad, nota, ts, actor)
            Cambio(cuenta.anadirLinea(linea))
        }
    }
}

class AnotarLinea @Inject constructor(private val editor: EditorCuenta) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, nota: String?): Cuenta =
        editor.editar(cuentaId, version) { Cambio(it.anotar(lineaId, nota)) }
}

class EnviarComanda @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long): Cuenta {
        val pases = catalogo.pases()
        val puestos = catalogo.puestos()
        return editor.editar(cuentaId, version) {
            it.enviar(pases, puestos, reloj.ahora(), actor, ids::nuevo)
        }
    }
}

class MarcharPase @Inject constructor(
    private val editor: EditorCuenta,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, paseId: String): Cuenta =
        editor.editar(cuentaId, version) { it.marcharPase(paseId, reloj.ahora(), actor, ids::nuevo) }
}

class MarcarServida @Inject constructor(private val editor: EditorCuenta) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String): Cuenta =
        editor.editar(cuentaId, version) { Cambio(it.marcarServida(lineaId)) }
}

/** La precuenta no es un documento fiscal: no lleva número y dice «NO ES FACTURA». */
data class Precuenta(val cuenta: Cuenta) {
    val total: Cents get() = cuenta.total()
    val desglose: List<DesgloseIva> get() = cuenta.desgloseIva()
}

class PedirPrecuenta @Inject constructor(
    private val editor: EditorCuenta,
    private val reloj: Clock,
) {
    suspend operator fun invoke(cuentaId: String, version: Long): Precuenta =
        Precuenta(editor.editar(cuentaId, version) { Cambio(it.pedirPrecuenta(reloj.ahora())) })
}
```

- [ ] **Step 9: Escribir anular e invitar**

`app/src/main/java/es/laterraza/tpv/application/cuenta/Anular.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import javax.inject.Inject

private suspend fun CatalogRepository.motivoObligatorio(id: String): MotivoAnulacion =
    motivoAnulacion(id) ?: throw ErrorCuenta.NoEncontrado("el motivo de anulación $id")

private fun evento(
    ids: IdGenerator, ts: Long, actor: Actor, tipo: String, cuentaId: String, motivo: String?,
    datos: Map<String, String>,
) = EventoAuditoria(
    id = ids.nuevo(), ts = ts, empleadoId = actor.empleadoId, dispositivoId = actor.dispositivoId,
    tipo = tipo, tipoEntidad = TipoEntidad.CUENTA, entidadId = cuentaId, motivo = motivo, datos = datos,
)

class AnularLinea @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivoId: String, nota: String?): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            val antes = cuenta.linea(lineaId)
            val cambio = cuenta.anularLinea(lineaId, motivo, nota, ts, actor, ids::nuevo)
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.LINEA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "lineaId" to antes.id,
                        "producto" to "${antes.nombre} (${antes.nombreFormato})",
                        "cantidad" to antes.cantidad.toString(),
                        "importeCents" to antes.importe.value.toString(),
                        "estadoPrevio" to antes.estado.name,
                        // En la fase 5, lo gastado será una merma a coste.
                        "gastado" to motivo.seGasto(antes.estado).toString(),
                    ) + listOfNotNull(cambio.cuenta.linea(lineaId).anulacion?.nota?.let { "nota" to it }),
                ),
            )
            cambio
        }
    }
}

class Invitar @Inject constructor(
    private val editor: EditorCuenta,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivo: String): Cuenta =
        editor.editar(cuentaId, version) { cuenta ->
            val antes = cuenta.linea(lineaId)
            val invitada = cuenta.invitar(lineaId, motivo)
            auditoria.registrar(
                evento(
                    ids, reloj.ahora(), actor, TipoEvento.INVITACION, cuenta.id,
                    invitada.linea(lineaId).motivoInvitacion,
                    mapOf(
                        "lineaId" to antes.id,
                        "producto" to "${antes.nombre} (${antes.nombreFormato})",
                        "cantidad" to antes.cantidad.toString(),
                        "precioUnitarioCents" to antes.precioUnitario.value.toString(),
                    ),
                ),
            )
            Cambio(invitada)
        }
}

class AnularCuenta @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, motivoId: String, nota: String?): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            val cambio = cuenta.anular(motivo, nota, ts, actor, ids::nuevo)
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.CUENTA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "totalCents" to cuenta.total().value.toString(),
                        "lineas" to cuenta.lineasVivas.size.toString(),
                    ) + listOfNotNull(cambio.cuenta.anulacion?.nota?.let { "nota" to it }),
                ),
            )
            cambio
        }
    }
}
```

- [ ] **Step 10: Escribir el cobro en efectivo**

`app/src/main/java/es/laterraza/tpv/application/cuenta/Cobrar.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject

/** Serie de las facturas simplificadas (tickets). La crea `Inicializador`. */
const val SERIE_TICKETS = "T"

/**
 * Resultado de un cobro. [avisoFacturaCompleta] pide a la pantalla que avise
 * de que, por el importe, conviene emitir factura completa.
 */
data class Cobro(val venta: Venta, val avisoFacturaCompleta: Boolean)

class CobrarEnEfectivo @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    /**
     * Cobra la cuenta entera en efectivo. Número de ticket, venta, outbox y
     * cierre de la cuenta van en una sola transacción: si algo falla, no queda
     * ni una venta sin cuenta cerrada ni un número gastado.
     */
    suspend operator fun invoke(cuentaId: String, version: Long, entregado: Cents): Cobro = tx.ejecutar {
        val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        cuenta.exigirVersion(version)
        val ts = reloj.ahora()
        val ventaId = ids.nuevo()
        // Las reglas primero (dinero suficiente, nada sin enviar); el número, al final.
        val pago = Pago.efectivo(cuenta.total(), entregado)
        val cobrada = cuenta.cobrar(ventaId, ts)
        val numero = ventas.siguienteNumero(SERIE_TICKETS)
        val venta = Venta.deCuenta(cuenta, ventaId, SERIE_TICKETS, numero, ts, actor, pago, ids::nuevo)
        ventas.registrar(venta)
        cuentas.actualizar(cobrada, version)
        Cobro(venta, venta.superaLimiteSimplificada)
    }
}
```

- [ ] **Step 11: Ejecutar las pruebas**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.*"`
Expected: PASS (18 pruebas: 10 de `PedirTest` y 8 de `AnularYCobrarTest`).

- [ ] **Step 12: Comprobar que application/ no importa nada de Android**

Run: `grep -rnE "import (android|androidx|dagger)" app/src/main/java/es/laterraza/tpv/application app/src/main/java/es/laterraza/tpv/domain`
Expected: ninguna línea.

- [ ] **Step 13: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application app/src/test/java/es/laterraza/tpv/application
git commit -m "Puertos y casos de uso de la cuenta

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Entidades y DAO del esquema de la fase 1

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/States.kt` (se quita `PaymentMethod`)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/ProductEntity.kt` (reescrito)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/SaleEntity.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/SaleLineEntity.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/CartaEntities.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/SalaEntities.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/CuentaEntities.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/VentaEntities.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/CatalogDao.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/OrderDao.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/AuditDao.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/OutboxDao.kt` (movido tal cual desde `Daos.kt`)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/Daos.kt` (sin `ProductDao` ni `OutboxDao`; `SaleDao` reescrito)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt`
- Modify: `app/schemas/es.laterraza.tpv.data.db.PosDatabase/1.json` (regenerado por KSP)
- Modify: `app/src/test/java/es/laterraza/tpv/data/BaseDePrueba.kt` (se añade `cargarFixture`)
- Test: `app/src/test/java/es/laterraza/tpv/data/SinBorradosTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/CatalogDaoTest.kt`

**Interfaces:**
- Consumes: `baseEnMemoria()` (tarea 1); los identificadores de `Ejemplos` (tarea 3); `esperaError<T>` (tarea 1).
- Produces (paquete `es.laterraza.tpv.data.db`):
  - Entidades: `FamilyEntity`, `ProductEntity`, `ProductFormatEntity`, `ProductAllergenEntity`, `NotePresetEntity`, `DiningAreaEntity`, `TableEntity`, `CourseEntity`, `PrepStationEntity`, `EmployeeEntity`, `VoidReasonEntity`, `OrderEntity`, `OrderLineEntity`, `StationTicketEntity`, `StationTicketLineEntity`, `InvoiceSeriesEntity`, `SalePaymentEntity`, `AuditEventEntity`; `SaleEntity` y `SaleLineEntity` con las columnas nuevas. Los campos están en el código de los pasos 6 a 9.
  - `CatalogDao`: `observeFamilies()`, `observeProducts()`, `observeFormats()`, `observeAllergens()`, `observeNotes()`, `observeAreas()`, `observeTables()` (todas `Flow<List<…>>`, solo activas); `product(id)`, `formatsOf(productId)`, `allergensOf(productId)`, `table(id)`, `barArea()`, `courses()`, `stations()`, `voidReason(id)`, `voidReasons()`, `countProducts()`; `insertFamilies`, `insertProducts`, `insertFormats`, `insertAllergens`, `insertNotes`, `insertAreas`, `insertTables`, `insertCourses`, `insertStations` (ABORT) e `insertEmployees`, `insertVoidReasons` (IGNORE).
  - `OrderDao`: `observeOpen()`, `observeOpenLines()`, `observeOrder(id)`, `observeLines(orderId)`, `order(id)`, `lines(orderId)`, `openOfTable(tableId)`, `version(id): Long?`, `insertOrder`, `updateOrder` (`@Update`), `upsertLines` (`@Upsert`), `insertTickets`, `insertTicketLines`, `lastSeq(stationId, since): Int`, `ticketsOf(orderId)`, `ticketLinesOf(ticketId)`.
  - `AuditDao`: `insert(event)`, `eventsOf(entityType, entityId)`, `countByKind(kind)`.
  - `SaleDao`: `findById`, `observeRecent`, `findBySyncState`, `ticketNumberExists`, `countSales`, `insertSale`, `insertLines`, `insertPayments`, `insertOutboxEntry`, `updateSyncState`, `linesOf`, `paymentsOf`, `linesOfProduct`, `salesOfShift`, `recordSaleWithOutbox(sale, lines, payments, outbox)`, `nextNumber(seriesId): Long?`, `advanceSeries(seriesId): Int`, `insertSeries` (IGNORE).
  - `PosDatabase`: `catalog()`, `orders()`, `audit()`, `sales()`, `cashShifts()`, `fiscalRecords()`, `outbox()`. Desaparece `products()`.
  - En pruebas (`es.laterraza.tpv.data`): `suspend fun cargarFixture(db: PosDatabase)`, con los mismos identificadores que `Ejemplos`.

Decisiones que el implementador tiene que respetar:

- Los estados se guardan como texto con el `name` del `enum` del dominio (`"ABIERTA"`, `"PENDIENTE"`, `"EFECTIVO"`…). Las consultas que filtran por estado los escriben literales: `'ABIERTA'`, `'PRECUENTA'`.
- Las líneas de la cuenta se guardan con `@Upsert`, nunca con `REPLACE`. `REPLACE` borra la fila y la vuelve a insertar, y ese borrado choca con la clave foránea de `station_ticket_lines`.
- Todas las claves foráneas van con `NO_ACTION`: nada de negocio se borra.
- `sales.order_id` lleva índice pero no clave foránea, igual que `orders.sale_id`: así no hay un ciclo de claves foráneas entre las dos tablas.

- [ ] **Step 1: Añadir el fixture a la base de prueba**

Sustituir el contenido de `app/src/test/java/es/laterraza/tpv/data/BaseDePrueba.kt` por:

```kotlin
package es.laterraza.tpv.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.data.db.VoidReasonEntity

/**
 * Base Room en memoria y **sin SQLCipher**: lo que se prueba es el esquema y las
 * consultas, no el cifrado, que ya cubre PassphraseManager en el dispositivo.
 */
fun baseEnMemoria(): PosDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        PosDatabase::class.java,
    ).build()

/**
 * Carga en [db] los mismos datos que `domain/Ejemplos`: mismos identificadores,
 * precios y pases. Así una prueba de Room puede usar `Ejemplos.CANA.id` sin más.
 */
suspend fun cargarFixture(db: PosDatabase) {
    val c = db.catalog()
    c.insertFamilies(
        listOf(
            FamilyEntity("fam-bebidas", "Bebidas", sortOrder = 1),
            FamilyEntity("fam-varios", "Varios", sortOrder = 2),
            FamilyEntity("fam-carnes", "Carnes", sortOrder = 3),
        ),
    )
    c.insertCourses(
        listOf(
            CourseEntity("pase-bebidas", "Bebidas", sortOrder = 1, fireOnSend = true),
            CourseEntity("pase-primeros", "Primeros", sortOrder = 2, fireOnSend = true),
            CourseEntity("pase-segundos", "Segundos", sortOrder = 3, fireOnSend = false),
        ),
    )
    c.insertStations(
        listOf(
            PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true),
            PrepStationEntity("puesto-barra", "Barra", notifyBarOrders = false),
        ),
    )
    c.insertProducts(
        listOf(
            ProductEntity("prod-cana", "fam-bebidas", "Caña", 10, "puesto-barra", "pase-bebidas", sortOrder = 1),
            ProductEntity("prod-ensalada", "fam-varios", "Ensalada mixta", 10, "puesto-cocina", "pase-primeros", sortOrder = 1),
            ProductEntity("prod-secreto", "fam-carnes", "Secreto ibérico", 10, "puesto-cocina", "pase-segundos", sortOrder = 1),
        ),
    )
    c.insertFormats(
        listOf(
            ProductFormatEntity("fmt-cana", "prod-cana", "Caña", 150, null, sortOrder = 1),
            ProductFormatEntity("fmt-ensalada", "prod-ensalada", "Unidad", 800, 240, sortOrder = 1),
            ProductFormatEntity("fmt-secreto-plato", "prod-secreto", "Plato", 900, null, sortOrder = 1),
            ProductFormatEntity("fmt-secreto-racion", "prod-secreto", "Ración", 1800, null, sortOrder = 2),
        ),
    )
    c.insertAreas(
        listOf(
            DiningAreaEntity("zona-interior", "Interior", hasTables = true, sortOrder = 1),
            DiningAreaEntity("zona-barra", "Barra", hasTables = false, sortOrder = 3),
        ),
    )
    c.insertTables(listOf(TableEntity("mesa-i1", "zona-interior", "I1", seats = 4, sortOrder = 1)))
    c.insertVoidReasons(
        listOf(
            VoidReasonEntity("vr-rotura", "Rotura o caída", "SI", requiresNote = false, sortOrder = 1),
            VoidReasonEntity("vr-error-pedir", "Error al pedir", "NO", requiresNote = false, sortOrder = 4),
            VoidReasonEntity("vr-cambio-idea", "El cliente cambió de idea", "SEGUN_ESTADO", requiresNote = false, sortOrder = 5),
            VoidReasonEntity("vr-otro", "Otro", "SEGUN_ESTADO", requiresNote = true, sortOrder = 7),
        ),
    )
    c.insertEmployees(listOf(EmployeeEntity("emp-encargado", "Encargado", role = "ENCARGADO")))
    db.sales().insertSeries(InvoiceSeriesEntity("T", "Facturas simplificadas", nextNumber = 1, isRectifying = false))
}
```

Los nombres, precios e IVA tienen que coincidir con `Ejemplos` (tarea 3). Si `Ejemplos` dice otra cosa, manda `Ejemplos`: hay que corregir el fixture, no el ejemplo.

- [ ] **Step 2: Escribir la prueba de que nada se borra**

`app/src/test/java/es/laterraza/tpv/data/SinBorradosTest.kt`:

```kotlin
package es.laterraza.tpv.data

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regla del proyecto: los datos de negocio no se borran, se anulan. Esta prueba
 * lee el código de los DAO y falla si aparece un borrado o un `REPLACE` (que
 * por dentro es un borrado seguido de un alta).
 *
 * La única excepción es `OutboxDao.kt`: la outbox es una cola técnica y sus
 * filas se borran cuando el servidor confirma la recepción.
 *
 * Gradle ejecuta las pruebas con el módulo `app/` como directorio de trabajo.
 */
class SinBorradosTest {

    private val carpeta = File("src/main/java/es/laterraza/tpv/data/db")
    private val excepcion = "OutboxDao.kt"

    private fun ficheros(): List<File> =
        carpeta.listFiles { f -> f.name.endsWith(".kt") }.orEmpty().filter { it.name != excepcion }

    @Test
    fun `la carpeta de la base existe y la excepción también`() {
        assertTrue("No encuentro ${carpeta.absolutePath}", ficheros().size >= 10)
        assertTrue("Falta $excepcion", File(carpeta, excepcion).exists())
    }

    @Test
    fun `ningún DAO de negocio borra filas`() {
        val borrado = Regex("""@Delete\b|@Query\(\s*"\s*DELETE""", RegexOption.IGNORE_CASE)
        val culpables = ficheros().filter { borrado.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("Borrados en: $culpables", culpables.isEmpty())
    }

    @Test
    fun `ningún DAO de negocio usa REPLACE`() {
        val culpables = ficheros().filter { "OnConflictStrategy.REPLACE" in it.readText() }.map { it.name }
        assertTrue("REPLACE en: $culpables", culpables.isEmpty())
    }
}
```

- [ ] **Step 3: Escribir las pruebas del catálogo**

`app/src/test/java/es/laterraza/tpv/data/CatalogDaoTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CatalogDaoTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `el fixture carga la carta, la sala y los motivos`() = runBlocking<Unit> {
        val c = db.catalog()
        assertEquals(3, c.countProducts())
        assertEquals(listOf("Plato", "Ración"), c.formatsOf("prod-secreto").map { it.name })
        assertEquals("zona-barra", c.barArea()?.id)
        assertEquals(listOf("vr-rotura", "vr-error-pedir", "vr-cambio-idea", "vr-otro"), c.voidReasons().map { it.id })
        assertEquals(listOf("I1"), c.observeTables().first().map { it.name })
    }

    @Test
    fun `un producto con una familia inexistente no entra`() = runBlocking<Unit> {
        esperaError<SQLiteConstraintException> {
            db.catalog().insertProducts(
                listOf(ProductEntity("prod-x", "fam-no-existe", "X", 10, "puesto-cocina", "pase-bebidas")),
            )
        }
        assertEquals(3, db.catalog().countProducts())
    }

    @Test
    fun `la serie avanza de uno en uno`() = runBlocking<Unit> {
        val s = db.sales()
        assertEquals(1L, s.nextNumber("T"))
        assertEquals(1, s.advanceSeries("T"))
        assertEquals(2L, s.nextNumber("T"))
        assertNull(s.nextNumber("R"))
    }

    @Test
    fun `los datos de referencia no se duplican ni se pisan al volver a insertarlos`() = runBlocking<Unit> {
        // Lo mismo que hará Inicializador en cada arranque: IGNORE, no ABORT.
        val c = db.catalog()
        c.insertVoidReasons(c.voidReasons())
        db.sales().insertSeries(InvoiceSeriesEntity("T", "Otra", nextNumber = 99, isRectifying = false))

        assertEquals(4, c.voidReasons().size)
        assertEquals(1L, db.sales().nextNumber("T"))
    }
}
```

`esperaError` es `inline`, así que su bloque admite llamadas `suspend` sin más.

- [ ] **Step 4: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.*"`
Expected: FAIL de compilación («Unresolved reference: catalog», «Unresolved reference: FamilyEntity»…).

- [ ] **Step 5: Quitar `PaymentMethod` de los estados**

En `app/src/main/java/es/laterraza/tpv/data/db/States.kt`, borrar el `value class PaymentMethod` entero y mover su KDoc (con el párrafo «Por qué no un `enum`») encima de `value class SaleStatus`, cambiando la primera frase por «Estados de una venta.». El método de pago vive ahora en `sale_payments.method`, con los nombres de `MetodoPago` del dominio. `SaleStatus`, `SyncState` y `AeatStatus` no cambian.

Comprobar que nadie más lo usaba:

Run: `grep -rn "PaymentMethod" app/src`
Expected: ninguna línea.

- [ ] **Step 6: Reescribir el producto y crear el resto de la carta**

`app/src/main/java/es/laterraza/tpv/data/db/ProductEntity.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Producto de la carta.
 *
 * El precio y el coste ya no están aquí: están en cada formato
 * ([ProductFormatEntity]), porque una tapa, un plato y una ración del mismo
 * producto cuestan distinto. Aquí queda lo común: el IVA, el puesto que lo
 * prepara y el pase en el que sale.
 *
 * El IVA es un porcentaje entero. Nunca [Double]: ver `Cents` para el porqué.
 * La conversión a los tipos del dominio ocurre en `data/repo/Mapeos.kt`.
 *
 * El índice sobre [barcode] es único porque dos productos con el mismo código
 * es un error de captura que hay que hacer visible, no resolver en silencio.
 *
 * No se borra nunca: las ventas antiguas lo referencian. Se archiva con
 * [isActive].
 *
 * Ver docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md §3.1
 */
@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(entity = FamilyEntity::class, parentColumns = ["id"], childColumns = ["family_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = PrepStationEntity::class, parentColumns = ["id"], childColumns = ["station_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = CourseEntity::class, parentColumns = ["id"], childColumns = ["default_course_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [
        Index(value = ["barcode"], unique = true),
        Index(value = ["family_id"]),
        Index(value = ["station_id"]),
        Index(value = ["default_course_id"]),
    ],
)
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "family_id")
    val familyId: String,

    @ColumnInfo(name = "name")
    val name: String,

    /** Tipo de IVA como porcentaje entero: 21, 10, 4 o 0. */
    @ColumnInfo(name = "vat_rate")
    val vatRate: Int,

    /** Puesto que lo prepara: cocina o barra. */
    @ColumnInfo(name = "station_id")
    val stationId: String,

    /** Pase en el que sale por defecto: bebidas, primeros, segundos, postres. */
    @ColumnInfo(name = "default_course_id")
    val defaultCourseId: String,

    /** Código de barras EAN/UPC leído por el lector. */
    @ColumnInfo(name = "barcode")
    val barcode: String? = null,

    /** Código QR propio, si el producto lo tiene. */
    @ColumnInfo(name = "qr_code")
    val qrCode: String? = null,

    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,
)
```

`app/src/main/java/es/laterraza/tpv/data/db/CartaEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Carta: familias, formatos, alérgenos y notas rápidas. El producto está en
// ProductEntity.kt. Ver la especificación de la fase 1, §3.1.

@Entity(tableName = "families")
data class FamilyEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/**
 * Forma de servir un producto: tapa, plato, ración, caña, jarra…
 *
 * [priceCents] lleva el IVA incluido. [costCents] es opcional hasta la fase 5.
 * [stockRatioMilli] es la fracción de la unidad de stock que gasta el formato,
 * en milésimas (con un barril de 1 L, la caña de 200 ml es 200); no se usa
 * hasta la fase 5.
 */
@Entity(
    tableName = "product_formats",
    foreignKeys = [
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["product_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["product_id"])],
)
data class ProductFormatEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "price_cents") val priceCents: Long,
    @ColumnInfo(name = "cost_cents") val costCents: Long?,
    @ColumnInfo(name = "stock_ratio_milli") val stockRatioMilli: Int? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Uno de los 14 alérgenos del anexo II del Reglamento (UE) 1169/2011. */
@Entity(
    tableName = "product_allergens",
    primaryKeys = ["product_id", "allergen"],
    foreignKeys = [
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["product_id"], onDelete = ForeignKey.NO_ACTION),
    ],
)
data class ProductAllergenEntity(
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "allergen") val allergen: String,
)

/** Nota rápida. Con [familyId] nulo vale para toda la carta. */
@Entity(
    tableName = "note_presets",
    foreignKeys = [
        ForeignKey(entity = FamilyEntity::class, parentColumns = ["id"], childColumns = ["family_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["family_id"])],
)
data class NotePresetEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "family_id") val familyId: String?,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)
```

- [ ] **Step 7: Crear la sala**

`app/src/main/java/es/laterraza/tpv/data/db/SalaEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Sala, pases, puestos y empleados. Ver la especificación de la fase 1, §3.2.

/** Zona del bar. [hasTables] es falso en Barra: sus cuentas no tienen mesa. */
@Entity(tableName = "dining_areas")
data class DiningAreaEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "has_tables") val hasTables: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

@Entity(
    tableName = "tables",
    foreignKeys = [
        ForeignKey(entity = DiningAreaEntity::class, parentColumns = ["id"], childColumns = ["area_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["area_id"])],
)
data class TableEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "area_id") val areaId: String,
    /** Lo que se ve en el plano: "I1", "T4". */
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "seats") val seats: Int,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Pase. Si [fireOnSend] es falso, lo enviado espera a que el camarero lo marche. */
@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "fire_on_send") val fireOnSend: Boolean,
    /** Minutos en espera a partir de los cuales se avisará (fase 3). */
    @ColumnInfo(name = "hold_warning_minutes") val holdWarningMinutes: Int? = null,
)

/**
 * Puesto de preparación. Con [notifyBarOrders] falso, lo de este puesto en una
 * cuenta de barra no genera comanda: lo sirve el barman en el momento.
 */
@Entity(tableName = "prep_stations")
data class PrepStationEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    /** Impresora de comandas (fase 2). */
    @ColumnInfo(name = "printer_id") val printerId: String? = null,
    @ColumnInfo(name = "backup_printer_id") val backupPrinterId: String? = null,
    @ColumnInfo(name = "notify_bar_orders") val notifyBarOrders: Boolean,
)

/** En la fase 1 solo existe «Encargado», sin PIN. El PIN y los roles llegan en la fase 4. */
@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "pin_hash") val pinHash: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)
```

- [ ] **Step 8: Crear las cuentas, las comandas y los motivos**

`app/src/main/java/es/laterraza/tpv/data/db/CuentaEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Cuentas, líneas, comandas por puesto y motivos de anulación. Los estados se
// guardan con el `name` del enum del dominio. Ver la especificación, §3.3 y §3.4.

/** Motivo de anulación de la lista cerrada. [consumed]: SI, NO o SEGUN_ESTADO. */
@Entity(tableName = "void_reasons")
data class VoidReasonEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "consumed") val consumed: String,
    @ColumnInfo(name = "requires_note") val requiresNote: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/**
 * Cuenta de una mesa o de un cliente de barra.
 *
 * [version] suma 1 con cada cambio en la cuenta o en sus líneas; el repositorio
 * la compara antes de escribir. [label] es el nombre de pila o el apodo del
 * cliente de barra y se pone a null al cobrar o anular.
 *
 * [saleId] no tiene clave foránea: la venta apunta a la cuenta con
 * `sales.order_id`, y dos claves foráneas cruzadas obligarían a insertar en un
 * orden imposible.
 */
@Entity(
    tableName = "orders",
    foreignKeys = [
        ForeignKey(entity = TableEntity::class, parentColumns = ["id"], childColumns = ["table_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = DiningAreaEntity::class, parentColumns = ["id"], childColumns = ["area_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [
        Index(value = ["table_id"]),
        Index(value = ["area_id"]),
        Index(value = ["status"]),
    ],
)
data class OrderEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    /** MESA o BARRA. */
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "table_id") val tableId: String?,
    @ColumnInfo(name = "area_id") val areaId: String,
    @ColumnInfo(name = "label") val label: String?,
    @ColumnInfo(name = "guests") val guests: Int?,
    /** ABIERTA, PRECUENTA, COBRADA o ANULADA. */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "version") val version: Long,
    @ColumnInfo(name = "opened_ts") val openedTs: Long,
    @ColumnInfo(name = "opened_by_employee_id") val openedByEmployeeId: String,
    @ColumnInfo(name = "opened_by_device_id") val openedByDeviceId: String,
    @ColumnInfo(name = "first_sent_ts") val firstSentTs: Long?,
    @ColumnInfo(name = "precheck_ts") val precheckTs: Long?,
    @ColumnInfo(name = "closed_ts") val closedTs: Long?,
    @ColumnInfo(name = "sale_id") val saleId: String?,
    @ColumnInfo(name = "void_reason_id") val voidReasonId: String?,
    @ColumnInfo(name = "void_note") val voidNote: String?,
    @ColumnInfo(name = "voided_by_employee_id") val voidedByEmployeeId: String?,
)

/**
 * Línea de una cuenta. Nombre, formato, precio, coste e IVA son instantáneas:
 * si la carta cambia después, lo pedido no cambia. Por eso [productId] y
 * [formatId] no tienen clave foránea.
 *
 * Nunca se borra: una línea anulada se queda con su motivo, su nota, quién y
 * cuándo.
 */
@Entity(
    tableName = "order_lines",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["order_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_id"]), Index(value = ["status"])],
)
data class OrderLineEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "format_id") val formatId: String,
    @ColumnInfo(name = "name_snapshot") val nameSnapshot: String,
    @ColumnInfo(name = "format_name_snapshot") val formatNameSnapshot: String,
    @ColumnInfo(name = "qty") val qty: Int,
    @ColumnInfo(name = "unit_price_cents") val unitPriceCents: Long,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
    @ColumnInfo(name = "vat_rate") val vatRate: Int,
    @ColumnInfo(name = "notes") val notes: String?,
    @ColumnInfo(name = "course_id") val courseId: String,
    @ColumnInfo(name = "station_id") val stationId: String,
    @ColumnInfo(name = "is_invitation") val isInvitation: Boolean,
    @ColumnInfo(name = "invitation_reason") val invitationReason: String?,
    /** PENDIENTE, EN_ESPERA, MARCHADA, SERVIDA o ANULADA. */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
    @ColumnInfo(name = "created_by_device_id") val createdByDeviceId: String,
    @ColumnInfo(name = "sent_ts") val sentTs: Long?,
    @ColumnInfo(name = "fired_ts") val firedTs: Long?,
    @ColumnInfo(name = "voided_ts") val voidedTs: Long?,
    @ColumnInfo(name = "void_reason_id") val voidReasonId: String?,
    @ColumnInfo(name = "void_note") val voidNote: String?,
    @ColumnInfo(name = "voided_by_employee_id") val voidedByEmployeeId: String?,
)

/**
 * Comanda, marcha o anulación para un puesto. [seq] es correlativo por puesto y
 * día. En la fase 1 se guarda sin imprimir; [printedTs] lo rellenará la fase 2.
 */
@Entity(
    tableName = "station_tickets",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["order_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = PrepStationEntity::class, parentColumns = ["id"], childColumns = ["station_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_id"]), Index(value = ["station_id", "created_ts"])],
)
data class StationTicketEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "station_id") val stationId: String,
    /** COMANDA, MARCHA o ANULACION. */
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "seq") val seq: Int,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
    @ColumnInfo(name = "printed_ts") val printedTs: Long? = null,
)

@Entity(
    tableName = "station_ticket_lines",
    primaryKeys = ["station_ticket_id", "order_line_id"],
    foreignKeys = [
        ForeignKey(entity = StationTicketEntity::class, parentColumns = ["id"], childColumns = ["station_ticket_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = OrderLineEntity::class, parentColumns = ["id"], childColumns = ["order_line_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_line_id"])],
)
data class StationTicketLineEntity(
    @ColumnInfo(name = "station_ticket_id") val stationTicketId: String,
    @ColumnInfo(name = "order_line_id") val orderLineId: String,
    @ColumnInfo(name = "qty") val qty: Int,
    @ColumnInfo(name = "notes") val notes: String?,
)
```

- [ ] **Step 9: Crear series, pagos y auditoría, y ajustar la venta**

`app/src/main/java/es/laterraza/tpv/data/db/VentaEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Series de numeración, pagos y auditoría. Ver la especificación, §3.5.

/**
 * Serie de numeración. [nextNumber] se lee y se incrementa dentro de la misma
 * transacción que crea la venta: sin huecos ni duplicados.
 */
@Entity(tableName = "invoice_series")
data class InvoiceSeriesEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "description") val description: String,
    @ColumnInfo(name = "next_number") val nextNumber: Long,
    @ColumnInfo(name = "is_rectifying") val isRectifying: Boolean,
)

/**
 * Pago de una venta. Una venta puede tener varios (pago mixto, fase 4).
 *
 * [method] lleva el `name` de `MetodoPago`. De la tarjeta solo se guardan los
 * 4 últimos dígitos ([cardLast4]), nunca el número completo.
 */
@Entity(
    tableName = "sale_payments",
    foreignKeys = [
        ForeignKey(entity = SaleEntity::class, parentColumns = ["id"], childColumns = ["sale_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["sale_id"])],
)
data class SalePaymentEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "sale_id") val saleId: String,
    @ColumnInfo(name = "method") val method: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    /** Efectivo entregado. Invariante: `cashGiven - cashChange == amountCents`. */
    @ColumnInfo(name = "cash_given_cents") val cashGivenCents: Long?,
    @ColumnInfo(name = "cash_change_cents") val cashChangeCents: Long?,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "provider_tx_id") val providerTxId: String? = null,
    @ColumnInfo(name = "auth_code") val authCode: String? = null,
    @ColumnInfo(name = "card_last4") val cardLast4: String? = null,
    @ColumnInfo(name = "attempt_id") val attemptId: String? = null,
)

/**
 * Evento de auditoría. Solo se añaden filas: ningún DAO las cambia ni las borra.
 * [payloadJson] guarda los datos del evento (por ejemplo, el precio original de
 * una línea invitada).
 */
@Entity(
    tableName = "audit_events",
    indices = [Index(value = ["entity_type", "entity_id"]), Index(value = ["kind"])],
)
data class AuditEventEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "ts") val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "reason") val reason: String?,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
)
```

`app/src/main/java/es/laterraza/tpv/data/db/SaleEntity.kt`: conservar el KDoc de la clase, el bloque `foreignKeys` (con su comentario sobre `NO_ACTION`) y los KDoc de las columnas que se quedan. Los cambios son:

- Fuera: `payment_method`, `operator_id`, `cash_given_cents`, `cash_change_cents`, `psp_tx_id`, `psp_auth_code` y `card_last4` (los datos del pago están ahora en `SalePaymentEntity`). En el KDoc de la clase, donde dice que las líneas viven en `SaleLineEntity`, añadir «y los pagos en [SalePaymentEntity]».
- Índices nuevos, debajo del de `ticket_number`:

```kotlin
        // La pareja serie y número es la identidad fiscal del ticket: única.
        Index(value = ["series_id", "number"], unique = true),
        Index(value = ["order_id"]),
```

- Columnas nuevas, en este orden después de `timestamp`:

```kotlin
    /** Cuenta cobrada. Sin clave foránea; ver OrderEntity.saleId. */
    @ColumnInfo(name = "order_id")
    val orderId: String,

    @ColumnInfo(name = "series_id")
    val seriesId: String,

    @ColumnInfo(name = "number")
    val number: Long,
```

- En lugar de `operator_id`, después de `status`:

```kotlin
    /** Quién cobró. Sustituye a `operator_id`. */
    @ColumnInfo(name = "employee_id")
    val employeeId: String,

    @ColumnInfo(name = "device_id")
    val deviceId: String,
```

- Al KDoc de `shiftId` se le añade al final: «En la fase 1 siempre es nulo; los turnos llegan en la fase 4.»

El resultado tiene, en este orden: `id`, `ticketNumber`, `timestamp`, `orderId`, `seriesId`, `number`, `subtotalCents`, `vatCents`, `totalCents`, `status`, `employeeId`, `deviceId`, `shiftId`, `fiscalRecordId`, `syncState`.

`app/src/main/java/es/laterraza/tpv/data/db/SaleLineEntity.kt`: conservar el KDoc entero y cambiar dos cosas.

1. En la `ForeignKey` hacia `SaleEntity`, `onDelete = ForeignKey.CASCADE` pasa a `onDelete = ForeignKey.NO_ACTION`, con este comentario encima: `// NO_ACTION y no CASCADE: una venta no se borra, y si alguien lo intentara la base tiene que impedirlo, no llevarse las líneas con ella.`
2. Añadir tres columnas después de `productId` y una al final:

```kotlin
    @ColumnInfo(name = "format_id")
    val formatId: String,
```

después de `nameSnapshot`:

```kotlin
    /** Instantánea del formato: "Tapa", "Ración". */
    @ColumnInfo(name = "format_name_snapshot")
    val formatNameSnapshot: String,
```

después de `unitPriceCents`:

```kotlin
    /** Coste unitario, si se conocía. Sirve para el margen; nunca sale en el ticket. */
    @ColumnInfo(name = "unit_cost_cents")
    val unitCostCents: Long?,
```

y al final, después de `lineTotalCents`:

```kotlin
    /** Línea invitada: precio 0. El precio original está en `audit_events`. */
    @ColumnInfo(name = "is_invitation")
    val isInvitation: Boolean,
```

El resultado tiene, en este orden: `id`, `saleId`, `productId`, `formatId`, `nameSnapshot`, `formatNameSnapshot`, `quantity`, `unitPriceCents`, `unitCostCents`, `discountPercent`, `vatRate`, `lineTotalCents`, `isInvitation`.

- [ ] **Step 10: Escribir los DAO nuevos**

`app/src/main/java/es/laterraza/tpv/data/db/CatalogDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Carta, sala, pases, puestos y motivos de anulación.
 *
 * Las lecturas que ve la pantalla devuelven [Flow] para que se actualice sola.
 * Los inserts de la carta van con ABORT: un identificador repetido en la
 * semilla es un error y tiene que verse. Los de los datos de referencia
 * (empleados, motivos) van con IGNORE porque `Inicializador` los vuelve a
 * insertar en cada arranque. No hay `@Update` ni borrados en la fase 1: la
 * carta se edita en la fase 2.
 */
@Dao
interface CatalogDao {

    @Query("SELECT * FROM families WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeFamilies(): Flow<List<FamilyEntity>>

    @Query("SELECT * FROM products WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product_formats WHERE is_active = 1 ORDER BY product_id, sort_order")
    fun observeFormats(): Flow<List<ProductFormatEntity>>

    @Query("SELECT * FROM product_allergens")
    fun observeAllergens(): Flow<List<ProductAllergenEntity>>

    @Query("SELECT * FROM note_presets WHERE is_active = 1 ORDER BY sort_order")
    fun observeNotes(): Flow<List<NotePresetEntity>>

    @Query("SELECT * FROM dining_areas WHERE is_active = 1 ORDER BY sort_order")
    fun observeAreas(): Flow<List<DiningAreaEntity>>

    @Query("SELECT * FROM tables WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeTables(): Flow<List<TableEntity>>

    @Query("SELECT * FROM products WHERE id = :id AND is_active = 1")
    suspend fun product(id: String): ProductEntity?

    @Query("SELECT * FROM product_formats WHERE product_id = :productId AND is_active = 1 ORDER BY sort_order")
    suspend fun formatsOf(productId: String): List<ProductFormatEntity>

    @Query("SELECT * FROM product_allergens WHERE product_id = :productId")
    suspend fun allergensOf(productId: String): List<ProductAllergenEntity>

    @Query("SELECT * FROM tables WHERE id = :id")
    suspend fun table(id: String): TableEntity?

    /** La zona sin mesas. Solo hay una: Barra. */
    @Query("SELECT * FROM dining_areas WHERE has_tables = 0 AND is_active = 1 ORDER BY sort_order LIMIT 1")
    suspend fun barArea(): DiningAreaEntity?

    @Query("SELECT * FROM courses ORDER BY sort_order")
    suspend fun courses(): List<CourseEntity>

    @Query("SELECT * FROM prep_stations ORDER BY name")
    suspend fun stations(): List<PrepStationEntity>

    @Query("SELECT * FROM void_reasons WHERE id = :id")
    suspend fun voidReason(id: String): VoidReasonEntity?

    @Query("SELECT * FROM void_reasons WHERE is_active = 1 ORDER BY sort_order")
    suspend fun voidReasons(): List<VoidReasonEntity>

    @Query("SELECT COUNT(*) FROM products")
    suspend fun countProducts(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFamilies(rows: List<FamilyEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProducts(rows: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFormats(rows: List<ProductFormatEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllergens(rows: List<ProductAllergenEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNotes(rows: List<NotePresetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAreas(rows: List<DiningAreaEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTables(rows: List<TableEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCourses(rows: List<CourseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStations(rows: List<PrepStationEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEmployees(rows: List<EmployeeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVoidReasons(rows: List<VoidReasonEntity>)
}
```

`app/src/main/java/es/laterraza/tpv/data/db/OrderDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Cuentas, líneas y comandas por puesto.
 *
 * La comprobación de versión no está aquí sino en `RoomOrderRepository`, dentro
 * de una transacción: este DAO solo lee y escribe filas.
 *
 * Las líneas se guardan con [Upsert] y no con `REPLACE`: `REPLACE` borra la
 * fila antes de volver a insertarla, y ese borrado chocaría con la clave
 * foránea de `station_ticket_lines`.
 */
@Dao
interface OrderDao {

    @Query("SELECT * FROM orders WHERE status IN ('ABIERTA', 'PRECUENTA') ORDER BY opened_ts")
    fun observeOpen(): Flow<List<OrderEntity>>

    @Query(
        """
        SELECT order_lines.* FROM order_lines
        INNER JOIN orders ON orders.id = order_lines.order_id
        WHERE orders.status IN ('ABIERTA', 'PRECUENTA')
        ORDER BY order_lines.created_ts, order_lines.rowid
        """,
    )
    fun observeOpenLines(): Flow<List<OrderLineEntity>>

    @Query("SELECT * FROM orders WHERE id = :id")
    fun observeOrder(id: String): Flow<OrderEntity?>

    @Query("SELECT * FROM order_lines WHERE order_id = :orderId ORDER BY created_ts, rowid")
    fun observeLines(orderId: String): Flow<List<OrderLineEntity>>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun order(id: String): OrderEntity?

    @Query("SELECT * FROM order_lines WHERE order_id = :orderId ORDER BY created_ts, rowid")
    suspend fun lines(orderId: String): List<OrderLineEntity>

    @Query("SELECT * FROM orders WHERE table_id = :tableId AND status IN ('ABIERTA', 'PRECUENTA') LIMIT 1")
    suspend fun openOfTable(tableId: String): OrderEntity?

    @Query("SELECT version FROM orders WHERE id = :id")
    suspend fun version(id: String): Long?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: OrderEntity)

    @Update
    suspend fun updateOrder(order: OrderEntity)

    @Upsert
    suspend fun upsertLines(lines: List<OrderLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTickets(tickets: List<StationTicketEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTicketLines(lines: List<StationTicketLineEntity>)

    /** Último número de comanda de un puesto desde [since] (el inicio del día). */
    @Query("SELECT COALESCE(MAX(seq), 0) FROM station_tickets WHERE station_id = :stationId AND created_ts >= :since")
    suspend fun lastSeq(stationId: String, since: Long): Int

    @Query("SELECT * FROM station_tickets WHERE order_id = :orderId ORDER BY created_ts, rowid")
    suspend fun ticketsOf(orderId: String): List<StationTicketEntity>

    @Query("SELECT * FROM station_ticket_lines WHERE station_ticket_id = :ticketId")
    suspend fun ticketLinesOf(ticketId: String): List<StationTicketLineEntity>
}
```

`app/src/main/java/es/laterraza/tpv/data/db/AuditDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Auditoría: solo añadir y leer. Ni `@Update` ni borrados, a propósito. */
@Dao
interface AuditDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events WHERE entity_type = :entityType AND entity_id = :entityId ORDER BY ts, rowid")
    suspend fun eventsOf(entityType: String, entityId: String): List<AuditEventEntity>

    @Query("SELECT COUNT(*) FROM audit_events WHERE kind = :kind")
    suspend fun countByKind(kind: String): Int
}
```

`app/src/main/java/es/laterraza/tpv/data/db/OutboxDao.kt`: mover **sin cambios** la interfaz `OutboxDao` desde `Daos.kt`, con su KDoc y todas sus consultas (`dueForSync`, `count`, `countByType`, `insert`, `delete`, `markFailed`, `deleteOldest`), bajo este encabezado:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

// Fichero aparte a propósito: la outbox es una cola técnica y es el único DAO
// que borra filas. SinBorradosTest revisa todos los demás.
```

Si el `OutboxDao` original importa algo más (por ejemplo `Flow`), se copia el import también.

- [ ] **Step 11: Ajustar `Daos.kt`**

En `app/src/main/java/es/laterraza/tpv/data/db/Daos.kt`:

1. Borrar la interfaz `ProductDao` entera con su KDoc. Su papel lo hace ahora `CatalogDao`, y el stock llega en la fase 5.
2. Borrar la interfaz `OutboxDao` (ya está en `OutboxDao.kt`).
3. Sustituir la interfaz `SaleDao` (con su KDoc) por:

```kotlin
/**
 * Acceso a ventas, líneas, pagos y series.
 *
 * [recordSaleWithOutbox] es la operación que sostiene el modo sin conexión. La
 * cabecera, las líneas, los pagos y la fila de la outbox se escriben **en una
 * sola transacción**: o está todo, o no está nada.
 *
 * No hay `@Update` de la venta: una venta emitida no cambia. Solo cambia su
 * estado de sincronización.
 */
@Dao
interface SaleDao {

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun findById(id: String): SaleEntity?

    @Query("SELECT * FROM sales ORDER BY ts DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE sync_state = :state ORDER BY ts ASC")
    suspend fun findBySyncState(state: String): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales WHERE ticket_number = :ticketNumber")
    suspend fun ticketNumberExists(ticketNumber: String): Int

    @Query("SELECT COUNT(*) FROM sales")
    suspend fun countSales(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLines(lines: List<SaleLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<SalePaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutboxEntry(outbox: OutboxEntity)

    @Query("UPDATE sales SET sync_state = :state WHERE id = :id")
    suspend fun updateSyncState(id: String, state: String)

    @Query("SELECT * FROM sale_lines WHERE sale_id = :saleId ORDER BY rowid")
    suspend fun linesOf(saleId: String): List<SaleLineEntity>

    @Query("SELECT * FROM sale_payments WHERE sale_id = :saleId ORDER BY rowid")
    suspend fun paymentsOf(saleId: String): List<SalePaymentEntity>

    @Query("SELECT * FROM sale_lines WHERE product_id = :productId")
    suspend fun linesOfProduct(productId: String): List<SaleLineEntity>

    /**
     * Ventas de un turno, para el arqueo.
     *
     * Solo las de [completedStatus]: una venta anulada no ha entrado en caja, y
     * sumarla haría que el arqueo mostrara un descuadre que en realidad es una
     * venta que se canceló.
     *
     * Usa el índice de `shift_id`. Ver SaleEntity.
     */
    @Query("SELECT * FROM sales WHERE shift_id = :shiftId AND status = :completedStatus ORDER BY ts ASC")
    suspend fun salesOfShift(shiftId: String, completedStatus: String): List<SaleEntity>

    /**
     * Venta completa más su entrada en la outbox, todo o nada.
     *
     * `ABORT` y no `REPLACE` en los inserts: si el UUID ya existe, es una
     * reentrega del mismo cobro y debe fallar, no sobrescribir el ticket ya
     * emitido. Sobrescribir un ticket fiscal ya impreso es peor que duplicarlo.
     */
    @Transaction
    suspend fun recordSaleWithOutbox(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        payments: List<SalePaymentEntity>,
        outbox: OutboxEntity,
    ) {
        insertSale(sale)
        insertLines(lines)
        insertPayments(payments)
        insertOutboxEntry(outbox)
    }

    /** El número que toca en la serie, o null si la serie no existe. */
    @Query("SELECT next_number FROM invoice_series WHERE id = :seriesId")
    suspend fun nextNumber(seriesId: String): Long?

    /** Gasta el número. Devuelve las filas tocadas: 1, o 0 si la serie no existe. */
    @Query("UPDATE invoice_series SET next_number = next_number + 1 WHERE id = :seriesId")
    suspend fun advanceSeries(seriesId: String): Int

    /** IGNORE: `Inicializador` la inserta en cada arranque y no debe reiniciar el contador. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeries(series: InvoiceSeriesEntity)
}
```

Si el `salesOfShift` original tiene otro KDoc u otra firma, se conserva el original: lo usa el arqueo de la fase 4. `CashShiftDao` y `FiscalRecordDao` no cambian. Comprobar que los imports de `Daos.kt` siguen cubriendo `Dao`, `Insert`, `OnConflictStrategy`, `Query`, `Transaction`, `Update` (lo usa `CashShiftDao`) y `Flow`.

- [ ] **Step 12: Registrar las entidades y los DAO en la base**

En `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt`, conservar el KDoc y `obtener(context)` tal cual, y sustituir la anotación `@Database` y los DAO abstractos por:

```kotlin
@Database(
    entities = [
        // Carta y sala (fase 1)
        FamilyEntity::class,
        ProductEntity::class,
        ProductFormatEntity::class,
        ProductAllergenEntity::class,
        NotePresetEntity::class,
        DiningAreaEntity::class,
        TableEntity::class,
        CourseEntity::class,
        PrepStationEntity::class,
        EmployeeEntity::class,
        // Cuentas (fase 1)
        VoidReasonEntity::class,
        OrderEntity::class,
        OrderLineEntity::class,
        StationTicketEntity::class,
        StationTicketLineEntity::class,
        // Ventas
        InvoiceSeriesEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        SalePaymentEntity::class,
        AuditEventEntity::class,
        CashShiftEntity::class,
        FiscalRecordEntity::class,
        OutboxEntity::class,
    ],
    // Sigue en 1: no hay ninguna instalación con datos, así que no hace falta
    // migración. En cuanto haya una tablet en el bar, cada cambio sube la
    // versión con su Migration probada.
    version = 1,
    exportSchema = true,
)
abstract class PosDatabase : RoomDatabase() {
    abstract fun catalog(): CatalogDao
    abstract fun orders(): OrderDao
    abstract fun audit(): AuditDao
    abstract fun sales(): SaleDao
    abstract fun cashShifts(): CashShiftDao
    abstract fun fiscalRecords(): FiscalRecordDao
    abstract fun outbox(): OutboxDao
```

Buscar usos de `products()` fuera de `data/db`:

Run: `grep -rn "\.products()" app/src`
Expected: ninguna línea. Si sale alguna, se cambia por `catalog()` con la consulta equivalente.

- [ ] **Step 13: Regenerar el esquema exportado**

Run: `./gradlew :app:kspDebugKotlin`
Expected: BUILD SUCCESSFUL, sin avisos de Room del tipo «… column references a foreign key but it is not part of an index». `git diff --stat app/schemas` muestra cambios en `1.json`, y `grep -c '"tableName"' app/schemas/es.laterraza.tpv.data.db.PosDatabase/1.json` devuelve 23.

- [ ] **Step 14: Ejecutar las pruebas**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.*"`
Expected: PASS (`BaseEnMemoriaTest` 1, `SinBorradosTest` 3, `CatalogDaoTest` 4).

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, todas.

- [ ] **Step 15: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/data/db app/schemas app/src/test/java/es/laterraza/tpv/data
git commit -m "Esquema de la fase 1: carta, sala, cuentas, comandas, pagos y auditoría

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Repositorios Room, reloj e identificadores

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomTransaccion.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomCatalogRepository.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomOrderRepository.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomAuditLog.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/sistema/RelojDelSistema.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/sistema/RelojDelSistemaTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/RepositoriosRoomTest.kt`

**Interfaces:**
- Consumes: los puertos de la tarea 6 (`Transaccion`, `Clock`, `IdGenerator`, `CatalogRepository`, `OrderRepository`, `SaleRepository`, `AuditLog`, `EventoAuditoria`); los DAO y entidades de la tarea 7; el dominio de las tareas 2 a 5; en pruebas, `baseEnMemoria()`, `cargarFixture(db)`, `esperaError<T>`, `Ejemplos`, `FakeReloj` y `AbrirCuentaMesa`.
- Produces:
  - Paquete `es.laterraza.tpv.data.repo`: `RoomTransaccion(db)`, `RoomCatalogRepository(db)`, `RoomOrderRepository(db, reloj: Clock)`, `RoomSaleRepository(db)` y `RoomAuditLog(db)`, todos con `@Inject constructor`. Las funciones de `Mapeos.kt` son `internal`.
  - Paquete `es.laterraza.tpv.data.sistema`: `RelojDelSistema` (`@Inject constructor()`, zona `Europe/Madrid`; constructor secundario `RelojDelSistema(zona: ZoneId, reloj: java.time.Clock)` para las pruebas) e `IdsAleatorios` (`@Inject constructor()`, UUID).
  - Constante `RelojDelSistema.ZONA_BAR = ZoneId.of("Europe/Madrid")`.

Decisiones que el implementador tiene que respetar:

- Cada repositorio que comprueba algo antes de escribir lo hace dentro de `db.withTransaction`. Si ya hay una transacción abierta (la del caso de uso), Room la reutiliza; si no, abre una. Así la comprobación de mesa libre, la de versión y la numeración son atómicas aunque alguien llame al repositorio sin pasar por un caso de uso.
- `RoomOrderRepository.insertar` lanza `MesaOcupada` con el **nombre** de la mesa («I1»), igual que `AbrirCuentaMesa`, porque ese texto lo ve el camarero.
- El número de una comanda (`seq`) es el siguiente del puesto contando desde el inicio del día del bar (`reloj.inicioDelDia(comanda.ts)`). Las comandas se insertan de una en una para que dos del mismo puesto en el mismo envío tengan números distintos.
- En `orders` no hay columna para la hora de anulación de la cuenta: al anular, la cuenta se cierra en ese momento, así que se lee de `closed_ts`.
- La venta se guarda con `shift_id = null` (los turnos llegan en la fase 4), `status = "completed"` y `sync_state = "pending"`. El pago es una sola fila con id `"<venta>-1"`; la outbox, una fila con id `"venta-<venta>"` y `entity_type = "sale"`.

- [ ] **Step 1: Escribir la prueba del reloj**

`app/src/test/java/es/laterraza/tpv/data/sistema/RelojDelSistemaTest.kt`:

```kotlin
package es.laterraza.tpv.data.sistema

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class RelojDelSistemaTest {

    private fun relojEn(instante: String) =
        RelojDelSistema(RelojDelSistema.ZONA_BAR, java.time.Clock.fixed(Instant.parse(instante), ZoneOffset.UTC))

    private fun ms(instante: String) = Instant.parse(instante).toEpochMilli()

    @Test
    fun `la hora es la del reloj en milisegundos`() {
        assertEquals(ms("2026-10-09T18:00:00Z"), relojEn("2026-10-09T18:00:00Z").ahora())
    }

    @Test
    fun `el día empieza a medianoche de Madrid, no de UTC`() {
        // 23:30 UTC del 9 es la 1:30 del 10 en Madrid (verano, UTC+2).
        val reloj = relojEn("2026-10-09T23:30:00Z")
        assertEquals(ms("2026-10-09T22:00:00Z"), reloj.inicioDelDia(reloj.ahora()))
    }

    @Test
    fun `el día del cambio de hora también empieza a medianoche`() {
        // El 25 de octubre de 2026 se atrasa la hora; la medianoche aún es UTC+2.
        val reloj = relojEn("2026-10-25T12:00:00Z")
        assertEquals(ms("2026-10-24T22:00:00Z"), reloj.inicioDelDia(reloj.ahora()))
    }
}
```

- [ ] **Step 2: Escribir las pruebas de los repositorios**

`app/src/test/java/es/laterraza/tpv/data/RepositoriosRoomTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StationTicketLineEntity
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.LineaComanda
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoriosRoomTest {

    private lateinit var db: PosDatabase
    private lateinit var tx: RoomTransaccion
    private lateinit var catalogo: RoomCatalogRepository
    private lateinit var cuentas: RoomOrderRepository
    private lateinit var ventas: RoomSaleRepository
    private lateinit var auditoria: RoomAuditLog

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        tx = RoomTransaccion(db)
        catalogo = RoomCatalogRepository(db)
        // FakeReloj cuenta los días en UTC: basta para probar que el número de
        // comanda vuelve a 1 al cambiar de día. La zona de Madrid la prueba
        // RelojDelSistemaTest.
        cuentas = RoomOrderRepository(db, FakeReloj())
        ventas = RoomSaleRepository(db)
        auditoria = RoomAuditLog(db)
    }

    @After
    fun cerrar() = db.close()

    // --- Cuentas ---

    @Test
    fun `una cuenta vuelve de la base igual que entró`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val conLineas = abierta
            .anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2, nota = "sin espuma"))
            .anadirLinea(Ejemplos.linea(Ejemplos.SECRETO, formato = Ejemplos.SECRETO.formatos[1]))
        cuentas.actualizar(conLineas, abierta.version)
        assertEquals(conLineas, cuentas.cuenta(abierta.id))

        val anulada = conLineas.anular(Ejemplos.OTRO, "se marchan", Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(anulada, conLineas.version)
        assertEquals(anulada, cuentas.cuenta(abierta.id))
        assertNull(cuentas.abiertaDeMesa(Ejemplos.I1.id))

        val barra = Ejemplos.barra("Paco")
        cuentas.insertar(barra)
        assertEquals(barra, cuentas.cuenta(barra.id))
    }

    @Test
    fun `guardar con una versión vieja falla y no escribe nada`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val primera = abierta.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(primera, 0)

        // Otro dispositivo partió de la versión 0 y añadió otra cosa.
        val segunda = abierta.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        val e = esperaError<ErrorCuenta.CuentaModificada> { cuentas.actualizar(segunda, 0) }

        assertEquals(0L, e.esperada)
        assertEquals(1L, e.actual)
        assertEquals(primera, cuentas.cuenta(abierta.id))
        esperaError<ErrorCuenta.NoEncontrado> { cuentas.actualizar(segunda.copy(id = "no-existe"), 0) }
    }

    @Test
    fun `una mesa con cuenta viva no admite otra`() = runBlocking<Unit> {
        cuentas.insertar(Ejemplos.mesaI1())

        val e = esperaError<ErrorCuenta.MesaOcupada> { cuentas.insertar(Ejemplos.mesaI1().copy(id = "cuenta-2")) }

        assertEquals("I1", e.mesa)
        assertNull(cuentas.cuenta("cuenta-2"))
    }

    @Test
    fun `diez aperturas a la vez de la misma mesa dejan una sola cuenta`() = runBlocking<Unit> {
        val abrir = AbrirCuentaMesa(tx, catalogo, cuentas, RelojDelSistema(), IdsAleatorios(), Ejemplos.ACTOR)

        val resultados = withContext(Dispatchers.Default) {
            (1..10).map { async { runCatching { abrir(Ejemplos.I1.id, 2) } } }.awaitAll()
        }

        assertEquals(1, resultados.count { it.isSuccess })
        assertTrue(resultados.filter { it.isFailure }.all { it.exceptionOrNull() is ErrorCuenta.MesaOcupada })
        assertEquals(1, cuentas.observarAbiertas().first().size)
    }

    @Test
    fun `las abiertas son solo las vivas y llevan sus líneas`() = runBlocking<Unit> {
        val mesa = Ejemplos.mesaI1()
        cuentas.insertar(mesa)
        val conLinea = mesa.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        cuentas.actualizar(conLinea, 0)
        val barra = Ejemplos.barra()
        cuentas.insertar(barra)
        val barraAnulada = barra.anular(Ejemplos.ERROR_AL_PEDIR, null, Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(barraAnulada, 0)

        assertEquals(listOf(conLinea), cuentas.observarAbiertas().first())
        assertEquals(barraAnulada, cuentas.observarCuenta(barra.id).first())
    }

    // --- Comandas ---

    @Test
    fun `las comandas se numeran por puesto y el número vuelve a 1 cada día`() = runBlocking<Unit> {
        val ensalada = Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ens")
        val secreto = Ejemplos.linea(Ejemplos.SECRETO, id = "l-sec")
        val cana = Ejemplos.linea(Ejemplos.CANA, id = "l-cana")
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        cuentas.actualizar(cuenta.anadirLinea(ensalada).anadirLinea(secreto).anadirLinea(cana), 0)

        fun comanda(id: String, puestoId: String, linea: LineaCuenta, ts: Long) =
            ComandaPuesto(id, cuenta.id, puestoId, TipoComanda.COMANDA, ts, Ejemplos.ACTOR.empleadoId, listOf(LineaComanda.de(linea)))

        val dia = 86_400_000L
        cuentas.insertarComandas(
            listOf(
                comanda("c1", Ejemplos.COCINA.id, ensalada, Ejemplos.T0),
                comanda("c2", Ejemplos.PUESTO_BARRA.id, cana, Ejemplos.T0),
                comanda("c3", Ejemplos.COCINA.id, secreto, Ejemplos.T0),
            ),
        )
        cuentas.insertarComandas(listOf(comanda("c4", Ejemplos.COCINA.id, secreto, Ejemplos.T0 + dia)))

        val numeros = db.orders().ticketsOf(cuenta.id).associate { it.id to it.seq }
        assertEquals(mapOf("c1" to 1, "c2" to 1, "c3" to 2, "c4" to 1), numeros)
        assertEquals(
            listOf(StationTicketLineEntity("c1", "l-ens", qty = 1, notes = null)),
            db.orders().ticketLinesOf("c1"),
        )
    }

    // --- Ventas ---

    private fun ventaDePrueba(id: String = "venta-1", numero: Long = 1): Venta {
        val cuenta = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2))
            .anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        val pago = Pago.efectivo(cuenta.total(), Cents.of(20))
        return Venta.deCuenta(cuenta, id, "T", numero, Ejemplos.T0, Ejemplos.ACTOR, pago, Ejemplos.ids())
    }

    @Test
    fun `la serie se numera sin saltos ni repeticiones, también en paralelo`() = runBlocking<Unit> {
        assertEquals(1L, ventas.siguienteNumero("T"))
        assertEquals(2L, ventas.siguienteNumero("T"))

        val numeros = withContext(Dispatchers.Default) {
            (1..20).map { async { ventas.siguienteNumero("T") } }.awaitAll()
        }

        assertEquals((3L..22L).toList(), numeros.sorted())
        assertEquals(23L, db.sales().nextNumber("T"))
        esperaError<ErrorCuenta.NoEncontrado> { ventas.siguienteNumero("R") }
    }

    @Test
    fun `una venta se guarda con su pago y su fila en la outbox`() = runBlocking<Unit> {
        val venta = ventaDePrueba()

        ventas.registrar(venta)

        assertEquals(venta, ventas.venta(venta.id))
        val guardada = db.sales().findById(venta.id)!!
        assertEquals("T-000001", guardada.ticketNumber)
        assertEquals(1100L, guardada.totalCents)
        assertEquals(guardada.totalCents, guardada.subtotalCents + guardada.vatCents)
        assertNull(guardada.shiftId)
        assertEquals("pending", guardada.syncState)
        val pago = db.sales().paymentsOf(venta.id).single()
        assertEquals("EFECTIVO", pago.method)
        assertEquals(2000L, pago.cashGivenCents)
        assertEquals(900L, pago.cashChangeCents)
        assertEquals(1, db.outbox().countByType("sale"))
    }

    @Test
    fun `si algo falla dentro de la transacción no queda ni venta ni número gastado`() = runBlocking<Unit> {
        val resultado = runCatching {
            tx.ejecutar {
                val numero = ventas.siguienteNumero("T")
                ventas.registrar(ventaDePrueba(numero = numero))
                error("Se ha caído la luz")
            }
        }

        assertTrue(resultado.isFailure)
        assertEquals(1L, db.sales().nextNumber("T"))
        assertEquals(0, db.sales().countSales())
        assertEquals(0, db.outbox().count())
    }

    // --- Catálogo y auditoría ---

    @Test
    fun `la carta, la sala y los motivos de la base son los de los ejemplos`() = runBlocking<Unit> {
        assertEquals(Ejemplos.SECRETO, catalogo.producto(Ejemplos.SECRETO.id))
        assertNull(catalogo.producto("no-existe"))
        val carta = catalogo.observarCarta().first()
        assertEquals(listOf(Ejemplos.CANA), carta.productosDe("fam-bebidas"))
        assertEquals(listOf("fam-bebidas", "fam-varios", "fam-carnes"), carta.familias.map { it.id })

        val sala = catalogo.observarSala().first()
        assertEquals(listOf(Ejemplos.I1), sala.mesasDe(Ejemplos.INTERIOR.id))
        assertEquals(Ejemplos.BARRA, catalogo.zonaBarra())
        assertEquals(Ejemplos.I1, catalogo.mesa(Ejemplos.I1.id))

        assertEquals(Ejemplos.PASES, catalogo.pases())
        assertEquals(Ejemplos.PUESTOS, catalogo.puestos())
        assertEquals(Ejemplos.OTRO, catalogo.motivoAnulacion(Ejemplos.OTRO.id))
        assertEquals(Ejemplos.MOTIVOS, catalogo.motivosAnulacion())
    }

    @Test
    fun `un evento de auditoría vuelve con sus datos`() = runBlocking<Unit> {
        val evento = EventoAuditoria(
            id = "ev-1", ts = Ejemplos.T0, empleadoId = "emp-encargado", dispositivoId = "core",
            tipo = TipoEvento.LINEA_ANULADA, tipoEntidad = TipoEntidad.CUENTA, entidadId = "cuenta-1",
            motivo = "vr-rotura", datos = mapOf("linea" to "l-1", "producto" to "Caña", "gastado" to "true"),
        )

        auditoria.registrar(evento)

        assertEquals(listOf(evento), auditoria.eventosDe(TipoEntidad.CUENTA, "cuenta-1"))
        assertEquals(emptyList<EventoAuditoria>(), auditoria.eventosDe(TipoEntidad.CUENTA, "otra"))
    }
}
```

`Ejemplos.ids()` devuelve un `() -> String`, que es lo que piden `Cuenta.anular` y `Venta.deCuenta`. Si al compilar `Ejemplos.SECRETO.formatos[1]` no es la ración, el fallo está en `Ejemplos`, no aquí.

- [ ] **Step 3: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.RepositoriosRoomTest" --tests "es.laterraza.tpv.data.sistema.*"`
Expected: FAIL de compilación: `Unresolved reference: RoomTransaccion`, `RelojDelSistema`…

- [ ] **Step 4: Escribir el reloj y los identificadores**

`app/src/main/java/es/laterraza/tpv/data/sistema/RelojDelSistema.kt`:

```kotlin
package es.laterraza.tpv.data.sistema

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

/**
 * Reloj del bar. La hora se guarda siempre en UTC; la zona solo sirve para
 * saber dónde empieza el día, que es lo que reinicia el número de comanda.
 */
class RelojDelSistema(
    private val zona: ZoneId,
    private val reloj: java.time.Clock,
) : Clock {

    @Inject
    constructor() : this(ZONA_BAR, java.time.Clock.systemUTC())

    override fun ahora(): Long = reloj.millis()

    override fun inicioDelDia(ts: Long): Long =
        Instant.ofEpochMilli(ts).atZone(zona).toLocalDate().atStartOfDay(zona).toInstant().toEpochMilli()

    companion object {
        val ZONA_BAR: ZoneId = ZoneId.of("Europe/Madrid")
    }
}

/** Identificadores UUID: los genera quien crea el dato, sin pedirlos a la base. */
class IdsAleatorios @Inject constructor() : IdGenerator {
    override fun nuevo(): String = UUID.randomUUID().toString()
}
```

- [ ] **Step 5: Escribir los mapeos**

`app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.NotePresetEntity
import es.laterraza.tpv.data.db.OrderEntity
import es.laterraza.tpv.data.db.OrderLineEntity
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.SaleEntity
import es.laterraza.tpv.data.db.SaleLineEntity
import es.laterraza.tpv.data.db.SalePaymentEntity
import es.laterraza.tpv.data.db.SaleStatus
import es.laterraza.tpv.data.db.SyncState
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.data.db.VoidReasonEntity
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Anulacion
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.Gastado
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta

// Conversión entre las filas de Room y el dominio. Es el único sitio que sabe
// que los estados se guardan como el `name` del enum y el dinero como Long.

// --- Carta y sala ---

internal fun FamilyEntity.aDominio() = Familia(id, name, sortOrder)

internal fun ProductFormatEntity.aDominio() =
    Formato(id, productId, name, Cents(priceCents), costCents?.let(::Cents), sortOrder)

/** Null si el producto no tiene ningún formato activo: no se puede vender. */
internal fun ProductEntity.aDominio(
    formatos: List<ProductFormatEntity>,
    alergenos: List<ProductAllergenEntity>,
): Producto? {
    if (formatos.isEmpty()) return null
    return Producto(
        id = id,
        familiaId = familyId,
        nombre = name,
        iva = VatRate(vatRate),
        puestoId = stationId,
        paseId = defaultCourseId,
        formatos = formatos.sortedBy { it.sortOrder }.map { it.aDominio() },
        alergenos = alergenos.map { Alergeno(it.allergen) }.toSet(),
        orden = sortOrder,
    )
}

internal fun NotePresetEntity.aDominio() = NotaRapida(id, familyId, text, sortOrder)

internal fun DiningAreaEntity.aDominio() = Zona(id, name, hasTables, sortOrder)

internal fun TableEntity.aDominio() = Mesa(id, areaId, name, seats, sortOrder)

internal fun CourseEntity.aDominio() = Pase(id, name, sortOrder, fireOnSend)

internal fun PrepStationEntity.aDominio() = Puesto(id, name, notifyBarOrders)

internal fun VoidReasonEntity.aDominio() =
    MotivoAnulacion(id, text, Gastado.valueOf(consumed), requiresNote, sortOrder)

// --- Cuentas ---

internal fun Cuenta.aEntidad() = OrderEntity(
    id = id,
    kind = tipo.name,
    tableId = mesaId,
    areaId = zonaId,
    label = nombre,
    guests = comensales,
    status = estado.name,
    version = version,
    openedTs = abiertaTs,
    openedByEmployeeId = abiertaPor.empleadoId,
    openedByDeviceId = abiertaPor.dispositivoId,
    firstSentTs = primerEnvioTs,
    precheckTs = precuentaTs,
    closedTs = cerradaTs,
    saleId = ventaId,
    voidReasonId = anulacion?.motivoId,
    voidNote = anulacion?.nota,
    voidedByEmployeeId = anulacion?.empleadoId,
)

internal fun OrderEntity.aDominio(lineas: List<OrderLineEntity>) = Cuenta(
    id = id,
    tipo = TipoCuenta.valueOf(kind),
    mesaId = tableId,
    zonaId = areaId,
    nombre = label,
    comensales = guests,
    estado = EstadoCuenta.valueOf(status),
    version = version,
    abiertaTs = openedTs,
    abiertaPor = Actor(openedByEmployeeId, openedByDeviceId),
    primerEnvioTs = firstSentTs,
    precuentaTs = precheckTs,
    cerradaTs = closedTs,
    ventaId = saleId,
    // La cuenta se anula y se cierra en el mismo instante: la hora es closed_ts.
    anulacion = voidReasonId?.let {
        Anulacion(
            ts = checkNotNull(closedTs) { "Cuenta $id anulada sin closed_ts" },
            motivoId = it,
            nota = voidNote,
            empleadoId = checkNotNull(voidedByEmployeeId) { "Cuenta $id anulada sin empleado" },
        )
    },
    lineas = lineas.map { it.aDominio() },
)

internal fun LineaCuenta.aEntidad(cuentaId: String) = OrderLineEntity(
    id = id,
    orderId = cuentaId,
    productId = productoId,
    formatId = formatoId,
    nameSnapshot = nombre,
    formatNameSnapshot = nombreFormato,
    qty = cantidad,
    unitPriceCents = precioUnitario.value,
    unitCostCents = costeUnitario?.value,
    vatRate = iva.percent,
    notes = nota,
    courseId = paseId,
    stationId = puestoId,
    isInvitation = esInvitacion,
    invitationReason = motivoInvitacion,
    status = estado.name,
    createdTs = creadaTs,
    createdByEmployeeId = creadaPor.empleadoId,
    createdByDeviceId = creadaPor.dispositivoId,
    sentTs = enviadaTs,
    firedTs = marchadaTs,
    voidedTs = anulacion?.ts,
    voidReasonId = anulacion?.motivoId,
    voidNote = anulacion?.nota,
    voidedByEmployeeId = anulacion?.empleadoId,
)

internal fun OrderLineEntity.aDominio() = LineaCuenta(
    id = id,
    productoId = productId,
    formatoId = formatId,
    nombre = nameSnapshot,
    nombreFormato = formatNameSnapshot,
    cantidad = qty,
    precioUnitario = Cents(unitPriceCents),
    costeUnitario = unitCostCents?.let(::Cents),
    iva = VatRate(vatRate),
    nota = notes,
    paseId = courseId,
    puestoId = stationId,
    creadaTs = createdTs,
    creadaPor = Actor(createdByEmployeeId, createdByDeviceId),
    estado = EstadoLinea.valueOf(status),
    esInvitacion = isInvitation,
    motivoInvitacion = invitationReason,
    enviadaTs = sentTs,
    marchadaTs = firedTs,
    anulacion = voidReasonId?.let {
        Anulacion(
            ts = checkNotNull(voidedTs) { "Línea $id anulada sin voided_ts" },
            motivoId = it,
            nota = voidNote,
            empleadoId = checkNotNull(voidedByEmployeeId) { "Línea $id anulada sin empleado" },
        )
    },
)

// --- Ventas ---

internal fun Venta.aEntidad() = SaleEntity(
    id = id,
    ticketNumber = ticket,
    timestamp = ts,
    orderId = cuentaId,
    seriesId = serieId,
    number = numero,
    subtotalCents = base.value,
    vatCents = cuota.value,
    totalCents = total.value,
    status = SaleStatus.COMPLETED.value,
    employeeId = empleadoId,
    deviceId = dispositivoId,
    // Los turnos de caja llegan en la fase 4.
    shiftId = null,
    fiscalRecordId = null,
    syncState = SyncState.PENDING.value,
)

internal fun LineaVenta.aEntidad(ventaId: String) = SaleLineEntity(
    id = id,
    saleId = ventaId,
    productId = productoId,
    formatId = formatoId,
    nameSnapshot = nombre,
    formatNameSnapshot = nombreFormato,
    quantity = cantidad,
    unitPriceCents = precioUnitario.value,
    unitCostCents = costeUnitario?.value,
    discountPercent = 0,
    vatRate = iva.percent,
    lineTotalCents = importe.value,
    isInvitation = esInvitacion,
)

/** En la fase 1 una venta tiene un solo pago; los pagos mixtos llegan con la tarjeta. */
internal fun Venta.pagoAEntidad() = SalePaymentEntity(
    id = "$id-1",
    saleId = id,
    method = pago.metodo.name,
    amountCents = pago.importe.value,
    cashGivenCents = pago.entregado?.value,
    cashChangeCents = pago.cambio?.value,
)

internal fun SaleLineEntity.aDominio() = LineaVenta(
    id = id,
    productoId = productId,
    formatoId = formatId,
    nombre = nameSnapshot,
    nombreFormato = formatNameSnapshot,
    cantidad = quantity,
    precioUnitario = Cents(unitPriceCents),
    costeUnitario = unitCostCents?.let(::Cents),
    iva = VatRate(vatRate),
    esInvitacion = isInvitation,
)

internal fun SalePaymentEntity.aDominio() = Pago(
    metodo = MetodoPago.valueOf(method),
    importe = Cents(amountCents),
    entregado = cashGivenCents?.let(::Cents),
    cambio = cashChangeCents?.let(::Cents),
)

internal fun SaleEntity.aDominio(lineas: List<SaleLineEntity>, pagos: List<SalePaymentEntity>) = Venta(
    id = id,
    serieId = seriesId,
    numero = number,
    cuentaId = orderId,
    ts = timestamp,
    empleadoId = employeeId,
    dispositivoId = deviceId,
    lineas = lineas.map { it.aDominio() },
    pago = pagos.first().aDominio(),
)
```

- [ ] **Step 6: Escribir la transacción y el catálogo**

`app/src/main/java/es/laterraza/tpv/data/repo/RoomTransaccion.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject

/**
 * Transacción de Room. Si dentro ya hay otra abierta, Room la reutiliza: los
 * repositorios pueden abrir la suya sin romper la del caso de uso.
 */
class RoomTransaccion @Inject constructor(private val db: PosDatabase) : Transaccion {
    override suspend fun <T> ejecutar(bloque: suspend () -> T): T = db.withTransaction { bloque() }
}
```

`app/src/main/java/es/laterraza/tpv/data/repo/RoomCatalogRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomCatalogRepository @Inject constructor(db: PosDatabase) : CatalogRepository {

    private val dao = db.catalog()

    override fun observarCarta(): Flow<Carta> = combine(
        dao.observeFamilies(),
        dao.observeProducts(),
        dao.observeFormats(),
        dao.observeAllergens(),
        dao.observeNotes(),
    ) { familias, productos, formatos, alergenos, notas ->
        val formatosDe = formatos.groupBy { it.productId }
        val alergenosDe = alergenos.groupBy { it.productId }
        Carta(
            familias = familias.map { it.aDominio() },
            // Un producto sin formatos activos no se puede pedir: no sale en la carta.
            productos = productos.mapNotNull {
                it.aDominio(formatosDe[it.id].orEmpty(), alergenosDe[it.id].orEmpty())
            },
            notas = notas.map { it.aDominio() },
        )
    }

    override fun observarSala(): Flow<PlanoSala> =
        combine(dao.observeAreas(), dao.observeTables()) { zonas, mesas ->
            PlanoSala(zonas.map { it.aDominio() }, mesas.map { it.aDominio() })
        }

    override suspend fun mesa(id: String): Mesa? = dao.table(id)?.aDominio()

    override suspend fun producto(id: String): Producto? =
        dao.product(id)?.aDominio(dao.formatsOf(id), dao.allergensOf(id))

    override suspend fun pases(): Map<String, Pase> = dao.courses().map { it.aDominio() }.associateBy { it.id }

    override suspend fun puestos(): Map<String, Puesto> = dao.stations().map { it.aDominio() }.associateBy { it.id }

    override suspend fun motivoAnulacion(id: String): MotivoAnulacion? = dao.voidReason(id)?.aDominio()

    override suspend fun motivosAnulacion(): List<MotivoAnulacion> = dao.voidReasons().map { it.aDominio() }

    override suspend fun zonaBarra(): Zona? = dao.barArea()?.aDominio()
}
```

- [ ] **Step 7: Escribir el repositorio de cuentas**

`app/src/main/java/es/laterraza/tpv/data/repo/RoomOrderRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StationTicketEntity
import es.laterraza.tpv.data.db.StationTicketLineEntity
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomOrderRepository @Inject constructor(
    private val db: PosDatabase,
    private val reloj: Clock,
) : OrderRepository {

    private val dao = db.orders()

    override fun observarAbiertas(): Flow<List<Cuenta>> =
        combine(dao.observeOpen(), dao.observeOpenLines()) { cuentas, lineas ->
            val lineasDe = lineas.groupBy { it.orderId }
            cuentas.map { it.aDominio(lineasDe[it.id].orEmpty()) }
        }

    override fun observarCuenta(id: String): Flow<Cuenta?> =
        combine(dao.observeOrder(id), dao.observeLines(id)) { cuenta, lineas -> cuenta?.aDominio(lineas) }

    override suspend fun cuenta(id: String): Cuenta? =
        db.withTransaction { dao.order(id)?.aDominio(dao.lines(id)) }

    override suspend fun abiertaDeMesa(mesaId: String): Cuenta? =
        db.withTransaction { dao.openOfTable(mesaId)?.let { it.aDominio(dao.lines(it.id)) } }

    override suspend fun insertar(cuenta: Cuenta): Unit = db.withTransaction {
        // Comprobar y escribir en la misma transacción: Room no deja que otra
        // escritura se cuele entre las dos.
        val mesaId = cuenta.mesaId
        if (mesaId != null && dao.openOfTable(mesaId) != null) {
            throw ErrorCuenta.MesaOcupada(db.catalog().table(mesaId)?.name ?: mesaId)
        }
        dao.insertOrder(cuenta.aEntidad())
        dao.upsertLines(cuenta.lineas.map { it.aEntidad(cuenta.id) })
    }

    override suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long): Unit = db.withTransaction {
        val actual = dao.version(cuenta.id) ?: throw ErrorCuenta.NoEncontrado("la cuenta ${cuenta.id}")
        if (actual != versionEsperada) throw ErrorCuenta.CuentaModificada(versionEsperada, actual)
        dao.updateOrder(cuenta.aEntidad())
        // Upsert y no REPLACE: REPLACE borra la fila antes de insertarla y
        // chocaría con las comandas que ya apuntan a la línea.
        dao.upsertLines(cuenta.lineas.map { it.aEntidad(cuenta.id) })
    }

    override suspend fun insertarComandas(comandas: List<ComandaPuesto>): Unit = db.withTransaction {
        // De una en una: la segunda comanda del mismo puesto tiene que ver ya la
        // primera para llevar el número siguiente.
        for (c in comandas) {
            val seq = dao.lastSeq(c.puestoId, reloj.inicioDelDia(c.ts)) + 1
            dao.insertTickets(
                listOf(
                    StationTicketEntity(
                        id = c.id,
                        orderId = c.cuentaId,
                        stationId = c.puestoId,
                        kind = c.tipo.name,
                        seq = seq,
                        createdTs = c.ts,
                        createdByEmployeeId = c.empleadoId,
                    ),
                ),
            )
            dao.insertTicketLines(
                c.lineas.map { StationTicketLineEntity(c.id, it.lineaId, it.cantidad, it.nota) },
            )
        }
    }
}
```

`lastSeq` cuenta desde `created_ts >= since`, así que una comanda de ayer no suma. Si el bar cierra después de medianoche, las comandas de la 1:00 empiezan otra vez en 1: es lo que espera la cocina, porque es la numeración del día natural.

- [ ] **Step 8: Escribir el repositorio de ventas y la auditoría**

`app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.data.db.OutboxEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class RoomSaleRepository @Inject constructor(private val db: PosDatabase) : SaleRepository {

    private val dao = db.sales()

    override suspend fun siguienteNumero(serieId: String): Long = db.withTransaction {
        val numero = dao.nextNumber(serieId) ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        dao.advanceSeries(serieId)
        numero
    }

    override suspend fun registrar(venta: Venta) {
        dao.recordSaleWithOutbox(
            sale = venta.aEntidad(),
            lines = venta.lineas.map { it.aEntidad(venta.id) },
            payments = listOf(venta.pagoAEntidad()),
            outbox = OutboxEntity(
                id = "venta-${venta.id}",
                entityType = "sale",
                entityId = venta.id,
                payloadJson = cuerpo(venta).toString(),
                createdTs = venta.ts,
                nextAttemptTs = venta.ts,
            ),
        )
    }

    override suspend fun venta(id: String): Venta? = db.withTransaction {
        dao.findById(id)?.aDominio(dao.linesOf(id), dao.paymentsOf(id))
    }

    /**
     * Lo que se subirá al servidor cuando lo haya (fase 3). Lleva lo mismo que
     * el ticket impreso; nunca el nombre de barra, que no está en la venta.
     */
    private fun cuerpo(venta: Venta): JsonObject = buildJsonObject {
        put("id", venta.id)
        put("ticket", venta.ticket)
        put("serie", venta.serieId)
        put("numero", venta.numero)
        put("cuentaId", venta.cuentaId)
        put("ts", venta.ts)
        put("empleadoId", venta.empleadoId)
        put("dispositivoId", venta.dispositivoId)
        put("totalCents", venta.total.value)
        put("baseCents", venta.base.value)
        put("cuotaCents", venta.cuota.value)
        putJsonArray("lineas") {
            venta.lineas.forEach { l ->
                addJsonObject {
                    put("id", l.id)
                    put("productoId", l.productoId)
                    put("formatoId", l.formatoId)
                    put("nombre", l.nombre)
                    put("formato", l.nombreFormato)
                    put("cantidad", l.cantidad)
                    put("precioCents", l.precioUnitario.value)
                    put("iva", l.iva.percent)
                    put("invitacion", l.esInvitacion)
                }
            }
        }
        putJsonObject("pago") {
            put("metodo", venta.pago.metodo.name)
            put("importeCents", venta.pago.importe.value)
            put("entregadoCents", venta.pago.entregado?.value)
            put("cambioCents", venta.pago.cambio?.value)
        }
    }
}
```

`app/src/main/java/es/laterraza/tpv/data/repo/RoomAuditLog.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.data.db.AuditEventEntity
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class RoomAuditLog @Inject constructor(db: PosDatabase) : AuditLog {

    private val dao = db.audit()
    private val datos = MapSerializer(String.serializer(), String.serializer())

    override suspend fun registrar(evento: EventoAuditoria) {
        dao.insert(
            AuditEventEntity(
                id = evento.id,
                ts = evento.ts,
                employeeId = evento.empleadoId,
                deviceId = evento.dispositivoId,
                kind = evento.tipo,
                entityType = evento.tipoEntidad,
                entityId = evento.entidadId,
                reason = evento.motivo,
                payloadJson = Json.encodeToString(datos, evento.datos),
            ),
        )
    }

    override suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria> =
        dao.eventsOf(tipoEntidad, entidadId).map {
            EventoAuditoria(
                id = it.id,
                ts = it.ts,
                empleadoId = it.employeeId,
                dispositivoId = it.deviceId,
                tipo = it.kind,
                tipoEntidad = it.entityType,
                entidadId = it.entityId,
                motivo = it.reason,
                datos = Json.decodeFromString(datos, it.payloadJson),
            )
        }
}
```

- [ ] **Step 9: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.RepositoriosRoomTest" --tests "es.laterraza.tpv.data.sistema.*"`
Expected: PASS (11 de `RepositoriosRoomTest` y 3 de `RelojDelSistemaTest`).

Si la prueba de las diez aperturas falla con dos cuentas abiertas, la comprobación de `insertar` se ha sacado de `withTransaction`: tiene que estar dentro. Si falla con `SQLiteDatabaseLockedException`, se ha usado `runInTransaction` en lugar de `withTransaction`.

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, todas.

- [ ] **Step 10: Comprobar que application/ sigue limpio**

Run: `grep -rnE "import (android|androidx|dagger)" app/src/main/java/es/laterraza/tpv/application app/src/main/java/es/laterraza/tpv/domain`
Expected: ninguna línea.

- [ ] **Step 11: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/data/repo app/src/main/java/es/laterraza/tpv/data/sistema app/src/test/java/es/laterraza/tpv/data
git commit -m "Repositorios Room, reloj del bar e identificadores

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Datos de referencia y semillas

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/seed/DatosDeReferencia.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/seed/Inicializador.kt`
- Create: `app/src/debug/java/es/laterraza/tpv/data/seed/SemillaDebug.kt`
- Create: `app/src/debug/java/es/laterraza/tpv/di/SemillaModule.kt`
- Create: `app/src/release/java/es/laterraza/tpv/di/SemillaModule.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/InicializadorTest.kt`
- Test: `app/src/testDebug/java/es/laterraza/tpv/SemillaDebugTest.kt`

**Interfaces:**
- Consumes: `PosDatabase` y sus DAO (tarea 7), en especial `insertVoidReasons`, `insertEmployees` e `insertSeries` (IGNORE) y `countProducts()`; `SERIE_TICKETS` (tarea 6); `RoomCatalogRepository` (tarea 8); en pruebas, `baseEnMemoria()`, `cargarFixture(db)` y `Ejemplos`.
- Produces:
  - Paquete `es.laterraza.tpv.data.seed`:
    - `object DatosDeReferencia { const val ENCARGADO_ID = "emp-encargado"; const val DISPOSITIVO_CORE = "core"; val MOTIVOS: List<VoidReasonEntity>; val ENCARGADO: EmployeeEntity; val SERIE: InvoiceSeriesEntity; suspend fun cargar(db: PosDatabase) }`
    - `interface SemillaInicial { suspend fun cargar(db: PosDatabase) }`
    - `class SemillaVacia @Inject constructor() : SemillaInicial`
    - `class Inicializador @Inject constructor(db: PosDatabase, semilla: SemillaInicial) { suspend fun asegurarDatos() }`
  - Solo en debug: `class SemillaDebug @Inject constructor() : SemillaInicial`.
  - `es.laterraza.tpv.di.SemillaModule` (uno en `debug`, otro en `release`) enlaza `SemillaInicial`. La tarea 10 lo da por hecho.

Decisiones que el implementador tiene que respetar:

- Lo que el cobro necesita para funcionar (la serie `T`, los siete motivos de anulación y el empleado «Encargado») está en `main` y se inserta **en cada arranque** con IGNORE. Así una instalación de `release` puede cobrar desde el primer día y un arranque nunca reinicia el contador de la serie ni pisa un motivo que el encargado haya cambiado.
- La carta y la sala de ejemplo se cargan **solo si no hay ningún producto**. En `release` la semilla es `SemillaVacia`: la carta real se dará de alta el 12 de octubre.
- Los identificadores de la semilla de debug coinciden con los de `Ejemplos` para la caña, la ensalada y el secreto, y con los pases, puestos y zonas. La prueba de aceptación (tarea 13) se apoya en ello.
- La carta de debug es **genérica**, no la del bar: la carta reciente solo existe en fotos que están en `PRIVATE/` y no va a git. Precios orientativos, IVA del 10 % (hostelería). Sin dirección, teléfono ni NIF del bar.

- [ ] **Step 1: Escribir la prueba del inicializador**

`app/src/test/java/es/laterraza/tpv/data/InicializadorTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.cuenta.SERIE_TICKETS
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaInicial
import es.laterraza.tpv.data.seed.SemillaVacia
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InicializadorTest {

    /** Semilla que cuenta las veces que se carga y mete la carta del fixture. */
    private class SemillaContada : SemillaInicial {
        var veces = 0
        override suspend fun cargar(db: PosDatabase) {
            veces++
            cargarFixture(db)
        }
    }

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
    }

    @After
    fun cerrar() = db.close()

    private fun filas(tabla: String): Int =
        db.query("SELECT COUNT(*) FROM $tabla", null).use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun `en una base vacía crea la serie, los motivos, el encargado y la carta`() = runBlocking<Unit> {
        val semilla = SemillaContada()

        Inicializador(db, semilla).asegurarDatos()

        assertEquals(1L, db.sales().nextNumber(SERIE_TICKETS))
        assertEquals(7, db.catalog().voidReasons().size)
        assertEquals(1, filas("employees"))
        assertEquals(1, semilla.veces)
        assertEquals(3, db.catalog().countProducts())
    }

    @Test
    fun `arrancar otra vez no repite la semilla ni reinicia la serie`() = runBlocking<Unit> {
        val semilla = SemillaContada()
        val inicializador = Inicializador(db, semilla)
        inicializador.asegurarDatos()
        db.sales().advanceSeries(SERIE_TICKETS)

        inicializador.asegurarDatos()

        assertEquals(1, semilla.veces)
        assertEquals(2L, db.sales().nextNumber(SERIE_TICKETS))
        assertEquals(7, db.catalog().voidReasons().size)
        assertEquals(1, filas("employees"))
    }

    @Test
    fun `un motivo cambiado por el encargado no se pisa al arrancar`() = runBlocking<Unit> {
        val inicializador = Inicializador(db, SemillaVacia())
        inicializador.asegurarDatos()
        val cambiado = DatosDeReferencia.MOTIVOS.first().copy(text = "Se ha caído")
        db.openHelper.writableDatabase.execSQL("UPDATE void_reasons SET text = 'Se ha caído' WHERE id = '${cambiado.id}'")

        inicializador.asegurarDatos()

        assertEquals(cambiado, db.catalog().voidReason(cambiado.id))
    }

    @Test
    fun `en release la carta queda vacía pero se puede cobrar`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()

        assertEquals(0, db.catalog().countProducts())
        assertEquals(1L, db.sales().nextNumber(SERIE_TICKETS))
    }

    @Test
    fun `los motivos de referencia son los de los ejemplos y la especificación`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val catalogo = RoomCatalogRepository(db)

        val motivos = catalogo.motivosAnulacion()

        assertEquals(
            listOf("vr-rotura", "vr-devuelto", "vr-error-cocina", "vr-error-pedir", "vr-cambio-idea", "vr-agotado", "vr-otro"),
            motivos.map { it.id },
        )
        assertTrue(motivos.containsAll(Ejemplos.MOTIVOS))
        assertEquals(listOf("vr-otro"), motivos.filter { it.exigeNota }.map { it.id })
    }
}
```

`voidReasons()` devuelve los motivos activos ordenados por `sort_order` (tarea 7). `db.query(...)` es la consulta directa de `RoomDatabase`. En la prueba del motivo cambiado el `UPDATE` va por `openHelper.writableDatabase.execSQL` porque ningún DAO de la fase 1 edita motivos.

- [ ] **Step 2: Escribir la prueba de la semilla de debug**

`app/src/testDebug/java/es/laterraza/tpv/SemillaDebugTest.kt`:

```kotlin
package es.laterraza.tpv

import android.app.Application
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SemillaDebugTest {

    private lateinit var db: PosDatabase
    private lateinit var catalogo: RoomCatalogRepository

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        Inicializador(db, SemillaDebug()).asegurarDatos()
        catalogo = RoomCatalogRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `la sala tiene interior, terraza y barra`() = runBlocking<Unit> {
        val sala = catalogo.observarSala().first()

        assertEquals(listOf("zona-interior", "zona-terraza", "zona-barra"), sala.zonas.map { it.id })
        assertEquals((1..5).map { "I$it" }, sala.mesasDe("zona-interior").map { it.nombre })
        assertEquals((1..8).map { "T$it" }, sala.mesasDe("zona-terraza").map { it.nombre })
        assertEquals(emptyList<Any>(), sala.mesasDe("zona-barra"))
        assertEquals(Ejemplos.I1, catalogo.mesa(Ejemplos.I1.id))
        assertEquals(Ejemplos.BARRA, catalogo.zonaBarra())
    }

    @Test
    fun `los productos de los ejemplos están tal cual`() = runBlocking<Unit> {
        assertEquals(Ejemplos.CANA, catalogo.producto(Ejemplos.CANA.id))
        assertEquals(Ejemplos.ENSALADA, catalogo.producto(Ejemplos.ENSALADA.id))
        assertEquals(Ejemplos.SECRETO, catalogo.producto(Ejemplos.SECRETO.id))
        assertEquals(Ejemplos.COCINA, catalogo.puestos()[Ejemplos.COCINA.id])
        assertEquals(Ejemplos.SEGUNDOS, catalogo.pases()[Ejemplos.SEGUNDOS.id])
    }

    @Test
    fun `cada producto apunta a un pase y a un puesto que existen`() = runBlocking<Unit> {
        val carta = catalogo.observarCarta().first()
        val pases = catalogo.pases()
        val puestos = catalogo.puestos()
        val familias = carta.familias.map { it.id }.toSet()

        assertTrue(carta.productos.size >= 12)
        for (p in carta.productos) {
            assertTrue("${p.nombre}: pase ${p.paseId}", p.paseId in pases)
            assertTrue("${p.nombre}: puesto ${p.puestoId}", p.puestoId in puestos)
            assertTrue("${p.nombre}: familia ${p.familiaId}", p.familiaId in familias)
            assertTrue("${p.nombre}: precio", p.formatos.all { it.precio.value > 0 })
        }
    }

    @Test
    fun `pases, puestos y notas son los de la especificación`() = runBlocking<Unit> {
        val pases = catalogo.pases().values.sortedBy { it.orden }
        assertEquals(listOf("Bebidas", "Primeros", "Segundos", "Postres"), pases.map { it.nombre })
        assertEquals(listOf(true, true, false, false), pases.map { it.marchaAlEnviar })
        assertEquals(setOf("Cocina", "Barra"), catalogo.puestos().values.map { it.nombre }.toSet())

        val notas = catalogo.observarCarta().first().notas.map { it.texto }
        assertEquals(listOf("Poco hecho", "Al punto", "Muy hecho", "Sin sal", "Sin cebolla", "Para compartir"), notas)
    }

    @Test
    fun `la semilla no lleva datos del bar`() = runBlocking<Unit> {
        val textos = catalogo.observarCarta().first().let { c ->
            c.familias.map { it.nombre } + c.productos.map { it.nombre } + c.notas.map { it.texto }
        }
        // Ni NIF, ni teléfono, ni dirección: ningún texto con 9 cifras seguidas ni «calle».
        assertFalse(textos.any { Regex("\\d{9}").containsMatchIn(it) || it.contains("calle", ignoreCase = true) })
    }
}
```

`testDebug` comparte clases con `test` al lanzar `testDebugUnitTest`: `baseEnMemoria()` y `Ejemplos` están disponibles. `Ejemplos.SEGUNDOS` es el pase `pase-segundos` (tarea 3).

- [ ] **Step 3: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.InicializadorTest" --tests "es.laterraza.tpv.SemillaDebugTest"`
Expected: FAIL de compilación: `Unresolved reference: Inicializador`, `SemillaDebug`…

- [ ] **Step 4: Escribir los datos de referencia**

`app/src/main/java/es/laterraza/tpv/data/seed/DatosDeReferencia.kt`:

```kotlin
package es.laterraza.tpv.data.seed

import es.laterraza.tpv.application.cuenta.SERIE_TICKETS
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.VoidReasonEntity

/**
 * Lo mínimo para poder cobrar, también en `release`: la serie de tickets, los
 * motivos de anulación (especificación, §3.3) y el único empleado de la fase 1.
 * Se inserta en cada arranque con IGNORE: lo que ya existe no se toca.
 */
object DatosDeReferencia {

    const val ENCARGADO_ID = "emp-encargado"

    /** El Core es la tablet de barra. Las comanderas tendrán su propio id en la fase 2. */
    const val DISPOSITIVO_CORE = "core"

    val MOTIVOS = listOf(
        VoidReasonEntity("vr-rotura", "Rotura o caída", "SI", requiresNote = false, sortOrder = 1),
        VoidReasonEntity("vr-devuelto", "Devuelto por el cliente", "SI", requiresNote = false, sortOrder = 2),
        VoidReasonEntity("vr-error-cocina", "Error de cocina o de barra", "SI", requiresNote = false, sortOrder = 3),
        VoidReasonEntity("vr-error-pedir", "Error al pedir", "NO", requiresNote = false, sortOrder = 4),
        VoidReasonEntity("vr-cambio-idea", "El cliente cambió de idea", "SEGUN_ESTADO", requiresNote = false, sortOrder = 5),
        VoidReasonEntity("vr-agotado", "Producto agotado", "NO", requiresNote = false, sortOrder = 6),
        VoidReasonEntity("vr-otro", "Otro", "SEGUN_ESTADO", requiresNote = true, sortOrder = 7),
    )

    val ENCARGADO = EmployeeEntity(ENCARGADO_ID, "Encargado", role = "ENCARGADO")

    val SERIE = InvoiceSeriesEntity(SERIE_TICKETS, "Facturas simplificadas", nextNumber = 1, isRectifying = false)

    suspend fun cargar(db: PosDatabase) {
        db.catalog().insertVoidReasons(MOTIVOS)
        db.catalog().insertEmployees(listOf(ENCARGADO))
        db.sales().insertSeries(SERIE)
    }
}
```

Los textos y el `consumed` de los motivos que también están en `Ejemplos` tienen que ser idénticos; la última prueba del paso 1 lo comprueba.

- [ ] **Step 5: Escribir el inicializador**

`app/src/main/java/es/laterraza/tpv/data/seed/Inicializador.kt`:

```kotlin
package es.laterraza.tpv.data.seed

import androidx.room.withTransaction
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject

/** Carta y sala de partida. En debug es la de ejemplo; en release, ninguna. */
interface SemillaInicial {
    suspend fun cargar(db: PosDatabase)
}

/** La de `release`: la carta real la da de alta el encargado. */
class SemillaVacia @Inject constructor() : SemillaInicial {
    override suspend fun cargar(db: PosDatabase) = Unit
}

/** Se llama en cada arranque, antes de enseñar la sala. */
class Inicializador @Inject constructor(
    private val db: PosDatabase,
    private val semilla: SemillaInicial,
) {
    suspend fun asegurarDatos(): Unit = db.withTransaction {
        DatosDeReferencia.cargar(db)
        // Solo la primera vez: en cuanto hay un producto, la carta es del bar.
        if (db.catalog().countProducts() == 0) semilla.cargar(db)
    }
}
```

- [ ] **Step 6: Escribir la semilla de debug**

`app/src/debug/java/es/laterraza/tpv/data/seed/SemillaDebug.kt`:

```kotlin
package es.laterraza.tpv.data.seed

import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.NotePresetEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.TableEntity
import javax.inject.Inject

/**
 * Carta y sala de ejemplo, solo en debug. Es genérica: la carta del bar está en
 * fotos que no van a git y llega de verdad el 12 de octubre. La caña, la
 * ensalada y el secreto son los de las pruebas (`Ejemplos`), con los mismos ids.
 */
class SemillaDebug @Inject constructor() : SemillaInicial {

    override suspend fun cargar(db: PosDatabase) {
        val c = db.catalog()
        c.insertAreas(
            listOf(
                DiningAreaEntity("zona-interior", "Interior", hasTables = true, sortOrder = 1),
                DiningAreaEntity("zona-terraza", "Terraza", hasTables = true, sortOrder = 2),
                DiningAreaEntity("zona-barra", "Barra", hasTables = false, sortOrder = 3),
            ),
        )
        c.insertTables(
            (1..5).map { TableEntity("mesa-i$it", "zona-interior", "I$it", seats = 4, sortOrder = it) } +
                (1..8).map { TableEntity("mesa-t$it", "zona-terraza", "T$it", seats = 4, sortOrder = it) },
        )
        c.insertStations(
            listOf(
                PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true),
                PrepStationEntity("puesto-barra", "Barra", notifyBarOrders = false),
            ),
        )
        // Provisional hasta la decisión abierta 6 de la especificación.
        c.insertCourses(
            listOf(
                CourseEntity("pase-bebidas", "Bebidas", sortOrder = 1, fireOnSend = true),
                CourseEntity("pase-primeros", "Primeros", sortOrder = 2, fireOnSend = true),
                CourseEntity("pase-segundos", "Segundos", sortOrder = 3, fireOnSend = false),
                CourseEntity("pase-postres", "Postres", sortOrder = 4, fireOnSend = false),
            ),
        )
        c.insertFamilies(
            listOf(
                FamilyEntity("fam-bebidas", "Bebidas", sortOrder = 1),
                FamilyEntity("fam-varios", "Varios", sortOrder = 2),
                FamilyEntity("fam-carnes", "Carnes", sortOrder = 3),
                FamilyEntity("fam-postres", "Postres", sortOrder = 4),
            ),
        )

        val productos = mutableListOf<ProductEntity>()
        val formatos = mutableListOf<ProductFormatEntity>()

        // Un formato por producto salvo que se pasen varios: (id, nombre, céntimos, coste).
        fun producto(
            id: String, familia: String, nombre: String, puesto: String, pase: String, orden: Int,
            vararg fmt: Formato,
        ) {
            productos += ProductEntity(id, familia, nombre, 10, puesto, pase, sortOrder = orden)
            fmt.forEachIndexed { i, f ->
                formatos += ProductFormatEntity(f.id, id, f.nombre, f.precio, f.coste, sortOrder = i + 1)
            }
        }

        val barra = "puesto-barra"
        val cocina = "puesto-cocina"
        producto("prod-cana", "fam-bebidas", "Caña", barra, "pase-bebidas", 1, Formato("fmt-cana", "Caña", 150))
        producto("prod-refresco", "fam-bebidas", "Refresco", barra, "pase-bebidas", 2, Formato("fmt-refresco", "Lata", 220))
        producto("prod-agua", "fam-bebidas", "Agua", barra, "pase-bebidas", 3, Formato("fmt-agua", "Botella", 150))
        producto("prod-cafe", "fam-bebidas", "Café", barra, "pase-bebidas", 4, Formato("fmt-cafe", "Taza", 130))
        producto(
            "prod-vino", "fam-bebidas", "Vino de la casa", barra, "pase-bebidas", 5,
            Formato("fmt-vino-copa", "Copa", 250), Formato("fmt-vino-botella", "Botella", 1200),
        )
        producto("prod-copa", "fam-bebidas", "Copa", barra, "pase-bebidas", 6, Formato("fmt-copa", "Copa", 700))

        producto(
            "prod-ensalada", "fam-varios", "Ensalada mixta", cocina, "pase-primeros", 1,
            Formato("fmt-ensalada", "Unidad", 800, coste = 240),
        )
        producto(
            "prod-croquetas", "fam-varios", "Croquetas caseras", cocina, "pase-primeros", 2,
            Formato("fmt-croquetas-tapa", "Tapa", 300), Formato("fmt-croquetas-racion", "Ración", 900),
        )
        producto(
            "prod-bravas", "fam-varios", "Patatas bravas", cocina, "pase-primeros", 3,
            Formato("fmt-bravas-tapa", "Tapa", 250), Formato("fmt-bravas-racion", "Ración", 650),
        )

        producto(
            "prod-secreto", "fam-carnes", "Secreto ibérico", cocina, "pase-segundos", 1,
            Formato("fmt-secreto-plato", "Plato", 900), Formato("fmt-secreto-racion", "Ración", 1800),
        )
        producto(
            "prod-chuletillas", "fam-carnes", "Chuletillas de cordero", cocina, "pase-segundos", 2,
            Formato("fmt-chuletillas-racion", "Ración", 1600),
        )

        producto("prod-tarta", "fam-postres", "Tarta de queso", cocina, "pase-postres", 1, Formato("fmt-tarta", "Porción", 450))
        producto("prod-flan", "fam-postres", "Flan casero", cocina, "pase-postres", 2, Formato("fmt-flan", "Unidad", 400))

        c.insertProducts(productos)
        c.insertFormats(formatos)
        // Los de los ejemplos van sin alérgenos para que las pruebas los comparen tal cual.
        c.insertAllergens(
            listOf(
                ProductAllergenEntity("prod-croquetas", "GLUTEN"),
                ProductAllergenEntity("prod-croquetas", "LACTEOS"),
                ProductAllergenEntity("prod-croquetas", "HUEVOS"),
                ProductAllergenEntity("prod-tarta", "LACTEOS"),
                ProductAllergenEntity("prod-tarta", "HUEVOS"),
                ProductAllergenEntity("prod-tarta", "GLUTEN"),
                ProductAllergenEntity("prod-flan", "LACTEOS"),
                ProductAllergenEntity("prod-flan", "HUEVOS"),
            ),
        )
        c.insertNotes(
            listOf("Poco hecho", "Al punto", "Muy hecho", "Sin sal", "Sin cebolla", "Para compartir")
                .mapIndexed { i, texto -> NotePresetEntity("nota-${i + 1}", familyId = null, text = texto, sortOrder = i + 1) },
        )
    }

    private class Formato(val id: String, val nombre: String, val precio: Long, val coste: Long? = null)
}
```

Comprueba antes de compilar que los nombres de parámetro de `NotePresetEntity` (`familyId`, `text`, `sortOrder`) son los de la tarea 7; si `ProductAllergenEntity` usa otro nombre que `allergen`, el constructor posicional sigue valiendo.

- [ ] **Step 7: Enlazar la semilla con Hilt**

`app/src/debug/java/es/laterraza/tpv/di/SemillaModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.data.seed.SemillaInicial

@Module
@InstallIn(SingletonComponent::class)
abstract class SemillaModule {
    @Binds
    abstract fun semilla(impl: SemillaDebug): SemillaInicial
}
```

`app/src/release/java/es/laterraza/tpv/di/SemillaModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.seed.SemillaInicial
import es.laterraza.tpv.data.seed.SemillaVacia

@Module
@InstallIn(SingletonComponent::class)
abstract class SemillaModule {
    @Binds
    abstract fun semilla(impl: SemillaVacia): SemillaInicial
}
```

Mismo nombre y paquete en los dos: cada variante compila solo el suyo.

- [ ] **Step 8: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.InicializadorTest" --tests "es.laterraza.tpv.SemillaDebugTest"`
Expected: PASS (5 de `InicializadorTest` y 5 de `SemillaDebugTest`).

Run: `./gradlew :app:compileReleaseKotlin`
Expected: BUILD SUCCESSFUL. Si dice `Unresolved reference: SemillaDebug`, el módulo de debug se ha puesto en `main`.

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, todas.

- [ ] **Step 9: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/data/seed app/src/debug app/src/release app/src/test/java/es/laterraza/tpv/data/InicializadorTest.kt app/src/testDebug
git commit -m "Datos de referencia, inicializador y semilla de ejemplo

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Cableado con Hilt y arranque de la app

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/di/DatabaseModule.kt`
- Create: `app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt`
- Create: `app/src/main/java/es/laterraza/tpv/di/ClockModule.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/CasosCore.kt`
- Create: `app/src/main/java/es/laterraza/tpv/LaTerrazaApp.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/proguard-rules.pro` (al final)

**Interfaces:**
- Consumes: los casos de uso de la tarea 6 (todos con `@Inject constructor`); los repositorios, `RoomTransaccion`, `RelojDelSistema` e `IdsAleatorios` de la tarea 8; `Inicializador`, `SemillaModule` y `DatosDeReferencia` de la tarea 9; `PosDatabase.obtener(context)`, que ya existe.
- Produces:
  - `class CasosCore @Inject constructor(...)` en `es.laterraza.tpv.ui.core`, con estas propiedades públicas, que usan los `ViewModel` de las tareas 11 y 12: `catalogo: CatalogRepository`, `cuentas: OrderRepository`, `ventas: SaleRepository`, `reloj: Clock`, `abrirMesa: AbrirCuentaMesa`, `abrirBarra: AbrirCuentaBarra`, `anadir: AnadirLinea`, `anotar: AnotarLinea`, `enviar: EnviarComanda`, `marchar: MarcharPase`, `servir: MarcarServida`, `precuenta: PedirPrecuenta`, `anularLinea: AnularLinea`, `invitar: Invitar`, `anularCuenta: AnularCuenta`, `cobrar: CobrarEnEfectivo`.
  - `@EntryPoint interface DependenciasCore { fun casos(): CasosCore }` en el mismo fichero. La `MainActivity` de la tarea 11 lo usa con `EntryPointAccessors.fromApplication(...)`.
  - `class LaTerrazaApp : Application()`, `@HiltAndroidApp`, con `val datosListos: Deferred<Unit>`.

Decisiones que el implementador tiene que respetar:

- **Sin `hilt-navigation-compose` ni `@HiltViewModel`**: no está entre las dependencias permitidas. Los `ViewModel` reciben sus casos de uso por constructor y la pantalla los crea a partir de `CasosCore` (tarea 11). Así las pruebas de los `ViewModel` los construyen con los fakes, sin Hilt.
- El `Actor` de la fase 1 es siempre el encargado en el Core: `Actor(ENCARGADO_ID, DISPOSITIVO_CORE)`. Con el PIN de la fase 4 dejará de ser un `@Provides` fijo.
- `DatabaseModule` da la base y nada más (ajuste del plan): los repositorios sacan los DAO de ella.
- La app no espera a la base para dibujar: `datosListos` se lanza en `Dispatchers.IO` al crear la `Application`, y la sala se rellena sola cuando los flujos de Room emiten.
- Aquí no hay prueba unitaria nueva: lo que se prueba es que el grafo de Hilt está completo, y eso lo comprueba el compilador de Dagger. Por eso el paso 1 es la entrada al grafo y el paso 2 es ver que **no compila**.

- [ ] **Step 1: Declarar lo que la interfaz pedirá al grafo**

`app/src/main/java/es/laterraza/tpv/ui/core/CasosCore.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import javax.inject.Inject

/**
 * Todo lo que las pantallas del Core pueden pedir. Los ViewModel no conocen
 * Hilt: reciben de aquí lo que necesitan por constructor.
 */
class CasosCore @Inject constructor(
    val catalogo: CatalogRepository,
    val cuentas: OrderRepository,
    val ventas: SaleRepository,
    val reloj: Clock,
    val abrirMesa: AbrirCuentaMesa,
    val abrirBarra: AbrirCuentaBarra,
    val anadir: AnadirLinea,
    val anotar: AnotarLinea,
    val enviar: EnviarComanda,
    val marchar: MarcharPase,
    val servir: MarcarServida,
    val precuenta: PedirPrecuenta,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
    val cobrar: CobrarEnEfectivo,
)

/** Puerta de entrada al grafo para la actividad. Dagger la valida al compilar. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DependenciasCore {
    fun casos(): CasosCore
}
```

`app/src/main/java/es/laterraza/tpv/LaTerrazaApp.kt`:

```kotlin
package es.laterraza.tpv

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.data.seed.Inicializador
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

@HiltAndroidApp
class LaTerrazaApp : Application() {

    @Inject
    lateinit var inicializador: Inicializador

    /** Vive lo que vive el proceso: la Application no se destruye antes. */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Serie, motivos, encargado y, en debug, la carta de ejemplo. */
    lateinit var datosListos: Deferred<Unit>
        private set

    override fun onCreate() {
        super.onCreate()
        datosListos = alcance.async { inicializador.asegurarDatos() }
    }
}
```

`app/src/main/AndroidManifest.xml` queda así:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <!--
        allowBackup=false: la base cifrada y su clave no deben salir de la tablet
        en una copia de Google. El tema es del sistema porque la app aún no tiene
        res/; Compose pinta encima con su propio tema.
    -->
    <application
        android:name=".LaTerrazaApp"
        android:allowBackup="false"
        android:label="La Terraza TPV"
        android:theme="@android:style/Theme.Material.Light.NoActionBar" />

</manifest>
```

La actividad se añade en la tarea 11.

- [ ] **Step 2: Comprobar que el grafo está incompleto**

Run: `./gradlew :app:kspDebugKotlin`
Expected: FAIL con `[Dagger/MissingBinding] es.laterraza.tpv.application.Transaccion cannot be provided without an @Provides-annotated method` (u otro de los puertos: `CatalogRepository`, `Clock`, `Actor`…). Si compila, `DependenciasCore` no está en `SingletonComponent` o `CasosCore` no lo pide todo.

- [ ] **Step 3: Escribir los módulos**

`app/src/main/java/es/laterraza/tpv/di/DatabaseModule.kt`:

```kotlin
package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** La base cifrada. Los repositorios sacan de ella los DAO y las transacciones. */
    @Provides
    @Singleton
    fun base(@ApplicationContext context: Context): PosDatabase = PosDatabase.obtener(context)
}
```

`app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion

/** Une cada puerto de `application/` con su adaptador de Room. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun transaccion(impl: RoomTransaccion): Transaccion
    @Binds abstract fun catalogo(impl: RoomCatalogRepository): CatalogRepository
    @Binds abstract fun cuentas(impl: RoomOrderRepository): OrderRepository
    @Binds abstract fun ventas(impl: RoomSaleRepository): SaleRepository
    @Binds abstract fun auditoria(impl: RoomAuditLog): AuditLog
}
```

`app/src/main/java/es/laterraza/tpv/di/ClockModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.cuenta.Actor

@Module
@InstallIn(SingletonComponent::class)
abstract class ClockModule {
    @Binds abstract fun reloj(impl: RelojDelSistema): Clock
    @Binds abstract fun ids(impl: IdsAleatorios): IdGenerator

    companion object {
        /** Fase 1: quien opera es siempre el encargado, en la tablet de barra. */
        @Provides
        fun actor(): Actor = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)
    }
}
```

- [ ] **Step 4: Reglas de R8 para SQLCipher**

Al final de `app/proguard-rules.pro`:

```proguard
# --- SQLCipher ------------------------------------------------------------------
#
# La biblioteca nativa llama por JNI a clases de net.zetetic.database. R8 no ve
# esas llamadas y, sin estas reglas, las quita del release: la base no abre y el
# fallo solo aparece en la tablet. Son las reglas que indica el README de
# sqlcipher-android.
-keep,includedescriptorclasses class net.zetetic.database.** { *; }
-keep,includedescriptorclasses interface net.zetetic.database.** { *; }
```

Antes de dar el paso por bueno, abre el README de `sqlcipher-android` 4.6.1 (repositorio `sqlcipher/sqlcipher-android` en GitHub, apartado de ProGuard/R8) y comprueba que las reglas son esas. Si cambian, manda el README.

- [ ] **Step 5: Comprobar que compila en las dos variantes**

Run: `./gradlew :app:assembleDebug :app:assembleRelease`
Expected: BUILD SUCCESSFUL. El release se firma con la clave de debug o queda sin firmar, según esté configurado; aquí solo importa que R8 termine.

Si R8 falla con `Missing class` de `net.zetetic` o de `androidx.sqlite`, **no** añadas `-dontwarn` a ciegas: copia el aviso completo, para y avisa al usuario.

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, todas (no cambia ninguna prueba).

- [ ] **Step 6: Comprobar a mano que la app arranca**

Con una tablet o un emulador con API 26 o superior:

```bash
./gradlew :app:installDebug
adb shell monkey -p es.laterraza.tpv.debug -c android.intent.category.LAUNCHER 1
adb logcat -d -s AndroidRuntime:E
```

Expected: sin `FATAL EXCEPTION`. Como todavía no hay actividad, `monkey` dice que no encuentra ninguna; lo que se comprueba es que el proceso no muere al crear `LaTerrazaApp`. Si en el dispositivo ya había una versión anterior con otro esquema, primero `adb uninstall es.laterraza.tpv.debug`: el esquema sigue en la versión 1 y no hay migración.

- [ ] **Step 7: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/di app/src/main/java/es/laterraza/tpv/ui/core/CasosCore.kt app/src/main/java/es/laterraza/tpv/LaTerrazaApp.kt app/src/main/AndroidManifest.xml app/proguard-rules.pro
git commit -m "Cableado con Hilt, arranque de la app y reglas de R8 para SQLCipher

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Base de la interfaz y pantalla de Sala

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/Tema.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/Comun.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/Navegacion.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaViewModel.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaPantalla.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/ReglaMain.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/NavegacionTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/sala/SalaViewModelTest.kt`

**Interfaces:**
- Consumes: `CasosCore` y `DependenciasCore` (tarea 10); `AbrirCuentaMesa`, `AbrirCuentaBarra`, `CatalogRepository.observarSala()`, `OrderRepository.observarAbiertas()`, `Clock` (tarea 6); `Cuenta`, `EstadoCuenta`, `ErrorCuenta`, `Cuenta.LIMITE_NOMBRE` (tarea 3); `Mesa`, `Zona`, `PlanoSala.mesasDe` (tarea 2); en pruebas, `Escenario` y `Ejemplos`.
- Produces (paquete `es.laterraza.tpv.ui.core`):
  - `abstract class VistaModeloBase : ViewModel()` con `val mensaje: StateFlow<String?>`, `fun descartarMensaje()` y `protected fun lanzar(bloque: suspend () -> Unit): Job`, que convierte un `ErrorCuenta` en `mensaje`.
  - `inline fun <reified VM : ViewModel> ComponentActivity.vistaModelo(noinline crear: () -> VM): VM`.
  - Composables: `MostrarMensaje(vm: VistaModeloBase, avisos: SnackbarHostState)`, `ahoraCada(reloj: Clock, cadaMs: Long = 30_000): State<Long>`, `BarraSuperior(titulo: String, alVolver: (() -> Unit)? = null, acciones: @Composable RowScope.() -> Unit = {})`, `Cargando()`, `EnConstruccion(titulo: String, alVolver: () -> Unit)`. Y `fun minutosDesde(desde: Long, ahora: Long): Long`.
  - `TemaTerraza { }` y `object ColoresSala { libre; abierta; precuenta }`.
  - `sealed interface Destino { Sala; Cuenta(cuentaId); Cobro(cuentaId); Precuenta(cuentaId); Ticket(ventaId) }` y `class Navegacion : ViewModel()` con `actual: StateFlow<Destino>`, `ir(destino)`, `volver()`, `desdeLaSala(destino)` y `aLaSala()`.
  - `class MainActivity : ComponentActivity()`. Las tareas 12 y 13 añaden ramas a su `when`.
  - En pruebas: `class ReglaMain : TestWatcher()`, que pone `Dispatchers.Main` a un `UnconfinedTestDispatcher`.
- Produces (paquete `es.laterraza.tpv.ui.core.sala`): `SalaViewModel(catalogo, cuentas, abrirCuentaMesa, abrirCuentaBarra)` con `estado: StateFlow<EstadoSala>`, `abrirMesa(mesaId, comensales: Int?, alAbrir: (String) -> Unit)` y `abrirBarra(nombre, alAbrir: (String) -> Unit)`; `EstadoSala`, `ZonaEnSala`, `MesaEnSala`, `EstadoMesa`; `SalaPantalla(vm, reloj, alAbrirCuenta)`.

Decisiones que el implementador tiene que respetar:

- **Sin Hilt en los `ViewModel`.** La actividad saca `CasosCore` con `EntryPointAccessors` y crea cada `ViewModel` con `vistaModelo { … }`, que usa `ViewModelProvider` y `viewModelFactory` (de `lifecycle-viewmodel`, que ya llega con `lifecycle-viewmodel-ktx`). La actividad no lleva `@AndroidEntryPoint`: no tiene campos inyectados.
- **Un `ViewModel` por pantalla y uno solo de cada clase.** El de la Cuenta (tarea 12) cambia de cuenta con `abrir(cuentaId)`; así no se acumulan instancias en el `ViewModelStore`.
- **La navegación es una pila de `Destino`** en un `ViewModel`. Sobrevive a un giro de la tablet; si Android mata el proceso, la app vuelve a la Sala, y no se pierde nada porque todo está en la base.
- **Los errores de negocio se ven; los demás no se tragan.** `lanzar` solo captura `ErrorCuenta` y lo pone en `mensaje`, que la pantalla enseña en un `Snackbar`. Cualquier otra excepción es un fallo de programación y se deja que tumbe la app en debug.
- **Los colores de la mesa salen del estado de la cuenta**, no de un cálculo en la pantalla: gris si no hay cuenta, azul si está ABIERTA y naranja si está en PRECUENTA (especificación, §5.1).
- Material 3 de la BOM 2025.06.00: nada marcado como `@ExperimentalMaterial3Api` (ni `TopAppBar` ni `FlowRow`). La barra superior es un `Surface` propio.
- La interfaz no tiene pruebas de Compose (no hay `ui-test` entre las dependencias permitidas). Se prueban los `ViewModel` y la navegación, y la pantalla se comprueba a mano en el paso 9.

- [ ] **Step 1: Escribir la regla de pruebas y las pruebas de la navegación**

`app/src/test/java/es/laterraza/tpv/ui/core/ReglaMain.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * `viewModelScope` usa `Dispatchers.Main`, que en la JVM no existe. Con un
 * dispatcher sin confinar, lo que lanza un ViewModel termina antes de que
 * vuelva la llamada, y la prueba puede leer el estado justo después.
 *
 * Los ViewModel se crean `by lazy`: si se construyen al instanciar la clase de
 * prueba, todavía no se ha aplicado la regla.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReglaMain(private val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
```

`app/src/test/java/es/laterraza/tpv/ui/core/NavegacionTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NavegacionTest {

    private val nav = Navegacion()

    @Test
    fun `empieza en la sala y desde la sala no hay atrás`() {
        assertEquals(Destino.Sala, nav.actual.value)
        nav.volver()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `ir y volver recorren la pila`() {
        nav.ir(Destino.Cuenta("c-1"))
        nav.ir(Destino.Cobro("c-1"))
        assertEquals(Destino.Cobro("c-1"), nav.actual.value)
        nav.volver()
        assertEquals(Destino.Cuenta("c-1"), nav.actual.value)
        nav.aLaSala()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `tras cobrar, atrás lleva a la sala y no a la cuenta cerrada`() {
        nav.ir(Destino.Cuenta("c-1"))
        nav.ir(Destino.Cobro("c-1"))
        nav.desdeLaSala(Destino.Ticket("v-1"))
        assertEquals(Destino.Ticket("v-1"), nav.actual.value)
        nav.volver()
        assertEquals(Destino.Sala, nav.actual.value)
    }
}
```

- [ ] **Step 2: Escribir las pruebas del ViewModel de la Sala**

`app/src/test/java/es/laterraza/tpv/ui/core/sala/SalaViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.sala

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SalaViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { SalaViewModel(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra) }

    private fun mesaI1(): MesaEnSala =
        vm.estado.value.zonas.first { it.zona.id == Ejemplos.INTERIOR.id }.mesas.single()

    @Test
    fun `una mesa sin cuenta está libre`() {
        assertTrue(vm.estado.value.cargada)
        assertEquals(listOf("Interior", "Barra"), vm.estado.value.zonas.map { it.zona.nombre })
        assertEquals(EstadoMesa.LIBRE, mesaI1().estado)
    }

    @Test
    fun `al abrir una mesa pasa a abierta y se navega a su cuenta`() {
        var abierta: String? = null
        vm.abrirMesa(Ejemplos.I1.id, comensales = 2) { abierta = it }
        val mesa = mesaI1()
        assertEquals(EstadoMesa.ABIERTA, mesa.estado)
        assertEquals(abierta, mesa.cuenta?.id)
        assertEquals(2, mesa.cuenta?.comensales)
    }

    @Test
    fun `con la precuenta pedida la mesa pasa a precuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val conCana = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.precuenta(conCana.id, conCana.version)
        assertEquals(EstadoMesa.PRECUENTA, mesaI1().estado)
    }

    @Test
    fun `abrir una mesa ocupada deja el aviso y no navega`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, comensales = null)
        var navego = false
        vm.abrirMesa(Ejemplos.I1.id, comensales = 2) { navego = true }
        assertFalse(navego)
        assertEquals("La mesa I1 ya tiene una cuenta abierta", vm.mensaje.value)
        vm.descartarMensaje()
        assertNull(vm.mensaje.value)
    }

    @Test
    fun `las cuentas de barra salen en la zona sin mesas`() {
        vm.abrirBarra("Paco") {}
        val barra = vm.estado.value.zonas.first { it.zona.id == Ejemplos.BARRA.id }
        assertEquals(listOf("Paco"), barra.cuentas.map { it.nombre })
        assertTrue(barra.mesas.isEmpty())
    }

    @Test
    fun `una cuenta de barra sin nombre no se abre`() {
        var navego = false
        vm.abrirBarra("   ") { navego = true }
        assertFalse(navego)
        assertEquals("La cuenta de barra necesita un nombre o un apodo", vm.mensaje.value)
    }
}
```

- [ ] **Step 3: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.*"`
Expected: FAIL de compilación: `Unresolved reference: Navegacion`, `SalaViewModel`, `EstadoMesa`…

- [ ] **Step 4: Escribir el tema, la base de los ViewModel y la navegación**

`app/src/main/java/es/laterraza/tpv/ui/core/Tema.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colores de las mesas (especificación, §5.1). */
object ColoresSala {
    val libre = Color(0xFF8A8F98)
    val abierta = Color(0xFF1E6FD9)
    val precuenta = Color(0xFFE07B00)
}

private val esquema = lightColorScheme(
    primary = ColoresSala.abierta,
    secondary = ColoresSala.precuenta,
)

/** Tema claro: la tablet está en la barra, con luz de día. */
@Composable
fun TemaTerraza(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquema, content = contenido)
}
```

`app/src/main/java/es/laterraza/tpv/ui/core/Comun.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Base de los ViewModel del Core. Solo llaman a casos de uso: las reglas están
 * en el dominio, y lo que vuelve de él como `ErrorCuenta` es un texto para el
 * camarero.
 */
abstract class VistaModeloBase : ViewModel() {

    private val _mensaje = MutableStateFlow<String?>(null)

    /** Aviso pendiente de enseñar, o null. */
    val mensaje: StateFlow<String?> = _mensaje.asStateFlow()

    fun descartarMensaje() {
        _mensaje.value = null
    }

    /**
     * Ejecuta un caso de uso. Un `ErrorCuenta` acaba en `mensaje`; cualquier
     * otra excepción es un fallo de programación y no se oculta.
     */
    protected fun lanzar(bloque: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            bloque()
        } catch (e: ErrorCuenta) {
            _mensaje.value = e.message
        }
    }
}

/**
 * Crea (o recupera, tras un giro) el ViewModel de la actividad sin Hilt: los
 * casos de uso llegan por constructor.
 */
inline fun <reified VM : ViewModel> ComponentActivity.vistaModelo(noinline crear: () -> VM): VM =
    ViewModelProvider(this, viewModelFactory { initializer { crear() } })[VM::class.java]

fun minutosDesde(desde: Long, ahora: Long): Long = ((ahora - desde) / 60_000L).coerceAtLeast(0)

/** La hora, refrescada cada `cadaMs`, para los minutos que lleva abierta una cuenta. */
@Composable
fun ahoraCada(reloj: Clock, cadaMs: Long = 30_000L): State<Long> =
    produceState(reloj.ahora(), reloj, cadaMs) {
        while (true) {
            delay(cadaMs)
            value = reloj.ahora()
        }
    }

/** Enseña el aviso del ViewModel en el Snackbar y lo descarta cuando se va. */
@Composable
fun MostrarMensaje(vm: VistaModeloBase, avisos: SnackbarHostState) {
    val mensaje by vm.mensaje.collectAsStateWithLifecycle()
    LaunchedEffect(mensaje) {
        val texto = mensaje ?: return@LaunchedEffect
        avisos.showSnackbar(texto)
        vm.descartarMensaje()
    }
}

@Composable
fun BarraSuperior(
    titulo: String,
    alVolver: (() -> Unit)? = null,
    acciones: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (alVolver != null) {
                IconButton(onClick = alVolver) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            acciones()
        }
    }
}

@Composable
fun Cargando() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** Pantalla provisional mientras se construyen las demás (tareas 12 y 13). */
@Composable
fun EnConstruccion(titulo: String, alVolver: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        Button(onClick = alVolver) { Text("Volver") }
    }
}
```

`app/src/main/java/es/laterraza/tpv/ui/core/Navegacion.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface Destino {
    data object Sala : Destino
    data class Cuenta(val cuentaId: String) : Destino
    data class Cobro(val cuentaId: String) : Destino
    data class Precuenta(val cuentaId: String) : Destino
    data class Ticket(val ventaId: String) : Destino
}

/**
 * Pila de pantallas del Core. Está en un ViewModel para sobrevivir a un giro.
 * Si Android mata el proceso se vuelve a la Sala: todo lo demás está en la base.
 */
class Navegacion : ViewModel() {

    private var pila: List<Destino> = listOf(Destino.Sala)
    private val _actual = MutableStateFlow<Destino>(Destino.Sala)
    val actual: StateFlow<Destino> = _actual.asStateFlow()

    fun ir(destino: Destino) = cambiar(pila + destino)

    /** Desde la Sala no hay atrás. */
    fun volver() {
        if (pila.size > 1) cambiar(pila.dropLast(1))
    }

    /** Tras cobrar, la cuenta está cerrada: «atrás» desde el ticket lleva a la Sala. */
    fun desdeLaSala(destino: Destino) = cambiar(listOf(Destino.Sala, destino))

    fun aLaSala() = cambiar(listOf(Destino.Sala))

    private fun cambiar(nueva: List<Destino>) {
        pila = nueva
        _actual.value = nueva.last()
    }
}
```

- [ ] **Step 5: Escribir el ViewModel de la Sala**

`app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.sala

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class EstadoMesa { LIBRE, ABIERTA, PRECUENTA }

data class MesaEnSala(val mesa: Mesa, val cuenta: Cuenta?) {
    val estado: EstadoMesa
        get() = when (cuenta?.estado) {
            null -> EstadoMesa.LIBRE
            EstadoCuenta.PRECUENTA -> EstadoMesa.PRECUENTA
            else -> EstadoMesa.ABIERTA
        }
}

/** Una pestaña: sus mesas o, si es la barra, sus cuentas con nombre. */
data class ZonaEnSala(val zona: Zona, val mesas: List<MesaEnSala>, val cuentas: List<Cuenta>)

/** `cargada` distingue «todavía no ha llegado nada» de «no hay zonas dadas de alta». */
data class EstadoSala(val zonas: List<ZonaEnSala> = emptyList(), val cargada: Boolean = false)

class SalaViewModel(
    catalogo: CatalogRepository,
    cuentas: OrderRepository,
    private val abrirCuentaMesa: AbrirCuentaMesa,
    private val abrirCuentaBarra: AbrirCuentaBarra,
) : VistaModeloBase() {

    val estado: StateFlow<EstadoSala> =
        combine(catalogo.observarSala(), cuentas.observarAbiertas(), ::componer)
            .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoSala())

    /** `comensales` es null si el camarero se salta la pregunta. */
    fun abrirMesa(mesaId: String, comensales: Int?, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(abrirCuentaMesa(mesaId, comensales).id)
    }

    fun abrirBarra(nombre: String, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(abrirCuentaBarra(nombre).id)
    }

    private companion object {
        fun componer(plano: PlanoSala, abiertas: List<Cuenta>): EstadoSala {
            val porMesa = abiertas.filter { it.mesaId != null }.associateBy { it.mesaId }
            val zonas = plano.zonas.sortedBy { it.orden }.map { zona ->
                ZonaEnSala(
                    zona = zona,
                    mesas = plano.mesasDe(zona.id).map { MesaEnSala(it, porMesa[it.id]) },
                    cuentas = if (zona.tieneMesas) {
                        emptyList()
                    } else {
                        abiertas.filter { it.zonaId == zona.id && it.mesaId == null }
                    },
                )
            }
            return EstadoSala(zonas, cargada = true)
        }
    }
}
```

- [ ] **Step 6: Comprobar que las pruebas pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.*"`
Expected: PASS (3 en `NavegacionTest` y 6 en `SalaViewModelTest`).

- [ ] **Step 7: Escribir la pantalla de la Sala**

`app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.sala

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.ColoresSala
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.ahoraCada
import es.laterraza.tpv.ui.core.minutosDesde

@Composable
fun SalaPantalla(vm: SalaViewModel, reloj: Clock, alAbrirCuenta: (String) -> Unit) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    val ahora by ahoraCada(reloj)
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    var pestana by rememberSaveable { mutableIntStateOf(0) }
    var pidiendoComensales by remember { mutableStateOf<Mesa?>(null) }
    var pidiendoNombre by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { BarraSuperior("Sala") }, snackbarHost = { SnackbarHost(avisos) }) { relleno ->
        Column(Modifier.padding(relleno).fillMaxSize()) {
            when {
                !estado.cargada -> Cargando()
                estado.zonas.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No hay zonas ni mesas dadas de alta.")
                }
                else -> {
                    val indice = pestana.coerceIn(0, estado.zonas.lastIndex)
                    val zona = estado.zonas[indice]
                    TabRow(selectedTabIndex = indice) {
                        estado.zonas.forEachIndexed { i, z ->
                            Tab(selected = i == indice, onClick = { pestana = i }, text = { Text(z.zona.nombre) })
                        }
                    }
                    if (zona.zona.tieneMesas) {
                        RejillaMesas(zona.mesas, ahora) { m ->
                            val cuenta = m.cuenta
                            if (cuenta != null) alAbrirCuenta(cuenta.id) else pidiendoComensales = m.mesa
                        }
                    } else {
                        ListaBarra(zona.cuentas, ahora, alAbrir = alAbrirCuenta, alNueva = { pidiendoNombre = true })
                    }
                }
            }
        }
    }

    pidiendoComensales?.let { mesa ->
        DialogoComensales(
            mesa = mesa.nombre,
            alElegir = { n ->
                pidiendoComensales = null
                vm.abrirMesa(mesa.id, n, alAbrirCuenta)
            },
            alCancelar = { pidiendoComensales = null },
        )
    }
    if (pidiendoNombre) {
        DialogoNombre(
            alAceptar = { nombre ->
                pidiendoNombre = false
                vm.abrirBarra(nombre, alAbrirCuenta)
            },
            alCancelar = { pidiendoNombre = false },
        )
    }
}

@Composable
private fun RejillaMesas(mesas: List<MesaEnSala>, ahora: Long, alTocar: (MesaEnSala) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(mesas, key = { it.mesa.id }) { m -> TarjetaMesa(m, ahora) { alTocar(m) } }
    }
}

@Composable
private fun TarjetaMesa(m: MesaEnSala, ahora: Long, alTocar: () -> Unit) {
    val color = when (m.estado) {
        EstadoMesa.LIBRE -> ColoresSala.libre
        EstadoMesa.ABIERTA -> ColoresSala.abierta
        EstadoMesa.PRECUENTA -> ColoresSala.precuenta
    }
    Surface(
        onClick = alTocar,
        color = color,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(6.dp).fillMaxWidth().height(112.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(m.mesa.nombre, style = MaterialTheme.typography.headlineSmall)
            m.cuenta?.let { c ->
                Text(c.total().format(), style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(c.comensales?.let { "$it pers." }, "${minutosDesde(c.abiertaTs, ahora)} min")
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ListaBarra(cuentas: List<Cuenta>, ahora: Long, alAbrir: (String) -> Unit, alNueva: () -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Button(onClick = alNueva, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("+ Nueva cuenta") }
        }
        items(cuentas, key = { it.id }) { c ->
            val color = if (c.estado == es.laterraza.tpv.domain.cuenta.EstadoCuenta.PRECUENTA) {
                ColoresSala.precuenta
            } else {
                ColoresSala.abierta
            }
            Surface(
                onClick = { alAbrir(c.id) },
                color = color,
                contentColor = Color.White,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.nombre.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        Text("${minutosDesde(c.abiertaTs, ahora)} min", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(c.total().format(), style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

/** Botones del 1 al 8, «Más» para teclear otro número y «Saltar» (especificación, §5.1). */
@Composable
private fun DialogoComensales(mesa: String, alElegir: (Int?) -> Unit, alCancelar: () -> Unit) {
    var otro by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Mesa $mesa: ¿cuántos comensales?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (fila in listOf(1..4, 5..8)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in fila) {
                            Button(onClick = { alElegir(n) }, modifier = Modifier.weight(1f)) { Text("$n") }
                        }
                    }
                }
                val texto = otro
                if (texto == null) {
                    OutlinedButton(onClick = { otro = "" }, modifier = Modifier.fillMaxWidth()) { Text("Más") }
                } else {
                    OutlinedTextField(
                        value = texto,
                        onValueChange = { v -> otro = v.filter(Char::isDigit).take(2) },
                        label = { Text("Comensales") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val n = otro?.toIntOrNull()?.takeIf { it > 0 }
            if (n != null) {
                TextButton(onClick = { alElegir(n) }) { Text("Abrir con $n") }
            } else {
                TextButton(onClick = { alElegir(null) }) { Text("Saltar") }
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

@Composable
private fun DialogoNombre(alAceptar: (String) -> Unit, alCancelar: () -> Unit) {
    var nombre by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Nueva cuenta de barra") },
        text = {
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it.take(Cuenta.LIMITE_NOMBRE) },
                label = { Text("Nombre o apodo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { alAceptar(nombre) }) { Text("Abrir") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}
```

El nombre vacío no se filtra en la pantalla: lo rechaza `Cuenta.deBarra` y el aviso llega por `mensaje`, como en la prueba `una cuenta de barra sin nombre no se abre`.

- [ ] **Step 8: Escribir la actividad y declararla**

`app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.EntryPointAccessors
import es.laterraza.tpv.ui.core.sala.SalaPantalla
import es.laterraza.tpv.ui.core.sala.SalaViewModel

/**
 * Única actividad del Core. Saca los casos de uso del grafo de Hilt y crea los
 * ViewModel a mano (ver `vistaModelo`). La navegación es el `when` de abajo.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val casos = EntryPointAccessors.fromApplication(applicationContext, DependenciasCore::class.java).casos()
        val navegacion = vistaModelo { Navegacion() }
        val sala = vistaModelo { SalaViewModel(casos.catalogo, casos.cuentas, casos.abrirMesa, casos.abrirBarra) }

        setContent {
            TemaTerraza {
                val destino by navegacion.actual.collectAsStateWithLifecycle()
                BackHandler(enabled = destino != Destino.Sala) { navegacion.volver() }

                when (val d = destino) {
                    Destino.Sala -> SalaPantalla(sala, casos.reloj, alAbrirCuenta = { navegacion.ir(Destino.Cuenta(it)) })
                    else -> EnConstruccion(d.toString(), alVolver = navegacion::volver)
                }
            }
        }
    }
}
```

`app/src/main/AndroidManifest.xml` queda así:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <!--
        allowBackup=false: la base cifrada y su clave no deben salir de la tablet
        en una copia de Google. El tema es del sistema porque la app aún no tiene
        res/; Compose pinta encima con su propio tema.
    -->
    <application
        android:name=".LaTerrazaApp"
        android:allowBackup="false"
        android:label="La Terraza TPV"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">

        <activity
            android:name=".ui.core.MainActivity"
            android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

    </application>

</manifest>
```

- [ ] **Step 9: Compilar, pasar todas las pruebas y probar a mano**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL; ninguna prueba falla.

Con la tablet o el emulador (si había una instalación anterior: `adb uninstall es.laterraza.tpv.debug`):

```bash
./gradlew :app:installDebug
adb shell am start -n es.laterraza.tpv.debug/es.laterraza.tpv.ui.core.MainActivity
```

Comprobar a mano:
1. Salen las pestañas Interior, Terraza y Barra; en Interior, las mesas I1 a I5 en gris.
2. Al tocar I1 se piden los comensales. Con «2» se abre la pantalla provisional de la cuenta; «atrás» vuelve a la Sala con I1 en azul, `0,00 €`, `2 pers.` y `0 min`.
3. Al tocar I1 otra vez no se piden los comensales: va directa a su cuenta.
4. En Barra, «+ Nueva cuenta» con el nombre vacío enseña «La cuenta de barra necesita un nombre o un apodo»; con «Paco» aparece su cuenta en la lista.
5. Girar la tablet no cambia la pestaña ni pierde la pantalla en la que se está.

- [ ] **Step 10: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/ui app/src/main/AndroidManifest.xml app/src/test/java/es/laterraza/tpv/ui
git commit -m "Base de la interfaz del Core y pantalla de Sala

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 12: Pantalla de Cuenta

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModel.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaPantalla.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/DialogosCuenta.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModelTest.kt`

**Interfaces:**
- Consumes: `VistaModeloBase`, `vistaModelo`, `MostrarMensaje`, `BarraSuperior`, `Cargando`, `Destino`, `Navegacion`, `ReglaMain` (tarea 11); `CasosCore` (tarea 10); `AnadirLinea`, `AnotarLinea`, `EnviarComanda`, `MarcharPase`, `MarcarServida`, `PedirPrecuenta`, `AnularLinea`, `Invitar`, `AnularCuenta`, `CatalogRepository`, `OrderRepository` (tareas 5 y 6); `Cuenta`, `LineaCuenta`, `EstadoLinea`, `TipoCuenta`, `MotivoAnulacion`, `ErrorCuenta`, `pasesEnEspera()` (tareas 3 y 4); `Carta`, `Producto`, `Formato`, `Alergeno`, `Pase`, `PlanoSala` (tarea 2).
- Produces (paquete `es.laterraza.tpv.ui.core.cuenta`):
  - `class CasosCuenta(anadir, anotar, enviar, marchar, servir, precuenta, anularLinea, invitar, anularCuenta)`: los casos de uso que usa la pantalla, agrupados.
  - `data class VistaCuenta(cuentaId: String?, cuenta: Cuenta?, titulo: String, carta: Carta, motivos: List<MotivoAnulacion>, pases: Map<String, Pase>, cargada: Boolean)` con `pendientes: Int`, `pasesEnEspera: List<Pase>`, `producto(linea): Producto?` y `alergenosDe(linea): Set<Alergeno>`.
  - `class CuentaViewModel(catalogo, cuentas, casos: CasosCuenta) : VistaModeloBase` con `estado: StateFlow<VistaCuenta>`, `abrir(cuentaId)`, `anadir(productoId, formatoId)`, `anotar(lineaId, nota)`, `enviar()`, `marchar(paseId)`, `servir(lineaId)`, `anularLinea(lineaId, motivoId, nota)`, `invitar(lineaId, motivo)`, `pedirPrecuenta(alPedir: (String) -> Unit)`, `anularCuenta(motivoId, nota, alAnular: () -> Unit)` e `irACobro(alIr: (String) -> Unit)`.
  - `CuentaPantalla(vm, cuentaId, alVolver, alPrecuenta: (String) -> Unit, alCobrar: (String) -> Unit, alAnulada: () -> Unit)`.

Decisiones que el implementador tiene que respetar:

- **Un único `CuentaViewModel` para todas las cuentas.** `abrir(cuentaId)` cambia la cuenta observada con `flatMapLatest`; la pantalla enseña `Cargando` hasta que `estado.cuentaId` coincide con la cuenta pedida, para no pintar un instante la anterior.
- **La versión que se manda es la última conocida.** Las operaciones van en fila (un `Mutex`) y cada una parte de la cuenta más reciente entre la que llegó de la base y la que devolvió la operación anterior. Así, tocar tres cañas seguidas no da `CuentaModificada` aunque el `Flow` de Room aún no haya emitido. Si otro dispositivo cambió la cuenta, sí salta el aviso, que es lo que se busca.
- **Los casos de uso vienen agrupados en `CasosCuenta`**, porque los métodos del `ViewModel` se llaman como ellos (`anularLinea`, `invitar`…) y una propiedad con el mismo nombre que un método se presta a confusiones.
- **El cobro con líneas sin enviar se para antes de salir de la pantalla**: `irACobro` lanza el mismo `ErrorCuenta.LineasSinEnviar` que lanzaría el dominio al cobrar, y el camarero lo ve sin cambiar de pantalla.
- **Lo que se puede hacer con una línea depende de su estado**, y la pantalla solo ofrece lo que el dominio admite: la nota solo antes de enviar; «Servida» solo si está marchada; invitar y anular si está viva (invitar, además, si no está ya invitada). Si aun así algo no cuadra, el dominio lo rechaza y llega como aviso.
- **El icono de alérgenos** sale de la carta actual (`Producto.alergenos`), buscando el producto de la línea; la línea no guarda los alérgenos.

- [ ] **Step 1: Escribir las pruebas que fallan**

`app/src/test/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CuentaViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy {
        CuentaViewModel(
            e.catalogo, e.cuentas,
            CasosCuenta(
                e.anadir, e.anotar, e.enviar, e.marchar, e.servir,
                e.precuenta, e.anularLinea, e.invitar, e.anularCuenta,
            ),
        )
    }

    private suspend fun abrirI1(): String = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id.also { vm.abrir(it) }

    private fun lineas(): List<LineaCuenta> = vm.estado.value.cuenta!!.lineas

    @Test
    fun `al abrir carga la cuenta con su título, la carta y los motivos`() = runTest {
        val id = abrirI1()
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertEquals(id, v.cuentaId)
        assertEquals("Mesa I1", v.titulo)
        assertEquals(3, v.carta.familias.size)
        assertEquals(Ejemplos.MOTIVOS, v.motivos)
    }

    @Test
    fun `añadir y enviar deja las bebidas marchadas y los segundos en espera`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.anadir(Ejemplos.SECRETO.id, "fmt-secreto-racion")
        assertEquals(2, vm.estado.value.pendientes)
        assertEquals(Cents.of(19, 50), vm.estado.value.cuenta!!.total())

        vm.enviar()
        assertEquals(listOf(EstadoLinea.MARCHADA, EstadoLinea.EN_ESPERA), lineas().map { it.estado })
        assertEquals(listOf(Ejemplos.SEGUNDOS), vm.estado.value.pasesEnEspera)

        vm.marchar(Ejemplos.SEGUNDOS.id)
        assertEquals(listOf(EstadoLinea.MARCHADA, EstadoLinea.MARCHADA), lineas().map { it.estado })
        assertTrue(vm.estado.value.pasesEnEspera.isEmpty())
    }

    @Test
    fun `no deja ir al cobro con líneas sin enviar`() = runTest {
        val id = abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var cobro: String? = null
        vm.irACobro { cobro = it }
        assertNull(cobro)
        assertEquals("Quedan 2 líneas sin enviar: envíalas o anúlalas antes de cobrar", vm.mensaje.value)

        vm.descartarMensaje()
        vm.enviar()
        vm.irACobro { cobro = it }
        assertEquals(id, cobro)
    }

    @Test
    fun `anular una línea con un motivo que exige nota pide la nota`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        val linea = lineas().single().id

        vm.anularLinea(linea, Ejemplos.OTRO.id, nota = null)
        assertEquals("El motivo «Otro» exige una nota", vm.mensaje.value)
        assertEquals(EstadoLinea.PENDIENTE, lineas().single().estado)

        vm.anularLinea(linea, Ejemplos.OTRO.id, nota = "Se derramó")
        assertEquals(EstadoLinea.ANULADA, lineas().single().estado)
        assertEquals(Cents.ZERO, vm.estado.value.cuenta!!.total())
    }

    @Test
    fun `invitar deja la línea a cero`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.invitar(lineas().single().id, "Cliente habitual")
        assertTrue(lineas().single().esInvitacion)
        assertEquals(Cents.ZERO, vm.estado.value.cuenta!!.total())
    }

    @Test
    fun `la nota se pone antes de enviar y se sirve lo marchado`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        val linea = lineas().single().id
        vm.anotar(linea, "sin espuma")
        assertEquals("sin espuma", lineas().single().nota)

        vm.enviar()
        vm.servir(linea)
        assertEquals(EstadoLinea.SERVIDA, lineas().single().estado)
    }

    @Test
    fun `pedir la precuenta la deja pedida y navega a ella`() = runTest {
        val id = abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var precuenta: String? = null
        vm.pedirPrecuenta { precuenta = it }
        assertEquals(id, precuenta)
        assertEquals(EstadoCuenta.PRECUENTA, vm.estado.value.cuenta!!.estado)
    }

    @Test
    fun `anular la cuenta la cierra y vuelve a la sala`() = runTest {
        val id = abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var volvio = false
        vm.anularCuenta(Ejemplos.ERROR_AL_PEDIR.id, nota = null) { volvio = true }
        assertTrue(volvio)
        assertEquals(EstadoCuenta.ANULADA, e.cuenta(id).estado)
    }

    @Test
    fun `al cambiar de cuenta se ve la nueva`() = runTest {
        abrirI1()
        val paco = e.abrirBarra("Paco")
        vm.abrir(paco.id)
        assertEquals(paco.id, vm.estado.value.cuentaId)
        assertEquals("Paco", vm.estado.value.titulo)
        assertTrue(vm.estado.value.cuenta!!.lineas.isEmpty())
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.cuenta.*"`
Expected: FAIL de compilación: `Unresolved reference: CuentaViewModel`, `CasosCuenta`.

- [ ] **Step 3: Escribir el ViewModel**

`app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cuenta

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Casos de uso de la pantalla de Cuenta. */
class CasosCuenta(
    val anadir: AnadirLinea,
    val anotar: AnotarLinea,
    val enviar: EnviarComanda,
    val marchar: MarcharPase,
    val servir: MarcarServida,
    val precuenta: PedirPrecuenta,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
)

data class VistaCuenta(
    val cuentaId: String? = null,
    /** null si la cuenta no existe. */
    val cuenta: Cuenta? = null,
    val titulo: String = "",
    val carta: Carta = Carta.VACIA,
    val motivos: List<MotivoAnulacion> = emptyList(),
    val pases: Map<String, Pase> = emptyMap(),
    val cargada: Boolean = false,
) {
    val pendientes: Int get() = cuenta?.lineas?.count { it.estado == EstadoLinea.PENDIENTE } ?: 0

    /** Pases con algo en espera, en el orden de la carta, para «Marchar pase». */
    val pasesEnEspera: List<Pase>
        get() = cuenta?.pasesEnEspera().orEmpty().mapNotNull { pases[it] }.sortedBy { it.orden }

    fun producto(linea: LineaCuenta): Producto? = carta.productos.firstOrNull { it.id == linea.productoId }

    fun alergenosDe(linea: LineaCuenta): Set<Alergeno> = producto(linea)?.alergenos.orEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CuentaViewModel(
    catalogo: CatalogRepository,
    cuentas: OrderRepository,
    private val casos: CasosCuenta,
) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)

    /** Motivos y pases no cambian en la fase 1: se leen una vez. */
    private val referencia = flow { emit(catalogo.motivosAnulacion() to catalogo.pases()) }

    val estado: StateFlow<VistaCuenta> = cuentaId.flatMapLatest { id ->
        if (id == null) {
            flowOf(VistaCuenta())
        } else {
            combine(
                cuentas.observarCuenta(id),
                catalogo.observarCarta(),
                catalogo.observarSala(),
                referencia,
            ) { cuenta, carta, sala, (motivos, pases) ->
                VistaCuenta(id, cuenta, tituloDe(cuenta, sala), carta, motivos, pases, cargada = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCuenta())

    private val enFila = Mutex()

    /** Lo que devolvió la última operación; puede ir por delante del `Flow` de la base. */
    private var ultima: Cuenta? = null

    fun abrir(id: String) {
        if (cuentaId.value != id) ultima = null
        cuentaId.value = id
    }

    fun anadir(productoId: String, formatoId: String) =
        operar { casos.anadir(it.id, it.version, productoId, formatoId) }

    fun anotar(lineaId: String, nota: String?) = operar { casos.anotar(it.id, it.version, lineaId, nota) }

    fun enviar() = operar { casos.enviar(it.id, it.version) }

    fun marchar(paseId: String) = operar { casos.marchar(it.id, it.version, paseId) }

    fun servir(lineaId: String) = operar { casos.servir(it.id, it.version, lineaId) }

    fun anularLinea(lineaId: String, motivoId: String, nota: String?) =
        operar { casos.anularLinea(it.id, it.version, lineaId, motivoId, nota) }

    fun invitar(lineaId: String, motivo: String) = operar { casos.invitar(it.id, it.version, lineaId, motivo) }

    fun pedirPrecuenta(alPedir: (String) -> Unit) = operar {
        casos.precuenta(it.id, it.version).cuenta.also { c -> alPedir(c.id) }
    }

    fun anularCuenta(motivoId: String, nota: String?, alAnular: () -> Unit) = operar {
        casos.anularCuenta(it.id, it.version, motivoId, nota).also { alAnular() }
    }

    /** Lo pendiente se envía o se anula antes de cobrar; se avisa sin salir de la cuenta. */
    fun irACobro(alIr: (String) -> Unit) = operar {
        val pendientes = it.lineas.count { l -> l.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        alIr(it.id)
        it
    }

    private fun operar(accion: suspend (Cuenta) -> Cuenta) = lanzar {
        enFila.withLock {
            val actual = masReciente() ?: return@withLock
            ultima = accion(actual)
        }
    }

    private fun masReciente(): Cuenta? {
        val deLaBase = estado.value.cuenta?.takeIf { it.id == cuentaId.value }
        val propia = ultima?.takeIf { it.id == cuentaId.value }
        return listOfNotNull(deLaBase, propia).maxByOrNull { it.version }
    }

    private companion object {
        fun tituloDe(cuenta: Cuenta?, sala: PlanoSala): String = when {
            cuenta == null -> "Cuenta"
            cuenta.tipo == TipoCuenta.MESA ->
                "Mesa " + (sala.mesas.firstOrNull { it.id == cuenta.mesaId }?.nombre ?: "")
            else -> cuenta.nombre ?: "Barra"
        }
    }
}
```

- [ ] **Step 4: Comprobar que las pruebas pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.cuenta.*"`
Expected: PASS (9 pruebas).

- [ ] **Step 5: Escribir los diálogos de la cuenta**

`app/src/main/java/es/laterraza/tpv/ui/core/cuenta/DialogosCuenta.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion

/** Un botón por formato, con su precio. */
@Composable
fun DialogoFormato(producto: Producto, alElegir: (String) -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(producto.nombre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                producto.formatos.sortedBy { it.orden }.forEach { f ->
                    Button(onClick = { alElegir(f.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${f.nombre} · ${f.precio.format()}")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Lo que se puede hacer con una línea, según su estado. */
@Composable
fun DialogoLinea(
    linea: LineaCuenta,
    alergenos: Set<Alergeno>,
    notasRapidas: List<NotaRapida>,
    alGuardarNota: (String?) -> Unit,
    alServir: () -> Unit,
    alInvitar: () -> Unit,
    alAnular: () -> Unit,
    alCerrar: () -> Unit,
) {
    var nota by rememberSaveable(linea.id) { mutableStateOf(linea.nota.orEmpty()) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("${linea.cantidad} × ${linea.nombre} (${linea.nombreFormato})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alergenos.isNotEmpty()) {
                    Text(
                        "Alérgenos: " + alergenos.joinToString(", ") { it.codigo.lowercase() },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (linea.estado == EstadoLinea.PENDIENTE) {
                    OutlinedTextField(
                        value = nota,
                        onValueChange = { nota = it.take(LIMITE_NOTA) },
                        label = { Text("Nota para cocina o barra") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(notasRapidas, key = { it.id }) { n ->
                            OutlinedButton(onClick = { nota = n.texto }) { Text(n.texto) }
                        }
                    }
                    Button(onClick = { alGuardarNota(nota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardar nota")
                    }
                } else {
                    linea.nota?.let { Text("Nota: $it") }
                }
                if (linea.estado == EstadoLinea.MARCHADA) {
                    Button(onClick = alServir, modifier = Modifier.fillMaxWidth()) { Text("Servida") }
                }
                if (linea.viva && !linea.esInvitacion) {
                    OutlinedButton(onClick = alInvitar, modifier = Modifier.fillMaxWidth()) { Text("Invitar") }
                }
                if (linea.viva) {
                    OutlinedButton(onClick = alAnular, modifier = Modifier.fillMaxWidth()) { Text("Anular") }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/**
 * Elegir motivo de la lista cerrada y, si hace falta, escribir la nota. La
 * comprobación de la nota la hace el dominio (`MotivoAnulacion.validarNota`).
 */
@Composable
fun DialogoAnular(
    titulo: String,
    motivos: List<MotivoAnulacion>,
    alAnular: (motivoId: String, nota: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var elegido by rememberSaveable { mutableStateOf<String?>(null) }
    var nota by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                motivos.sortedBy { it.orden }.forEach { m ->
                    val boton: @Composable (() -> Unit) -> Unit = { contenido ->
                        if (m.id == elegido) {
                            Button(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { contenido() }
                        } else {
                            OutlinedButton(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { contenido() }
                        }
                    }
                    boton { Text(if (m.exigeNota) "${m.texto} (con nota)" else m.texto) }
                }
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it.take(LIMITE_NOTA) },
                    label = { Text("Nota") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val motivo = elegido
            TextButton(onClick = { if (motivo != null) alAnular(motivo, nota) }, enabled = motivo != null) {
                Text("Anular")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

@Composable
fun DialogoInvitar(linea: LineaCuenta, alInvitar: (String) -> Unit, alCancelar: () -> Unit) {
    var motivo by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Invitar: ${linea.nombre}") },
        text = {
            OutlinedTextField(
                value = motivo,
                onValueChange = { motivo = it.take(LIMITE_NOTA) },
                label = { Text("Motivo") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { alInvitar(motivo) }) { Text("Invitar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

private const val LIMITE_NOTA = 80
```

- [ ] **Step 6: Escribir la pantalla de la cuenta**

`app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje

@Composable
fun CuentaPantalla(
    vm: CuentaViewModel,
    cuentaId: String,
    alVolver: () -> Unit,
    alPrecuenta: (String) -> Unit,
    alCobrar: (String) -> Unit,
    alAnulada: () -> Unit,
) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    var familia by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var eligiendoFormato by remember { mutableStateOf<Producto?>(null) }
    var lineaAbierta by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoLinea by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var invitando by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoCuenta by rememberSaveable(cuentaId) { mutableStateOf(false) }

    val cuenta = v.cuenta.takeIf { v.cargada && v.cuentaId == cuentaId }
    Scaffold(
        topBar = {
            BarraSuperior(if (cuenta != null) v.titulo else "Cuenta", alVolver = alVolver) {
                if (cuenta != null && cuenta.estado.viva) {
                    TextButton(onClick = { anulandoCuenta = true }) {
                        Text("Anular cuenta", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize()) {
            when {
                !v.cargada || v.cuentaId != cuentaId -> Cargando()
                cuenta == null -> Centrado("Esta cuenta no existe.")
                !cuenta.estado.viva -> Centrado("Esta cuenta ya está cerrada.")
                else -> Row(Modifier.fillMaxSize()) {
                    Carta(
                        v = v,
                        familia = familia ?: v.carta.familias.minByOrNull { it.orden }?.id,
                        alElegirFamilia = { familia = it },
                        alTocarProducto = { p ->
                            val unico = p.formatoUnico
                            if (unico != null) vm.anadir(p.id, unico.id) else eligiendoFormato = p
                        },
                        modifier = Modifier.weight(0.55f).fillMaxHeight(),
                    )
                    Lineas(
                        v = v,
                        alTocarLinea = { lineaAbierta = it.id },
                        alEnviar = vm::enviar,
                        alMarchar = vm::marchar,
                        alPrecuenta = { vm.pedirPrecuenta(alPrecuenta) },
                        alCobrar = { vm.irACobro(alCobrar) },
                        modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    )
                }
            }
        }
    }

    val c = cuenta ?: return
    eligiendoFormato?.let { p ->
        DialogoFormato(
            producto = p,
            alElegir = { formatoId ->
                eligiendoFormato = null
                vm.anadir(p.id, formatoId)
            },
            alCancelar = { eligiendoFormato = null },
        )
    }
    lineaAbierta?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        val familiaDeLinea = v.producto(l)?.familiaId
        DialogoLinea(
            linea = l,
            alergenos = v.alergenosDe(l),
            notasRapidas = familiaDeLinea?.let { v.carta.notasPara(it) }.orEmpty(),
            alGuardarNota = { nota ->
                lineaAbierta = null
                vm.anotar(l.id, nota)
            },
            alServir = {
                lineaAbierta = null
                vm.servir(l.id)
            },
            alInvitar = {
                lineaAbierta = null
                invitando = l.id
            },
            alAnular = {
                lineaAbierta = null
                anulandoLinea = l.id
            },
            alCerrar = { lineaAbierta = null },
        )
    }
    anulandoLinea?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        DialogoAnular(
            titulo = "Anular: ${l.nombre}",
            motivos = v.motivos,
            alAnular = { motivoId, nota ->
                anulandoLinea = null
                vm.anularLinea(l.id, motivoId, nota)
            },
            alCancelar = { anulandoLinea = null },
        )
    }
    invitando?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        DialogoInvitar(
            linea = l,
            alInvitar = { motivo ->
                invitando = null
                vm.invitar(l.id, motivo)
            },
            alCancelar = { invitando = null },
        )
    }
    if (anulandoCuenta) {
        DialogoAnular(
            titulo = "Anular toda la cuenta",
            motivos = v.motivos,
            alAnular = { motivoId, nota ->
                anulandoCuenta = false
                vm.anularCuenta(motivoId, nota, alAnulada)
            },
            alCancelar = { anulandoCuenta = false },
        )
    }
}

@Composable
private fun Centrado(texto: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(texto) }
}

/** Izquierda: una fila de familias y la rejilla de productos de la elegida. */
@Composable
private fun Carta(
    v: VistaCuenta,
    familia: String?,
    alElegirFamilia: (String) -> Unit,
    alTocarProducto: (Producto) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        LazyRow(
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(v.carta.familias.sortedBy { it.orden }, key = { it.id }) { f ->
                if (f.id == familia) {
                    Button(onClick = { alElegirFamilia(f.id) }) { Text(f.nombre) }
                } else {
                    OutlinedButton(onClick = { alElegirFamilia(f.id) }) { Text(f.nombre) }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(140.dp),
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(familia?.let { v.carta.productosDe(it) }.orEmpty(), key = { it.id }) { p ->
                Surface(
                    onClick = { alTocarProducto(p) },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(4.dp).fillMaxWidth().height(84.dp),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.nombre, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (p.alergenos.isNotEmpty()) IconoAlergenos()
                        }
                        Text(
                            p.formatoUnico?.precio?.format() ?: "${p.formatos.size} formatos",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

/** Derecha: las líneas, el total y los botones de la cuenta. */
@Composable
private fun Lineas(
    v: VistaCuenta,
    alTocarLinea: (LineaCuenta) -> Unit,
    alEnviar: () -> Unit,
    alMarchar: (String) -> Unit,
    alPrecuenta: () -> Unit,
    alCobrar: () -> Unit,
    modifier: Modifier,
) {
    val cuenta = v.cuenta ?: return
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(8.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(cuenta.lineas, key = { it.id }) { l ->
                    FilaLinea(l, conAlergenos = v.alergenosDe(l).isNotEmpty()) { alTocarLinea(l) }
                    HorizontalDivider()
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Total", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(cuenta.total().format(), style = MaterialTheme.typography.headlineSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = alEnviar, enabled = v.pendientes > 0, modifier = Modifier.weight(1f).height(56.dp)) {
                    Text(if (v.pendientes > 0) "Enviar (${v.pendientes})" else "Enviar")
                }
                BotonMarchar(v, alMarchar, Modifier.weight(1f).height(56.dp))
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = alPrecuenta, modifier = Modifier.weight(1f).height(56.dp)) { Text("Precuenta") }
                Button(onClick = alCobrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Cobrar") }
            }
        }
    }
}

/** Con un solo pase en espera lo marcha; con varios, pregunta cuál. */
@Composable
private fun BotonMarchar(v: VistaCuenta, alMarchar: (String) -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val pases = v.pasesEnEspera
    Box(modifier) {
        OutlinedButton(
            onClick = { if (pases.size == 1) alMarchar(pases.single().id) else menu = true },
            enabled = pases.isNotEmpty(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Text(if (pases.size == 1) "Marchar ${pases.single().nombre.lowercase()}" else "Marchar pase")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            pases.forEach { p ->
                DropdownMenuItem(text = { Text(p.nombre) }, onClick = {
                    menu = false
                    alMarchar(p.id)
                })
            }
        }
    }
}

@Composable
private fun FilaLinea(l: LineaCuenta, conAlergenos: Boolean, alTocar: () -> Unit) {
    Surface(onClick = alTocar, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${l.cantidad} × ${l.nombre}" + if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (l.viva) null else TextDecoration.LineThrough,
                    )
                    if (conAlergenos) IconoAlergenos()
                }
                val detalle = listOfNotNull(
                    textoEstado(l.estado),
                    l.nota,
                    if (l.esInvitacion) "Invitación: ${l.motivoInvitacion}" else null,
                )
                Text(detalle.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            Text(l.importe.format(), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun IconoAlergenos() {
    Icon(
        Icons.Filled.Warning,
        contentDescription = "Tiene alérgenos",
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(start = 4.dp).size(18.dp),
    )
}

private fun textoEstado(e: EstadoLinea): String = when (e) {
    EstadoLinea.PENDIENTE -> "Sin enviar"
    EstadoLinea.EN_ESPERA -> "En espera"
    EstadoLinea.MARCHADA -> "Marchada"
    EstadoLinea.SERVIDA -> "Servida"
    EstadoLinea.ANULADA -> "Anulada"
}
```

- [ ] **Step 7: Conectar la pantalla en la actividad**

En `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`, añadir las importaciones:

```kotlin
import es.laterraza.tpv.ui.core.cuenta.CasosCuenta
import es.laterraza.tpv.ui.core.cuenta.CuentaPantalla
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
```

Después de `val sala = vistaModelo { … }`:

```kotlin
        val cuenta = vistaModelo {
            CuentaViewModel(
                casos.catalogo, casos.cuentas,
                CasosCuenta(
                    casos.anadir, casos.anotar, casos.enviar, casos.marchar, casos.servir,
                    casos.precuenta, casos.anularLinea, casos.invitar, casos.anularCuenta,
                ),
            )
        }
```

Y en el `when (val d = destino)`, antes de `else ->`:

```kotlin
                    is Destino.Cuenta -> CuentaPantalla(
                        vm = cuenta,
                        cuentaId = d.cuentaId,
                        alVolver = navegacion::volver,
                        alPrecuenta = { navegacion.ir(Destino.Precuenta(it)) },
                        alCobrar = { navegacion.ir(Destino.Cobro(it)) },
                        alAnulada = navegacion::aLaSala,
                    )
```

- [ ] **Step 8: Compilar, pasar todas las pruebas y probar a mano**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL; ninguna prueba falla.

Con `./gradlew :app:installDebug` en la tablet o el emulador, comprobar a mano:
1. Abrir I1 con 2 comensales. A la izquierda salen las familias de la carta genérica de debug y, al elegir una, sus productos.
2. Tocar tres veces seguidas una bebida de formato único: salen tres líneas «Sin enviar» y ningún aviso de «La cuenta ha cambiado…».
3. Un producto con varios formatos pide el formato; uno con alérgenos lleva el icono, en la carta y en su línea.
4. Tocar una línea sin enviar: se le pone una nota (a mano o con una nota rápida). «Enviar (n)» deja las bebidas «Marchada» y los segundos «En espera»; «Marchar segundos» los marcha.
5. Anular una línea con «Otro» y sin nota: avisa de que exige nota. Con nota, la línea sale tachada y el total baja.
6. «Cobrar» con algo sin enviar avisa y no sale de la cuenta. «Precuenta» y «Cobrar», ya enviado todo, llevan a las pantallas provisionales; «atrás» vuelve a la cuenta.
7. «Anular cuenta» con un motivo vuelve a la Sala con la mesa libre.

- [ ] **Step 9: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/ui/core app/src/test/java/es/laterraza/tpv/ui/core/cuenta
git commit -m "Pantalla de Cuenta: carta, líneas, envío, pases, anulaciones e invitaciones

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 13: Cobro, ticket y precuenta en pantalla

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/ticket/Maqueta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketViewModel.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketPantalla.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroViewModel.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroPantalla.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/Comun.kt` (se quita `EnConstruccion`)
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/ticket/MaquetaTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/ticket/TicketViewModelTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/cobro/CobroViewModelTest.kt`

**Interfaces:**
- Consumes: `VistaModeloBase`, `vistaModelo`, `MostrarMensaje`, `BarraSuperior`, `Cargando`, `Destino`, `Navegacion`, `ReglaMain` (tarea 11); `CuentaViewModel` y `VistaCuenta` (tarea 12); `CasosCore` (tarea 10); `RelojDelSistema.ZONA_BAR` (tarea 8); `CobrarEnEfectivo`, `Cobro`, `OrderRepository`, `SaleRepository`, `Escenario` (tarea 6); `Venta`, `LineaVenta`, `Pago`, `DesgloseIva`, `Cuenta.desgloseIva()` (tarea 5); `Cuenta`, `ErrorCuenta` (tarea 4); `Cents`, `VatRate`.
- Produces:
  - Paquete `es.laterraza.tpv.ui.core.ticket`: `const val ANCHO_PAPEL = 42`; `data class Emisor(val nombre: String, val nif: String)` y `val EMISOR_EJEMPLO`; `fun maquetaTicket(venta: Venta, emisor: Emisor, zona: ZoneId, ancho: Int = ANCHO_PAPEL): List<String>`; `fun maquetaPrecuenta(cuenta: Cuenta, titulo: String, ts: Long, emisor: Emisor, zona: ZoneId, ancho: Int = ANCHO_PAPEL): List<String>`; `internal fun fila(izq: String, der: String, ancho: Int): String`; `data class VistaTicket(ventaId: String?, venta: Venta?, cargada: Boolean)`; `class TicketViewModel(ventas: SaleRepository) : VistaModeloBase` con `estado` y `abrir(ventaId)`; `@Composable Papel(lineas: List<String>)`; `TicketPantalla(vm, ventaId, zona, alTerminar)`; `PrecuentaPantalla(vm: CuentaViewModel, cuentaId, zona, alVolver, alCobrar)`.
  - Paquete `es.laterraza.tpv.ui.core.cobro`: `fun leerImporte(texto: String): Cents?`; `data class VistaCobro(cuentaId, cuenta, texto, cargada, cobrando)` con `total`, `desglose`, `entregado`, `cambio`, `superaLimite` y `puedeCobrar`; `class CobroViewModel(cuentas: OrderRepository, cobrar: CobrarEnEfectivo) : VistaModeloBase` con `estado`, `abrir(cuentaId)`, `teclear(texto)`, `billete(euros: Int)`, `exacto()`, `borrar()` y `cobrar(alCobrar: (ventaId: String) -> Unit)`; `CobroPantalla(vm, cuentaId, alVolver, alCobrado: (String) -> Unit)`; `val BILLETES = listOf(5, 10, 20, 50)`.

Decisiones que el implementador tiene que respetar:

- **La maqueta es texto puro**, una lista de líneas de `ANCHO_PAPEL` columnas como mucho, sin Compose ni Android. La pantalla la pinta con letra monoespaciada y la fase 2 la mandará tal cual a la impresora térmica (ajustando el ancho al de la impresora real). Así lo que se ve en pantalla es lo que saldrá en papel, y la maqueta se prueba en la JVM.
- **Datos del emisor de ejemplo.** El NIF y los datos fiscales son la decisión abierta 3 de la especificación: hasta que el asesor los confirme, el ticket lleva `EMISOR_EJEMPLO`, con el nombre comercial y «NIF pendiente». No se escriben ni la dirección, ni el teléfono, ni el NIF reales del bar: van en `PRIVATE/` y llegarán por configuración.
- **La precuenta no es un documento fiscal**: dice «*** NO ES FACTURA ***» arriba y abajo, no lleva número ni la palabra «Factura simplificada», y solo enseña las líneas vivas. Si es válida así es la decisión abierta 2 (pregunta para el asesor).
- **La fecha va en la zona del bar** (`RelojDelSistema.ZONA_BAR`, Europe/Madrid), con el formato `dd/MM/yyyy HH:mm`. La hora guardada es UTC; la zona solo se usa para pintarla.
- **Los billetes rápidos se suman**: dos toques en 20 y uno en 5 son 45 €. «Borrar» deja lo entregado en blanco y «Exacto» pone el total.
- **El aviso de los 3.000 € no impide cobrar**: se ve en el cobro antes de cobrar y en el ticket después (`Venta.superaLimiteSimplificada`).
- **Un toque en «Cobrar» cobra una vez**: mientras el cobro está en curso, `cobrando` desactiva el botón y un segundo toque no hace nada. Las reglas (dinero suficiente, nada sin enviar) las aplica el dominio y llegan como aviso.
- **Tras cobrar, la pila queda en Sala → Ticket** (`navegacion.desdeLaSala`), para que «atrás» desde el ticket vuelva a la sala y no a una cuenta ya cerrada.
- **La precuenta reutiliza el `CuentaViewModel`** de la tarea 12, que ya observa la cuenta y conoce su título: no hace falta otro `ViewModel`.
- Con las cinco pantallas hechas, el `when` de la navegación cubre todos los destinos y `EnConstruccion` sobra: se borra.

- [ ] **Step 1: Escribir las pruebas de la maqueta, que fallan**

`app/src/test/java/es/laterraza/tpv/ui/core/ticket/MaquetaTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class MaquetaTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val e = Escenario()

    /** Dos cañas y un secreto en ración: 21,00 €, todo al 10 %. */
    private suspend fun cuentaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        return e.enviar(c.id, c.version)
    }

    private suspend fun venta(): Venta {
        val c = cuentaEnviada()
        return e.cobrar(c.id, c.version, Cents.of(50)).venta
    }

    private fun assertCabe(lineas: List<String>) {
        lineas.forEach { assertTrue("«$it» pasa de $ANCHO_PAPEL columnas", it.length <= ANCHO_PAPEL) }
    }

    @Test
    fun `el ticket lleva número, fecha del bar, líneas, total, desglose y cambio`() = runTest {
        val t = maquetaTicket(venta(), EMISOR_EJEMPLO, madrid)

        assertTrue(t.contains(fila("Factura simplificada", "T-000001", ANCHO_PAPEL)))
        // T0 es 2025-10-09T08:53:20Z: en Madrid, en horario de verano, las 10:53.
        assertTrue(t.contains("09/10/2025 10:53"))
        assertEquals(2, t.count { it == fila("1 x Caña", "1,50 €", ANCHO_PAPEL) })
        assertTrue(t.contains(fila("1 x Secreto ibérico (Ración)", "18,00 €", ANCHO_PAPEL)))
        assertTrue(t.contains(fila("TOTAL", "21,00 €", ANCHO_PAPEL)))
        assertTrue(t.any { it.startsWith("10 %") && it.contains("19,09 €") && it.endsWith("1,91 €") })
        assertTrue(t.contains(fila("Entregado", "50,00 €", ANCHO_PAPEL)))
        assertTrue(t.contains(fila("Cambio", "29,00 €", ANCHO_PAPEL)))
        assertTrue(t.any { it.contains("NIF pendiente") })
        assertCabe(t)
    }

    @Test
    fun `la precuenta dice que no es factura, no tiene número y no enseña lo anulado`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        val ensalada = c.lineas.last().id
        c = e.anularLinea(c.id, c.version, ensalada, Ejemplos.ERROR_AL_PEDIR.id, null)
        c = e.precuenta(c.id, c.version).cuenta

        val p = maquetaPrecuenta(c, "Mesa I1", c.precuentaTs!!, EMISOR_EJEMPLO, madrid)

        assertEquals(2, p.count { it.trim() == "*** NO ES FACTURA ***" })
        assertTrue(p.contains(fila("Precuenta", "Mesa I1", ANCHO_PAPEL)))
        assertTrue(p.contains(fila("1 x Caña", "1,50 €", ANCHO_PAPEL)))
        assertFalse(p.any { it.contains("Ensalada") })
        assertFalse(p.any { it.contains("T-0") || it.contains("Factura simplificada") })
        assertTrue(p.contains(fila("TOTAL", "1,50 €", ANCHO_PAPEL)))
        assertCabe(p)
    }

    @Test
    fun `una invitación sale a cero y marcada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.invitar(c.id, c.version, c.lineas.single().id, "Cliente habitual")
        c = e.enviar(c.id, c.version)
        val t = maquetaTicket(e.cobrar(c.id, c.version, Cents.ZERO).venta, EMISOR_EJEMPLO, madrid)
        assertTrue(t.contains(fila("1 x Caña (invitación)", "0,00 €", ANCHO_PAPEL)))
    }

    @Test
    fun `un nombre largo se corta para que quepa el importe`() {
        val f = fila("x".repeat(60), "1.234,00 €", ANCHO_PAPEL)
        assertEquals(ANCHO_PAPEL, f.length)
        assertTrue(f.endsWith(" 1.234,00 €"))
        assertTrue(f.contains("…"))
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.ticket.MaquetaTest"`
Expected: FAIL de compilación: `Unresolved reference: maquetaTicket`, `fila`, `EMISOR_EJEMPLO`.

- [ ] **Step 3: Escribir la maqueta**

`app/src/main/java/es/laterraza/tpv/ui/core/ticket/Maqueta.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Columnas de papel. 42 es lo habitual en una térmica de 80 mm con la letra
 * pequeña; la fase 2 lo ajustará a la impresora que se compre.
 */
const val ANCHO_PAPEL = 42

data class Emisor(val nombre: String, val nif: String)

/**
 * Datos de ejemplo hasta que el asesor confirme los fiscales (decisión abierta 3
 * de la especificación). Los reales no van en el código: están en PRIVATE/ y
 * llegarán por configuración.
 */
val EMISOR_EJEMPLO = Emisor("Bar La Terraza", "NIF pendiente")

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Factura simplificada, tal como saldrá por la impresora en la fase 2. */
fun maquetaTicket(venta: Venta, emisor: Emisor, zona: ZoneId, ancho: Int = ANCHO_PAPEL): List<String> = buildList {
    cabecera(emisor, ancho)
    add(fila("Factura simplificada", venta.ticket, ancho))
    add(fecha(venta.ts, zona))
    add(raya(ancho))
    venta.lineas.forEach { l ->
        add(filaProducto(l.cantidad, l.nombre, l.nombreFormato, l.esInvitacion, l.importe, ancho))
    }
    pie(venta.total, venta.desglose, ancho)
    add(raya(ancho))
    venta.pago.entregado?.let { add(fila("Entregado", it.format(), ancho)) }
    venta.pago.cambio?.let { add(fila("Cambio", it.format(), ancho)) }
    if (venta.superaLimiteSimplificada) {
        add("")
        add("Más de 3.000 €: conviene factura completa.")
    }
    add("")
    add(centrado("Gracias por su visita", ancho))
}

/** Precuenta: sin número y con «NO ES FACTURA» arriba y abajo. */
fun maquetaPrecuenta(
    cuenta: Cuenta,
    titulo: String,
    ts: Long,
    emisor: Emisor,
    zona: ZoneId,
    ancho: Int = ANCHO_PAPEL,
): List<String> = buildList {
    cabecera(emisor, ancho)
    add(centrado(NO_ES_FACTURA, ancho))
    add(fila("Precuenta", titulo, ancho))
    add(fecha(ts, zona))
    add(raya(ancho))
    cuenta.lineasVivas.forEach { l ->
        add(filaProducto(l.cantidad, l.nombre, l.nombreFormato, l.esInvitacion, l.importe, ancho))
    }
    pie(cuenta.total(), cuenta.desgloseIva(), ancho)
    add("")
    add(centrado(NO_ES_FACTURA, ancho))
}

/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
internal fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}

private const val NO_ES_FACTURA = "*** NO ES FACTURA ***"

private fun MutableList<String>.cabecera(emisor: Emisor, ancho: Int) {
    add(centrado(emisor.nombre, ancho))
    add(centrado(emisor.nif, ancho))
    add(raya(ancho))
}

private fun MutableList<String>.pie(total: Cents, desglose: List<DesgloseIva>, ancho: Int) {
    add(raya(ancho))
    add(fila("TOTAL", total.format(), ancho))
    add(columnas("IVA", "Base", "Cuota", ancho))
    desglose.forEach { d -> add(columnas("${d.iva.percent} %", d.base.format(), d.cuota.format(), ancho)) }
}

private fun filaProducto(
    cantidad: Int,
    nombre: String,
    formato: String,
    invitacion: Boolean,
    importe: Cents,
    ancho: Int,
): String {
    val texto = buildString {
        append("$cantidad x $nombre")
        if (formato != nombre) append(" ($formato)")
        if (invitacion) append(" (invitación)")
    }
    return fila(texto, importe.format(), ancho)
}

private fun columnas(a: String, b: String, c: String, ancho: Int): String {
    val col = ancho / 3
    return a.padEnd(ancho - 2 * col) + b.padStart(col) + c.padStart(col)
}

private fun centrado(texto: String, ancho: Int): String =
    " ".repeat(((ancho - texto.length) / 2).coerceAtLeast(0)) + texto

private fun raya(ancho: Int): String = "-".repeat(ancho)

private fun fecha(ts: Long, zona: ZoneId): String = FECHA.format(Instant.ofEpochMilli(ts).atZone(zona))
```

- [ ] **Step 4: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.ticket.MaquetaTest"`
Expected: PASS (4 pruebas).

- [ ] **Step 5: Escribir las pruebas del cobro y del ticket, que fallan**

`app/src/test/java/es/laterraza/tpv/ui/core/cobro/CobroViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cobro

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CobroViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { CobroViewModel(e.cuentas, e.cobrar) }

    /** I1 con dos cañas y un secreto en ración, enviada: 21,00 €. */
    private suspend fun lista(enviar: Boolean = true): String {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        if (enviar) c = e.enviar(c.id, c.version)
        vm.abrir(c.id)
        return c.id
    }

    @Test
    fun `al abrir enseña el total y el desglose, todavía sin cambio`() = runTest {
        lista()
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertEquals(Cents.of(21), v.total)
        val d = v.desglose.single()
        assertEquals(VatRate.REDUCED, d.iva)
        assertEquals(Cents.of(19, 9), d.base)
        assertEquals(Cents.of(1, 91), d.cuota)
        assertNull(v.entregado)
        assertNull(v.cambio)
        assertFalse(v.puedeCobrar)
        assertFalse(v.superaLimite)
    }

    @Test
    fun `los billetes rápidos se suman y el cambio sale solo`() = runTest {
        lista()
        vm.billete(20)
        vm.billete(5)
        assertEquals("25", vm.estado.value.texto)
        assertEquals(Cents.of(4), vm.estado.value.cambio)
        assertTrue(vm.estado.value.puedeCobrar)

        vm.borrar()
        assertEquals("", vm.estado.value.texto)
        assertNull(vm.estado.value.cambio)
    }

    @Test
    fun `lo tecleado admite coma y punto, y si no es un importe no se puede cobrar`() = runTest {
        lista()
        vm.teclear("21,5")
        assertEquals(Cents.of(21, 50), vm.estado.value.entregado)
        assertEquals(Cents.of(0, 50), vm.estado.value.cambio)

        vm.teclear("21.5€")
        assertEquals("21.5", vm.estado.value.texto)
        assertEquals(Cents.of(21, 50), vm.estado.value.entregado)

        vm.teclear("1,234")
        assertNull(vm.estado.value.entregado)
        assertFalse(vm.estado.value.puedeCobrar)
    }

    @Test
    fun `exacto pone el total y el cambio es cero`() = runTest {
        lista()
        vm.exacto()
        assertEquals("21", vm.estado.value.texto)
        assertEquals(Cents.ZERO, vm.estado.value.cambio)
    }

    @Test
    fun `cobrar con 50 euros da el ticket T-000001 y 29 de cambio`() = runTest {
        val id = lista()
        vm.billete(50)
        var ventaId: String? = null
        vm.cobrar { ventaId = it }

        val venta = e.ventas.ventas.getValue(ventaId!!)
        assertEquals("T-000001", venta.ticket)
        assertEquals(Cents.of(29), venta.pago.cambio)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(id).estado)
    }

    @Test
    fun `si no llega al total avisa y no cobra`() = runTest {
        val id = lista()
        vm.teclear("20")
        var cobrado = false
        vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertEquals("Faltan 1,00 €: entregado 20,00 €, total 21,00 €", vm.mensaje.value)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(id).estado)
        assertFalse(vm.estado.value.cobrando)
    }

    @Test
    fun `con líneas sin enviar no cobra`() = runTest {
        lista(enviar = false)
        vm.billete(50)
        var cobrado = false
        vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertEquals("Quedan 3 líneas sin enviar: envíalas o anúlalas antes de cobrar", vm.mensaje.value)
    }

    @Test
    fun `avisa por encima de 3000 euros`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 167)
        vm.abrir(c.id)
        assertEquals(Cents.of(3006), vm.estado.value.total)
        assertTrue(vm.estado.value.superaLimite)
    }

    @Test
    fun `leerImporte entiende euros y céntimos`() {
        assertEquals(Cents.of(21), leerImporte("21"))
        assertEquals(Cents.of(21, 50), leerImporte("21,5"))
        assertEquals(Cents.of(21, 5), leerImporte("21,05"))
        assertEquals(Cents.of(21), leerImporte("21,"))
        assertNull(leerImporte(""))
        assertNull(leerImporte(",5"))
        assertNull(leerImporte("1,234"))
    }
}
```

`app/src/test/java/es/laterraza/tpv/ui/core/ticket/TicketViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TicketViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { TicketViewModel(e.ventas) }

    @Test
    fun `carga la venta cobrada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertEquals(venta, vm.estado.value.venta)
    }

    @Test
    fun `una venta que no existe se queda en nada`() = runTest {
        vm.abrir("no-existe")
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.venta)
    }
}
```

- [ ] **Step 6: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.cobro.*" --tests "es.laterraza.tpv.ui.core.ticket.*"`
Expected: FAIL de compilación: `Unresolved reference: CobroViewModel`, `leerImporte`, `TicketViewModel`.

- [ ] **Step 7: Escribir los ViewModel**

`app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cobro

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Billetes rápidos del cobro, en euros. */
val BILLETES = listOf(5, 10, 20, 50)

/**
 * Lee lo que teclea el camarero: euros con hasta dos decimales, con coma o
 * punto. Devuelve null si no es un importe.
 */
fun leerImporte(texto: String): Cents? {
    val m = Regex("""(\d{1,6})(?:[,.](\d{0,2}))?""").matchEntire(texto.trim()) ?: return null
    val euros = m.groupValues[1].toLong()
    val centimos = m.groupValues[2].padEnd(2, '0').toLong()
    return Cents.of(euros, centimos)
}

/** Un importe tal como se teclearía: «25» o «21,50». */
private fun editable(c: Cents): String =
    if (c.value % 100 == 0L) "${c.value / 100}" else "${c.value / 100},${(c.value % 100).toString().padStart(2, '0')}"

data class VistaCobro(
    val cuentaId: String? = null,
    val cuenta: Cuenta? = null,
    val texto: String = "",
    val cargada: Boolean = false,
    val cobrando: Boolean = false,
) {
    val total: Cents get() = cuenta?.total() ?: Cents.ZERO
    val desglose: List<DesgloseIva> get() = cuenta?.desgloseIva().orEmpty()
    val entregado: Cents? get() = leerImporte(texto)
    val cambio: Cents? get() = entregado?.let { Pago.cambio(total, it) }
    val superaLimite: Boolean get() = Venta.superaLimite(total)
    val puedeCobrar: Boolean get() = cuenta?.estado?.viva == true && cambio != null && !cobrando
}

@OptIn(ExperimentalCoroutinesApi::class)
class CobroViewModel(
    cuentas: OrderRepository,
    private val cobrarEnEfectivo: CobrarEnEfectivo,
) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)
    private val texto = MutableStateFlow("")
    private val cobrando = MutableStateFlow(false)

    private val cuenta = cuentaId.flatMapLatest { id ->
        if (id == null) flowOf(null to false) else cuentas.observarCuenta(id).map { it to true }
    }

    val estado: StateFlow<VistaCobro> = combine(cuentaId, cuenta, texto, cobrando) { id, (c, cargada), t, enCurso ->
        VistaCobro(id, c?.takeIf { it.id == id }, t, cargada, enCurso)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCobro())

    fun abrir(id: String) {
        if (cuentaId.value == id) return
        texto.value = ""
        cuentaId.value = id
    }

    /** Solo cifras, coma y punto; lo demás se ignora. */
    fun teclear(nuevo: String) {
        texto.value = nuevo.filter { it.isDigit() || it == ',' || it == '.' }.take(10)
    }

    fun billete(euros: Int) {
        val hasta = (leerImporte(texto.value) ?: Cents.ZERO) + Cents.of(euros.toLong())
        texto.value = editable(hasta)
    }

    fun exacto() {
        texto.value = editable(estado.value.total)
    }

    fun borrar() {
        texto.value = ""
    }

    fun cobrar(alCobrar: (ventaId: String) -> Unit) {
        val v = estado.value
        val c = v.cuenta ?: return
        if (cobrando.value) return
        cobrando.value = true
        lanzar {
            try {
                val cobro = cobrarEnEfectivo(c.id, c.version, v.entregado ?: Cents.ZERO)
                alCobrar(cobro.venta.id)
            } finally {
                cobrando.value = false
            }
        }
    }
}
```

`app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VistaTicket(val ventaId: String? = null, val venta: Venta? = null, val cargada: Boolean = false)

/** La venta no cambia una vez emitida: se lee una vez, sin observarla. */
class TicketViewModel(private val ventas: SaleRepository) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTicket())
    val estado: StateFlow<VistaTicket> = _estado.asStateFlow()

    fun abrir(ventaId: String) {
        if (_estado.value.ventaId == ventaId) return
        _estado.value = VistaTicket(ventaId)
        lanzar {
            val venta = ventas.venta(ventaId)
            if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, venta, cargada = true)
        }
    }
}
```

- [ ] **Step 8: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.cobro.*" --tests "es.laterraza.tpv.ui.core.ticket.*"`
Expected: PASS (9 de cobro, 2 de ticket y las 4 de la maqueta).

- [ ] **Step 9: Escribir las pantallas del ticket y de la precuenta**

`app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import java.time.ZoneId

/** La maqueta sobre fondo blanco y en letra fija, como el papel. */
@Composable
fun Papel(lineas: List<String>, modifier: Modifier = Modifier) {
    Surface(color = Color.White, contentColor = Color.Black, shadowElevation = 4.dp, modifier = modifier) {
        Text(
            lineas.joinToString("\n"),
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            softWrap = false,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun EnPapel(lineas: List<String>, relleno: androidx.compose.foundation.layout.PaddingValues, botones: @Composable () -> Unit) {
    Column(
        Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Papel(lineas, Modifier.widthIn(max = 520.dp))
        botones()
    }
}

@Composable
fun TicketPantalla(vm: TicketViewModel, ventaId: String, zona: ZoneId, alTerminar: () -> Unit) {
    LaunchedEffect(ventaId) { vm.abrir(ventaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    val venta = v.venta.takeIf { v.cargada && v.ventaId == ventaId }
    Scaffold(
        topBar = { BarraSuperior(venta?.ticket ?: "Ticket", alVolver = alTerminar) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        when {
            !v.cargada || v.ventaId != ventaId -> Box(Modifier.padding(relleno)) { Cargando() }
            venta == null -> Box(Modifier.padding(relleno).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No se encuentra este ticket.")
            }
            else -> EnPapel(maquetaTicket(venta, EMISOR_EJEMPLO, zona), relleno) {
                if (venta.superaLimiteSimplificada) {
                    Text(
                        "Más de 3.000 €: conviene hacer factura completa.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Button(onClick = alTerminar, modifier = Modifier.height(56.dp)) { Text("Volver a la sala") }
            }
        }
    }
}

@Composable
fun PrecuentaPantalla(
    vm: CuentaViewModel,
    cuentaId: String,
    zona: ZoneId,
    alVolver: () -> Unit,
    alCobrar: (String) -> Unit,
) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    val cuenta = v.cuenta.takeIf { v.cargada && v.cuentaId == cuentaId }
    Scaffold(
        topBar = { BarraSuperior("Precuenta", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        when {
            !v.cargada || v.cuentaId != cuentaId -> Box(Modifier.padding(relleno)) { Cargando() }
            cuenta == null -> Box(Modifier.padding(relleno).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Esta cuenta no existe.")
            }
            else -> {
                val ts = cuenta.precuentaTs ?: cuenta.abiertaTs
                EnPapel(maquetaPrecuenta(cuenta, v.titulo, ts, EMISOR_EJEMPLO, zona), relleno) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        OutlinedButton(onClick = alVolver, modifier = Modifier.height(56.dp)) { Text("Volver a la cuenta") }
                        Button(
                            onClick = { vm.irACobro(alCobrar) },
                            enabled = cuenta.estado.viva,
                            modifier = Modifier.height(56.dp),
                        ) { Text("Cobrar") }
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 10: Escribir la pantalla de cobro**

`app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje

@Composable
fun CobroPantalla(vm: CobroViewModel, cuentaId: String, alVolver: () -> Unit, alCobrado: (String) -> Unit) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    Scaffold(
        topBar = { BarraSuperior("Cobro en efectivo", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize()) {
            val cuenta = v.cuenta
            when {
                !v.cargada || v.cuentaId != cuentaId -> Cargando()
                cuenta == null || !cuenta.estado.viva -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Esta cuenta ya no se puede cobrar.")
                }
                else -> Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Total(v, Modifier.weight(1f).fillMaxHeight())
                    Entregado(v, vm, alCobrado, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** Izquierda: el total en grande, el IVA desglosado y el aviso de los 3.000 €. */
@Composable
private fun Total(v: VistaCobro, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Total", style = MaterialTheme.typography.titleLarge)
        Text(v.total.format(), style = MaterialTheme.typography.displayLarge)
        v.desglose.forEach { d ->
            Text(
                "IVA ${d.iva.percent} %: base ${d.base.format()}, cuota ${d.cuota.format()}",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (v.superaLimite) {
            Text(
                "Más de 3.000 €: conviene hacer factura completa. Se puede cobrar igualmente.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/** Derecha: lo entregado, los billetes rápidos, el cambio y el botón de cobrar. */
@Composable
private fun Entregado(v: VistaCobro, vm: CobroViewModel, alCobrado: (String) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = v.texto,
            onValueChange = vm::teclear,
            label = { Text("Entregado (€)") },
            singleLine = true,
            isError = v.texto.isNotEmpty() && v.entregado == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BILLETES.forEach { b ->
                OutlinedButton(onClick = { vm.billete(b) }, modifier = Modifier.weight(1f).height(56.dp)) { Text("$b €") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::exacto, modifier = Modifier.weight(1f).height(56.dp)) { Text("Exacto") }
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
        }
        val entregado = v.entregado
        val cambio = v.cambio
        Text(
            when {
                entregado == null -> "Cambio: —"
                cambio == null -> "Faltan ${(v.total - entregado).format()}"
                else -> "Cambio: ${cambio.format()}"
            },
            style = MaterialTheme.typography.headlineLarge,
            color = if (entregado != null && cambio == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Button(
            onClick = { vm.cobrar(alCobrado) },
            enabled = v.puedeCobrar,
            modifier = Modifier.fillMaxWidth().height(72.dp),
        ) { Text("Cobrar", style = MaterialTheme.typography.titleLarge) }
    }
}
```

- [ ] **Step 11: Conectar las pantallas y quitar `EnConstruccion`**

En `app/src/main/java/es/laterraza/tpv/ui/core/Comun.kt`, borrar la función `EnConstruccion` entera (con su comentario) y las importaciones que solo usaba ella; el compilador avisa de las que sobran.

En `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`, añadir las importaciones:

```kotlin
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.ui.core.cobro.CobroPantalla
import es.laterraza.tpv.ui.core.cobro.CobroViewModel
import es.laterraza.tpv.ui.core.ticket.PrecuentaPantalla
import es.laterraza.tpv.ui.core.ticket.TicketPantalla
import es.laterraza.tpv.ui.core.ticket.TicketViewModel
```

Después de `val cuenta = vistaModelo { … }`:

```kotlin
        val cobro = vistaModelo { CobroViewModel(casos.cuentas, casos.cobrar) }
        val ticket = vistaModelo { TicketViewModel(casos.ventas) }
        val zona = RelojDelSistema.ZONA_BAR
```

Y en el `when (val d = destino)`, sustituir la rama `else -> EnConstruccion(…)` por:

```kotlin
                    is Destino.Cobro -> CobroPantalla(
                        vm = cobro,
                        cuentaId = d.cuentaId,
                        alVolver = navegacion::volver,
                        alCobrado = { navegacion.desdeLaSala(Destino.Ticket(it)) },
                    )
                    is Destino.Precuenta -> PrecuentaPantalla(
                        vm = cuenta,
                        cuentaId = d.cuentaId,
                        zona = zona,
                        alVolver = navegacion::volver,
                        alCobrar = { navegacion.ir(Destino.Cobro(it)) },
                    )
                    is Destino.Ticket -> TicketPantalla(
                        vm = ticket,
                        ventaId = d.ventaId,
                        zona = zona,
                        alTerminar = navegacion::aLaSala,
                    )
```

El `when` queda sin `else`: cubre los cinco destinos de `Destino`, y si mañana se añade otro, no compila hasta que tenga pantalla.

- [ ] **Step 12: Compilar, pasar todas las pruebas y probar a mano**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL; ninguna prueba falla.

Con `./gradlew :app:installDebug` en la tablet o el emulador, comprobar a mano:
1. Con una mesa con consumiciones enviadas, «Precuenta» enseña el papel con «*** NO ES FACTURA ***» arriba y abajo, el nombre de la mesa, la fecha y la hora de Madrid, y sin número. La mesa sale naranja en la sala.
2. «Cobrar» enseña el total en grande y el IVA desglosado. 20 + 20 + 10 en los billetes dan «50» y el cambio sale solo; «Borrar» lo limpia; con menos del total, «Faltan …» en rojo y el botón desactivado.
3. Cobrar lleva al ticket `T-000001` (el siguiente, si ya se cobró antes), con lo entregado y el cambio. «Atrás» o «Volver a la sala» van a la sala, con la mesa libre.
4. Una cuenta de más de 3.000 € (por ejemplo, cantidad grande de un producto caro) enseña el aviso en el cobro y en el ticket, y deja cobrar.

- [ ] **Step 13: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/main/java/es/laterraza/tpv/ui/core app/src/test/java/es/laterraza/tpv/ui/core/cobro app/src/test/java/es/laterraza/tpv/ui/core/ticket
git commit -m "Cobro en efectivo, ticket y precuenta en pantalla con la maqueta de impresión

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 14: Prueba de aceptación de la fase 1

**Files:**
- Test: `app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt`

**Interfaces:**
- Consumes: `baseEnMemoria()` (tarea 1); `Ejemplos` (tarea 3); `Actor`, `EstadoCuenta`, `EstadoLinea`, `TipoComanda` (tarea 4); `Venta` (tarea 5); los casos de uso, `TipoEvento` y `TipoEntidad` (tarea 6); `PosDatabase`, `OrderDao.ticketsOf`, `OutboxDao.countByType` (tarea 7); `RoomTransaccion`, `RoomCatalogRepository`, `RoomOrderRepository`, `RoomSaleRepository`, `RoomAuditLog`, `RelojDelSistema`, `IdsAleatorios` (tarea 8); `Inicializador`, `SemillaDebug`, `DatosDeReferencia` (tarea 9); `maquetaTicket`, `maquetaPrecuenta`, `EMISOR_EJEMPLO`, `fila`, `ANCHO_PAPEL` (tarea 13).
- Produces: nada que usen otras tareas. Es el entregable de la fase (especificación, §7).

Decisiones que el implementador tiene que respetar:

- **Todo de verdad salvo la pantalla**: Room en memoria, la semilla de debug, los datos de referencia de `main`, los repositorios Room y los casos de uso tal como los cablea Hilt (mismos constructores que en `CasosCore`), sin un solo fake. Lo único fijo es la hora, con un `java.time.Clock` parado en `T0`, para que la fecha del ticket sea comprobable.
- Va en `testDebug` porque usa `SemillaDebug`, que solo existe en debug. Se lanza con `testDebugUnitTest`.
- Las cuentas cuadran a mano: dos cañas (3,00 €), una ensalada (8,00 €, anulada) y un secreto en ración (18,00 €). Total, 21,00 €; base, 21/1,10 = 19,0909…, que da 19,09 €; IVA, 1,91 €. Con 50 € entregados, el cambio son 29,00 €.
- Comandas esperadas: al enviar, una a barra (las cañas) y otra a cocina (la ensalada, que marcha, y el secreto, en espera); al marchar segundos, una MARCHA a cocina; al anular la ensalada, ya marchada, una ANULACION a cocina. En total, 2 + 1 + 1.
- Si esta prueba falla y las de las tareas anteriores pasan, el fallo está en el cableado entre capas (los mapeos de Room, la transacción o la semilla): se busca ahí, no se toca la prueba.

- [ ] **Step 1: Escribir la prueba de aceptación**

`app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt`:

```kotlin
package es.laterraza.tpv

import android.app.Application
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.ui.core.ticket.ANCHO_PAPEL
import es.laterraza.tpv.ui.core.ticket.EMISOR_EJEMPLO
import es.laterraza.tpv.ui.core.ticket.fila
import es.laterraza.tpv.ui.core.ticket.maquetaPrecuenta
import es.laterraza.tpv.ui.core.ticket.maquetaTicket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * El entregable de la fase 1 (especificación, §7): de abrir la mesa a la mesa
 * libre otra vez, con la base, la semilla y los casos de uso de verdad.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AceptacionFase1Test {

    private lateinit var db: PosDatabase

    private val reloj = RelojDelSistema(RelojDelSistema.ZONA_BAR, Clock.fixed(Instant.ofEpochMilli(Ejemplos.T0), ZoneOffset.UTC))
    private val ids = IdsAleatorios()
    private val actor = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)

    private lateinit var catalogo: RoomCatalogRepository
    private lateinit var cuentas: RoomOrderRepository
    private lateinit var ventas: RoomSaleRepository
    private lateinit var auditoria: RoomAuditLog

    private lateinit var abrirMesa: AbrirCuentaMesa
    private lateinit var anadir: AnadirLinea
    private lateinit var enviar: EnviarComanda
    private lateinit var marchar: MarcharPase
    private lateinit var anularLinea: AnularLinea
    private lateinit var precuenta: PedirPrecuenta
    private lateinit var cobrar: CobrarEnEfectivo

    @Before
    fun montar() = runBlocking {
        db = baseEnMemoria()
        Inicializador(db, SemillaDebug()).asegurarDatos()

        val tx = RoomTransaccion(db)
        catalogo = RoomCatalogRepository(db)
        cuentas = RoomOrderRepository(db, reloj)
        ventas = RoomSaleRepository(db)
        auditoria = RoomAuditLog(db)
        val editor = EditorCuenta(tx, cuentas)

        abrirMesa = AbrirCuentaMesa(tx, catalogo, cuentas, reloj, ids, actor)
        anadir = AnadirLinea(editor, catalogo, auditoria, reloj, ids, actor)
        enviar = EnviarComanda(editor, catalogo, reloj, ids, actor)
        marchar = MarcharPase(editor, reloj, ids, actor)
        anularLinea = AnularLinea(editor, catalogo, auditoria, reloj, ids, actor)
        precuenta = PedirPrecuenta(editor, reloj)
        cobrar = CobrarEnEfectivo(tx, cuentas, ventas, reloj, ids, actor)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `de abrir I1 a la mesa libre, con ticket, auditoría y outbox`() = runBlocking<Unit> {
        // 1. Abrir I1 con 2 comensales.
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        assertEquals(2, c.comensales)
        assertEquals(c.id, cuentas.abiertaDeMesa(Ejemplos.I1.id)?.id)

        // 2. Pedir: dos cañas, una ensalada y un secreto en ración.
        c = anadir(c.id, c.version, CANA.id, "fmt-cana", cantidad = 2)
        c = anadir(c.id, c.version, ENSALADA.id, "fmt-ensalada")
        c = anadir(c.id, c.version, SECRETO.id, "fmt-secreto-racion")
        val ensalada = c.lineas.single { it.productoId == ENSALADA.id }.id
        val secreto = c.lineas.single { it.productoId == SECRETO.id }.id

        // 3. Enviar: bebidas y primeros marchan, los segundos esperan.
        c = enviar(c.id, c.version)
        assertEquals(EstadoLinea.MARCHADA, c.linea(ensalada).estado)
        assertEquals(EstadoLinea.EN_ESPERA, c.linea(secreto).estado)

        // 4. Marchar segundos.
        c = marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)
        assertEquals(EstadoLinea.MARCHADA, c.linea(secreto).estado)

        // 5. Anular la ensalada con motivo.
        c = anularLinea(c.id, c.version, ensalada, Ejemplos.ERROR_AL_PEDIR.id, null)
        assertEquals(EstadoLinea.ANULADA, c.linea(ensalada).estado)
        assertEquals(Cents.of(21), c.total())

        // 6. Precuenta: la mesa pasa a PRECUENTA y el papel no es una factura.
        c = precuenta(c.id, c.version).cuenta
        assertEquals(EstadoCuenta.PRECUENTA, c.estado)
        val papel = maquetaPrecuenta(c, "Mesa I1", c.precuentaTs!!, EMISOR_EJEMPLO, RelojDelSistema.ZONA_BAR)
        assertTrue(papel.any { it.contains("NO ES FACTURA") })
        assertFalse(papel.any { it.contains("Ensalada") })
        assertTrue(papel.contains(fila("TOTAL", "21,00 €", ANCHO_PAPEL)))

        // 7. Cobrar 50 € en efectivo.
        val cobro = cobrar(c.id, c.version, Cents.of(50))
        val venta = cobro.venta
        assertFalse(cobro.avisoFacturaCompleta)

        // El ticket: T-000001, 21,00 € con 19,09 € de base y 1,91 € de IVA, 29,00 € de cambio.
        assertEquals("T-000001", venta.ticket)
        assertEquals(Cents.of(21), venta.total)
        val iva = venta.desglose.single()
        assertEquals(VatRate.REDUCED, iva.iva)
        assertEquals(Cents.of(19, 9), iva.base)
        assertEquals(Cents.of(1, 91), iva.cuota)
        assertEquals(Cents.of(50), venta.pago.entregado)
        assertEquals(Cents.of(29), venta.pago.cambio)
        assertEquals(listOf(CANA.id, SECRETO.id), venta.lineas.map { it.productoId })
        assertEquals(DatosDeReferencia.ENCARGADO_ID, venta.empleadoId)

        // Lo guardado en la base es lo mismo que salió del cobro.
        assertEquals(venta, ventas.venta(venta.id))
        val papelTicket = maquetaTicket(ventas.venta(venta.id)!!, EMISOR_EJEMPLO, RelojDelSistema.ZONA_BAR)
        assertTrue(papelTicket.contains(fila("Factura simplificada", "T-000001", ANCHO_PAPEL)))
        assertTrue(papelTicket.contains("09/10/2025 10:53"))
        assertTrue(papelTicket.contains(fila("Cambio", "29,00 €", ANCHO_PAPEL)))

        // La mesa queda libre y la cuenta, cobrada y enlazada con su venta.
        assertNull(cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertTrue(cuentas.observarAbiertas().first().isEmpty())
        val cerrada = cuentas.cuenta(c.id)!!
        assertEquals(EstadoCuenta.COBRADA, cerrada.estado)
        assertEquals(venta.id, cerrada.ventaId)

        // Auditoría: la anulación, con su motivo y lo que valía.
        val eventos = auditoria.eventosDe(TipoEntidad.CUENTA, c.id)
        val anulacion = eventos.single { it.tipo == TipoEvento.LINEA_ANULADA }
        assertEquals(Ejemplos.ERROR_AL_PEDIR.id, anulacion.motivo)
        assertEquals(ensalada, anulacion.datos["lineaId"])
        assertEquals("800", anulacion.datos["importeCents"])
        assertEquals(DatosDeReferencia.ENCARGADO_ID, anulacion.empleadoId)

        // Comandas: dos al enviar (barra y cocina), una marcha y un aviso de anulación.
        val comandas = db.orders().ticketsOf(c.id).groupingBy { it.kind }.eachCount()
        assertEquals(
            mapOf(TipoComanda.COMANDA.name to 2, TipoComanda.MARCHA.name to 1, TipoComanda.ANULACION.name to 1),
            comandas,
        )

        // Outbox: la venta espera a sincronizarse.
        assertEquals(1, db.outbox().countByType("sale"))
    }

    @Test
    fun `la siguiente venta del día es la T-000002 y la mesa se puede volver a abrir`() = runBlocking<Unit> {
        repeat(2) { vez ->
            var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = anadir(c.id, c.version, CANA.id, "fmt-cana")
            c = enviar(c.id, c.version)
            val venta = cobrar(c.id, c.version, Cents.of(2)).venta
            assertEquals("T-00000${vez + 1}", venta.ticket)
            assertEquals(Cents.of(0, 50), venta.pago.cambio)
        }
        assertEquals(2, db.outbox().countByType("sale"))
    }
}
```

- [ ] **Step 2: Ejecutarla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.AceptacionFase1Test"`
Expected: PASS (2 pruebas). Con las tareas 1 a 13 hechas no hay código que escribir: si falla, se busca el fallo en el cableado (ver las decisiones) y se arregla en su tarea, con su prueba.

- [ ] **Step 3: Pasar todas las pruebas y el lint**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug`
Expected: BUILD SUCCESSFUL. `testReleaseUnitTest` no compila `testDebug` (ni la semilla ni esta prueba), y comprueba que `release` arranca con `SemillaVacia`.

- [ ] **Step 4: Probar el recorrido entero a mano**

Con `adb uninstall es.laterraza.tpv.debug` (para empezar con la base vacía y la serie en 1) y `./gradlew :app:installDebug`, hacer en la tablet o el emulador el mismo recorrido que la prueba: I1 con 2 comensales; dos cañas, ensalada y secreto en ración; enviar; marchar segundos; anular la ensalada por «Error al pedir»; precuenta; cobrar con el billete de 50 €. El ticket tiene que decir `T-000001`, 21,00 €, base 19,09 €, IVA 1,91 € y cambio 29,00 €, y la mesa I1 vuelve a salir libre en la sala.

- [ ] **Step 5: Commit** (solo si el usuario lo autoriza)

```bash
git add app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt
git commit -m "Prueba de aceptación de la fase 1: de abrir I1 a la mesa libre

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 15: Documentación de la fase 1

Deja los documentos diciendo lo que hay en el código al acabar la fase 1. No hay código ni pruebas nuevas: cada paso sustituye un texto exacto por otro. Si el texto de «Antes» ya no está tal cual (porque alguien tocó el documento), se busca el párrafo equivalente y se aplica el mismo cambio.

**Files:**
- Modify: `docs/desarrollo.md` (pruebas y «Lo que todavía no hay»)
- Modify: `docs/modelo-datos.md` (títulos de los esquemas y alérgenos)
- Modify: `docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md` (errores y carta de debug)
- Modify: `docs/auditoria.md` (B4, B5 y B6)
- Modify: `docs/adr/0001-stack-tecnologico.md` (dependencias de pruebas y de interfaz)

**Interfaces:**
- Consumes: lo construido en las tareas 1 a 14. Los nombres que se citan (`ErrorCuenta.NombreObligatorio`, `ErrorCuenta.NoEncontrado`, `product_allergens`, `sale_payments`, `employees`, `SemillaDebug`, `AceptacionFase1Test`) salen de esas tareas.
- Produces: nada que use otra tarea.

- [ ] **Step 1: `docs/desarrollo.md`, las pruebas**

Antes, dentro del bloque `bash`:

~~~
./gradlew :app:testDebugUnitTest    # pruebas del dominio
~~~

Después:

~~~
./gradlew :app:testDebugUnitTest    # dominio, casos de uso, Room, interfaz y aceptación
./gradlew :app:testReleaseUnitTest  # comprueba que release arranca con la base vacía
~~~

En la tabla «Se prueba en la JVM | Necesita hardware», sustituir la fila de `data/db`:

Antes:

```markdown
| `data/db` — DAOs con base en memoria | Datáfono DX4000 (fase 6) |
```

Después:

```markdown
| `data/db` y repositorios Room — base en memoria con Robolectric | Datáfono DX4000 (fase 6) |
| `domain/sala`, `cuenta`, `venta` y los casos de uso, con dobles en memoria | |
| ViewModels del Core y maqueta del ticket | |
| Recorrido completo de la fase 1 (`AceptacionFase1Test`, en `testDebug`) | |
```

Y el párrafo de debajo:

Antes:

```markdown
Las pruebas de `data/db` usan una base Room en memoria, así que los DAOs se
verifican sin dispositivo.
```

Después:

```markdown
Las pruebas de `data/db` usan una base Room en memoria sobre Robolectric, sin
SQLCipher, así que los DAOs y los repositorios se verifican sin dispositivo. La
prueba de aceptación está en `app/src/testDebug/` porque usa `SemillaDebug`, que
solo existe en debug.
```

- [ ] **Step 2: `docs/desarrollo.md`, lo que todavía no hay**

En la tabla «Falta | Cuándo», borrar las filas que la fase 1 ya ha creado:

```markdown
| `domain/sala/`, `domain/cuenta/`, `domain/venta/` | Fase 1 |
| `application/` (puertos y casos de uso) | Fase 1 |
| `ui/core/` | Fase 1 |
| Módulos Hilt | Fase 1 |
```

Y cambiar la de `res/`, que la fase 1 no necesita (el tema de Material 3 y los textos van en código):

Antes:

```markdown
| `res/` (tema, icono, cadenas) | Fase 1 |
```

Después:

```markdown
| `res/` (icono y cadenas traducibles) | Cuando haga falta un icono propio |
```

- [ ] **Step 3: `docs/modelo-datos.md`**

Antes:

```markdown
## Esquema local (Room v1, implementado)

Es el esquema de la fase 0, pensado para un TPV de mostrador. La sección
[Esquema de hostelería](#esquema-de-hostelería-previsto) describe lo que se le
añade.
```

Después:

```markdown
## Esquema local de la fase 0 (sustituido)

Es el esquema de la fase 0, pensado para un TPV de mostrador. Se conserva como
referencia: la fase 1 lo cambió según la sección
[Esquema de hostelería](#esquema-de-hostelería-implementado-en-la-fase-1), sin
subir la versión, porque no había ninguna instalación en producción.
```

Antes:

```markdown
## Esquema de hostelería (previsto)
```

Después:

```markdown
## Esquema de hostelería (implementado en la fase 1)
```

En el párrafo siguiente, antes:

```markdown
([ADR 0003](adr/0003-cobro-con-tarjeta.md)). **Todavía no está en el código.** Como
el esquema sigue en `version = 1` y no hay ninguna instalación en producción, se
incorpora a la v1 sin migración.
```

Después:

```markdown
([ADR 0003](adr/0003-cobro-con-tarjeta.md)). **Está en el código desde la fase 1**,
en `version = 1` y sin migración, porque no había ninguna instalación en
producción. A partir de la primera instalación real, cada cambio sube la versión
con su `Migration` probada.
```

En «Cambios en la carta, las ventas y los pagos», antes:

```markdown
                  + allergens (pendiente de decidir)
```

Después:

```markdown
                  + alérgenos en product_allergens (product_id, allergen),
                    los 14 del Reglamento (UE) 1169/2011, anexo II
```

Y en el bloque de `sales`, antes:

```markdown
sales             + order_id · device_id · employee_id
                  − payment_method · psp_tx_id · psp_auth_code · card_last4
                    (pasan a sale_payments)
```

Después:

```markdown
sales             + order_id · device_id · employee_id (el Encargado en la fase 1)
                  − operator_id (lo sustituye employee_id)
                  − payment_method · psp_tx_id · psp_auth_code · card_last4
                    · cash_given_cents · cash_change_cents (pasan a sale_payments)
```

Comprobar que no queda ningún otro «previsto» que hable del esquema de la fase 1:

Run: `grep -n "previsto\|Todavía no está" docs/modelo-datos.md`
Expected: solo líneas de tablas de fases posteriores (inventario, caja, turnos). Si aparece alguna de una tabla de la fase 1, se corrige igual.

- [ ] **Step 4: La especificación**

En `docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md`, completar la lista de errores con los dos que añadió el plan.

Antes:

```markdown
- `ImporteInsuficiente`
- `LineasSinEnviar`
```

Después:

```markdown
- `ImporteInsuficiente`
- `LineasSinEnviar`
- `NombreObligatorio` (cuenta de barra sin nombre ni apodo)
- `NoEncontrado` (línea, puesto o pase que no existe)
```

Y en §3.6, donde describe la semilla de debug, antes:

```markdown
  - la carta reciente del bar, con sus familias y sus formatos de tapa, plato y
```

Después (el resto de la frase no cambia):

```markdown
  - una carta genérica de ejemplo (la real está en `PRIVATE/` y no va a git), con
    familias y formatos de tapa, plato y
```

Leer el párrafo entero después del cambio y reajustar el salto de línea para que no pase de 80 columnas.

- [ ] **Step 5: `docs/auditoria.md`**

En la tabla resumen, antes:

```markdown
| B4 | Bajo | FALTA DECIDIR | Sin modelo de roles: `operator_id` es `TEXT` libre y no hay autenticación local |
| B5 | Bajo | FALTA IMPLEMENTAR | `PaymentMethod.OTHER` y `SaleStatus.REFUNDED` sin flujo que los produzca |
| B6 | Bajo | FALTA IMPLEMENTAR | Sin UI: `docs/ui-ux.md` y `docs/funciones.md` describen 5 pantallas inexistentes |
```

Después:

```markdown
| B4 | Bajo | ~~FALTA DECIDIR~~ | Sin modelo de roles: `operator_id` es `TEXT` libre y no hay autenticación local — **◐ parcialmente resuelto** |
| B5 | Bajo | FALTA IMPLEMENTAR | `PaymentMethod.OTHER` y `SaleStatus.REFUNDED` sin flujo que los produzca — **◐ parcialmente resuelto** |
| B6 | Bajo | FALTA IMPLEMENTAR | Sin UI: `docs/ui-ux.md` y `docs/funciones.md` describen 5 pantallas inexistentes — **◐ parcialmente resuelto** |
```

Debajo de cada encabezado, antes del primer punto, añadir la nota (mismo formato que la de B7):

Bajo `### B4 — Sin modelo de roles · BAJO · FALTA DECIDIR`:

```markdown
> **Parcialmente resuelto en la fase 1.** `operator_id` ya no existe: la venta
> guarda `employee_id`, un empleado de la tabla `employees`, y las cuentas, las líneas y la
> auditoría guardan quién las abrió, creó o anuló. De momento hay un solo
> empleado, el Encargado, sin PIN ni roles; eso llega con la caja (fase 4).
```

Bajo `### B5 — Estados sin flujo que los produzca · BAJO · FALTA IMPLEMENTAR`:

```markdown
> **Parcialmente resuelto en la fase 1.** `PaymentMethod` ya no existe: el método
> va en `sale_payments.method`, con los valores de `MetodoPago`, y no hay un
> «otro» genérico. Siguen sin flujo `SaleStatus.REFUNDED` (devoluciones) y la
> pantalla de intervención de `SyncState.FAILED`.
```

Bajo `### B6 — UI documentada e inexistente · BAJO · FALTA IMPLEMENTAR`:

```markdown
> **Parcialmente resuelto en la fase 1.** Existen las pantallas del Core: Sala,
> Cuenta, Cobro en efectivo, Precuenta y Ticket. Faltan las de la comandera
> (fase 3), la caja (fase 4) y el cobro con tarjeta (fase 6).
```

- [ ] **Step 6: ADR 0001**

En la tabla de la decisión, antes:

```markdown
| Pruebas | JUnit 4 + Turbine + coroutines-test | — |
```

Después:

```markdown
| Pruebas | JUnit 4 + Turbine + coroutines-test | — |
| Pruebas de Room y de Android | Robolectric + androidx.test:core | 4.14.1 · 1.6.1 |
| Estado de la interfaz | lifecycle-runtime-compose + lifecycle-viewmodel-ktx | 2.9.1 |
```

Y debajo de la línea de `minSdk`, añadir:

```markdown
No se usa `hilt-navigation-compose`: la navegación de la fase 1 es un estado en
`MainActivity` y los ViewModels se crean con `vistaModelo`, así que no hace falta
otra dependencia.
```

En «Consecuencias», antes:

```markdown
- Las tres versiones están probadas juntas por esta compilación: 28 tests en verde.
```

Después (poner el número real que da el paso 7):

```markdown
- Las tres versiones están probadas juntas por esta compilación: N pruebas en
  verde al cerrar la fase 1.
```

- [ ] **Step 7: Verificar**

Run: `./gradlew :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL. Contar las pruebas en `app/build/test-results/testDebugUnitTest/*.xml` (`grep -ho 'tests="[0-9]*"' app/build/test-results/testDebugUnitTest/*.xml | grep -o '[0-9]*' | paste -sd+ | bc`) y poner ese número en lugar de N en el ADR.

Run: `python tools/scan_texto.py . && python tools/check_enlaces.py`
Expected: sin avisos. El enlace nuevo a `#esquema-de-hostelería-implementado-en-la-fase-1` tiene que resolver.

Run: `grep -rn "carta reciente\|operator_id\|PaymentMethod" docs/ --include=*.md`
Expected: solo menciones históricas (la auditoría y el bloque de la fase 0 de `modelo-datos.md`), nunca como algo vigente.

- [ ] **Step 8: Commit** (solo si el usuario lo autoriza)

```bash
git add docs/desarrollo.md docs/modelo-datos.md docs/auditoria.md docs/adr/0001-stack-tecnologico.md docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md
git commit -m "Documentación al cerrar la fase 1

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
