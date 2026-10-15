# Formatos maestros, bajas con vínculos y trazabilidad — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** los nombres de formato (Tapa, Media Ración, Plato…) pasan a ser un maestro editable desde Gestión › Carta; ninguna baja deja colgando algo activo; las líneas de cuenta y de venta guardan familia y maestro; y los diálogos de baja, bloqueo y descarte son claros.

**Architecture:** el dominio (`domain/carta`) gana `NombreFormato`, `normalizar` y las reglas puras de vínculos (`Vinculos.kt`); los casos de uso (`application/gestion`) las aplican dentro de la transacción y auditan; Room sube a la versión 3 con una migración que crea el maestro a partir de los nombres reales y rellena las cuentas abiertas; la interfaz (`ui/core/gestion`) solo pinta lo que el ViewModel decide.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Room 2 con `MigrationTestHelper`, Hilt (solo fuera de `domain/` y `application/`), JUnit 4 + Robolectric, coroutines/Flow.

**Spec:** `docs/superpowers/specs/2026-10-14-formatos-maestros-bajas-trazabilidad-design.md` (commit 357d17e). El ejecutor lee la especificación y este plan; si chocan, manda la especificación.

## Global Constraints

- Todo texto de la interfaz, comentarios y mensajes de commit en español con ortografía correcta (tildes, ñ, «comillas»).
- `domain/` y `application/` sin Android, Hilt ni Room; solo `javax.inject.Inject`.
- En `data/db` están prohibidos `@Delete`, `@Query("DELETE` y `OnConflictStrategy.REPLACE`, ni siquiera en comentarios (única excepción: `OutboxDao.kt`). `@Upsert` sí. `SinBorradosTest` usa la regex `@Delete\b|@Query\(\s*"\s*DELETE`.
- Nada se borra: se da de baja (`is_active = 0`). El histórico (ventas, tickets, líneas cerradas) no cambia (LGT art. 29.2.j; RD 1619/2012).
- Un elemento activo no puede colgar de otro de baja.
- Nombre de maestro: no en blanco, como máximo 30 caracteres, único entre los activos comparando con `normalizar` (sin mayúsculas, tildes ni espacios sobrantes; la ñ se conserva). La misma unicidad vale para las familias activas.
- Maestros fijos: `fn-tapa` «Tapa» (1), `fn-media-racion` «Media Ración» (2), `fn-plato` «Plato» (3).
- Ficheros nuevos con finales LF. Los ficheros CRLF existentes (`CartaGestionPantalla.kt`, `CartaGestionViewModel.kt`, `CalendarioPantalla.kt`, `CalendarioViewModel.kt`, entre otros) se editan conservando CRLF: con Python en binario o con la herramienta Edit comprobando después con `file`.
- Compilación y pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y, desde `C:\Users\yo\repo\LA_TERRAZA`, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug > "$TEMP/claude/gradle.log" 2>&1; grep -E "FAILED|e: |BUILD" "$TEMP/claude/gradle.log"`. Una prueba suelta: `./gradlew :app:testDebugUnitTest --tests "<clase>"`.
- PRIVATE/ nunca va a git. Commits solo con aprobación del usuario; mensajes terminados en `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, force push, merge ni push. La rama de trabajo es `feat/gestion-carta`.
- No borrar datos de la tablet de producción: la migración se prueba sobre los datos reales.

---

## Mapa de ficheros

| Fichero | Responsabilidad | Tareas |
|---|---|---|
| `domain/carta/NombreFormato.kt` (nuevo) | maestro, `normalizar`, validación del nombre | 1 |
| `domain/carta/Carta.kt` (o donde viva `Formato`) | `Formato.nombreId` | 1 |
| `domain/carta/EdicionCarta.kt` | borrador con `nombreId`, avisos de coste, unicidad de familia | 1 |
| `domain/carta/Vinculos.kt` (nuevo) | reglas puras de baja/recuperación | 2 |
| `domain/cuenta/ErrorCuenta.kt` | `EnUso` | 2 |
| `domain/cuenta/LineaCuenta.kt`, `domain/venta/Venta.kt` | instantáneas de familia y maestro | 3 |
| `application/Puertos.kt` | puertos, `TipoEvento`, `TipoEntidad` | 1, 3, 5, 7 |
| `application/cuenta/Pedir.kt` | `AnadirLinea` pasa la familia | 3 |
| `data/db/*` | entidades, DAO, `PosDatabase` v3, `MIGRACION_2_3`, `DatosDeReferencia` | 4 |
| `data/repo/*` | repositorios Room | 3, 5 |
| `data/seed/ResolverNombresFormato.kt` (nuevo), semillas | resolver maestros por nombre | 6 |
| `application/gestion/NombresFormato.kt` (nuevo) | casos de los maestros | 7 |
| `application/gestion/EdicionCarta.kt` | vínculos en los casos de platos y familias | 7, 8 |
| `ui/core/gestion/CartaGestionViewModel.kt`, `CalendarioViewModel.kt`, `ui/core/Comun.kt` | estado de diálogos | 9 |
| `ui/core/gestion/Dialogos.kt` (nuevo), `CartaGestionPantalla.kt`, `CalendarioPantalla.kt` | pantallas | 10 |
| `ui/core/gestion/RegistroViewModel.kt` | textos del registro | 11 |

Rutas relativas a `app/src/main/java/es/laterraza/tpv/` salvo las de pruebas (`app/src/test/java/es/laterraza/tpv/`) y el esquema (`app/schemas/...`).

---

### Task 1: Maestro de nombres de formato en el dominio y en el borrador del plato

**Files:**
- Create: `domain/carta/NombreFormato.kt`
- Modify: el fichero de `domain/carta` que declara `data class Formato` (búscalo con `grep -rn "data class Formato(" app/src/main`)
- Modify: `domain/carta/EdicionCarta.kt`
- Modify: `application/Puertos.kt` (`CartaGestion`)
- Modify: `application/gestion/EdicionCarta.kt` (`GuardarPlato`, `GuardarFamilia`)
- Modify: `data/repo/RoomGestionCartaRepository.kt` (provisional: `nombresFormato = emptyList()` hasta la tarea 5)
- Modify: `ui/core/gestion/CartaGestionViewModel.kt` (CRLF), `ui/core/gestion/CartaGestionPantalla.kt` (CRLF)
- Test: `test/.../domain/carta/NombreFormatoTest.kt` (nuevo), `test/.../domain/carta/EdicionCartaTest.kt`, `test/.../application/gestion/EdicionCartaCasosTest.kt`, `test/.../domain/Ejemplos.kt`, `test/.../application/Fakes.kt`

**Interfaces:**
- Produces:
  - `data class NombreFormato(val id: String, val nombre: String, val orden: Int, val activo: Boolean = true)`
  - `const val NOMBRE_FORMATO_MAXIMO = 30`
  - `fun normalizar(texto: String): String`
  - `fun erroresNombreFormato(nombre: String, otrosActivos: List<String>): List<ErrorCampo>`
  - `Formato(..., val nombreId: String = "")` (último parámetro)
  - `fun erroresFamilia(nombre: String, otrasActivas: List<String> = emptyList()): List<ErrorCampo>`
  - `data class BorradorFormato(val id: String?, val nombreId: String, val precio: String, val coste: String = "")`
  - `ResultadoBorrador.Valido(val producto: Producto, val avisos: List<ErrorCampo> = emptyList())`
  - `fun BorradorPlato.aProducto(nuevoId: () -> String, orden: Int, familiaIds: Set<String>, puestoIds: Set<String>, paseIds: Set<String>, maestros: List<NombreFormato>): ResultadoBorrador`
  - `const val AVISO_COSTE = "El coste supera el precio de venta"`
  - `fun BorradorPlato.avisos(): List<ErrorCampo>`
  - `CartaGestion(..., val nombresFormato: List<NombreFormato> = emptyList())`
  - `Ejemplos.NOMBRES_FORMATO` en pruebas.

- [ ] **Step 1: Prueba de `NombreFormato`**

Crea `test/.../domain/carta/NombreFormatoTest.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NombreFormatoTest {

    @Test
    fun `normalizar quita mayúsculas, tildes y espacios sobrantes`() {
        assertEquals("media racion", normalizar("  Media   Ración "))
        assertEquals("tapa", normalizar("TAPA"))
    }

    @Test
    fun `normalizar conserva la ñ`() {
        assertEquals("caña", normalizar("Caña"))
        assertNotEquals(normalizar("Caña"), normalizar("Cana"))
    }

    @Test
    fun `el nombre no puede estar en blanco ni pasar de 30 letras`() {
        assertEquals(listOf("falta el nombre"), erroresNombreFormato(" ", emptyList()).map { it.texto })
        assertEquals(listOf("como mucho 30 letras"), erroresNombreFormato("x".repeat(31), emptyList()).map { it.texto })
        assertTrue(erroresNombreFormato("x".repeat(30), emptyList()).isEmpty())
    }

    @Test
    fun `no se repite entre los activos aunque cambien tildes o mayúsculas`() {
        val e = erroresNombreFormato("media racion", listOf("Tapa", "Media Ración"))
        assertEquals(listOf("nombre"), e.map { it.campo })
        assertEquals("ya hay un formato con ese nombre", e.single().texto)
    }

    @Test
    fun `la familia tampoco se repite entre las activas`() {
        assertEquals("ya hay una familia con ese nombre", erroresFamilia(" carnes ", listOf("Carnes")).single().texto)
        assertTrue(erroresFamilia("Pescados", listOf("Carnes")).isEmpty())
        assertEquals("falta el nombre", erroresFamilia("  ").single().texto)
    }
}
```

- [ ] **Step 2: Ejecuta y comprueba que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.NombreFormatoTest"`
Expected: FAIL de compilación (`Unresolved reference: normalizar`).

- [ ] **Step 3: Crea `domain/carta/NombreFormato.kt`**

```kotlin
package es.laterraza.tpv.domain.carta

import java.text.Normalizer
import java.util.Locale

/**
 * Nombre de formato maestro (Tapa, Media Ración, Plato…). Los formatos de los
 * platos lo referencian por [id]; las líneas emitidas guardan copia del nombre.
 * Nunca se borra: se da de baja.
 */
data class NombreFormato(val id: String, val nombre: String, val orden: Int, val activo: Boolean = true)

const val NOMBRE_FORMATO_MAXIMO = 30

/**
 * Clave para comparar nombres: minúsculas, sin tildes y con los espacios
 * reducidos. La ñ se conserva: «Caña» y «Cana» son nombres distintos.
 */
fun normalizar(texto: String): String {
    val sinTildes = Normalizer.normalize(texto.lowercase(Locale.ROOT).replace('ñ', '\u0001'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace('\u0001', 'ñ')
    return sinTildes.replace(Regex("\\s+"), " ").trim()
}

fun erroresNombreFormato(nombre: String, otrosActivos: List<String>): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", "falta el nombre"))
    nombre.trim().length > NOMBRE_FORMATO_MAXIMO -> listOf(ErrorCampo("nombre", "como mucho $NOMBRE_FORMATO_MAXIMO letras"))
    otrosActivos.any { normalizar(it) == normalizar(nombre) } -> listOf(ErrorCampo("nombre", "ya hay un formato con ese nombre"))
    else -> emptyList()
}
```

En `domain/carta/EdicionCarta.kt` sustituye `erroresFamilia`:

```kotlin
fun erroresFamilia(nombre: String, otrasActivas: List<String> = emptyList()): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", "falta el nombre"))
    otrasActivas.any { normalizar(it) == normalizar(nombre) } -> listOf(ErrorCampo("nombre", "ya hay una familia con ese nombre"))
    else -> emptyList()
}
```

- [ ] **Step 4: Ejecuta `NombreFormatoTest`** — Expected: PASS.

- [ ] **Step 5: Prueba del borrador con maestros**

En `test/.../domain/Ejemplos.kt` añade al objeto (con el import de `NombreFormato`):

```kotlin
val NOMBRES_FORMATO = listOf(
    NombreFormato("fn-tapa", "Tapa", 1),
    NombreFormato("fn-media-racion", "Media Ración", 2),
    NombreFormato("fn-plato", "Plato", 3),
    NombreFormato("fn-cana", "Caña", 4),
    NombreFormato("fn-racion", "Ración", 5),
    NombreFormato("fn-unidad", "Unidad", 6),
)
```

y pon `nombreId` en los formatos de ejemplo: `fmt-cana` → `nombreId = "fn-cana"`, `fmt-ensalada` («Unidad») → `"fn-unidad"`, `fmt-secreto-plato` → `"fn-plato"`, `fmt-secreto-racion` → `"fn-racion"` (como argumento con nombre al final de cada `Formato(...)`).

Reescribe `test/.../domain/carta/EdicionCartaTest.kt` para usar ids de maestro. Cambios concretos:

```kotlin
    private val maestros = es.laterraza.tpv.domain.Ejemplos.NOMBRES_FORMATO
```

- Cada `BorradorFormato(null, "Plato", …)` pasa a `BorradorFormato(null, "fn-plato", …)`; «Ración» → `"fn-racion"`; un nombre vacío `""` se queda `""`.
- Cada `.aProducto(ids, X, familias, puestos, pases)` pasa a `.aProducto(ids, X, familias, puestos, pases, maestros)`.
- Las aserciones sobre `p.formatos.map { it.nombre }` siguen esperando `listOf("Plato", "Ración")` (el nombre se copia del maestro) y se añade `assertEquals(listOf("fn-plato", "fn-racion"), p.formatos.map { it.nombreId })`.
- `erroresFamilia("  ")` sigue igual (el segundo parámetro tiene valor por defecto).

Añade estas pruebas al final de la clase:

```kotlin
    @Test
    fun `un formato sin maestro válido pide elegir un nombre`() {
        val baja = maestros.map { if (it.id == "fn-tapa") it.copy(activo = false) else it }
        val r = borrador(BorradorFormato(null, "", "3"), BorradorFormato(null, "fn-tapa", "3"), BorradorFormato(null, "fn-nada", "3"))
            .aProducto(ids, 1, familias, puestos, pases, baja)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("formato.0.nombre", "formato.1.nombre", "formato.2.nombre"), errores.map { it.campo })
        assertTrue(errores.all { it.texto == "elige un nombre de formato" })
    }

    @Test
    fun `un maestro repetido en el mismo plato se rechaza`() {
        val r = borrador(BorradorFormato(null, "fn-tapa", "3"), BorradorFormato(null, "fn-tapa", "4"))
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        val e = (r as ResultadoBorrador.NoValido).errores.single()
        assertEquals("formato.1.nombre", e.campo)
        assertEquals("este formato ya está en el plato", e.texto)
    }

    @Test
    fun `coste mayor que el precio es un aviso, no un error`() {
        val b = borrador(BorradorFormato(null, "fn-tapa", "3", "4"))
        val r = b.aProducto(ids, 1, familias, puestos, pases, maestros)
        assertTrue(r is ResultadoBorrador.Valido)
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), (r as ResultadoBorrador.Valido).avisos)
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), b.avisos())
    }

    @Test
    fun `desde un producto el borrador lleva el id del maestro`() {
        val b = BorradorPlato.desde(es.laterraza.tpv.domain.Ejemplos.SECRETO)
        assertEquals(listOf("fn-plato", "fn-racion"), b.formatos.map { it.nombreId })
    }
```

(Si en `Ejemplos` el plato no se llama `SECRETO`, usa el nombre con el que se declara el producto que tiene `fmt-secreto-plato`.)

- [ ] **Step 6: Ejecuta y comprueba que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.EdicionCartaTest"`
Expected: FAIL de compilación (`nombreId`, `maestros`, `AVISO_COSTE`).

- [ ] **Step 7: Implementa en el dominio**

`Formato`: añade como último parámetro

```kotlin
    /** Id del [NombreFormato] maestro; vacío solo en datos que aún no se han resuelto (fichero JSON). */
    val nombreId: String = "",
```

En `domain/carta/EdicionCarta.kt`:

```kotlin
data class BorradorFormato(val id: String?, val nombreId: String, val precio: String, val coste: String = "")
```

`desde(p)`:

```kotlin
p.formatos.sortedBy { it.orden }.map { BorradorFormato(it.id, it.nombreId, euros(it.precio), it.coste?.let(::euros).orEmpty()) }
```

```kotlin
sealed interface ResultadoBorrador {
    data class Valido(val producto: Producto, val avisos: List<ErrorCampo> = emptyList()) : ResultadoBorrador
    data class NoValido(val errores: List<ErrorCampo>) : ResultadoBorrador
}

const val AVISO_COSTE = "El coste supera el precio de venta"

/** Avisos que no impiden guardar: hoy, solo un coste por encima del precio. */
fun BorradorPlato.avisos(): List<ErrorCampo> = formatos.mapIndexedNotNull { i, f ->
    val precio = precioEnEuros(f.precio.trim())
    val coste = f.coste.trim().takeIf { it.isNotEmpty() }?.let { precioEnEuros(it) }
    if (precio != null && coste != null && coste.value > precio.value) ErrorCampo("formato.$i.coste", AVISO_COSTE) else null
}
```

En `aProducto`, añade el parámetro `maestros: List<NombreFormato>` al final y, dentro de `mapIndexedNotNull`, antes de construir el `Formato`:

```kotlin
        val maestro = maestros.firstOrNull { it.id == f.nombreId && it.activo }
        if (maestro == null) {
            errores += ErrorCampo("formato.$i.nombre", "elige un nombre de formato")
        } else if (formatos.take(i).any { it.nombreId == f.nombreId }) {
            errores += ErrorCampo("formato.$i.nombre", "este formato ya está en el plato")
        }
        if (precio == null || maestro == null) null
        else Formato(f.id ?: nuevoId(), productoId, maestro.nombre, precio, coste, orden = i + 1, nombreId = maestro.id)
```

(sustituye el `if (precio == null) null else Formato(..., f.nombre.trim(), ...)` existente). En la rama válida devuelve `ResultadoBorrador.Valido(p, avisos())`.

En `erroresProducto` quita la regla `formato.$i.nombre` «un formato no tiene nombre»: ahora la cubre el maestro. `Producto.resumen()` no cambia (usa `nombre`).

- [ ] **Step 8: Ajusta los llamadores para que compile**

`application/Puertos.kt`:

```kotlin
data class CartaGestion(
    val familias: List<FamiliaGestion>,
    val platos: List<PlatoGestion>,
    val puestos: List<Puesto>,
    val pases: List<Pase>,
    val nombresFormato: List<NombreFormato> = emptyList(),
)
```

`application/gestion/EdicionCarta.kt`, en `GuardarPlato`: pasa `carta.nombresFormato` como último argumento de `aProducto`. En `GuardarFamilia`:

```kotlin
            val otras = carta.familias.filter { it.activa && it.familia.id != id }.map { it.familia.nombre }
            val errores = erroresFamilia(nombre, otras)
```

(lee `val carta = gestion.carta()` antes si aún no se lee).

`test/.../application/Fakes.kt`, en `FakeGestionCarta`: el `CartaGestion` inicial lleva `nombresFormato = Ejemplos.NOMBRES_FORMATO`.

`test/.../application/gestion/EdicionCartaCasosTest.kt`: `BorradorFormato(null, "Plato", "9")` → `BorradorFormato(null, "fn-plato", "9")`; `BorradorFormato(otro.formatos.first().id, "Robado", "5")` → `BorradorFormato(otro.formatos.first().id, "fn-tapa", "5")`.

`ui/core/gestion/CartaGestionViewModel.kt` (CRLF), en `editar(null)`:

```kotlin
            val maestro = carta.nombresFormato.filter { it.activo }.let { activos ->
                activos.firstOrNull { normalizar(it.nombre) == "plato" } ?: activos.minByOrNull { it.orden }
            }
            ...
                10, listOf(BorradorFormato(null, maestro?.id.orEmpty(), "")), emptySet(),
```

`ui/core/gestion/CartaGestionPantalla.kt` (CRLF): a `Elegir` añade `modifier: Modifier = Modifier` como penúltimo parámetro (antes de `alElegir`) y aplícalo al `ExposedDropdownMenuBox`. En `FichaPlato` sustituye el `Campo("Nombre", f.nombre, …)` del formato por:

```kotlin
                    Elegir(
                        "Formato",
                        carta.nombresFormato.filter { it.activo || it.id == f.nombreId }
                            .sortedBy { it.orden }
                            .map { it.id to if (it.activo) it.nombre else "${it.nombre} (de baja)" },
                        f.nombreId,
                        error("formato.$i.nombre"),
                        Modifier.weight(1f),
                    ) { id -> vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { it[i] = f.copy(nombreId = id) })) }
```

y el «Añadir formato» pasa a:

```kotlin
                val usados = b.formatos.map { it.nombreId }.toSet()
                val libre = carta.nombresFormato.filter { it.activo && it.id !in usados }.minByOrNull { it.orden }
                vm.cambiarBorrador(b.copy(formatos = b.formatos + BorradorFormato(null, libre?.id.orEmpty(), "")))
```

`data/repo/RoomGestionCartaRepository.kt`: nada todavía (el parámetro tiene valor por defecto). Hasta la tarea 5 la tablet no puede guardar platos: es esperado.

- [ ] **Step 9: Ejecuta toda la batería**

Run: el comando de Global Constraints.
Expected: `BUILD SUCCESSFUL`, sin `FAILED`. Si `CartaGestionViewModelTest` crea un plato con «Plato», cambia a `"fn-plato"`.

- [ ] **Step 10: Commit**

```bash
git add -A app/src
git commit -m "Carta: nombres de formato maestros en el dominio y en la ficha del plato

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Reglas puras de vínculos y error `EnUso`

**Files:**
- Create: `domain/carta/Vinculos.kt`
- Modify: el fichero que declara `sealed class ErrorCuenta` (`grep -rn "sealed class ErrorCuenta" app/src/main`)
- Test: `test/.../domain/carta/VinculosTest.kt` (nuevo)

**Interfaces:**
- Consumes: `Producto`, `Familia`, `NombreFormato` (tarea 1), `Cuenta.lineasVivas`, `LineaCuenta.productoId/formatoId/cantidad`.
- Produces:
  - `class ErrorCuenta.EnUso(val que: String, val vinculos: List<String>, val queHacer: String, val accion: String = "dar de baja")` con `val titulo: String`
  - `data class Bloqueo(val vinculos: List<String>, val queHacer: String)`
  - `fun bloqueoBajaPlato(platoId: String, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo?`
  - `fun bloqueoQuitarFormatos(quitados: Map<String, String>, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo?`
  - `fun bloqueoBajaFamilia(platosActivos: List<Producto>): Bloqueo?`
  - `fun bloqueoBajaNombreFormato(id: String, platosActivos: List<Producto>): Bloqueo?`
  - `fun bloqueoFamiliaDestino(familia: Familia, activa: Boolean): Bloqueo?`
  - `fun bloqueoRecuperarPlato(p: Producto, familia: Familia?, familiaActiva: Boolean, maestros: List<NombreFormato>): Bloqueo?`
  - `fun Bloqueo.enUso(que: String, accion: String = "dar de baja") = ErrorCuenta.EnUso(que, vinculos, queHacer, accion)`

- [ ] **Step 1: Prueba**

Crea `test/.../domain/carta/VinculosTest.kt`. Usa los helpers de `Ejemplos` (`mesaI1()`, `barra(nombre)`, `linea(...)`, `SECRETO`, `CANA`, `NOMBRES_FORMATO`); firmas comprobadas: `mesaI1(): Cuenta` (mesa «I1»), `barra(nombre = "Paco"): Cuenta`, `linea(producto, formato = producto.formatos.first(), cantidad = 1, nota = null, id = …): LineaCuenta`; `SECRETO.nombre` es «Secreto ibérico» (familia `fam-carnes`) y `CANA.nombre` «Caña». `NOMBRES_FORMATO` lo añade la tarea 1.

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VinculosTest {

    private val donde: (Cuenta) -> String = { if (it.mesaId != null) "la mesa I1" else "la barra «Paco»" }

    private fun conLineas(c: Cuenta, vararg productos: Pair<Producto, Formato>) =
        c.copy(lineas = productos.mapIndexed { i, (p, f) -> Ejemplos.linea("l-${c.id}-$i", p, f) })

    @Test
    fun `un plato en una cuenta abierta no se da de baja`() {
        val s = Ejemplos.SECRETO
        val mesa = conLineas(Ejemplos.mesaI1(), s to s.formatos[0], s to s.formatos[1])
        val b = bloqueoBajaPlato(s.id, listOf(mesa), donde)!!
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (2 líneas)"), b.vinculos)
        assertEquals("Cóbrala o anula esas líneas antes.", b.queHacer)
    }

    @Test
    fun `con dos cuentas el consejo va en plural`() {
        val s = Ejemplos.SECRETO
        val b = bloqueoBajaPlato(s.id, listOf(conLineas(Ejemplos.mesaI1(), s to s.formatos[0]), conLineas(Ejemplos.barra("Paco"), s to s.formatos[0])), donde)!!
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)", "está en la cuenta abierta de la barra «Paco» (1 línea)"), b.vinculos)
        assertEquals("Cóbralas o anula esas líneas antes.", b.queHacer)
    }

    @Test
    fun `sin líneas vivas no hay bloqueo`() {
        assertNull(bloqueoBajaPlato(Ejemplos.SECRETO.id, listOf(Ejemplos.mesaI1()), donde))
    }

    @Test
    fun `quitar un formato con líneas abiertas se bloquea`() {
        val s = Ejemplos.SECRETO
        val f = s.formatos[0]
        val b = bloqueoQuitarFormatos(mapOf(f.id to f.nombre), listOf(conLineas(Ejemplos.mesaI1(), s to f)), donde)!!
        assertEquals(listOf("el formato «${f.nombre}» está en la cuenta abierta de la mesa I1 (1 línea)"), b.vinculos)
        assertEquals("guardar", b.enUso(s.nombre, "guardar").accion)
    }

    @Test
    fun `una familia con platos activos no se da de baja`() {
        assertEquals(listOf("tiene 1 plato activo: Secreto ibérico"), bloqueoBajaFamilia(listOf(Ejemplos.SECRETO))!!.vinculos)
        assertEquals("Da de baja ese plato antes.", bloqueoBajaFamilia(listOf(Ejemplos.SECRETO))!!.queHacer)
        val dos = bloqueoBajaFamilia(listOf(Ejemplos.SECRETO, Ejemplos.CANA))!!
        assertEquals(listOf("tiene 2 platos activos: Secreto, Caña"), dos.vinculos)
        assertEquals("Da de baja esos platos antes.", dos.queHacer)
        assertNull(bloqueoBajaFamilia(emptyList()))
    }

    @Test
    fun `un maestro usado por un plato activo no se da de baja`() {
        val b = bloqueoBajaNombreFormato("fn-plato", listOf(Ejemplos.SECRETO, Ejemplos.CANA))!!
        assertEquals(listOf("lo usa 1 plato activo: Secreto ibérico"), b.vinculos)
        assertEquals("Quítalo de esos platos o elige otro formato antes.", b.queHacer)
        assertNull(bloqueoBajaNombreFormato("fn-tapa", listOf(Ejemplos.SECRETO)))
    }

    @Test
    fun `no se guarda un plato en una familia de baja`() {
        val f = Familia("fam-x", "Postres", 1)
        assertEquals(listOf("la familia «Postres» está de baja"), bloqueoFamiliaDestino(f, activa = false)!!.vinculos)
        assertNull(bloqueoFamiliaDestino(f, activa = true))
    }

    @Test
    fun `recuperar un plato exige familia y maestros activos`() {
        val s = Ejemplos.SECRETO
        val maestros = Ejemplos.NOMBRES_FORMATO.map { if (it.id == "fn-racion") it.copy(activo = false) else it }
        val b = bloqueoRecuperarPlato(s, Familia(s.familiaId, "Carnes", 1), familiaActiva = false, maestros)!!
        assertEquals(listOf("su familia «Carnes» está de baja", "el formato «Ración» está de baja"), b.vinculos)
        assertEquals("Recupera antes la familia o el formato.", b.queHacer)
        val e = b.enUso("Secreto", "recuperar")
        assertEquals("No se puede recuperar «Secreto»", e.titulo)
        assertEquals("No se puede recuperar «Secreto»: su familia «Carnes» está de baja; el formato «Ración» está de baja. Recupera antes la familia o el formato.", e.message)
        assertNull(bloqueoRecuperarPlato(s, Familia(s.familiaId, "Carnes", 1), true, Ejemplos.NOMBRES_FORMATO))
    }

    @Test
    fun `EnUso es un ErrorCuenta`() {
        val e: ErrorCuenta = ErrorCuenta.EnUso("Tapa", listOf("x"), "y")
        assertEquals("No se puede dar de baja «Tapa»: x. y", e.message)
    }
}
```

- [ ] **Step 2: Ejecuta y comprueba que falla** — `--tests "es.laterraza.tpv.domain.carta.VinculosTest"`; Expected: FAIL de compilación.

- [ ] **Step 3: Implementa**

En `ErrorCuenta` añade:

```kotlin
    /** Algo activo depende de lo que se quiere dar de baja (o de lo que falta para recuperar). */
    class EnUso(
        val que: String,
        val vinculos: List<String>,
        val queHacer: String,
        val accion: String = "dar de baja",
    ) : ErrorCuenta("No se puede $accion «$que»: ${vinculos.joinToString("; ")}. $queHacer") {
        val titulo: String get() = "No se puede $accion «$que»"
    }
```

Crea `domain/carta/Vinculos.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta

/**
 * Por qué no se puede dar de baja (o recuperar) algo: lo que cuelga de ello y
 * qué hacer antes. Reglas puras; los casos de uso las aplican en la transacción.
 * Un elemento activo nunca puede colgar de otro de baja.
 */
data class Bloqueo(val vinculos: List<String>, val queHacer: String)

fun Bloqueo.enUso(que: String, accion: String = "dar de baja") = ErrorCuenta.EnUso(que, vinculos, queHacer, accion)

private fun lineas(n: Int) = if (n == 1) "1 línea" else "$n líneas"

private fun consejoCobrar(cuentas: Int) =
    if (cuentas == 1) "Cóbrala o anula esas líneas antes." else "Cóbralas o anula esas líneas antes."

/** [abiertas]: cuentas ABIERTA o PRECUENTA. [donde]: «la mesa I1», «la barra «Paco»». */
fun bloqueoBajaPlato(platoId: String, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo? {
    val afectadas = abiertas.mapNotNull { c ->
        c.lineasVivas.count { it.productoId == platoId }.takeIf { it > 0 }?.let { c to it }
    }
    if (afectadas.isEmpty()) return null
    return Bloqueo(afectadas.map { (c, n) -> "está en la cuenta abierta de ${donde(c)} (${lineas(n)})" }, consejoCobrar(afectadas.size))
}

/** [quitados]: id → nombre de los formatos que el plato deja de tener al guardar. */
fun bloqueoQuitarFormatos(quitados: Map<String, String>, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo? {
    val vinculos = mutableListOf<String>()
    val cuentas = mutableSetOf<String>()
    quitados.forEach { (id, nombre) ->
        abiertas.forEach { c ->
            val n = c.lineasVivas.count { it.formatoId == id }
            if (n > 0) {
                vinculos += "el formato «$nombre» está en la cuenta abierta de ${donde(c)} (${lineas(n)})"
                cuentas += c.id
            }
        }
    }
    return if (vinculos.isEmpty()) null else Bloqueo(vinculos, consejoCobrar(cuentas.size))
}

fun bloqueoBajaFamilia(platosActivos: List<Producto>): Bloqueo? {
    if (platosActivos.isEmpty()) return null
    val nombres = platosActivos.joinToString(", ") { it.nombre }
    return if (platosActivos.size == 1) Bloqueo(listOf("tiene 1 plato activo: $nombres"), "Da de baja ese plato antes.")
    else Bloqueo(listOf("tiene ${platosActivos.size} platos activos: $nombres"), "Da de baja esos platos antes.")
}

/** [platosActivos]: los platos activos de la carta; se miran sus formatos activos. */
fun bloqueoBajaNombreFormato(id: String, platosActivos: List<Producto>): Bloqueo? {
    val usan = platosActivos.filter { p -> p.formatos.any { it.nombreId == id } }
    if (usan.isEmpty()) return null
    val nombres = usan.joinToString(", ") { it.nombre }
    val vinculo = if (usan.size == 1) "lo usa 1 plato activo: $nombres" else "lo usan ${usan.size} platos activos: $nombres"
    return Bloqueo(listOf(vinculo), "Quítalo de esos platos o elige otro formato antes.")
}

fun bloqueoFamiliaDestino(familia: Familia, activa: Boolean): Bloqueo? =
    if (activa) null else Bloqueo(listOf("la familia «${familia.nombre}» está de baja"), "Recupera la familia o elige otra.")

fun bloqueoRecuperarPlato(p: Producto, familia: Familia?, familiaActiva: Boolean, maestros: List<NombreFormato>): Bloqueo? {
    val vinculos = mutableListOf<String>()
    if (familia != null && !familiaActiva) vinculos += "su familia «${familia.nombre}» está de baja"
    p.formatos.forEach { f ->
        val m = maestros.firstOrNull { it.id == f.nombreId }
        if (m != null && !m.activo) vinculos += "el formato «${m.nombre}» está de baja"
    }
    return if (vinculos.isEmpty()) null else Bloqueo(vinculos, "Recupera antes la familia o el formato.")
}
```

- [ ] **Step 4: Ejecuta `VinculosTest`** — Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Carta: reglas de vínculos para las bajas y error EnUso

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Instantáneas de familia y maestro en las líneas (dominio y aplicación)

**Files:**
- Modify: `domain/cuenta/LineaCuenta.kt`, `domain/venta/Venta.kt`
- Modify: `application/Puertos.kt` (`CatalogRepository.familia`)
- Modify: `application/cuenta/Pedir.kt` (`AnadirLinea`)
- Modify: `data/repo/RoomCatalogRepository.kt` (busca el fichero con `grep -rln "class RoomCatalogRepository" app/src/main`)
- Modify: `data/repo/Mapeos.kt` (solo `Formato` de momento: `ProductFormatEntity.aDominio()` aún no tiene la columna; se completa en la tarea 4)
- Test: `test/.../application/Fakes.kt`, `test/.../application/PedirTest.kt`, `test/.../domain/venta/*` (si hay prueba de `Venta.deCuenta`; si no, `test/.../domain/venta/VentaInstantaneasTest.kt` nuevo)

**Interfaces:**
- Consumes: `Formato.nombreId` (tarea 1).
- Produces:
  - `LineaCuenta(..., val familiaId: String? = null, val nombreFamilia: String? = null, val nombreFormatoId: String? = null)` (al final)
  - `LineaCuenta.nueva(id, producto, formato, cantidad, nota, ts, actor, familia: Familia? = null)`
  - `LineaVenta(..., val familiaId: String? = null, val nombreFamilia: String? = null, val nombreFormatoId: String? = null)` (al final)
  - `CatalogRepository.familia(id: String): Familia?`

- [ ] **Step 1: Prueba**

En `test/.../application/PedirTest.kt` añade (con `private val e = Escenario()`, como el resto del fichero):

```kotlin
    @Test
    fun `la línea nueva guarda la familia y el maestro del formato`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val s = Ejemplos.SECRETO
        val despues = e.anadir(c.id, c.version, s.id, s.formatos[0].id)
        val l = despues.lineas.single()
        assertEquals(s.familiaId, l.familiaId)
        assertEquals(s.familiaId, l.nombreFamilia) // el FakeCatalogo nombra la familia con su id
        assertEquals("fn-plato", l.nombreFormatoId)
    }
```


Crea `test/.../domain/venta/VentaInstantaneasTest.kt` si no existe una prueba de `deCuenta` a la que añadirlo:

```kotlin
package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Test

// Pago: import desde el paquete donde lo importa VentaTest.
class VentaInstantaneasTest {
    @Test
    fun `la venta copia familia y maestro de cada línea`() {
        val s = Ejemplos.SECRETO
        val l = Ejemplos.linea("l1", s, s.formatos[0]).copy(familiaId = "fam-carnes", nombreFamilia = "Carnes", nombreFormatoId = "fn-plato")
        val cuenta = Ejemplos.mesaI1().copy(lineas = listOf(l))
        val v = Venta.deCuenta(cuenta, "v", "T", 1, Ejemplos.T0, Ejemplos.ACTOR, Pago.efectivo(l.importe, l.importe), Ejemplos.ids())
        val lv = v.lineas.single()
        assertEquals(Triple("fam-carnes", "Carnes", "fn-plato"), Triple(lv.familiaId, lv.nombreFamilia, lv.nombreFormatoId))
    }
}
```

La llamada copia la de `VentaTest` («el pago tiene que cuadrar con el total»); si `Ejemplos.linea` tiene otra firma, usa la que usa `VentaTest`.

- [ ] **Step 2: Ejecuta y comprueba que falla** — `--tests "es.laterraza.tpv.application.PedirTest"`; Expected: FAIL de compilación (`familiaId`).

- [ ] **Step 3: Implementa**

`LineaCuenta`: añade al final del constructor

```kotlin
    /** Familia y maestro del formato en el momento de pedir; null en líneas anteriores a la versión 3. */
    val familiaId: String? = null,
    val nombreFamilia: String? = null,
    val nombreFormatoId: String? = null,
```

y en `nueva` el parámetro `familia: Familia? = null` al final, con

```kotlin
            familiaId = producto.familiaId,
            nombreFamilia = familia?.nombre,
            nombreFormatoId = formato.nombreId.ifEmpty { null },
```

`LineaVenta`: los mismos tres campos al final con `= null`; en `deCuenta` añade `familiaId = l.familiaId, nombreFamilia = l.nombreFamilia, nombreFormatoId = l.nombreFormatoId`.

`CatalogRepository`: `suspend fun familia(id: String): Familia?`. En `RoomCatalogRepository`: `override suspend fun familia(id: String) = dao.familyAny(id)?.aDominio()` (con el nombre real del campo DAO del repositorio). En `FakeCatalogo`: `override suspend fun familia(id: String) = carta.value.familias.firstOrNull { it.id == id }`.

`AnadirLinea`: antes de `editor.editar` añade `val familia = catalogo.familia(producto.familiaId)` y pásala: `LineaCuenta.nueva(ids.nuevo(), producto, formato, cantidad, nota, ts, actor, familia)`.

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`. Room todavía no guarda los campos nuevos (se pierden al releer): lo cierra la tarea 4.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Cuentas y ventas: las líneas guardan familia y maestro del formato

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Esquema Room 3 y migración 2→3

**Files:**
- Modify: `data/db/CartaEntities.kt` (`FormatNameEntity`, `ProductFormatEntity.formatNameId`)
- Modify: `data/db/CuentaEntities.kt` (`OrderLineEntity`), `data/db/SaleLineEntity.kt`
- Modify: `data/db/PosDatabase.kt` (versión 3, entidad, migración, comentario)
- Modify: `data/db/Migraciones.kt` (`MIGRACION_2_3`)
- Modify: el fichero de `GestionDao` (`grep -rln "interface GestionDao" app/src/main`)
- Modify: `data/repo/Mapeos.kt`
- Modify: `data/seed/DatosDeReferencia.kt`
- Create (generado): `app/schemas/es.laterraza.tpv.data.db.PosDatabase/3.json`
- Test: `test/.../data/MigracionTest.kt`

**Interfaces:**
- Consumes: `normalizar` (tarea 1), campos de líneas (tarea 3).
- Produces:
  - `FormatNameEntity(id: String, name: String, sortOrder: Int, isActive: Boolean = true)` en la tabla `format_names`
  - `ProductFormatEntity(..., formatNameId: String = "")`
  - `OrderLineEntity(..., familyId: String? = null, familyNameSnapshot: String? = null, formatNameId: String? = null)`; ídem `SaleLineEntity`
  - `GestionDao.observeFormatNames()`, `formatNames()`, `upsertFormatName(row)`, `insertFormatNamesIgnore(rows)`, `setFormatNameActive(id, active)`, `renameFormatsOf(id, name)`
  - `FormatNameEntity.aDominio(): NombreFormato`, `NombreFormato.aEntidad(): FormatNameEntity`
  - `val MIGRACION_2_3: Migration`
  - `DatosDeReferencia.NOMBRES_FORMATO_FIJOS: List<FormatNameEntity>`

- [ ] **Step 1: Prueba de la migración**

En `MigracionTest` añade `import es.laterraza.tpv.data.db.MIGRACION_2_3` y:

```kotlin
    @Test
    fun `de la 2 a la 3 crea los maestros a partir de los nombres reales`() {
        ayudante.createDatabase(nombre, 2).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders, is_kitchen) VALUES ('puesto-cocina', 'Cocina', 1, 1)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 1, 1)",
            )
            execSQL(
                "INSERT INTO product_formats (id, product_id, name, price_cents, cost_cents, sort_order, is_active) VALUES " +
                    "('f1', 'secreto', 'Ración', 1800, NULL, 1, 1), ('f2', 'secreto', 'tapa', 400, NULL, 2, 1), ('f3', 'secreto', 'Caña', 150, NULL, 3, 1)",
            )
            execSQL("INSERT INTO dining_areas (id, name, has_tables, sort_order, is_active) VALUES ('zona-int', 'Interior', 1, 1, 1)")
            execSQL(
                "INSERT INTO orders (id, kind, area_id, status, version, opened_ts, opened_by_employee_id, opened_by_device_id) VALUES " +
                    "('abierta', 'BARRA', 'zona-int', 'ABIERTA', 1, 0, 'e', 'd'), ('cobrada', 'BARRA', 'zona-int', 'COBRADA', 1, 0, 'e', 'd')",
            )
            for (cuenta in listOf("abierta", "cobrada")) {
                execSQL(
                    "INSERT INTO order_lines (id, order_id, product_id, format_id, name_snapshot, format_name_snapshot, qty, " +
                        "unit_price_cents, vat_rate, course_id, station_id, is_invitation, status, created_ts, created_by_employee_id, created_by_device_id) " +
                        "VALUES ('l-$cuenta', '$cuenta', 'secreto', 'f2', 'Secreto', 'tapa', 1, 400, 10, 'pase-principales', 'puesto-cocina', 0, 'PENDIENTE', 0, 'e', 'd')",
                )
            }
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 3, true, MIGRACION_2_3)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }

        assertEquals(listOf("Tapa", "Media Ración", "Plato", "Caña", "Ración"), texto("SELECT name FROM format_names ORDER BY sort_order"))
        assertEquals(listOf("fn-tapa"), texto("SELECT format_name_id FROM product_formats WHERE id = 'f2'"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM product_formats WHERE format_name_id = ''"))
        assertEquals(
            listOf("Caña"),
            texto("SELECT n.name FROM product_formats f JOIN format_names n ON n.id = f.format_name_id WHERE f.id = 'f3'"),
        )
        assertEquals(listOf("fam-carnes|Carnes|fn-tapa"), texto("SELECT family_id || '|' || family_name_snapshot || '|' || format_name_id FROM order_lines WHERE id = 'l-abierta'"))
        assertEquals(listOf("NULL"), texto("SELECT family_id FROM order_lines WHERE id = 'l-cobrada'"))
        db.close()
    }
```

Si alguna columna NOT NULL de `orders`, `order_lines` o `dining_areas` no está en los INSERT (compara con `app/schemas/.../2.json`), añádela con un valor cualquiera.

- [ ] **Step 2: Ejecuta y comprueba que falla** — `--tests "es.laterraza.tpv.data.MigracionTest"`; Expected: FAIL de compilación (`MIGRACION_2_3`).

- [ ] **Step 3: Entidades**

`CartaEntities.kt`:

```kotlin
/** Nombre de formato maestro (Tapa, Media Ración, Plato…). Nunca se borra: `is_active = 0`. */
@Entity(tableName = "format_names")
data class FormatNameEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)
```

En `ProductFormatEntity`, al final:

```kotlin
    /** Id del maestro en `format_names`; `name` es copia, sincronizada al guardar el plato o renombrar el maestro. */
    @ColumnInfo(name = "format_name_id", defaultValue = "''") val formatNameId: String = "",
```

En `OrderLineEntity`, al final:

```kotlin
    @ColumnInfo(name = "family_id") val familyId: String? = null,
    @ColumnInfo(name = "family_name_snapshot") val familyNameSnapshot: String? = null,
    @ColumnInfo(name = "format_name_id") val formatNameId: String? = null,
```

En `SaleLineEntity`, al final (con el estilo de ese fichero, una anotación por línea):

```kotlin
    /** Familia y maestro del formato al vender; null en ventas anteriores a la versión 3. */
    @ColumnInfo(name = "family_id")
    val familyId: String? = null,

    @ColumnInfo(name = "family_name_snapshot")
    val familyNameSnapshot: String? = null,

    @ColumnInfo(name = "format_name_id")
    val formatNameId: String? = null,
```

- [ ] **Step 4: DAO, base y mapeos**

`GestionDao`:

```kotlin
    @Query("SELECT * FROM format_names ORDER BY sort_order")
    fun observeFormatNames(): Flow<List<FormatNameEntity>>

    @Query("SELECT * FROM format_names ORDER BY sort_order")
    suspend fun formatNames(): List<FormatNameEntity>

    @Upsert
    suspend fun upsertFormatName(row: FormatNameEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFormatNamesIgnore(rows: List<FormatNameEntity>)

    @Query("UPDATE format_names SET is_active = :active WHERE id = :id")
    suspend fun setFormatNameActive(id: String, active: Boolean)

    /** Mantiene la copia `name` de los formatos al renombrar el maestro. */
    @Query("UPDATE product_formats SET name = :name WHERE format_name_id = :id")
    suspend fun renameFormatsOf(id: String, name: String)
```

`PosDatabase`: añade `FormatNameEntity::class` a `entities`, `version = 3`, actualiza el comentario de versión a «Versión 3: nombres de formato maestros y familia y maestro en las líneas (ver `MIGRACION_2_3`).» y registra `.addMigrations(MIGRACION_1_2, MIGRACION_2_3)`.

`Mapeos.kt`:

```kotlin
internal fun ProductFormatEntity.aDominio() =
    Formato(id, productId, name, Cents(priceCents), costCents?.let(::Cents), sortOrder, nombreId = formatNameId)

internal fun FormatNameEntity.aDominio() = NombreFormato(id, name, sortOrder, isActive)
internal fun NombreFormato.aEntidad() = FormatNameEntity(id, nombre, orden, activo)
```

En `LineaCuenta.aEntidad` añade `familyId = familiaId, familyNameSnapshot = nombreFamilia, formatNameId = nombreFormatoId`; en `OrderLineEntity.aDominio` `familiaId = familyId, nombreFamilia = familyNameSnapshot, nombreFormatoId = formatNameId`; lo mismo en `LineaVenta.aEntidad` y `SaleLineEntity.aDominio`.

`RoomGestionCartaRepository.guardarPlato`: en el `ProductFormatEntity(...)` añade `formatNameId = f.nombreId`.

- [ ] **Step 5: Migración**

En `Migraciones.kt` (imports: `android.database.Cursor` no hace falta; `es.laterraza.tpv.domain.carta.normalizar`, `java.util.UUID`):

```kotlin
/**
 * 2 → 3: nombres de formato maestros. Crea `format_names` con los tres fijos
 * (Tapa, Media Ración, Plato) y, en orden alfabético, un maestro por cada otro
 * nombre que ya use la carta (comparando con `normalizar`, que entiende tildes:
 * `lower()` de SQLite no las entiende). Cada formato apunta a su maestro; ninguno
 * queda vacío. Las líneas ganan familia y maestro: se rellenan solo las de cuentas
 * ABIERTA o PRECUENTA; las cobradas y las ventas son histórico y quedan a NULL.
 */
val MIGRACION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `format_names` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`sort_order` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("ALTER TABLE `product_formats` ADD COLUMN `format_name_id` TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "INSERT OR IGNORE INTO `format_names` VALUES " +
                "('fn-tapa', 'Tapa', 1, 1), ('fn-media-racion', 'Media Ración', 2, 1), ('fn-plato', 'Plato', 3, 1)",
        )

        val maestros = mutableMapOf("tapa" to "fn-tapa", "media racion" to "fn-media-racion", "plato" to "fn-plato")
        val formatos = mutableListOf<Pair<String, String>>() // id del formato → nombre
        db.query("SELECT `id`, `name` FROM `product_formats`").use { c ->
            while (c.moveToNext()) formatos += c.getString(0) to c.getString(1)
        }
        val nuevos = formatos.map { it.second.trim() }
            .filter { normalizar(it) !in maestros }
            .groupBy { normalizar(it) }
            .toSortedMap()
        var orden = 4
        nuevos.forEach { (clave, escritos) ->
            val id = UUID.randomUUID().toString().replace("-", "")
            db.execSQL("INSERT INTO `format_names` VALUES (?, ?, ?, 1)", arrayOf<Any>(id, escritos.min(), orden++))
            maestros[clave] = id
        }
        formatos.forEach { (id, nombre) ->
            db.execSQL("UPDATE `product_formats` SET `format_name_id` = ? WHERE `id` = ?", arrayOf<Any>(maestros.getValue(normalizar(nombre)), id))
        }

        for (tabla in listOf("order_lines", "sale_lines")) {
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `family_id` TEXT")
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `family_name_snapshot` TEXT")
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `format_name_id` TEXT")
        }
        db.execSQL(
            "UPDATE `order_lines` SET " +
                "`family_id` = (SELECT p.`family_id` FROM `products` p WHERE p.`id` = `order_lines`.`product_id`), " +
                "`family_name_snapshot` = (SELECT f.`name` FROM `products` p JOIN `families` f ON f.`id` = p.`family_id` WHERE p.`id` = `order_lines`.`product_id`), " +
                "`format_name_id` = (SELECT pf.`format_name_id` FROM `product_formats` pf WHERE pf.`id` = `order_lines`.`format_id`) " +
                "WHERE `order_id` IN (SELECT `id` FROM `orders` WHERE `status` IN ('ABIERTA', 'PRECUENTA'))",
        )
    }
}
```

Nota para el ejecutor: la especificación dice ids `lower(hex(randomblob(16)))`; aquí se generan en Kotlin con el mismo formato (32 hexadecimales en minúscula) porque la agrupación por nombre se hace con `normalizar`. El nombre que se conserva de un grupo es el menor de los escritos (`min()`).

- [ ] **Step 6: Datos de referencia**

En `DatosDeReferencia`:

```kotlin
    /** Maestros fijos; el resto los crea la semilla o el encargado. */
    val NOMBRES_FORMATO_FIJOS = listOf(
        FormatNameEntity("fn-tapa", "Tapa", 1),
        FormatNameEntity("fn-media-racion", "Media Ración", 2),
        FormatNameEntity("fn-plato", "Plato", 3),
    )
```

y en `cargar(db)`, tras `insertSettingsIgnore(AJUSTES)`: `db.gestion().insertFormatNamesIgnore(NOMBRES_FORMATO_FIJOS)`.

- [ ] **Step 7: Compila, genera `3.json` y ejecuta la batería completa**

Run: el comando de Global Constraints.
Expected: `BUILD SUCCESSFUL`; existe `app/schemas/es.laterraza.tpv.data.db.PosDatabase/3.json`; `MigracionTest` en verde (la validación compara con `3.json`). Si falla la validación de `format_names` o de `format_name_id`, copia el `createSql` de `3.json` en la migración tal cual.

Comprueba también: `grep -rnE "@Delete\b|@Query\(\s*\"\s*DELETE|OnConflictStrategy.REPLACE" app/src/main/java/es/laterraza/tpv/data/db | grep -v OutboxDao` → sin resultados.

- [ ] **Step 8: Commit**

```bash
git add -A app/src app/schemas
git commit -m "Base de datos 3: maestros de formato y familia y maestro en las líneas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Repositorios: maestros en la carta de gestión y cuentas abiertas

**Files:**
- Modify: `application/Puertos.kt` (`GestionCartaRepository`, `OrderRepository`)
- Modify: `data/repo/RoomGestionCartaRepository.kt`
- Modify: `data/repo/RoomOrderRepository.kt` (`grep -rln "class RoomOrderRepository" app/src/main`) y su `OrderDao`
- Modify: `test/.../application/Fakes.kt` (`FakeGestionCarta`, `FakeCuentas`)
- Test: `test/.../data/RepositoriosGestionTest.kt` (existe; añade pruebas)

**Interfaces:**
- Produces:
  - `GestionCartaRepository.nombresFormato(): List<NombreFormato>`
  - `GestionCartaRepository.guardarNombreFormato(n: NombreFormato)` (upsert y sincroniza `product_formats.name`)
  - `GestionCartaRepository.activarNombreFormato(id: String, activo: Boolean)`
  - `OrderRepository.abiertas(): List<Cuenta>` (ABIERTA y PRECUENTA, con líneas)
  - `CartaGestion.nombresFormato` relleno desde Room

- [ ] **Step 1: Prueba**

En `test/.../data/BaseDePrueba.kt` (`cargarFixture`), enlaza el formato «Plato» del fixture con su maestro:

```kotlin
            ProductFormatEntity("fmt-secreto-plato", "prod-secreto", "Plato", 900, null, sortOrder = 1, formatNameId = "fn-plato"),
```

En `RepositoriosGestionTest` (su `@Before` ya llama a `cargarFixture(db)` y `DatosDeReferencia.cargar(db)`, que da los maestros fijos):

```kotlin
    @Test
    fun `renombrar un maestro cambia la copia en los formatos`() = runBlocking<Unit> {
        val repo = RoomGestionCartaRepository(db)
        val plato = repo.carta().nombresFormato.first { it.id == "fn-plato" }
        repo.guardarNombreFormato(plato.copy(nombre = "Ración grande"))
        val carta = repo.carta()
        assertEquals("Ración grande", carta.nombresFormato.first { it.id == "fn-plato" }.nombre)
        assertTrue(carta.platos.flatMap { it.producto.formatos }.filter { it.nombreId == "fn-plato" }.all { it.nombre == "Ración grande" })
    }

    @Test
    fun `dar de baja un maestro lo deja en la lista`() = runBlocking<Unit> {
        val repo = RoomGestionCartaRepository(db)
        repo.activarNombreFormato("fn-tapa", false)
        assertFalse(repo.nombresFormato().first { it.id == "fn-tapa" }.activo)
    }
```

Añade a `RepositoriosGestionTest` el import `org.junit.Assert.assertTrue`.

En `RepositoriosRoomTest`, sección `// --- Cuentas ---` (usa el `cuentas = RoomOrderRepository(db, FakeReloj())` del `@Before`):

```kotlin
    @Test
    fun `abiertas devuelve las cuentas sin cerrar con sus líneas`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val conLinea = abierta.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(conLinea, abierta.version)
        val barra = Ejemplos.barra()
        cuentas.insertar(barra)
        val barraConLinea = barra.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(barraConLinea, barra.version)
        val anulada = barraConLinea.anular(Ejemplos.OTRO, "se marchan", Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(anulada, barraConLinea.version)

        val r = cuentas.abiertas()

        assertEquals(listOf(abierta.id), r.map { it.id })
        assertEquals(1, r.single().lineas.size)
    }

    @Test
    fun `renombrar un maestro cambia la Sala pero no un ticket ya emitido`() = runBlocking<Unit> {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.SECRETO))
        val venta = Venta.deCuenta(cuenta, "venta-1", "T", 1, Ejemplos.T0, Ejemplos.ACTOR, Pago.efectivo(cuenta.total(), Cents.of(20)), Ejemplos.ids())
        ventas.registrar(venta)

        RoomGestionCartaRepository(db).guardarNombreFormato(NombreFormato("fn-plato", "Ración grande", 3))

        assertEquals("Plato", ventas.venta("venta-1")!!.lineas.single().nombreFormato)
        val sala = catalogo.observarCarta().first().productos.first { it.id == "prod-secreto" }
        assertEquals("Ración grande", sala.formatos.first { it.id == "fmt-secreto-plato" }.nombre)
    }
```

Imports nuevos en `RepositoriosRoomTest`: `es.laterraza.tpv.data.repo.RoomGestionCartaRepository` y `es.laterraza.tpv.domain.carta.NombreFormato` (`Venta`, `Pago`, `Cents` y `first` ya están).

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL de compilación.

- [ ] **Step 3: Implementa**

Puertos:

```kotlin
interface GestionCartaRepository {
    ...
    suspend fun nombresFormato(): List<NombreFormato>
    /** Crea o cambia el maestro; al renombrar, cambia también la copia en los formatos de los platos. */
    suspend fun guardarNombreFormato(n: NombreFormato)
    suspend fun activarNombreFormato(id: String, activo: Boolean)
}

interface OrderRepository {
    ...
    /** Cuentas ABIERTA o PRECUENTA con sus líneas, leídas una vez (para las reglas de baja). */
    suspend fun abiertas(): List<Cuenta>
}
```

`RoomGestionCartaRepository`: añade `private val gestionDao = db.gestion()`; `observar()` anida un `combine` porque el tipado admite cinco flujos:

```kotlin
    override fun observar(): Flow<CartaGestion> = combine(
        combine(dao.observeAllFamilies(), dao.observeAllProducts(), dao.observeAllFormats(), dao.observeActiveAllergens(), ::Cuatro),
        gestionDao.observeFormatNames(),
        flow { emit(dao.stations() to dao.courses()) },
    ) { (familias, productos, formatos, alergenos), nombres, (puestos, pases) ->
        montar(familias, productos, formatos, alergenos, puestos, pases, nombres)
    }

    private data class Cuatro(
        val familias: List<FamilyEntity>,
        val productos: List<ProductEntity>,
        val formatos: List<ProductFormatEntity>,
        val alergenos: List<ProductAllergenEntity>,
    )
```

`carta()` pasa `gestionDao.formatNames()`; `montar` gana `nombres: List<FormatNameEntity>` y rellena `nombresFormato = nombres.map { it.aDominio() }`. Y:

```kotlin
    override suspend fun nombresFormato() = gestionDao.formatNames().map { it.aDominio() }

    override suspend fun guardarNombreFormato(n: NombreFormato) {
        gestionDao.upsertFormatName(n.aEntidad())
        gestionDao.renameFormatsOf(n.id, n.nombre)
    }

    override suspend fun activarNombreFormato(id: String, activo: Boolean) = gestionDao.setFormatNameActive(id, activo)
```

`OrderDao`:

```kotlin
    @Query("SELECT * FROM orders WHERE status IN ('ABIERTA', 'PRECUENTA') ORDER BY opened_ts")
    suspend fun openOrders(): List<OrderEntity>

    @Query(
        "SELECT order_lines.* FROM order_lines JOIN orders ON orders.id = order_lines.order_id " +
            "WHERE orders.status IN ('ABIERTA', 'PRECUENTA') ORDER BY order_lines.created_ts, order_lines.rowid",
    )
    suspend fun openLines(): List<OrderLineEntity>
```

`RoomOrderRepository` (usa el nombre real de la entidad de cuentas y la `db` del repositorio):

```kotlin
    override suspend fun abiertas(): List<Cuenta> = db.withTransaction {
        val lineas = dao.openLines().groupBy { it.orderId }
        dao.openOrders().map { it.aDominio(lineas[it.id].orEmpty()) }
    }
```

Fakes: `FakeCuentas.abiertas() = cuentas.value.values.filter { it.estado.viva }`; `FakeGestionCarta`:

```kotlin
    override suspend fun nombresFormato() = flujo.value.nombresFormato

    override suspend fun guardarNombreFormato(n: NombreFormato) {
        val c = flujo.value
        flujo.value = c.copy(
            nombresFormato = c.nombresFormato.filter { it.id != n.id } + n,
            platos = c.platos.map { pg ->
                pg.copy(producto = pg.producto.copy(formatos = pg.producto.formatos.map { if (it.nombreId == n.id) it.copy(nombre = n.nombre) else it }))
            },
        )
    }

    override suspend fun activarNombreFormato(id: String, activo: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(nombresFormato = c.nombresFormato.map { if (it.id == id) it.copy(activo = activo) else it })
    }
```

(Ordena `nombresFormato` por `orden` donde se lea, no en el fake.)

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Repositorios: maestros de formato en la carta de gestión y cuentas abiertas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: La semilla resuelve los maestros por nombre

**Files:**
- Create: `data/seed/ResolverNombresFormato.kt`
- Modify: `data/seed/SemillaDesdeFichero.kt`
- Modify: `app/src/debug/java/es/laterraza/tpv/data/seed/SemillaDebug.kt`
- Test: `test/.../data/SemillaDesdeFicheroTest.kt` (existe; añade pruebas)

**Interfaces:**
- Consumes: `GestionDao.formatNames()`, `insertFormatNamesIgnore`, `normalizar`, `DatosDeReferencia.NOMBRES_FORMATO_FIJOS` (ya cargados antes de la semilla por `Inicializador`).
- Produces: `class ResolverNombresFormato(private val existentes: List<FormatNameEntity>)` con `fun id(nombre: String): String` y `val nuevos: List<FormatNameEntity>`.

- [ ] **Step 1: Prueba**

En `SemillaDesdeFicheroTest` añade:

```kotlin
    @Test
    fun `la semilla apunta cada formato a su maestro y crea los que faltan`() = runBlocking<Unit> {
        Inicializador(db, SemillaDesdeFichero(fichero(FicheroCartaTest.EJEMPLO))).asegurarDatos()

        // EJEMPLO trae «Caña», «Tapa», «Plato» y «Ración»: Tapa y Plato son fijos; Caña y Ración, nuevos.
        val formatos = db.catalog().allFormats()
        val maestros = db.gestion().formatNames()
        assertTrue(formatos.none { it.formatNameId.isEmpty() })
        assertEquals(setOf("fn-tapa"), formatos.filter { it.name == "Tapa" }.map { it.formatNameId }.toSet())
        assertEquals(setOf("fn-plato"), formatos.filter { it.name == "Plato" }.map { it.formatNameId }.toSet())
        assertEquals(1, maestros.count { normalizar(it.name) == "tapa" })
        assertEquals(2, maestros.count { it.name in setOf("Caña", "Ración") })
        assertTrue(maestros.filter { it.name in setOf("Caña", "Ración") }.all { it.sortOrder > 3 })
    }

    @Test
    fun `ResolverNombresFormato reutiliza el maestro aunque cambien tildes o mayúsculas`() {
        val r = ResolverNombresFormato(DatosDeReferencia.NOMBRES_FORMATO_FIJOS)
        assertEquals("fn-media-racion", r.id("media racion"))
        val nuevo = r.id("Botella")
        assertEquals(nuevo, r.id(" BOTELLA "))
        assertEquals(listOf("Botella"), r.nuevos.map { it.name })
        assertEquals(listOf(4), r.nuevos.map { it.sortOrder })
    }
```

Imports nuevos en `SemillaDesdeFicheroTest`: `es.laterraza.tpv.data.seed.ResolverNombresFormato`, `es.laterraza.tpv.data.seed.DatosDeReferencia`, `es.laterraza.tpv.domain.carta.normalizar` y `org.junit.Assert.assertTrue`.

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL de compilación.

- [ ] **Step 3: Implementa**

`data/seed/ResolverNombresFormato.kt`:

```kotlin
package es.laterraza.tpv.data.seed

import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.domain.carta.normalizar
import java.util.UUID

/**
 * Da el id del maestro de cada nombre de formato de la semilla: reutiliza el que
 * coincide al normalizar y, si no hay, crea uno al final de la lista. Los creados
 * quedan en [nuevos] para insertarlos antes que los formatos.
 */
class ResolverNombresFormato(existentes: List<FormatNameEntity>) {
    private val porClave = existentes.associateBy { normalizar(it.name) }.toMutableMap()
    private var orden = existentes.maxOfOrNull { it.sortOrder } ?: 0
    private val creados = mutableListOf<FormatNameEntity>()

    val nuevos: List<FormatNameEntity> get() = creados

    fun id(nombre: String): String = porClave.getOrPut(normalizar(nombre)) {
        FormatNameEntity(UUID.randomUUID().toString().replace("-", ""), nombre.trim(), ++orden).also { creados += it }
    }.id
}
```

En `SemillaDesdeFichero`, antes de `insertFormats`:

```kotlin
        val nombres = ResolverNombresFormato(db.gestion().formatNames())
        val filas = carta.productos.flatMap { p ->
            p.formatos.map { ProductFormatEntity(it.id, p.id, it.nombre, it.precio.value, it.coste?.value, sortOrder = it.orden, formatNameId = nombres.id(it.nombre)) }
        }
        db.gestion().insertFormatNamesIgnore(nombres.nuevos)
        c.insertFormats(filas)
```

En `SemillaDebug`, crea `val nombres = ResolverNombresFormato(db.gestion().formatNames())` antes de los productos, pásalo al helper `producto(...)` (o hazlo accesible en su ámbito) para construir `ProductFormatEntity(f.id, id, f.nombre, f.precio, f.coste, sortOrder = i + 1, formatNameId = nombres.id(f.nombre))`, e inserta `db.gestion().insertFormatNamesIgnore(nombres.nuevos)` antes de insertar los formatos (o en la misma transacción antes del primer `insertFormats`).

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL` (incluida la compilación de la variante debug, que construye `SemillaDebug`).

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Semilla: cada formato apunta a su nombre maestro

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Casos de uso de los maestros de formato

**Files:**
- Create: `application/gestion/NombresFormato.kt`
- Modify: `application/Puertos.kt` (`TipoEvento`, `TipoEntidad`)
- Modify: `ui/core/gestion/GestionViewModel.kt` (`CasosGestion`)
- Modify: `test/.../ui/.../CasosDePrueba.kt` (`casosGestion(e, almacen)`; búscalo con `grep -rln "fun casosGestion" app/src/test`)
- Test: `test/.../application/gestion/NombresFormatoCasosTest.kt` (nuevo)

**Interfaces:**
- Consumes: `erroresNombreFormato`, `bloqueoBajaNombreFormato`, `Bloqueo.enUso`, `nuevoEvento` (`application/gestion/Auditar.kt`), `exigirEncargado(sesion, que)`, repositorio de la tarea 5.
- Produces:
  - `TipoEvento.NOMBRE_FORMATO_CREADO = "FORMAT_NAME_CREATED"`, `NOMBRE_FORMATO_CAMBIADO = "FORMAT_NAME_UPDATED"`, `NOMBRE_FORMATO_BAJA = "FORMAT_NAME_DEACTIVATED"`, `NOMBRE_FORMATO_RECUPERADO = "FORMAT_NAME_REACTIVATED"`
  - `TipoEntidad.NOMBRE_FORMATO = "format_name"`
  - `class GuardarNombreFormato` con `suspend operator fun invoke(id: String?, nombre: String): NombreFormato`
  - `class MoverNombreFormato` con `suspend operator fun invoke(id: String, arriba: Boolean)`
  - `class DarDeBajaNombreFormato` / `class RecuperarNombreFormato` con `suspend operator fun invoke(id: String)`
  - `fun platosQueUsan(carta: CartaGestion, id: String): List<Producto>` (platos activos con un formato de ese maestro)
  - `CasosGestion` gana `guardarNombreFormato`, `moverNombreFormato`, `darDeBajaNombreFormato`, `recuperarNombreFormato`.

- [ ] **Step 1: Prueba**

`test/.../application/gestion/NombresFormatoCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NombresFormatoCasosTest {

    private val e = Escenario()
    private val guardar by lazy { GuardarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val mover by lazy { MoverNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val baja by lazy { DarDeBajaNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperar by lazy { RecuperarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `crear un maestro lo pone al final y lo audita`() = runTest {
        val n = guardar(null, "  Copa ")
        assertEquals("Copa", n.nombre)
        assertEquals(7, n.orden)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NOMBRE_FORMATO_CREADO, ev.tipo)
        assertEquals("Copa", ev.datos["despues"])
    }

    @Test
    fun `no se repite un nombre activo`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, "media racion") }
        assertEquals("ya hay un formato con ese nombre", err.errores.single().texto)
    }

    @Test
    fun `renombrar audita antes, después y platos afectados`() = runTest {
        guardar("fn-plato", "Ración grande")
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NOMBRE_FORMATO_CAMBIADO, ev.tipo)
        assertEquals("Plato", ev.datos["antes"])
        assertEquals("Ración grande", ev.datos["despues"])
        assertEquals("Secreto ibérico", ev.datos["platos"])
    }

    @Test
    fun `subir intercambia el orden con el de encima`() = runTest {
        mover("fn-plato", arriba = true)
        val orden = e.gestionCarta.nombresFormato().sortedBy { it.orden }.map { it.id }
        assertEquals(listOf("fn-tapa", "fn-plato", "fn-media-racion"), orden.take(3))
    }

    @Test
    fun `un maestro usado por un plato activo no se da de baja`() = runTest {
        val err = esperaError<ErrorCuenta.EnUso> { baja("fn-plato") }
        assertEquals(listOf("lo usa 1 plato activo: Secreto ibérico"), err.vinculos)
        assertTrue(e.gestionCarta.nombresFormato().first { it.id == "fn-plato" }.activo)
    }

    @Test
    fun `uno sin usar se da de baja y se recupera siempre`() = runTest {
        baja("fn-tapa")
        assertFalse(e.gestionCarta.nombresFormato().first { it.id == "fn-tapa" }.activo)
        assertEquals(TipoEvento.NOMBRE_FORMATO_BAJA, e.auditoria.eventos.last().tipo)
        recuperar("fn-tapa")
        assertTrue(e.gestionCarta.nombresFormato().first { it.id == "fn-tapa" }.activo)
        assertEquals(TipoEvento.NOMBRE_FORMATO_RECUPERADO, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `sin sesión de encargado no se toca`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta> { guardar(null, "Copa") }
    }
}
```

Nombres reales comprobados: `e.auditoria.eventos` (lista de `FakeAuditoria`), `e.sesion.abrir()` / `e.sesion.cerrar()` y `ErrorCuenta.SinPermiso` sin sesión. «Secreto ibérico» (`Ejemplos.SECRETO`) es el único plato de los ejemplos con `fn-plato`.

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL de compilación.

- [ ] **Step 3: Implementa**

`TipoEvento` y `TipoEntidad`: añade las constantes de Interfaces.

`application/gestion/NombresFormato.kt` (copia los imports de `application/gestion/EdicionCarta.kt`):

```kotlin
package es.laterraza.tpv.application.gestion

// imports: AuditLog, CartaGestion, Clock, GestionCartaRepository, IdGenerator, SesionEncargado, TipoEntidad,
// TipoEvento, Transaccion, ErrorCuenta, NombreFormato, Producto, erroresNombreFormato, bloqueoBajaNombreFormato,
// enUso, javax.inject.Inject

/** Platos activos que tienen algún formato con el maestro [id]. */
fun platosQueUsan(carta: CartaGestion, id: String): List<Producto> =
    carta.platos.filter { it.activo && it.producto.formatos.any { f -> f.nombreId == id } }.map { it.producto }

class GuardarNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String): NombreFormato = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val carta = gestion.carta()
        val antes = id?.let { i -> carta.nombresFormato.firstOrNull { it.id == i } ?: throw ErrorCuenta.NoEncontrado("el formato $i") }
        val otros = carta.nombresFormato.filter { it.activo && it.id != id }.map { it.nombre }
        val errores = erroresNombreFormato(nombre, otros)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val n = NombreFormato(
            antes?.id ?: ids.nuevo(),
            nombre.trim(),
            antes?.orden ?: ((carta.nombresFormato.maxOfOrNull { it.orden } ?: 0) + 1),
            antes?.activo ?: true,
        )
        gestion.guardarNombreFormato(n)
        val (tipo, datos) = if (antes == null) {
            TipoEvento.NOMBRE_FORMATO_CREADO to mapOf("despues" to n.nombre)
        } else {
            TipoEvento.NOMBRE_FORMATO_CAMBIADO to mapOf(
                "antes" to antes.nombre,
                "despues" to n.nombre,
                "platos" to platosQueUsan(carta, n.id).joinToString(", ") { it.nombre },
            )
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.NOMBRE_FORMATO, n.id, datos))
        n
    }
}

/** Intercambia el orden con el vecino de arriba o de abajo; en el borde no hace nada. */
class MoverNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, arriba: Boolean) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val lista = gestion.nombresFormato().sortedBy { it.orden }
        val i = lista.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        val j = if (arriba) i - 1 else i + 1
        if (j !in lista.indices) return@ejecutar
        val a = lista[i]
        val b = lista[j]
        gestion.guardarNombreFormato(a.copy(orden = b.orden))
        gestion.guardarNombreFormato(b.copy(orden = a.orden))
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_CAMBIADO, TipoEntidad.NOMBRE_FORMATO, a.id,
                mapOf("antes" to "orden=${a.orden}", "despues" to "orden=${b.orden}", "nombre" to a.nombre),
            ),
        )
    }
}

class DarDeBajaNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val carta = gestion.carta()
        val n = carta.nombresFormato.firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        if (!n.activo) return@ejecutar
        bloqueoBajaNombreFormato(id, platosQueUsan(carta, id))?.let { throw it.enUso(n.nombre) }
        gestion.activarNombreFormato(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_BAJA, TipoEntidad.NOMBRE_FORMATO, id, mapOf("nombre" to n.nombre)))
    }
}

/** Recuperar un maestro nunca se rechaza. */
class RecuperarNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val n = gestion.nombresFormato().firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        if (n.activo) return@ejecutar
        gestion.activarNombreFormato(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_RECUPERADO, TipoEntidad.NOMBRE_FORMATO, id, mapOf("nombre" to n.nombre)))
    }
}
```

Nota: un maestro de baja sigue contando para la unicidad solo si está activo (la especificación dice «único entre los activos»); al recuperar uno cuyo nombre ya usa otro activo se permite igualmente (recuperar nunca se rechaza).

`CasosGestion`: añade `val guardarNombreFormato: GuardarNombreFormato, val moverNombreFormato: MoverNombreFormato, val darDeBajaNombreFormato: DarDeBajaNombreFormato, val recuperarNombreFormato: RecuperarNombreFormato` tras `recuperarFamilia`. En `casosGestion(e, almacen)` de las pruebas, constrúyelos con `(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)` en la misma posición.

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Gestión: casos de uso de los nombres de formato maestros

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Vínculos en los casos de platos y familias

**Files:**
- Modify: `application/gestion/EdicionCarta.kt`
- Modify: `ui/core/gestion/GestionViewModel.kt` (si `CasosGestion` necesita algo más; normalmente no)
- Modify: los constructores de `GuardarPlato`, `DarDeBajaPlato` en `casosGestion(...)` de pruebas y en cualquier `EdicionCartaCasosTest` que los construya
- Test: `test/.../application/gestion/EdicionCartaCasosTest.kt`

**Interfaces:**
- Consumes: `OrderRepository.abiertas()`, `CatalogRepository.mesa(id)`, todas las funciones de `Vinculos.kt`, `BorradorPlato.avisos()`.
- Produces:
  - `GuardarPlato @Inject constructor(tx, gestion, sesion, auditoria, reloj, ids, cuentas: OrderRepository, catalogo: CatalogRepository)`
  - `DarDeBajaPlato @Inject constructor(tx, gestion, sesion, auditoria, reloj, ids, cuentas: OrderRepository, catalogo: CatalogRepository)`
  - `suspend fun dondeEstan(abiertas: List<Cuenta>, catalogo: CatalogRepository): (Cuenta) -> String` (internal)
  - `GuardarPlato` registra `"aviso"` en los datos de auditoría cuando hay avisos.

- [ ] **Step 1: Prueba**

En `EdicionCartaCasosTest` cambia la construcción a `GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo)` y `DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo)` (los campos `cuentas` y `catalogo` del `Escenario` existen), declara `private val recuperarFamilia = RecuperarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)` junto a los demás y añade:

```kotlin
    @Test
    fun `no se da de baja un plato con líneas en una mesa abierta`() = runTest {
        e.sesion.abrir()
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        val err = esperaError<ErrorCuenta.EnUso> { baja(Ejemplos.SECRETO.id) }
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)"), err.vinculos)
        assertEquals("Cóbrala o anula esas líneas antes.", err.queHacer)
    }

    @Test
    fun `no se quita un formato que está en una cuenta abierta`() = runTest {
        e.sesion.abrir()
        val s = Ejemplos.SECRETO
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, s.id, s.formatos[1].id)
        val b = BorradorPlato.desde(s).let { it.copy(formatos = it.formatos.take(1)) }
        val err = esperaError<ErrorCuenta.EnUso> { guardar(b) }
        assertEquals("guardar", err.accion)
    }

    @Test
    fun `cambiar el precio con la cuenta abierta sí se puede`() = runTest {
        e.sesion.abrir()
        val s = Ejemplos.SECRETO
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, s.id, s.formatos[0].id)
        val b = BorradorPlato.desde(s).let { it.copy(formatos = it.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "10") else f }) }
        guardar(b)
    }

    @Test
    fun `no se da de baja una familia con platos activos`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.EnUso> { bajaFamilia(Ejemplos.SECRETO.familiaId) }
        assertEquals(listOf("tiene 1 plato activo: Secreto ibérico"), err.vinculos)
    }

    @Test
    fun `cobrada la cuenta, el plato ya se da de baja`() = runTest {
        e.sesion.abrir()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, entregado = Cents.of(20))
        baja(Ejemplos.SECRETO.id)
        assertFalse(e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.activo)
    }

    @Test
    fun `no se pasa un plato activo a una familia de baja`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.ENSALADA.id)
        bajaFamilia(Ejemplos.ENSALADA.familiaId)
        val b = BorradorPlato.desde(Ejemplos.SECRETO).copy(familiaId = Ejemplos.ENSALADA.familiaId)
        val err = esperaError<ErrorCuenta.EnUso> { guardar(b) }
        assertEquals(listOf("la familia «fam-varios» está de baja"), err.vinculos) // FakeCatalogo nombra la familia con su id
    }

    @Test
    fun `no se crea un plato en una familia de baja`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.SECRETO.id)
        bajaFamilia(Ejemplos.SECRETO.familiaId)
        val nuevo = BorradorPlato(null, "Chuletón", Ejemplos.SECRETO.familiaId, "puesto-cocina", "pase-segundos", 10, listOf(BorradorFormato(null, "fn-plato", "20")), emptySet())
        val err = esperaError<ErrorCuenta.EnUso> { guardar(nuevo) }
        assertEquals("No se puede guardar «Chuletón»", err.titulo)
    }

    @Test
    fun `no se recupera un plato con la familia de baja; la familia sí se recupera`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.SECRETO.id)
        bajaFamilia(Ejemplos.SECRETO.familiaId)
        val err = esperaError<ErrorCuenta.EnUso> { recuperar(Ejemplos.SECRETO.id) }
        assertEquals("recuperar", err.accion)
        recuperarFamilia(Ejemplos.SECRETO.familiaId)
        recuperar(Ejemplos.SECRETO.id)
    }

    @Test
    fun `coste mayor que el precio se guarda con aviso en la auditoría`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(Ejemplos.SECRETO).let { it.copy(formatos = it.formatos.mapIndexed { i, f -> if (i == 0) f.copy(coste = "99") else f }) }
        guardar(b)
        assertEquals("coste>precio formato Plato", e.auditoria.eventos.last().datos["aviso"])
    }
```

(`baja`, `recuperar`, `bajaFamilia` y `guardar` ya están declarados en el fichero. La familia `fam-carnes` de `Ejemplos.SECRETO` solo tiene ese plato en `FakeCatalogo`.)

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL de compilación (constructores) y luego de aserciones.

- [ ] **Step 3: Implementa**

En `application/gestion/EdicionCarta.kt`:

```kotlin
/** «la mesa I1», «la barra «Paco»» o «la barra», para los textos de bloqueo. */
internal suspend fun dondeEstan(abiertas: List<Cuenta>, catalogo: CatalogRepository): (Cuenta) -> String {
    val nombres = abiertas.associate { c ->
        c.id to (c.mesaId?.let { catalogo.mesa(it)?.nombre }?.let { "la mesa $it" }
            ?: c.nombre?.let { "la barra «$it»" }
            ?: "la barra")
    }
    return { c -> nombres.getValue(c.id) }
}
```

`GuardarPlato` (nuevos parámetros `cuentas: OrderRepository, catalogo: CatalogRepository`): tras calcular `p` válido y antes de `gestion.guardarPlato(p)`:

```kotlin
            val familia = carta.familias.firstOrNull { it.familia.id == p.familiaId }
            val cambiaDeFamilia = antes == null || antes.producto.familiaId != p.familiaId
            val platoActivo = antes?.activo ?: true
            if (familia != null && cambiaDeFamilia && platoActivo) {
                bloqueoFamiliaDestino(familia.familia, familia.activa)?.let { throw it.enUso(p.nombre, "guardar") }
            }
            val quitados = antes?.producto?.formatos.orEmpty().filter { f -> p.formatos.none { it.id == f.id } }.associate { it.id to it.nombre }
            if (quitados.isNotEmpty()) {
                val abiertas = cuentas.abiertas()
                bloqueoQuitarFormatos(quitados, abiertas, dondeEstan(abiertas, catalogo))?.let { throw it.enUso(p.nombre, "guardar") }
            }
```

(`antes` aquí es el `PlatoGestion` del plato existente; adapta si el código actual guarda solo el `Producto`.) El resultado `Valido` trae `avisos`; añade a los datos de auditoría:

```kotlin
            val avisos = (r as ResultadoBorrador.Valido).avisos
            val datosConAviso = if (avisos.isEmpty()) datos else datos + ("aviso" to avisos.joinToString("; ") { a ->
                val i = a.campo.split('.')[1].toInt()
                "coste>precio formato ${p.formatos[i].nombre}"
            })
```

y registra `datosConAviso`.

`DarDeBajaPlato` (nuevos parámetros `cuentas`, `catalogo`): ya no delega en `activarPlato` para la baja sin antes comprobar:

```kotlin
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val plato = gestion.carta().platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el plato $id")
        if (plato.activo) {
            val abiertas = cuentas.abiertas()
            bloqueoBajaPlato(id, abiertas, dondeEstan(abiertas, catalogo))?.let { throw it.enUso(plato.producto.nombre) }
        }
        activarPlatoDentro(gestion, sesion, auditoria, reloj, ids, id, false)
    }
```

Para no abrir una transacción dentro de otra, separa la función privada actual `activarPlato(tx, …)` en `activarPlatoDentro(gestion, sesion, auditoria, reloj, ids, id, activo)` (el cuerpo sin `tx.ejecutar` ni `exigirEncargado`) y deja `RecuperarPlato` así:

```kotlin
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val plato = carta.platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el plato $id")
        if (!plato.activo) {
            val fam = carta.familias.firstOrNull { it.familia.id == plato.producto.familiaId }
            bloqueoRecuperarPlato(plato.producto, fam?.familia, fam?.activa ?: true, carta.nombresFormato)
                ?.let { throw it.enUso(plato.producto.nombre, "recuperar") }
        }
        activarPlatoDentro(gestion, sesion, auditoria, reloj, ids, id, true)
    }
```

`DarDeBajaFamilia`: dentro de la transacción, antes de desactivar:

```kotlin
        val carta = gestion.carta()
        val fam = carta.familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
        if (fam.activa) {
            val activos = carta.platos.filter { it.activo && it.producto.familiaId == id }.map { it.producto }
            bloqueoBajaFamilia(activos)?.let { throw it.enUso(fam.familia.nombre) }
        }
```

con la misma separación `activarFamiliaDentro(...)`. `RecuperarFamilia` no comprueba nada.

Actualiza `casosGestion(e, almacen)` con los nuevos argumentos de `GuardarPlato` y `DarDeBajaPlato`. Hilt los resuelve solo (`OrderRepository` y `CatalogRepository` ya están en el grafo).

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Gestión: las bajas comprueban vínculos y el coste alto queda como aviso

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: ViewModel: diálogos, avisos breves y descarte de cambios

**Files:**
- Modify: `ui/core/Comun.kt` (`VistaModeloBase.avisar`)
- Modify: `ui/core/gestion/CartaGestionViewModel.kt` (CRLF)
- Modify: `ui/core/gestion/CalendarioViewModel.kt` (CRLF)
- Test: `test/.../ui/core/gestion/CartaGestionViewModelTest.kt`, `CalendarioViewModelTest.kt` (si existe; si no, añade la prueba de calendario al primero)

**Interfaces:**
- Consumes: casos de las tareas 7 y 8, `ErrorCuenta.EnUso`, `casos.calendario.calendario()`.
- Produces (los usa la tarea 10):

```kotlin
enum class TipoBaja { PLATO, FAMILIA, FORMATO }

sealed interface DialogoCarta {
    data class ConfirmarBaja(val tipo: TipoBaja, val id: String, val nombre: String, val detalle: String?) : DialogoCarta
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoCarta
    data class Descartar(val nombre: String) : DialogoCarta
    data class ConfirmarRenombre(val id: String, val antes: String, val despues: String, val platos: Int) : DialogoCarta
}

/** Ficha de nombre de familia o de maestro de formato. */
data class EdicionNombre(val tipo: TipoBaja, val id: String?, val original: String, val texto: String)

data class VistaCartaGestion(
    ..., // campos actuales
    val original: BorradorPlato? = null,
    val avisos: List<ErrorCampo> = emptyList(),
    val dialogo: DialogoCarta? = null,
    val edicionNombre: EdicionNombre? = null,
    val verFormatos: Boolean = false,
)
```

  Funciones públicas: `pedirBaja(tipo: TipoBaja, id: String)`, `confirmarBaja()`, `cerrarDialogo()`, `pedirCerrarFicha()`, `descartar()`, `abrirFormatos()`, `cerrarFormatos()`, `editarNombre(tipo: TipoBaja, id: String?)`, `cambiarNombre(texto: String)`, `guardarNombre()`, `confirmarRenombre()`, `moverFormato(id: String, arriba: Boolean)`, `recuperarFormato(id: String)`; `recuperar(id)` y `recuperarFamilia(id)` muestran `NoSePuede` si llega `EnUso`.
  `CalendarioViewModel`: `VistaCalendario.original: Franja?`, `pedirCerrarFicha()`, `descartarFicha()`, `VistaCalendario.descartar: Boolean`.

- [ ] **Step 1: Prueba**

En `CartaGestionViewModelTest` (con `ReglaMain`, `vm by lazy { CartaGestionViewModel(casosGestion(e)) }` y la sesión abierta) añade:

```kotlin
    @Test
    fun `pedir la baja de un plato abre la confirmación con las franjas`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        advanceUntilIdle()
        val d = vm.estado.value.dialogo as DialogoCarta.ConfirmarBaja
        assertEquals("Secreto ibérico", d.nombre)
        assertTrue(d.detalle!!.startsWith("Se ofrece ahora en "))
    }

    @Test
    fun `confirmar la baja bloqueada abre No se puede`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id); advanceUntilIdle()
        vm.confirmarBaja(); advanceUntilIdle()
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «Secreto ibérico»", d.titulo)
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)"), d.vinculos)
    }

    @Test
    fun `la baja confirmada avisa en breve`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id); advanceUntilIdle()
        vm.confirmarBaja(); advanceUntilIdle()
        assertNull(vm.estado.value.dialogo)
        assertEquals("Plato dado de baja", vm.mensaje.value)
    }

    @Test
    fun `cerrar la ficha sin cambios no pregunta; con cambios pide descartar`() = runTest {
        vm.editar(Ejemplos.SECRETO.id); advanceUntilIdle()
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.borrador)
        vm.editar(Ejemplos.SECRETO.id); advanceUntilIdle()
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = "Secreto ibérico"))
        vm.pedirCerrarFicha()
        assertEquals(DialogoCarta.Descartar("Secreto ibérico"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.borrador)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `renombrar un maestro en uso pide confirmación`() = runTest {
        vm.editarNombre(TipoBaja.FORMATO, "fn-plato"); advanceUntilIdle()
        vm.cambiarNombre("Ración grande")
        vm.guardarNombre(); advanceUntilIdle()
        assertEquals(DialogoCarta.ConfirmarRenombre("fn-plato", "Plato", "Ración grande", 1), vm.estado.value.dialogo)
        vm.confirmarRenombre(); advanceUntilIdle()
        assertEquals("Ración grande", vm.estado.value.carta!!.nombresFormato.first { it.id == "fn-plato" }.nombre)
        assertEquals("Formato guardado", vm.mensaje.value)
    }

    @Test
    fun `guardar con coste alto avisa pero guarda`() = runTest {
        vm.editar(Ejemplos.SECRETO.id); advanceUntilIdle()
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(coste = "99") else f }))
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), vm.estado.value.avisos)
        vm.guardar(); advanceUntilIdle()
        assertNull(vm.estado.value.borrador)
        assertEquals("Plato guardado", vm.mensaje.value)
    }
```

Usa `kotlinx.coroutines.test.advanceUntilIdle` si el fichero ya lo usa; si las pruebas existentes no esperan (porque `ReglaMain` usa un despachador inmediato), quita esas llamadas. Para el calendario:

```kotlin
    @Test
    fun `la ficha de franja pide descartar solo si hay cambios`() = runTest {
        val cal = CalendarioViewModel(casosGestion(e))
        cal.nueva()
        cal.pedirCerrarFicha()
        assertNull(cal.estado.value.ficha)
        cal.nueva()
        cal.cambiarFicha(cal.estado.value.ficha!!.copy(nombre = "Tardes"))
        cal.pedirCerrarFicha()
        assertTrue(cal.estado.value.descartar)
        cal.descartarFicha()
        assertNull(cal.estado.value.ficha)
    }
```

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL de compilación.

- [ ] **Step 3: Implementa**

`Comun.kt`, en `VistaModeloBase`:

```kotlin
    /** Aviso breve tras una acción que ha ido bien («Plato guardado»). */
    protected fun avisar(texto: String) {
        _mensaje.value = texto
    }
```

`CartaGestionViewModel.kt` (CRLF): añade los tipos de Interfaces y, en `VistaCartaGestion`, los campos nuevos. `avisos` se calcula al cambiar el borrador. Funciones (sustituye `cerrarFicha`, `guardar`, `darDeBaja`, `recuperar`, `guardarFamilia`, `bajaFamilia`, `recuperarFamilia`):

```kotlin
    private fun fijar(cambio: (VistaCartaGestion) -> VistaCartaGestion) { local.value = cambio(local.value) }

    private fun nombreDe(tipo: TipoBaja, id: String): String? {
        val c = estado.value.carta ?: return null
        return when (tipo) {
            TipoBaja.PLATO -> c.platos.firstOrNull { it.producto.id == id }?.producto?.nombre
            TipoBaja.FAMILIA -> c.familias.firstOrNull { it.familia.id == id }?.familia?.nombre
            TipoBaja.FORMATO -> c.nombresFormato.firstOrNull { it.id == id }?.nombre
        }
    }

    private fun noSePuede(e: ErrorCuenta.EnUso) = fijar { it.copy(dialogo = DialogoCarta.NoSePuede(e.titulo, e.vinculos, e.queHacer)) }

    fun pedirBaja(tipo: TipoBaja, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        val detalle = when (tipo) {
            TipoBaja.PLATO -> casos.calendario.calendario().normales
                .filter { id !in it.noDisponibles }
                .map { it.nombre }
                .takeIf { it.isNotEmpty() }
                ?.let { "Se ofrece ahora en " + it.dropLast(1).joinToString(", ").let { a -> if (a.isEmpty()) it.last() else "$a y ${it.last()}" } }
            TipoBaja.FORMATO -> "No lo usa ningún plato activo"
            TipoBaja.FAMILIA -> null
        }
        fijar { it.copy(dialogo = DialogoCarta.ConfirmarBaja(tipo, id, nombre, detalle)) }
    }

    fun confirmarBaja() = lanzar {
        val d = local.value.dialogo as? DialogoCarta.ConfirmarBaja ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        try {
            when (d.tipo) {
                TipoBaja.PLATO -> casos.darDeBajaPlato(d.id)
                TipoBaja.FAMILIA -> casos.darDeBajaFamilia(d.id)
                TipoBaja.FORMATO -> casos.darDeBajaNombreFormato(d.id)
            }
            avisar(when (d.tipo) { TipoBaja.PLATO -> "Plato dado de baja"; TipoBaja.FAMILIA -> "Familia dada de baja"; TipoBaja.FORMATO -> "Formato dado de baja" })
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun cerrarDialogo() = fijar { it.copy(dialogo = null) }

    fun cerrarFicha() = fijar { it.copy(borrador = null, original = null, errores = emptyList(), avisos = emptyList(), dialogo = null) }

    fun pedirCerrarFicha() {
        val v = local.value
        if (v.borrador != null && v.borrador != v.original) fijar { it.copy(dialogo = DialogoCarta.Descartar(v.original?.nombre?.ifBlank { null } ?: "el plato nuevo")) }
        else if (v.edicionNombre != null && v.edicionNombre.texto != v.edicionNombre.original) fijar { it.copy(dialogo = DialogoCarta.Descartar(v.edicionNombre.original.ifBlank { "el nombre nuevo" })) }
        else { cerrarFicha(); fijar { it.copy(edicionNombre = null) } }
    }

    fun descartar() { cerrarFicha(); fijar { it.copy(edicionNombre = null) } }

    fun cambiarBorrador(b: BorradorPlato) = fijar { it.copy(borrador = b, avisos = b.avisos()) }

    fun guardar() = lanzar {
        val b = local.value.borrador ?: return@lanzar
        try {
            casos.guardarPlato(b)
            cerrarFicha()
            avisar("Plato guardado")
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores.map(::paraLaPantalla)) }
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun recuperar(id: String) = lanzar {
        try { casos.recuperarPlato(id); avisar("Plato recuperado") } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }

    fun recuperarFamilia(id: String) = lanzar { casos.recuperarFamilia(id); avisar("Familia recuperada") }
    fun recuperarFormato(id: String) = lanzar { casos.recuperarNombreFormato(id); avisar("Formato recuperado") }
    fun moverFormato(id: String, arriba: Boolean) = lanzar { casos.moverNombreFormato(id, arriba) }
    fun abrirFormatos() = fijar { it.copy(verFormatos = true) }
    fun cerrarFormatos() = fijar { it.copy(verFormatos = false) }

    fun editarNombre(tipo: TipoBaja, id: String?) {
        val actual = id?.let { nombreDe(tipo, it) }.orEmpty()
        fijar { it.copy(edicionNombre = EdicionNombre(tipo, id, actual, actual), errores = emptyList()) }
    }

    fun cambiarNombre(texto: String) = fijar { v -> v.copy(edicionNombre = v.edicionNombre?.copy(texto = texto)) }

    fun guardarNombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        val carta = estado.value.carta
        if (n.tipo == TipoBaja.FORMATO && n.id != null && n.texto.trim() != n.original && carta != null) {
            val usan = carta.platos.count { it.activo && it.producto.formatos.any { f -> f.nombreId == n.id } }
            if (usan > 0) {
                fijar { it.copy(dialogo = DialogoCarta.ConfirmarRenombre(n.id, n.original, n.texto.trim(), usan)) }
                return@lanzar
            }
        }
        escribirNombre(n)
    }

    fun confirmarRenombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        escribirNombre(n)
    }

    private suspend fun escribirNombre(n: EdicionNombre) {
        try {
            when (n.tipo) {
                TipoBaja.FAMILIA -> { casos.guardarFamilia(n.id, n.texto); avisar("Familia guardada") }
                TipoBaja.FORMATO -> { casos.guardarNombreFormato(n.id, n.texto); avisar("Formato guardado") }
                TipoBaja.PLATO -> Unit
            }
            fijar { it.copy(edicionNombre = null, errores = emptyList()) }
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores) }
        }
    }
```

En `editar(...)` guarda también `original = b` y `avisos = b.avisos()`. Quita las funciones viejas `darDeBaja(id)`, `guardarFamilia(id, nombre)` y `bajaFamilia(id)`: la pantalla pasa a `pedirBaja` y `editarNombre` en la tarea 10. Usa `ErrorCampo` de `errores` con campo `"nombre"` para el diálogo de nombre.

`CalendarioViewModel.kt` (CRLF): `VistaCalendario` gana `val original: Franja? = null` y `val descartar: Boolean = false`; `editar` y `nueva` fijan `original` igual que `ficha`; `cerrarFicha` limpia `original` y `descartar`; y:

```kotlin
    fun pedirCerrarFicha() {
        val v = local.value
        if (v.ficha != null && v.ficha != v.original) local.value = v.copy(descartar = true) else cerrarFicha()
    }

    fun seguirEditando() { local.value = local.value.copy(descartar = false) }

    fun descartarFicha() = cerrarFicha()
```

`guardarFicha` llama a `avisar("Franja guardada")` tras guardar.

- [ ] **Step 4: Ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`. La pantalla aún llama a funciones que ya no existen: arregla las llamadas mínimas (`vm.darDeBaja(id)` → `vm.pedirBaja(TipoBaja.PLATO, id)`, `vm.bajaFamilia(id)` → `vm.pedirBaja(TipoBaja.FAMILIA, id)`, `vm.guardarFamilia(...)` → ver tarea 10) para que compile; el resto de la interfaz es la tarea 10.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Gestión: estado de los diálogos de baja, bloqueo, descarte y renombrado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Pantallas: diálogos, maestros de formato y fichas

**Files:**
- Create: `ui/core/gestion/Dialogos.kt` (LF)
- Modify: `ui/core/gestion/CartaGestionPantalla.kt` (CRLF)
- Modify: `ui/core/gestion/CalendarioPantalla.kt` (CRLF)

**Interfaces:**
- Consumes: todo lo que produce la tarea 9.
- Produces: `@Composable fun DialogoCartaVista(d: DialogoCarta, vm: CartaGestionViewModel)`, `@Composable fun DescartarCambios(nombre: String, alSeguir: () -> Unit, alDescartar: () -> Unit)`, `@Composable fun FormatosDialogo(carta: CartaGestion, vm: CartaGestionViewModel)`, `@Composable fun NombreDialogo(n: EdicionNombre, error: String?, vm: CartaGestionViewModel)`.

- [ ] **Step 1: Crea `ui/core/gestion/Dialogos.kt`**

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.NOMBRE_FORMATO_MAXIMO

/** Ningún diálogo de Gestión se cierra tocando fuera: hay que elegir. */
private val SIN_TOQUE_FUERA = DialogProperties(dismissOnClickOutside = false)

@Composable
fun DialogoCartaVista(d: DialogoCarta, vm: CartaGestionViewModel) {
    when (d) {
        is DialogoCarta.ConfirmarBaja -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Dar de baja «${d.nombre}»?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Deja de verse en la Sala y en la carta. Las ventas y tickets anteriores no cambian. Se puede recuperar.")
                    d.detalle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            confirmButton = {
                Button(
                    onClick = vm::confirmarBaja,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Dar de baja") }
            },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        )
        is DialogoCarta.NoSePuede -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text(d.titulo) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.vinculos.forEach { Text("• " + it.replaceFirstChar(Char::uppercase) + ".") }
                    Text(d.queHacer, style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { Button(onClick = vm::cerrarDialogo) { Text("Entendido") } },
        )
        is DialogoCarta.Descartar -> DescartarCambios(d.nombre, alSeguir = vm::cerrarDialogo, alDescartar = vm::descartar)
        is DialogoCarta.ConfirmarRenombre -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Cambiar «${d.antes}» por «${d.despues}»?") },
            text = {
                Text(
                    "Cambiará en ${d.platos} ${if (d.platos == 1) "plato" else "platos"} de la carta y en la Sala. " +
                        "Los tickets ya emitidos no cambian",
                )
            },
            confirmButton = { Button(onClick = vm::confirmarRenombre) { Text("Cambiar") } },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        )
    }
}

@Composable
fun DescartarCambios(nombre: String, alSeguir: () -> Unit, alDescartar: () -> Unit) = AlertDialog(
    onDismissRequest = alSeguir,
    properties = SIN_TOQUE_FUERA,
    title = { Text("¿Descartar los cambios?") },
    text = { Text("Lo que has cambiado en «$nombre» se perderá") },
    confirmButton = { TextButton(onClick = alDescartar) { Text("Descartar") } },
    dismissButton = { Button(onClick = alSeguir) { Text("Seguir editando") } },
)

/** Lista de nombres de formato maestros, con los de baja en gris. */
@Composable
fun FormatosDialogo(carta: CartaGestion, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarFormatos,
    properties = SIN_TOQUE_FUERA,
    title = { Text("Formatos") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val lista = carta.nombresFormato.sortedBy { it.orden }
            lista.forEachIndexed { i, n ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (n.activo) n.nombre else "${n.nombre} (de baja)",
                        Modifier.weight(1f),
                        color = if (n.activo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    )
                    TextButton(onClick = { vm.moverFormato(n.id, arriba = true) }, enabled = i > 0) { Text("↑") }
                    TextButton(onClick = { vm.editarNombre(TipoBaja.FORMATO, n.id) }) { Text("Cambiar nombre") }
                    if (n.activo) TextButton(onClick = { vm.pedirBaja(TipoBaja.FORMATO, n.id) }) { Text("Dar de baja") }
                    else TextButton(onClick = { vm.recuperarFormato(n.id) }) { Text("Recuperar") }
                }
            }
            OutlinedButton(onClick = { vm.editarNombre(TipoBaja.FORMATO, null) }) { Text("+ Nuevo formato") }
        }
    },
    confirmButton = { Button(onClick = vm::cerrarFormatos) { Text("Cerrar") } },
)

/** Ficha de nombre para una familia o un formato maestro. */
@Composable
fun NombreDialogo(n: EdicionNombre, error: String?, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::pedirCerrarFicha,
    properties = SIN_TOQUE_FUERA,
    title = {
        Text(
            when {
                n.tipo == TipoBaja.FAMILIA && n.id == null -> "Nueva familia"
                n.tipo == TipoBaja.FAMILIA -> "Cambiar nombre de la familia"
                n.id == null -> "Nuevo formato"
                else -> "Cambiar nombre del formato"
            },
        )
    },
    text = {
        OutlinedTextField(
            value = n.texto,
            onValueChange = { if (n.tipo != TipoBaja.FORMATO || it.length <= NOMBRE_FORMATO_MAXIMO) vm.cambiarNombre(it) },
            label = { Text("Nombre") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
        )
    },
    confirmButton = { Button(onClick = vm::guardarNombre) { Text("Guardar") } },
    dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
)
```

- [ ] **Step 2: Cambia `CartaGestionPantalla.kt` (CRLF)**

1. Quita `var familiaEditada by remember { … }` y el `AlertDialog` de familia de las líneas 147–162; en su lugar, al final de la pantalla:

```kotlin
    v.edicionNombre?.let { NombreDialogo(it, v.errores.firstOrNull { e -> e.campo == "nombre" }?.texto, vm) }
    if (v.verFormatos) carta?.let { FormatosDialogo(it, vm) }
    v.dialogo?.let { DialogoCartaVista(it, vm) }
```

   Pon `v.dialogo` el último para que quede encima de la ficha y de la lista de formatos.
2. «+ Nueva familia» → `vm.editarNombre(TipoBaja.FAMILIA, null)`; «Cambiar nombre» de la familia → `vm.editarNombre(TipoBaja.FAMILIA, familia.id)`.
3. Bajo «+ Nueva familia» añade `OutlinedButton(onClick = vm::abrirFormatos, modifier = <el mismo que el botón de encima>) { Text("Formatos") }`.
4. «Dar de baja la familia» → `vm.pedirBaja(TipoBaja.FAMILIA, id)`; «Dar de baja» de un plato → `vm.pedirBaja(TipoBaja.PLATO, id)`.
5. «+ Nuevo plato» solo si la familia elegida está activa: `if (carta.familias.firstOrNull { it.familia.id == v.familiaId }?.activa == true) Button(...)`.
6. `FichaPlato`: `AlertDialog(onDismissRequest = vm::pedirCerrarFicha, properties = DialogProperties(dismissOnClickOutside = false), …)` y el botón Cancelar → `vm::pedirCerrarFicha`. Pasa `v.avisos` a la ficha y, bajo el campo Coste de cada formato, si hay aviso para `formato.$i.coste` y no hay error, enséñalo con `MaterialTheme.colorScheme.tertiary`:

```kotlin
                avisos.firstOrNull { it.campo == "formato.$i.coste" }?.takeIf { error("formato.$i.coste") == null }?.let {
                    Text(it.texto, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                }
```

7. Mantén la elección del formato (tarea 1); un maestro de baja aparece como «Tapa (de baja)» y al guardar sale «elige un nombre de formato».

- [ ] **Step 3: Cambia `CalendarioPantalla.kt` (CRLF)**

En `FichaFranja`: `onDismissRequest = vm::pedirCerrarFicha`, `properties = DialogProperties(dismissOnClickOutside = false)`, Cancelar → `vm::pedirCerrarFicha`. Tras la ficha:

```kotlin
    if (v.descartar) DescartarCambios(v.original?.nombre?.ifBlank { null } ?: "la franja nueva", alSeguir = vm::seguirEditando, alDescartar = vm::descartarFicha)
```

- [ ] **Step 4: Compila y ejecuta la batería completa** — Expected: `BUILD SUCCESSFUL`; `file app/src/main/java/es/laterraza/tpv/ui/core/gestion/CartaGestionPantalla.kt` sigue diciendo CRLF.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Gestión › Carta: diálogos de baja, bloqueo y descarte, y lista de formatos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Textos del registro para los maestros

**Files:**
- Modify: `ui/core/gestion/RegistroViewModel.kt`
- Test: la prueba existente de `queEs` (`grep -rln "queEs(" app/src/test`; si no hay, `test/.../ui/core/gestion/RegistroTextosTest.kt` nuevo)

- [ ] **Step 1: Prueba**

```kotlin
    @Test
    fun `los eventos de formatos se leen en español`() {
        assertEquals("Formato nuevo", queEs(TipoEvento.NOMBRE_FORMATO_CREADO))
        assertEquals("Formato cambiado", queEs(TipoEvento.NOMBRE_FORMATO_CAMBIADO))
        assertEquals("Formato dado de baja", queEs(TipoEvento.NOMBRE_FORMATO_BAJA))
        assertEquals("Formato recuperado", queEs(TipoEvento.NOMBRE_FORMATO_RECUPERADO))
    }
```

- [ ] **Step 2: Ejecuta y comprueba que falla** — Expected: FAIL (devuelve el código tal cual).

- [ ] **Step 3: Implementa** — tras `TipoEvento.FAMILIA_RECUPERADA -> "Familia recuperada"`:

```kotlin
    TipoEvento.NOMBRE_FORMATO_CREADO -> "Formato nuevo"
    TipoEvento.NOMBRE_FORMATO_CAMBIADO -> "Formato cambiado"
    TipoEvento.NOMBRE_FORMATO_BAJA -> "Formato dado de baja"
    TipoEvento.NOMBRE_FORMATO_RECUPERADO -> "Formato recuperado"
```

- [ ] **Step 4: Ejecuta** — Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A app/src
git commit -m "Registro: textos de los eventos de formatos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 12: Verificación completa y prueba en la tablet

**Files:** ninguno nuevo (solo correcciones si algo falla).

- [ ] **Step 1: Batería completa y reglas de borrado**

Run: el comando de Global Constraints y
`grep -rnE "@Delete\b|@Query\(\s*\"\s*DELETE|OnConflictStrategy.REPLACE" app/src/main/java/es/laterraza/tpv/data/db | grep -v OutboxDao`
Expected: `BUILD SUCCESSFUL`, sin `FAILED`; el grep sin resultados; `SinBorradosTest` en verde.

- [ ] **Step 2: Instala la versión debug en la tablet sin borrar datos**

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb"
s=$("$ADB" devices | awk 'NR>1 && $2=="device"{print $1}' | grep -v emulator | head -n1)
"$ADB" -s "$s" install -r app/build/outputs/apk/debug/app-debug.apk
```

`install -r` conserva los datos: la migración 2→3 se aplica sobre la carta real. Nunca `uninstall` ni `pm clear`. No escribas en el chat el número de serie.

- [ ] **Step 3: Comprobaciones a mano (con el usuario)**

1. La app arranca (sin «No se ha podido arrancar»).
2. Gestión › Carta › «Formatos»: aparecen Tapa, Media Ración, Plato y, detrás, los demás nombres de la carta real en orden alfabético.
3. Ficha de un plato: el formato se elige en el desplegable; «Añadir formato» propone el primer maestro libre.
4. Dar de baja un plato que está en una cuenta abierta → «No se puede dar de baja «X»» con la mesa.
5. Dar de baja una familia con platos → bloqueo; sin platos activos → «¿Dar de baja…?» y luego «Familia dada de baja».
6. Renombrar «Plato» → «¿Cambiar «Plato» por «…»?»; aceptar y ver el nombre nuevo en la Sala; deshacer el cambio después.
7. Cambiar algo en una ficha y pulsar Cancelar → «¿Descartar los cambios?».
8. Tickets antiguos sin cambios.

- [ ] **Step 4: Informe**

Resume al usuario lo comprobado y lo que no se pudo comprobar. No hagas push ni PR (la rama `feat/gestion-carta` se queda como está).
