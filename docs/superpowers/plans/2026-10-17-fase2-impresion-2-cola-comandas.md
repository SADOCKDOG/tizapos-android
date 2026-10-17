# Fase 2 · Entrega 2 «Cola y comandas» — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que cada envío, marcha y anulación de la cuenta deje un trabajo en `print_jobs` y que una cola en segundo plano lo imprima en la impresora de su puesto (o en la de caja), en serie, con reintentos y espera por avería, marcando `printed_ts` en la comanda.

**Architecture:** El dominio gana la maqueta de la comanda (`maquetaComanda`), el trabajo de impresión (`TrabajoImpresion`) con su política de reintentos y la regla `destino`. `EditorCuenta` inserta los trabajos en la misma transacción que la cuenta y sus comandas. `ColaImpresion` (aplicación, `@Singleton`) observa los pendientes y las impresoras, lanza una corrutina por impresora activa que atiende sus trabajos en orden y la arranca `LaTerrazaApp` cuando los datos están listos. En Gestión, la pantalla de Sala gana el diálogo «Puestos» para elegir la impresora principal y la de respaldo de cada puesto.

**Tech Stack:** Kotlin, Compose M3, Room + SQLCipher, Hilt + KSP, JUnit 4, Robolectric y kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-10-16-fase2-impresion-design.md` (§4.2, §4.4, §5.1, §5.2, §6.2, §6.4, §7.4, §8.1 y §9, entrega 2).

## Global Constraints

- `domain/` y `application/` sin Android, Hilt ni Room: solo `javax.inject.Inject` y `javax.inject.Singleton`. `java.util.concurrent` sí vale.
- En `data/db` están prohibidos `@Delete`, `@Query("DELETE` y `OnConflictStrategy.REPLACE` (lo comprueba `SinBorradosTest`). Se usa `OnConflictStrategy.ABORT`.
- Sin migración: la base sigue en la versión 7; `print_jobs` y `station_tickets.printed_ts` ya existen.
- Textos de la interfaz y del papel en español, con tildes.
- En los tests, PIN «1234» y ningún dato real (ni IP de la impresora del local, ni nombres, ni DNI).
- LF en todos los ficheros: tras escribir, `sed -i 's/\r$//' <fichero>` y comprobar con `file <fichero>` que no dice «CRLF».
- Pie de cada commit: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Ni `adb uninstall` ni `pm clear`; la release `es.laterraza.tpv` no se toca.

**Decisiones de este plan (no están en la spec, se anotan aquí):**

1. `STATION_UPDATED` (`TipoEvento.PUESTO_CAMBIADO`) y `TipoEntidad.PUESTO = "prep_station"` no figuran en §6.6: se añaden para que el cambio de impresoras de un puesto quede en el Registro como el resto de cambios de Gestión.
2. Con avería (sin papel, tapa abierta, error) cada trabajo espera por su cuenta hasta 2 minutos (`LIMITE_AVERIA_MS`) antes de quedar FALLIDO; el desvío al respaldo de la entrega 4 acortará esa espera.
3. La cola marca el trabajo IMPRESO y la comanda `printed_ts` en una sola transacción (`Transaccion`).
4. El respaldo se guarda y se muestra, pero la cola aún no lo usa (entrega 4). Tampoco hay `DLE EOT` periódico cada 30 s (entrega 4).
5. `ImprimirPrueba` sigue directa, sin pasar por la cola.
6. Solo COMANDA y ANULACION se imprimen en esta entrega; un trabajo de otro tipo que aparezca queda FALLIDO con «Aún no se imprime».
7. Menores aparcados de la entrega 1 que entran aquí (T9): el alta solo admite IP de red local (10.x, 172.16–31.x, 192.168.x; en la prueba real se tecleó una IP pública por error) y la ficha no repite «(estado: X)» cuando dice lo mismo que el resultado. Se quedan como estaban: «…» se imprime como «.» (PC858 no lo tiene; las comandas ya parten sin «…») y la prueba sin evento y admitiendo impresoras de baja (decisión 5).

## Entorno

```bash
export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"
R=/c/Users/yo/repo/LA_TERRAZA
M=$R/app/src/main/java/es/laterraza/tpv
T=$R/app/src/test/java/es/laterraza/tpv
cd $R
# Un test:
./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ComandaTest' -q
# Batería completa (antes de empezar: 613 tests en debug y 599 en release):
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q
```

## Mapa de ficheros

| Fichero | Responsabilidad |
|---|---|
| `domain/impresion/Columnas.kt` (modificar) | `partir` y `partirSangrado`: partir texto en líneas sin cortar palabras |
| `domain/impresion/Comanda.kt` (nuevo) | `LineaPapel`, `DatosComanda` y `maquetaComanda` (§6.2) |
| `domain/impresion/Trabajo.kt` (nuevo) | `TipoTrabajo`, `EstadoTrabajo`, `TrabajoImpresion`, reintentos, averías y `destino` (§4.4, §5.2, §6.4) |
| `domain/sala/Sala.kt` (modificar) | `Puesto` gana `impresoraId` y `respaldoId` |
| `data/db/PrintJobDao.kt` (nuevo) | Consultas de `print_jobs`, cabecera y líneas de la comanda, `printed_ts` |
| `data/db/PosDatabase.kt` (modificar) | `printJobs()` |
| `data/repo/RoomPrintJobRepository.kt` (nuevo) | `PrintJobRepository` sobre Room |
| `data/repo/Mapeos.kt` (modificar) | `PrintJobEntity` ⇄ `TrabajoImpresion`; `Puesto` con impresoras |
| `application/impresion/PuertosImpresion.kt` (modificar) | Interfaz `PrintJobRepository` |
| `application/cuenta/EditorCuenta.kt` (modificar) | Inserta un trabajo por comanda en la misma transacción |
| `application/impresion/ColaImpresion.kt` (nuevo) | La cola: una corrutina por impresora, en serie, reintentos y avería |
| `LaTerrazaApp.kt` (modificar) | Arranca la cola cuando los datos están listos |
| `application/impresion/Impresoras.kt` (modificar) | `ElegirImpresorasPuesto`; KDoc de `BajaImpresora` e `ImprimirPrueba`; sangría |
| `domain/impresion/Impresora.kt`, `Estados.kt`, `ui/core/gestion/ImpresorasGestionPantalla.kt` (modificar) | Solo IP de red local en el alta; texto de la última prueba sin repetir |
| `application/Puertos.kt` (modificar) | `cambiarImpresorasPuesto`, `PUESTO_CAMBIADO`, `TipoEntidad.PUESTO` |
| `data/db/CatalogDao.kt`, `data/db/GestionDao.kt`, `data/repo/RoomGestionCartaRepository.kt` (modificar) | Observar los puestos y guardar sus impresoras |
| `di/RepositoryModule.kt` (modificar) | `@Binds` de `PrintJobRepository` |
| `ui/core/gestion/GestionViewModel.kt`, `SalaGestionViewModel.kt`, `SalaGestionPantalla.kt`, `Dialogos.kt`, `RegistroViewModel.kt` (modificar) | Diálogo «Puestos» y texto del Registro |
| `test/.../application/Fakes.kt` (modificar) | `FakeTrabajos`, `FakePrinterPort` con colas, `FakeCodificador.documentos`, `FakeIds(prefijo)`, `FakeGestionCarta.cambiarImpresorasPuesto` |

---

### Task 1: Partir líneas y maqueta de la comanda

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/domain/impresion/Columnas.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Comanda.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/ComandaTest.kt`

**Interfaces:**
- Consumes: `fila(izq, der, ancho)`, `cortar(texto, ancho)` (ya en `Columnas.kt`); `Documento(bloques)`, `Bloque.Texto(texto, estilo)`, `Bloque.Raya`, `Bloque.Salto`, `Bloque.Corte`, `Estilo(negrita, dobleAlto, dobleAncho, centrado)`, `Estilo.NORMAL`; `TipoComanda { COMANDA, MARCHA, ANULACION }` (`domain/cuenta/Estados.kt`).
- Produces:
  - `fun partir(texto: String, ancho: Int): List<String>`
  - `fun partirSangrado(texto: String, ancho: Int, sangria: Int): List<String>`
  - `data class LineaPapel(val pase: String, val ordenPase: Int, val nombre: String, val formato: String, val cantidad: Int, val nota: String? = null, val marchadaTs: Long? = null)`
  - `data class DatosComanda(val tipo: TipoComanda, val puesto: String, val numero: Int, val ts: Long, val mesa: String? = null, val etiqueta: String? = null, val comensales: Int? = null, val camarero: String? = null, val lineas: List<LineaPapel>)`
  - `fun maquetaComanda(d: DatosComanda, columnas: Int, zona: ZoneId): Documento`

- [ ] **Step 1: Write the failing test**

`app/src/test/java/es/laterraza/tpv/domain/impresion/ComandaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.TipoComanda
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ComandaTest {

    private val zona = ZoneId.of("Europe/Madrid")
    private val ts = Instant.parse("2026-10-16T08:30:00Z").toEpochMilli()
    private val grande = Estilo(negrita = true, dobleAlto = true, dobleAncho = true)
    private val alto = Estilo(dobleAlto = true)

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
    private fun estilo(d: Documento, texto: String) = d.bloques.filterIsInstance<Bloque.Texto>().first { it.texto == texto }.estilo

    private fun datos(tipo: TipoComanda = TipoComanda.COMANDA, mesa: String? = "I1", etiqueta: String? = null, lineas: List<LineaPapel>? = null) = DatosComanda(
        tipo = tipo, puesto = "Cocina", numero = 7, ts = ts, mesa = mesa, etiqueta = etiqueta,
        comensales = 4, camarero = "Paco",
        lineas = lineas ?: listOf(
            LineaPapel("Bebidas", 1, "Caña", "Caña", 2, marchadaTs = ts),
            LineaPapel("Bebidas", 1, "Caña", "Caña", 1, marchadaTs = ts),
            LineaPapel("Segundos", 3, "Secreto ibérico", "Ración", 1, nota = "Poco hecho"),
        ),
    )

    @Test
    fun `partir no corta palabras salvo las que no caben`() {
        assertEquals(listOf("Caña"), partir("Caña", 10))
        assertEquals(listOf("Secreto", "ibérico a la", "brasa"), partir("Secreto ibérico a la brasa", 12))
        assertEquals(listOf("Supercal", "ifragilí", "stico"), partir("Supercalifragilístico", 8))
        assertEquals(listOf(""), partir("", 10))
    }

    @Test
    fun `partirSangrado sangra las líneas de continuación`() {
        assertEquals(listOf("Caña"), partirSangrado("Caña", 10, 4))
        assertEquals(listOf("1 x Secreto", "    ibérico", "    a la", "    brasa"), partirSangrado("1 x Secreto ibérico a la brasa", 12, 4))
    }

    @Test
    fun `comanda a 48 columnas`() {
        val d = maquetaComanda(datos(), 48, zona)
        assertEquals(
            listOf(
                "Mesa I1", fila("Cocina", "Nº 7", 48), "10:30", fila("Comensales", "4", 48), fila("Camarero", "Paco", 48),
                "Bebidas", "3 x Caña", "Segundos · EN ESPERA", "1 x Secreto ibérico (Ración)", "  · Poco hecho",
            ),
            textos(d),
        )
        assertEquals(grande, estilo(d, "Mesa I1"))
        assertEquals(grande, estilo(d, "Bebidas"))
        assertEquals(alto, estilo(d, "3 x Caña"))
        assertEquals(Estilo.NORMAL, estilo(d, "  · Poco hecho"))
        assertEquals(listOf(Bloque.Raya, Bloque.Salto, Bloque.Corte), d.bloques.takeLast(3))
        assertEquals(Bloque.Raya, d.bloques[d.bloques.indexOfFirst { it is Bloque.Texto && it.texto == "Bebidas" } - 1])
    }

    @Test
    fun `anulación a 33 columnas parte la cabecera grande`() {
        val t = textos(maquetaComanda(datos(TipoComanda.ANULACION), 33, zona))
        assertEquals(listOf("ANULACIÓN · NO", "PREPARAR"), t.take(2))
        assertTrue("Segundos" in t)
        assertFalse(t.any { "EN ESPERA" in it })
    }

    @Test
    fun `marcha sin en espera`() {
        val t = textos(maquetaComanda(datos(TipoComanda.MARCHA), 48, zona))
        assertEquals("MARCHA", t.first())
        assertTrue("Segundos" in t)
        assertFalse(t.any { "EN ESPERA" in it })
    }

    @Test
    fun `barra con etiqueta`() {
        assertEquals("Barra · Paco", textos(maquetaComanda(datos(mesa = null, etiqueta = "Paco"), 48, zona)).first())
        assertEquals("Barra", textos(maquetaComanda(datos(mesa = null), 48, zona)).first())
    }

    @Test
    fun `una línea larga se parte sin puntos suspensivos`() {
        val largo = LineaPapel("Segundos", 3, "Chuletón de buey madurado 45 días a la brasa", "", 1, marchadaTs = ts)
        val t = textos(maquetaComanda(datos(lineas = listOf(largo)), 32, zona))
        assertTrue("1 x Chuletón de buey madurado 45" in t)
        assertTrue("    días a la brasa" in t)
        assertFalse(t.any { "…" in it })
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ComandaTest' -q`
Expected: FAIL de compilación («Unresolved reference: partir», «maquetaComanda»).

- [ ] **Step 3: Write minimal implementation**

Añadir al final de `domain/impresion/Columnas.kt`:

```kotlin
/** Parte el texto en líneas de [ancho] sin cortar palabras; solo corta la que no cabe entera en una línea. */
fun partir(texto: String, ancho: Int): List<String> {
    require(ancho > 0)
    val lineas = mutableListOf<String>()
    var actual = ""
    for (palabra in texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        var resto = palabra
        while (resto.isNotEmpty()) {
            val hueco = if (actual.isEmpty()) ancho else ancho - actual.length - 1
            when {
                resto.length <= hueco -> {
                    actual = if (actual.isEmpty()) resto else "$actual $resto"
                    resto = ""
                }
                actual.isNotEmpty() -> {
                    lineas += actual
                    actual = ""
                }
                else -> {
                    lineas += resto.take(ancho)
                    resto = resto.drop(ancho)
                }
            }
        }
    }
    if (actual.isNotEmpty() || lineas.isEmpty()) lineas += actual
    return lineas
}

/** Como [partir], pero las líneas de continuación van sangradas [sangria] espacios. */
fun partirSangrado(texto: String, ancho: Int, sangria: Int): List<String> {
    require(ancho > sangria)
    val limpio = texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    val l = partir(limpio, ancho)
    if (l.size == 1) return l
    return listOf(l[0]) + partir(limpio.removePrefix(l[0]).trim(), ancho - sangria).map { " ".repeat(sangria) + it }
}
```

Crear `domain/impresion/Comanda.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.TipoComanda
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Una línea de la comanda tal como sale en el papel. */
data class LineaPapel(
    val pase: String,
    val ordenPase: Int,
    val nombre: String,
    val formato: String,
    val cantidad: Int,
    val nota: String? = null,
    val marchadaTs: Long? = null,
)

/** Lo que hace falta para imprimir una comanda, ya leído de la base. */
data class DatosComanda(
    val tipo: TipoComanda,
    val puesto: String,
    val numero: Int,
    val ts: Long,
    val mesa: String? = null,
    val etiqueta: String? = null,
    val comensales: Int? = null,
    val camarero: String? = null,
    val lineas: List<LineaPapel>,
)

private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true)
private val ALTO = Estilo(dobleAlto = true)
private val HORA = DateTimeFormatter.ofPattern("HH:mm")

/**
 * La comanda de un puesto (§6.2): la mesa y el pase grandes, las líneas a doble alto.
 * Nunca corta un texto: lo parte en varias líneas.
 */
fun maquetaComanda(d: DatosComanda, columnas: Int, zona: ZoneId): Documento {
    val n = columnas
    val bloques = mutableListOf<Bloque>()
    fun grande(texto: String) = partir(texto, n / 2).forEach { bloques += Bloque.Texto(it, GRANDE) }
    fun normal(texto: String) { bloques += Bloque.Texto(texto, Estilo.NORMAL) }

    when (d.tipo) {
        TipoComanda.ANULACION -> grande("ANULACIÓN · NO PREPARAR")
        TipoComanda.MARCHA -> grande("MARCHA")
        TipoComanda.COMANDA -> Unit
    }
    grande(
        when {
            d.mesa != null -> "Mesa ${d.mesa}"
            d.etiqueta != null -> "Barra · ${d.etiqueta}"
            else -> "Barra"
        },
    )
    normal(fila(d.puesto, "Nº ${d.numero}", n))
    normal(HORA.format(Instant.ofEpochMilli(d.ts).atZone(zona)))
    d.comensales?.let { normal(fila("Comensales", it.toString(), n)) }
    d.camarero?.let { normal(fila("Camarero", cortar(it, n - 10), n)) }
    bloques += Bloque.Raya

    for ((pase, lineas) in d.lineas.groupBy { it.ordenPase to it.pase }.entries.sortedBy { it.key.first }) {
        val enEspera = d.tipo == TipoComanda.COMANDA && lineas.any { it.marchadaTs == null || it.marchadaTs > d.ts }
        grande(if (enEspera) "${pase.second} · EN ESPERA" else pase.second)
        for ((clave, grupo) in lineas.groupBy { Triple(it.nombre, it.formato, it.nota) }) {
            val (nombre, formato, nota) = clave
            val cantidad = grupo.sumOf { it.cantidad }
            val texto = "$cantidad x $nombre" + if (formato.isNotEmpty() && formato != nombre) " ($formato)" else ""
            partirSangrado(texto, n, 4).forEach { bloques += Bloque.Texto(it, ALTO) }
            nota?.let { partirSangrado("· $it", n - 2, 2).forEach { l -> normal("  $l") } }
        }
    }
    bloques += Bloque.Raya
    bloques += Bloque.Salto
    bloques += Bloque.Corte
    return Documento(bloques)
}
```

Si el constructor de `Estilo` no tiene valores por defecto para todos sus parámetros, añadirlos (`false`) sin cambiar su orden: los tests construyen `Estilo(dobleAlto = true)`.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ComandaTest' -q`
Expected: PASS (7 tests).

- [ ] **Step 5: Commit**

```bash
sed -i 's/\r$//' $M/domain/impresion/Columnas.kt $M/domain/impresion/Comanda.kt $T/domain/impresion/ComandaTest.kt
file $M/domain/impresion/Comanda.kt $T/domain/impresion/ComandaTest.kt
git add $M/domain/impresion/Columnas.kt $M/domain/impresion/Comanda.kt $T/domain/impresion/ComandaTest.kt
git commit -m "Impresión: maqueta de la comanda que parte las líneas sin cortarlas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: El trabajo de impresión, sus reintentos y su destino

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Trabajo.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/domain/sala/Sala.kt:27` (`Puesto`)
- Modify: `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt:91`
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/TrabajoTest.kt`

**Interfaces:**
- Consumes: `ComandaPuesto(id, cuentaId, puestoId, tipo, ts, empleadoId, lineas)` (`domain/cuenta/ComandaPuesto.kt`); `Impresora(id, nombre, host, puerto = 9100, columnas, tieneCajon, activa = true, creadaTs)`; `Puesto(id, nombre, avisaPedidosBarra, esCocina)`.
- Produces:
  - `enum class TipoTrabajo { COMANDA, ANULACION, PRECUENTA, TICKET, PRUEBA, CAJON }`
  - `enum class EstadoTrabajo { PENDIENTE, IMPRESO, FALLIDO }`
  - `const val SIN_IMPRESORA = "Sin impresora configurada"`
  - `data class TrabajoImpresion(id, tipo, origenId, puestoId: String?, esCopia = false, estado = PENDIENTE, intentos = 0, siguienteIntentoTs: Long, ultimoError: String? = null, desviado = false, impresoEnId: String? = null, creadoTs: Long, impresoTs: Long? = null, creadoPor: String)` con `impreso(impresoraId, ts)`, `fallido(error)`, `aplazar(error, hasta)`, `trasFallo(error, ahora)` y `companion fun deComanda(c: ComandaPuesto, id: String)`.
  - `const val MAX_INTENTOS = 3`, `val ESPERAS_MS = listOf(2_000L, 3_000L)`, `sealed interface TrasFallo { data class Reintentar(val esperaMs: Long); data object Fallido }`, `fun decidirTrasFallo(intentos: Int): TrasFallo`
  - `const val ESPERA_AVERIA_MS = 5_000L`, `const val LIMITE_AVERIA_MS = 120_000L`
  - `fun destino(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?): Impresora?`
  - `Puesto` gana `val impresoraId: String? = null, val respaldoId: String? = null` (al final).

- [ ] **Step 1: Write the failing test**

`app/src/test/java/es/laterraza/tpv/domain/impresion/TrabajoTest.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.TipoComanda
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrabajoTest {

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val puestos = mapOf(
        Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id),
        Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
    )

    private fun comanda(tipo: TipoComanda) =
        ComandaPuesto("c1", "cuenta-1", Ejemplos.COCINA.id, tipo, Ejemplos.T0, Ejemplos.ACTOR.empleadoId, emptyList())

    private fun trabajo(tipo: TipoTrabajo, puestoId: String? = null, origenId: String = "c1") = TrabajoImpresion(
        id = "pj-1", tipo = tipo, origenId = origenId, puestoId = puestoId,
        siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `de una comanda sale un trabajo pendiente`() {
        val t = TrabajoImpresion.deComanda(comanda(TipoComanda.COMANDA), "pj-1")
        assertEquals(TipoTrabajo.COMANDA, t.tipo)
        assertEquals("c1", t.origenId)
        assertEquals(Ejemplos.COCINA.id, t.puestoId)
        assertEquals(EstadoTrabajo.PENDIENTE, t.estado)
        assertEquals(0, t.intentos)
        assertEquals(Ejemplos.T0, t.creadoTs)
        assertEquals(Ejemplos.T0, t.siguienteIntentoTs)
        assertEquals(Ejemplos.ACTOR.empleadoId, t.creadoPor)
        assertEquals(TipoTrabajo.COMANDA, TrabajoImpresion.deComanda(comanda(TipoComanda.MARCHA), "pj-2").tipo)
        assertEquals(TipoTrabajo.ANULACION, TrabajoImpresion.deComanda(comanda(TipoComanda.ANULACION), "pj-3").tipo)
    }

    @Test
    fun `tres intentos a 0, 2 y 5 segundos`() {
        assertEquals(TrasFallo.Reintentar(2_000L), decidirTrasFallo(1))
        assertEquals(TrasFallo.Reintentar(3_000L), decidirTrasFallo(2))
        assertEquals(TrasFallo.Fallido, decidirTrasFallo(3))
        assertEquals(TrasFallo.Fallido, decidirTrasFallo(4))
    }

    @Test
    fun `tras un fallo se reintenta y al tercero queda fallido`() {
        val t0 = trabajo(TipoTrabajo.COMANDA)
        val t1 = t0.trasFallo("No conecta", Ejemplos.T0)
        assertEquals(1, t1.intentos)
        assertEquals(Ejemplos.T0 + 2_000L, t1.siguienteIntentoTs)
        assertEquals(EstadoTrabajo.PENDIENTE, t1.estado)
        assertEquals("No conecta", t1.ultimoError)
        val t2 = t1.trasFallo("No conecta", Ejemplos.T0 + 2_000L)
        assertEquals(Ejemplos.T0 + 5_000L, t2.siguienteIntentoTs)
        val t3 = t2.trasFallo("No conecta", Ejemplos.T0 + 5_000L)
        assertEquals(3, t3.intentos)
        assertEquals(EstadoTrabajo.FALLIDO, t3.estado)
    }

    @Test
    fun `aplazar no gasta intentos e impreso limpia el error`() {
        val a = trabajo(TipoTrabajo.COMANDA).aplazar("Sin papel", Ejemplos.T0 + ESPERA_AVERIA_MS)
        assertEquals(0, a.intentos)
        assertEquals(Ejemplos.T0 + 5_000L, a.siguienteIntentoTs)
        assertEquals("Sin papel", a.ultimoError)
        val i = a.impreso("imp-cocina", Ejemplos.T0 + 6_000L)
        assertEquals(EstadoTrabajo.IMPRESO, i.estado)
        assertEquals("imp-cocina", i.impresoEnId)
        assertEquals(Ejemplos.T0 + 6_000L, i.impresoTs)
        assertNull(i.ultimoError)
        assertEquals(EstadoTrabajo.FALLIDO, a.fallido(SIN_IMPRESORA).estado)
        assertEquals(SIN_IMPRESORA, a.fallido(SIN_IMPRESORA).ultimoError)
    }

    @Test
    fun `destino de cada tipo`() {
        val todas = listOf(caja, cocina)
        assertEquals(cocina, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), todas, puestos, caja.id))
        assertEquals(cocina, destino(trabajo(TipoTrabajo.ANULACION, Ejemplos.COCINA.id), todas, puestos, caja.id))
        // Puesto sin impresora: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), todas, puestos, caja.id))
        // Principal de baja: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false)), puestos, caja.id))
        // Puesto que no existe: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, "puesto-x"), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.TICKET), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.PRECUENTA), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.CAJON), todas, puestos, caja.id))
        assertEquals(cocina, destino(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), todas, puestos, caja.id))
        // Sin caja ni impresora del puesto: ninguna.
        assertNull(destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), todas, puestos, null))
        assertNull(destino(trabajo(TipoTrabajo.TICKET), listOf(caja.copy(activa = false)), puestos, caja.id))
        assertNull(destino(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), listOf(caja, cocina.copy(activa = false)), puestos, caja.id))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.TrabajoTest' -q`
Expected: FAIL de compilación («Unresolved reference: TrabajoImpresion», «impresoraId»).

- [ ] **Step 3: Write minimal implementation**

En `domain/sala/Sala.kt:27`, `Puesto` gana dos campos al final (con valor por defecto, para no tocar a quien ya lo construye):

```kotlin
    /** La impresora principal; null = la de caja (§7.4). */
    val impresoraId: String? = null,
    /** La de respaldo; se usa a partir de la entrega 4. */
    val respaldoId: String? = null,
```

En `data/repo/Mapeos.kt:91`:

```kotlin
internal fun PrepStationEntity.aDominio() = Puesto(id, name, notifyBarOrders, isKitchen, printerId, backupPrinterId)
```

Crear `domain/impresion/Trabajo.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.sala.Puesto

enum class TipoTrabajo { COMANDA, ANULACION, PRECUENTA, TICKET, PRUEBA, CAJON }

enum class EstadoTrabajo { PENDIENTE, IMPRESO, FALLIDO }

/** §4.4: el trabajo queda fallido y no se reintenta solo. */
const val SIN_IMPRESORA = "Sin impresora configurada"

/** Un papel que hay que sacar (§5.1). El destino se resuelve al enviarlo, no al crearlo. */
data class TrabajoImpresion(
    val id: String,
    val tipo: TipoTrabajo,
    val origenId: String,
    val puestoId: String?,
    val esCopia: Boolean = false,
    val estado: EstadoTrabajo = EstadoTrabajo.PENDIENTE,
    val intentos: Int = 0,
    val siguienteIntentoTs: Long,
    val ultimoError: String? = null,
    val desviado: Boolean = false,
    val impresoEnId: String? = null,
    val creadoTs: Long,
    val impresoTs: Long? = null,
    val creadoPor: String,
) {
    fun impreso(impresoraId: String, ts: Long) =
        copy(estado = EstadoTrabajo.IMPRESO, impresoEnId = impresoraId, impresoTs = ts, ultimoError = null)

    fun fallido(error: String) = copy(estado = EstadoTrabajo.FALLIDO, ultimoError = error)

    /** Con avería se espera sin gastar intentos (§6.4). */
    fun aplazar(error: String, hasta: Long) = copy(siguienteIntentoTs = hasta, ultimoError = error)

    /** No conecta, tiempo agotado o conexión cortada: cuenta un intento (§5.2). */
    fun trasFallo(error: String, ahora: Long): TrabajoImpresion {
        val n = intentos + 1
        return when (val d = decidirTrasFallo(n)) {
            is TrasFallo.Reintentar -> copy(intentos = n, siguienteIntentoTs = ahora + d.esperaMs, ultimoError = error)
            TrasFallo.Fallido -> copy(intentos = n, estado = EstadoTrabajo.FALLIDO, ultimoError = error)
        }
    }

    companion object {
        fun deComanda(c: ComandaPuesto, id: String) = TrabajoImpresion(
            id = id,
            tipo = if (c.tipo == TipoComanda.ANULACION) TipoTrabajo.ANULACION else TipoTrabajo.COMANDA,
            origenId = c.id,
            puestoId = c.puestoId,
            siguienteIntentoTs = c.ts,
            creadoTs = c.ts,
            creadoPor = c.empleadoId,
        )
    }
}

/** Intentos a 0, 2 y 5 s (§5.2). */
const val MAX_INTENTOS = 3
val ESPERAS_MS = listOf(2_000L, 3_000L)

sealed interface TrasFallo {
    data class Reintentar(val esperaMs: Long) : TrasFallo
    data object Fallido : TrasFallo
}

/** [intentos] son los ya hechos, contando el que acaba de fallar. */
fun decidirTrasFallo(intentos: Int): TrasFallo =
    if (intentos >= MAX_INTENTOS) TrasFallo.Fallido else TrasFallo.Reintentar(ESPERAS_MS[intentos - 1])

/** Con avería se vuelve a mirar cada 5 s, hasta 2 minutos (§6.4). */
const val ESPERA_AVERIA_MS = 5_000L
const val LIMITE_AVERIA_MS = 120_000L

/**
 * La impresora a la que va el trabajo, solo entre las activas (§4.4).
 * Comanda y anulación: la principal del puesto o, si no hay, la de caja.
 * El respaldo aún no se usa: llega con la entrega 4.
 */
fun destino(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?): Impresora? {
    val activas = impresoras.filter { it.activa }.associateBy { it.id }
    val caja = cajaId?.let { activas[it] }
    return when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> t.puestoId?.let { puestos[it] }?.impresoraId?.let { activas[it] } ?: caja
        TipoTrabajo.TICKET, TipoTrabajo.PRECUENTA, TipoTrabajo.CAJON -> caja
        TipoTrabajo.PRUEBA -> activas[t.origenId]
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.TrabajoTest' --tests 'es.laterraza.tpv.data.*' -q`
Expected: PASS (los de `data` comprueban que el mapeo del puesto sigue compilando y leyendo bien).

- [ ] **Step 5: Commit**

```bash
sed -i 's/\r$//' $M/domain/impresion/Trabajo.kt $M/domain/sala/Sala.kt $M/data/repo/Mapeos.kt $T/domain/impresion/TrabajoTest.kt
file $M/domain/impresion/Trabajo.kt $T/domain/impresion/TrabajoTest.kt
git add $M/domain/impresion/Trabajo.kt $M/domain/sala/Sala.kt $M/data/repo/Mapeos.kt $T/domain/impresion/TrabajoTest.kt
git commit -m "Impresión: el trabajo de impresión, sus reintentos y a qué impresora va

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Los trabajos en Room

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/db/PrintJobDao.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt:92` (detrás de `printers()`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomPrintJobRepository.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt:47`
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt` (`FakeTrabajos`, `FakePrinterPort`, `FakeCodificador`, `FakeIds`)
- Test: `app/src/test/java/es/laterraza/tpv/data/RoomPrintJobRepositoryTest.kt`

**Interfaces:**
- Consumes: `PrintJobEntity(id, kind, sourceId, stationId, isCopy, status, attempts, nextAttemptTs, lastError, diverted, printedOnPrinterId, createdTs, printedTs, createdByEmployeeId)` (`data/db/ImpresionEntities.kt:30`); `TrabajoImpresion`, `DatosComanda`, `LineaPapel` (Tasks 1-2); `RoomOrderRepository(db, reloj)`, `baseEnMemoria()`, `cargarFixture(db)`.
- Produces:
  - `interface PrintJobRepository { suspend fun insertar(trabajos: List<TrabajoImpresion>); fun observarPendientes(): Flow<List<TrabajoImpresion>>; suspend fun pendientes(): List<TrabajoImpresion>; suspend fun actualizar(t: TrabajoImpresion); suspend fun marcarComandaImpresa(id: String, ts: Long); suspend fun datosComanda(id: String): DatosComanda? }`
  - `class RoomPrintJobRepository @Inject constructor(db: PosDatabase) : PrintJobRepository`
  - En los tests: `class FakeTrabajos : PrintJobRepository` con `flujo`, `datos`, `comandasImpresas`, `fallo` y `trabajo(id)`; `FakePrinterPort.estados`, `.siguientes`, `.porImpresora`; `FakeCodificador.documentos`; `FakeIds(prefijo: String = "id")`.

- [ ] **Step 1: Write the failing test**

`app/src/test/java/es/laterraza/tpv/data/RoomPrintJobRepositoryTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.LineaComanda
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
class RoomPrintJobRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomPrintJobRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomPrintJobRepository(db)
        val cuentas = RoomOrderRepository(db, FakeReloj())
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        val ensalada = Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ensalada")
        cuentas.actualizar(cuenta.anadirLinea(ensalada), 0)
        val comanda = ComandaPuesto(
            "c1", cuenta.id, Ejemplos.COCINA.id, TipoComanda.COMANDA, Ejemplos.T0, Ejemplos.ACTOR.empleadoId,
            listOf(LineaComanda.de(ensalada)),
        )
        cuentas.insertarComandas(listOf(comanda))
    }

    @After
    fun cerrar() = db.close()

    private fun trabajo(id: String, creado: Long = Ejemplos.T0) = TrabajoImpresion(
        id = id, tipo = TipoTrabajo.COMANDA, origenId = "c1", puestoId = Ejemplos.COCINA.id,
        siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `ida y vuelta y solo los pendientes en orden`() = runTest {
        val a = trabajo("pj-b", Ejemplos.T0 + 1)
        val b = trabajo("pj-a", Ejemplos.T0 + 1)
        val c = trabajo("pj-c")
        repo.insertar(listOf(a, b, c))
        val fallado = c.trasFallo("No conecta", Ejemplos.T0).copy(desviado = true, esCopia = true)
        repo.actualizar(fallado)
        assertEquals(listOf(fallado, b, a), repo.pendientes())
        repo.actualizar(a.impreso("imp-cocina", Ejemplos.T0 + 9))
        assertEquals(listOf("pj-c", "pj-a"), repo.pendientes().map { it.id })
        assertEquals(listOf("pj-c", "pj-a"), repo.observarPendientes().first().map { it.id })
        assertEquals(EstadoTrabajo.IMPRESO, db.printJobs().byId("pj-b")!!.status.let(EstadoTrabajo::valueOf))
    }

    @Test
    fun `datos de la comanda`() = runTest {
        val d = repo.datosComanda("c1")!!
        assertEquals(TipoComanda.COMANDA, d.tipo)
        assertEquals("Cocina", d.puesto)
        assertEquals(1, d.numero)
        assertEquals(Ejemplos.T0, d.ts)
        assertEquals("I1", d.mesa)
        assertEquals(2, d.comensales)
        assertEquals("Encargado", d.camarero)
        assertEquals(listOf(LineaPapel("Primeros", 2, "Ensalada mixta", "Unidad", 1, nota = null, marchadaTs = null)), d.lineas)
        assertNull(repo.datosComanda("no-existe"))
    }

    @Test
    fun `marcar la comanda impresa no pisa la primera hora`() = runTest {
        repo.marcarComandaImpresa("c1", Ejemplos.T0 + 5)
        repo.marcarComandaImpresa("c1", Ejemplos.T0 + 9)
        assertEquals(Ejemplos.T0 + 5, db.orders().ticketsOf("cuenta-1").single().printedTs)
    }
}
```

`FakeReloj` está en `app/src/test/java/es/laterraza/tpv/application/Fakes.kt`. Si la línea de la ensalada en el fixture sale con otro número o camarero, comprobar `cargarFixture` y los datos de `Ejemplos.ACTOR` antes de cambiar el test: el puesto Cocina empieza en 1 y el empleado `emp-encargado` se llama «Encargado».

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.RoomPrintJobRepositoryTest' -q`
Expected: FAIL de compilación («Unresolved reference: RoomPrintJobRepository», «printJobs»).

- [ ] **Step 3: Write minimal implementation**

`application/impresion/PuertosImpresion.kt`, añadir al final (con los imports `es.laterraza.tpv.domain.impresion.DatosComanda` y `es.laterraza.tpv.domain.impresion.TrabajoImpresion`):

```kotlin
/** La cola de trabajos (§5.1). Las transacciones las abre el caso de uso. */
interface PrintJobRepository {
    suspend fun insertar(trabajos: List<TrabajoImpresion>)
    /** Los pendientes, por hora de creación y luego por id. */
    fun observarPendientes(): Flow<List<TrabajoImpresion>>
    suspend fun pendientes(): List<TrabajoImpresion>
    suspend fun actualizar(t: TrabajoImpresion)
    /** Pone `printed_ts` en la comanda si aún no lo tiene. */
    suspend fun marcarComandaImpresa(id: String, ts: Long)
    /** null si la comanda no existe. */
    suspend fun datosComanda(id: String): DatosComanda?
}
```

Crear `data/db/PrintJobDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CabeceraComandaFila(
    val kind: String,
    val station: String,
    val seq: Int,
    val ts: Long,
    val tableName: String?,
    val label: String?,
    val guests: Int?,
    val employee: String?,
)

data class LineaComandaFila(
    val course: String,
    val courseOrder: Int,
    val name: String,
    val format: String,
    val qty: Int,
    val notes: String?,
    val firedTs: Long?,
)

@Dao
interface PrintJobDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rows: List<PrintJobEntity>)

    @Update
    suspend fun update(row: PrintJobEntity)

    @Query("SELECT * FROM print_jobs WHERE status = 'PENDIENTE' ORDER BY created_ts, id")
    fun observePending(): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_jobs WHERE status = 'PENDIENTE' ORDER BY created_ts, id")
    suspend fun pending(): List<PrintJobEntity>

    @Query("SELECT * FROM print_jobs WHERE id = :id")
    suspend fun byId(id: String): PrintJobEntity?

    @Query("UPDATE station_tickets SET printed_ts = :ts WHERE id = :id AND printed_ts IS NULL")
    suspend fun markPrinted(id: String, ts: Long)

    @Query(
        """
        SELECT st.kind AS kind, ps.name AS station, st.seq AS seq, st.created_ts AS ts,
               t.name AS tableName, o.label AS label, o.guests AS guests, e.name AS employee
        FROM station_tickets st
        JOIN prep_stations ps ON ps.id = st.station_id
        JOIN orders o ON o.id = st.order_id
        LEFT JOIN tables t ON t.id = o.table_id
        LEFT JOIN employees e ON e.id = st.created_by_employee_id
        WHERE st.id = :id
        """,
    )
    suspend fun cabeceraComanda(id: String): CabeceraComandaFila?

    @Query(
        """
        SELECT c.name AS course, c.sort_order AS courseOrder, ol.name_snapshot AS name,
               ol.format_name_snapshot AS format, stl.qty AS qty, stl.notes AS notes, ol.fired_ts AS firedTs
        FROM station_ticket_lines stl
        JOIN order_lines ol ON ol.id = stl.order_line_id
        JOIN courses c ON c.id = ol.course_id
        WHERE stl.station_ticket_id = :id
        ORDER BY c.sort_order, ol.created_ts, ol.id
        """,
    )
    suspend fun lineasComanda(id: String): List<LineaComandaFila>
}
```

Antes de compilar, comprobar los nombres de columna con `grep -n "ColumnInfo" $M/data/db/*Entities*.kt | grep -n "seq\|label\|guests\|table_id\|order_line_id\|station_ticket_id\|fired_ts\|name_snapshot\|format_name_snapshot\|course_id"`; si alguno se llama distinto, se corrige en la consulta (KSP falla al compilar si no casa).

`data/db/PosDatabase.kt`, detrás de `abstract fun printers(): PrinterDao`:

```kotlin
    abstract fun printJobs(): PrintJobDao
```

`data/repo/Mapeos.kt`, al final (con los imports de `PrintJobEntity`, `TrabajoImpresion`, `TipoTrabajo` y `EstadoTrabajo`):

```kotlin
// --- Trabajos de impresión ---

internal fun PrintJobEntity.aDominio() = TrabajoImpresion(
    id = id,
    tipo = TipoTrabajo.valueOf(kind),
    origenId = sourceId,
    puestoId = stationId,
    esCopia = isCopy,
    estado = EstadoTrabajo.valueOf(status),
    intentos = attempts,
    siguienteIntentoTs = nextAttemptTs,
    ultimoError = lastError,
    desviado = diverted,
    impresoEnId = printedOnPrinterId,
    creadoTs = createdTs,
    impresoTs = printedTs,
    creadoPor = createdByEmployeeId,
)

internal fun TrabajoImpresion.aEntidad() = PrintJobEntity(
    id = id,
    kind = tipo.name,
    sourceId = origenId,
    stationId = puestoId,
    isCopy = esCopia,
    status = estado.name,
    attempts = intentos,
    nextAttemptTs = siguienteIntentoTs,
    lastError = ultimoError,
    diverted = desviado,
    printedOnPrinterId = impresoEnId,
    createdTs = creadoTs,
    printedTs = impresoTs,
    createdByEmployeeId = creadoPor,
)
```

Crear `data/repo/RoomPrintJobRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomPrintJobRepository @Inject constructor(db: PosDatabase) : PrintJobRepository {
    private val dao = db.printJobs()

    override suspend fun insertar(trabajos: List<TrabajoImpresion>) = dao.insert(trabajos.map { it.aEntidad() })

    override fun observarPendientes(): Flow<List<TrabajoImpresion>> = dao.observePending().map { l -> l.map { it.aDominio() } }

    override suspend fun pendientes(): List<TrabajoImpresion> = dao.pending().map { it.aDominio() }

    override suspend fun actualizar(t: TrabajoImpresion) = dao.update(t.aEntidad())

    override suspend fun marcarComandaImpresa(id: String, ts: Long) = dao.markPrinted(id, ts)

    override suspend fun datosComanda(id: String): DatosComanda? {
        val c = dao.cabeceraComanda(id) ?: return null
        val lineas = dao.lineasComanda(id).map { LineaPapel(it.course, it.courseOrder, it.name, it.format, it.qty, it.notes, it.firedTs) }
        return DatosComanda(
            tipo = TipoComanda.valueOf(c.kind), puesto = c.station, numero = c.seq, ts = c.ts,
            mesa = c.tableName, etiqueta = c.label, comensales = c.guests, camarero = c.employee, lineas = lineas,
        )
    }
}
```

`di/RepositoryModule.kt`, detrás de la línea 47 (y los imports de `PrintJobRepository` y `RoomPrintJobRepository`):

```kotlin
    @Binds abstract fun trabajos(impl: RoomPrintJobRepository): PrintJobRepository
```

`test/.../application/Fakes.kt`:

`FakeIds` (línea 69) pasa a:

```kotlin
class FakeIds(private val prefijo: String = "id") : IdGenerator {
    private var n = 0
    override fun nuevo(): String = "$prefijo-${++n}"
}
```

`FakePrinterPort` (línea 192) pasa a:

```kotlin
class FakePrinterPort : PrinterPort {
    var estado = EstadoImpresora.LISTA
    var resultado = ResultadoEnvio.OK
    var consultas = 0
    val envios = mutableListOf<Pair<String, ByteArray>>()

    /** Si tienen algo, se gastan antes que [estado] y [resultado]. */
    val estados = ArrayDeque<EstadoImpresora>()
    val siguientes = ArrayDeque<ResultadoEnvio>()

    /** El estado de una impresora concreta, por id: manda sobre lo demás. */
    val porImpresora = mutableMapOf<String, EstadoImpresora>()

    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio {
        envios += impresora.id to bytes
        return siguientes.removeFirstOrNull() ?: resultado
    }

    override suspend fun estado(impresora: Impresora): EstadoImpresora {
        consultas++
        return porImpresora[impresora.id] ?: estados.removeFirstOrNull() ?: estado
    }
}
```

`FakeCodificador` (línea 209) gana `val documentos = mutableListOf<Documento>()` y, dentro de `codificar`, `documentos += documento` junto a `ultimo = documento`.

Añadir detrás de `FakeCodificador` (con los imports de `PrintJobRepository`, `TrabajoImpresion`, `EstadoTrabajo` y `DatosComanda`; `first` y `map` de `kotlinx.coroutines.flow` si faltan):

```kotlin
class FakeTrabajos : PrintJobRepository {
    val flujo = MutableStateFlow<List<TrabajoImpresion>>(emptyList())

    /** Lo que devuelve [datosComanda], por id de comanda. */
    val datos = mutableMapOf<String, DatosComanda>()
    val comandasImpresas = mutableMapOf<String, Long>()

    /** Si no es null, [datosComanda] lo lanza. */
    var fallo: Exception? = null

    fun trabajo(id: String): TrabajoImpresion = flujo.value.single { it.id == id }

    override suspend fun insertar(trabajos: List<TrabajoImpresion>) {
        check(trabajos.none { t -> flujo.value.any { it.id == t.id } }) { "trabajo repetido" }
        flujo.value = flujo.value + trabajos
    }

    override fun observarPendientes(): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.estado == EstadoTrabajo.PENDIENTE }.sortedWith(compareBy({ it.creadoTs }, { it.id })) }

    override suspend fun pendientes(): List<TrabajoImpresion> = observarPendientes().first()

    override suspend fun actualizar(t: TrabajoImpresion) {
        check(flujo.value.any { it.id == t.id }) { "trabajo que no existe: ${t.id}" }
        flujo.value = flujo.value.map { if (it.id == t.id) t else it }
    }

    override suspend fun marcarComandaImpresa(id: String, ts: Long) {
        comandasImpresas.putIfAbsent(id, ts)
    }

    override suspend fun datosComanda(id: String): DatosComanda? {
        fallo?.let { throw it }
        return datos[id]
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.*' --tests 'es.laterraza.tpv.application.impresion.*' -q`
Expected: PASS (incluye `SinBorradosTest`, que comprueba que `PrintJobDao` no borra ni usa REPLACE).

- [ ] **Step 5: Commit**

```bash
F="$M/data/db/PrintJobDao.kt $M/data/db/PosDatabase.kt $M/application/impresion/PuertosImpresion.kt $M/data/repo/RoomPrintJobRepository.kt $M/data/repo/Mapeos.kt $M/di/RepositoryModule.kt $T/application/Fakes.kt $T/data/RoomPrintJobRepositoryTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Impresión: los trabajos de impresión en Room y los datos de la comanda

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Cada comanda deja su trabajo, en la misma transacción

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/application/cuenta/EditorCuenta.kt`
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt:399` (`Escenario`)
- Modify: `app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt:101`
- Test: `app/src/test/java/es/laterraza/tpv/application/TrabajosDeComandaTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/EnvioConTrabajosTest.kt`

**Interfaces:**
- Consumes: `PrintJobRepository`, `TrabajoImpresion.deComanda(c, id)` (Tasks 2-3); `IdGenerator`; `FakeTrabajos`, `FakeIds(prefijo)` (Task 3).
- Produces: `EditorCuenta(tx: Transaccion, cuentas: OrderRepository, trabajos: PrintJobRepository, ids: IdGenerator)`; `Escenario.trabajos: FakeTrabajos`.

- [ ] **Step 1: Write the failing tests**

`app/src/test/java/es/laterraza/tpv/application/TrabajosDeComandaTest.kt`:

```kotlin
package es.laterraza.tpv.application

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrabajosDeComandaTest {

    private val e = Escenario().apply { almacenPin.pin = "1234" }

    @Test
    fun `enviar deja un trabajo por puesto`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        e.enviar(c.id, c.version)

        val trabajos = e.trabajos.flujo.value
        assertEquals(2, trabajos.size)
        assertTrue(trabajos.all { it.tipo == TipoTrabajo.COMANDA && it.estado == EstadoTrabajo.PENDIENTE })
        assertEquals(e.cuentas.comandas.map { it.id }.toSet(), trabajos.map { it.origenId }.toSet())
        assertEquals(setOf(Ejemplos.COCINA.id, Ejemplos.PUESTO_BARRA.id), trabajos.map { it.puestoId }.toSet())
        assertTrue(trabajos.all { it.id.startsWith("pj-") })
    }

    @Test
    fun `marchar un pase deja un trabajo de comanda`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)
        val antes = e.trabajos.flujo.value.size
        e.marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)

        val nuevo = e.trabajos.flujo.value.drop(antes).single()
        assertEquals(TipoTrabajo.COMANDA, nuevo.tipo)
        assertEquals(e.cuentas.comandas.last().id, nuevo.origenId)
    }

    @Test
    fun `anular una línea enviada deja un trabajo de anulación`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        c = e.enviar(c.id, c.version)
        val ensalada = c.lineas.single()
        e.anularLinea(c.id, c.version, ensalada.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = "1234")

        val ultimo = e.trabajos.flujo.value.last()
        assertEquals(TipoTrabajo.ANULACION, ultimo.tipo)
        assertEquals(Ejemplos.COCINA.id, ultimo.puestoId)
    }
}
```

Si el pase SEGUNDOS ya sale al enviar en `Ejemplos` (en esta base no sale: `fireOnSend = false`), el test de marchar fallaría por otra razón; comprobarlo con `grep -n "SEGUNDOS =" $T/domain/Ejemplos.kt`.

`app/src/test/java/es/laterraza/tpv/data/EnvioConTrabajosTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import android.database.sqlite.SQLiteFullException
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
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
class EnvioConTrabajosTest {

    private lateinit var db: PosDatabase
    private lateinit var cuentas: RoomOrderRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        cuentas = RoomOrderRepository(db, FakeReloj())
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        cuentas.actualizar(cuenta.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ensalada")), 0)
    }

    @After
    fun cerrar() = db.close()

    private fun enviar(trabajos: PrintJobRepository) = EnviarComanda(
        EditorCuenta(RoomTransaccion(db), cuentas, trabajos, FakeIds("pj")),
        RoomCatalogRepository(db), FakeReloj(), FakeIds(), Ejemplos.ACTOR,
    )

    @Test
    fun `al enviar queda un trabajo por comanda`() = runTest {
        val c = cuentas.cuenta("cuenta-1")!!
        enviar(RoomPrintJobRepository(db))(c.id, c.version)
        val tickets = db.orders().ticketsOf(c.id)
        val pendientes = RoomPrintJobRepository(db).pendientes()
        assertEquals(tickets.map { it.id }.toSet(), pendientes.map { it.origenId }.toSet())
        assertEquals(1, pendientes.size)
    }

    @Test
    fun `si no se puede guardar el trabajo no se envía nada`() = runTest {
        val c = cuentas.cuenta("cuenta-1")!!
        val roto = object : PrintJobRepository by RoomPrintJobRepository(db) {
            override suspend fun insertar(trabajos: List<TrabajoImpresion>) = throw SQLiteFullException("disco lleno")
        }
        esperaError<SQLiteFullException> { enviar(roto)(c.id, c.version) }
        assertEquals(c.version, cuentas.cuenta(c.id)!!.version)
        assertTrue(db.orders().ticketsOf(c.id).isEmpty())
    }
}
```

Ajustar los imports de `FakeReloj`, `FakeIds`, `RoomTransaccion` y `esperaError` a sus paquetes reales (`grep -rn "class FakeReloj\|class RoomTransaccion\|fun <.*esperaError\|inline fun.*esperaError" app/src`). Si `esperaError` exige un subtipo de `ErrorCuenta`, usar `assertThrows(SQLiteFullException::class.java) { runBlocking { … } }` de JUnit 4.13.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.TrabajosDeComandaTest' --tests 'es.laterraza.tpv.data.EnvioConTrabajosTest' -q`
Expected: FAIL de compilación («Unresolved reference: trabajos», «Too many arguments for EditorCuenta»).

- [ ] **Step 3: Write minimal implementation**

`application/cuenta/EditorCuenta.kt`:

```kotlin
class EditorCuenta @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val trabajos: PrintJobRepository,
    private val ids: IdGenerator,
) {
    suspend fun editar(cuentaId: String, versionEsperada: Long, cambio: suspend (Cuenta) -> Cambio): Cuenta =
        tx.ejecutar {
            val actual = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
            actual.exigirVersion(versionEsperada)
            val resultado = cambio(actual)
            // Primero la cuenta y sus líneas: las comandas apuntan a ellas.
            cuentas.actualizar(resultado.cuenta, versionEsperada)
            if (resultado.comandas.isNotEmpty()) {
                cuentas.insertarComandas(resultado.comandas)
                // Cada comanda sale por la cola (§5.1); si no se puede guardar el trabajo, no se envía nada.
                trabajos.insertar(resultado.comandas.map { TrabajoImpresion.deComanda(it, ids.nuevo()) })
            }
            resultado.cuenta
        }
}
```

Imports: `es.laterraza.tpv.application.IdGenerator`, `es.laterraza.tpv.application.impresion.PrintJobRepository`, `es.laterraza.tpv.domain.impresion.TrabajoImpresion`.

`Escenario` (`Fakes.kt:399`): añadir `val trabajos = FakeTrabajos()` justo antes de `editor` y cambiar `editor`:

```kotlin
    val trabajos = FakeTrabajos()
    val editor = EditorCuenta(tx, cuentas, trabajos, FakeIds("pj"))
```

`AceptacionFase1Test.kt:101`:

```kotlin
        val editor = EditorCuenta(tx, cuentas, RoomPrintJobRepository(db), IdsAleatorios())
```

con el import `es.laterraza.tpv.data.repo.RoomPrintJobRepository`. Comprobar que no hay más: `grep -rn "EditorCuenta(" app/src --include=*.kt | grep -v "class EditorCuenta"`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.*' --tests 'es.laterraza.tpv.data.*' --tests 'es.laterraza.tpv.AceptacionFase1Test' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
F="$M/application/cuenta/EditorCuenta.kt $T/application/Fakes.kt $R/app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt $T/application/TrabajosDeComandaTest.kt $T/data/EnvioConTrabajosTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Impresión: cada comanda deja su trabajo en la misma transacción

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: La cola de impresión

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/impresion/ColaImpresion.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/impresion/ColaImpresionTest.kt`

**Interfaces:**
- Consumes: `Transaccion`, `PrintJobRepository`, `PrinterRepository` (`observar()`, `todas()`, `impresora(id)`), `CatalogRepository.puestos(): Map<String, Puesto>`, `AjustesRepository.valor(Ajuste.IMPRESORA_CAJA)`, `CodificadorImpresion`, `PrinterPort`, `Clock` (`ahora()`, `inicioDelDia(ts)`), `ZoneId`; `destino`, `maquetaComanda`, `TrabajoImpresion`, `SIN_IMPRESORA`, `ESPERA_AVERIA_MS`, `LIMITE_AVERIA_MS` (Tasks 1-2); `FakeTrabajos`, `FakePrinterPort`, `FakeImpresoras`, `FakeCatalogo(puestos = …)`, `FakeAjustes`, `FakeTransaccion`, `FakeCodificador` (tests).
- Produces: `@Singleton class ColaImpresion @Inject constructor(tx, trabajos, impresoras, catalogo, ajustes, codificador, puerto, reloj, zona)` con `suspend fun arrancar()` (devuelve `Unit`; no vuelve mientras no se cancele la corrutina).

- [ ] **Step 1: Write the failing test**

`app/src/test/java/es/laterraza/tpv/application/impresion/ColaImpresionTest.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.FakeAjustes
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.FakeCodificador
import es.laterraza.tpv.application.FakeImpresoras
import es.laterraza.tpv.application.FakePrinterPort
import es.laterraza.tpv.application.FakeTrabajos
import es.laterraza.tpv.application.FakeTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ColaImpresionTest {

    /** El reloj avanza con el tiempo virtual del test. */
    private class RelojVirtual(private val s: TestCoroutineScheduler) : Clock {
        override fun ahora(): Long = Ejemplos.T0 + s.currentTime
        override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
    }

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)

    private val trabajos = FakeTrabajos()
    private val impresoras = FakeImpresoras()
    private val ajustes = FakeAjustes()
    private val puerto = FakePrinterPort()
    private val codificador = FakeCodificador()
    private val catalogo = FakeCatalogo(
        puestos = mapOf(
            Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id),
            Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
        ),
    )

    private fun conImpresoras(vararg l: Impresora, cajaId: String? = caja.id) {
        impresoras.flujo.value = l.toList()
        cajaId?.let { ajustes.flujo.value = ajustes.flujo.value + (Ajuste.IMPRESORA_CAJA to it) }
    }

    private fun datos(numero: Int) = DatosComanda(
        TipoComanda.COMANDA, "Cocina", numero, Ejemplos.T0, mesa = "I1",
        lineas = listOf(LineaPapel("Primeros", 2, "Ensalada mixta", "Unidad", 1, marchadaTs = Ejemplos.T0)),
    )

    private suspend fun encolar(id: String, origen: String, puestoId: String? = Ejemplos.COCINA.id, tipo: TipoTrabajo = TipoTrabajo.COMANDA, creado: Long = Ejemplos.T0, numero: Int = 1) {
        trabajos.datos[origen] = datos(numero)
        trabajos.insertar(
            listOf(
                TrabajoImpresion(
                    id = id, tipo = tipo, origenId = origen, puestoId = puestoId,
                    siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
                ),
            ),
        )
    }

    private fun TestScope.arrancar() {
        val cola = ColaImpresion(
            FakeTransaccion(), trabajos, impresoras, catalogo, ajustes, codificador, puerto,
            RelojVirtual(testScheduler), ZoneId.of("Europe/Madrid"),
        )
        backgroundScope.launch { cola.arrancar() }
        runCurrent()
    }

    @Test
    fun `va a la impresora del puesto y marca la comanda`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(cocina.id, t.impresoEnId)
        assertEquals(Ejemplos.T0, t.impresoTs)
        assertEquals(cocina.id, puerto.envios.single().first)
        assertEquals(40, codificador.columnas)
        assertEquals(Ejemplos.T0, trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `puesto sin impresora va a la de caja`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `sin ninguna impresora queda fallido y no se envía`() = runTest {
        conImpresoras(cajaId = null)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(SIN_IMPRESORA, t.ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `principal de baja va a la de caja`() = runTest {
        conImpresoras(caja, cocina.copy(activa = false))
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `si no conecta lo intenta a 0, 2 y 5 segundos y queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultado = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(1, puerto.envios.size)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(2, puerto.envios.size)
        advanceTimeBy(3_000); runCurrent()
        assertEquals(3, puerto.envios.size)
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(3, t.intentos)
        assertEquals(ResultadoEnvio.NO_CONECTA.texto, t.ultimoError)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, puerto.envios.size)
        assertNull(trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `se recupera en el segundo intento`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.TIEMPO_AGOTADO
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(2_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(1, t.intentos)
        assertEquals(Ejemplos.T0 + 2_000, trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `sin papel espera sin gastar intentos y a los 2 minutos queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estado = EstadoImpresora.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(115_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(5_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(0, t.intentos)
        assertEquals(EstadoImpresora.SIN_PAPEL.texto, t.ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `cuando se arregla la avería imprime`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estados += EstadoImpresora.TAPA_ABIERTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertTrue(puerto.envios.isEmpty())
        advanceTimeBy(5_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(0, trabajos.trabajo("pj-1").intentos)
    }

    @Test
    fun `la avería que llega al enviar también espera`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(0, trabajos.trabajo("pj-1").intentos)
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `si no responde al estado se envía igual`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estado = EstadoImpresora.SIN_RESPUESTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `en serie: el segundo espera a que salga el primero`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1", numero = 1)
        encolar("pj-2", "c2", creado = Ejemplos.T0 + 1, numero = 2)
        runCurrent()
        assertEquals(1, puerto.envios.size)
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-2").estado)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(3, codificador.documentos.size)
        assertTrue(codificador.documentos.take(2).all { d -> d.bloques.filterIsInstance<Bloque.Texto>().any { it.texto.endsWith("Nº 1") } })
        assertTrue(codificador.documentos[2].bloques.filterIsInstance<Bloque.Texto>().any { it.texto.endsWith("Nº 2") })
    }

    @Test
    fun `las impresoras no se esperan entre sí`() = runTest {
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        encolar("pj-2", "c2", puestoId = Ejemplos.PUESTO_BARRA.id, creado = Ejemplos.T0 + 1)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-2").impresoEnId)
    }

    @Test
    fun `comanda que no se encuentra`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1")
        trabajos.datos.remove("c1")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra la comanda", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `los tipos que aún no se imprimen quedan fallidos`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", cocina.id, puestoId = null, tipo = TipoTrabajo.PRUEBA)
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("Aún no se imprime", trabajos.trabajo("pj-1").ultimoError)
    }

    @Test
    fun `una impresora dada de alta después también se atiende`() = runTest {
        conImpresoras(caja)
        arrancar()
        impresoras.flujo.value = listOf(caja, cocina)
        runCurrent()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(cocina.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `un error inesperado deja el trabajo fallido con su mensaje`() = runTest {
        conImpresoras(caja, cocina)
        trabajos.fallo = IllegalStateException("se rompió")
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("se rompió", trabajos.trabajo("pj-1").ultimoError)
    }
}
```

Si `FakeCatalogo.puestos()` no devuelve el mapa del constructor, o el parámetro no se llama `puestos`, mirarlo en `Fakes.kt:74-90` y adaptarlo (el mapa ya existe como `private val puestos`).

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: FAIL de compilación («Unresolved reference: ColaImpresion»).

- [ ] **Step 3: Write minimal implementation**

`application/impresion/ColaImpresion.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LIMITE_AVERIA_MS
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.destino
import es.laterraza.tpv.domain.impresion.maquetaComanda
import es.laterraza.tpv.domain.sala.Puesto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Una avería que dura: qué trabajo la sufre y desde cuándo. */
private typealias Averia = Pair<String, Long>

/**
 * La cola de impresión (§5.2). Una corrutina por impresora activa saca sus trabajos
 * en serie, por hora de creación; las impresoras no se esperan entre sí.
 * Los pendientes siguen en la base: tras reiniciar se vuelven a intentar (puede salir algún duplicado).
 */
@Singleton
class ColaImpresion @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val catalogo: CatalogRepository,
    private val ajustes: AjustesRepository,
    private val codificador: CodificadorImpresion,
    private val puerto: PrinterPort,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    private class Contexto(val impresoras: List<Impresora>, val puestos: Map<String, Puesto>, val cajaId: String?) {
        fun destinoDe(t: TrabajoImpresion) = destino(t, impresoras, puestos, cajaId)
    }

    private suspend fun contexto() = Contexto(impresoras.todas(), catalogo.puestos(), ajustes.valor(Ajuste.IMPRESORA_CAJA))

    /** No vuelve mientras no se cancele. */
    suspend fun arrancar(): Unit = coroutineScope {
        val canales = ConcurrentHashMap<String, Channel<Unit>>()
        fun despertar() = canales.values.forEach { it.trySend(Unit) }

        launch {
            impresoras.observar().collect { lista ->
                for (i in lista) {
                    if (!i.activa || canales.containsKey(i.id)) continue
                    val canal = Channel<Unit>(Channel.CONFLATED)
                    canales[i.id] = canal
                    launch { atender(i.id, canal) }
                }
                despertar()
            }
        }
        trabajos.observarPendientes().collect { pendientes ->
            val c = contexto()
            // §4.4: sin impresora, fallido y sin reintento automático.
            for (t in pendientes) if (c.destinoDe(t) == null) trabajos.actualizar(t.fallido(SIN_IMPRESORA))
            despertar()
        }
    }

    /** Atiende una impresora. Si está de baja, espera a que la recuperen. */
    private suspend fun atender(id: String, canal: Channel<Unit>) {
        var averia: Averia? = null
        while (true) {
            val impresora = impresoras.impresora(id)?.takeIf { it.activa }
            val siguiente = impresora?.let {
                val c = contexto()
                trabajos.pendientes().firstOrNull { t -> c.destinoDe(t)?.id == id }
            }
            when {
                impresora == null || siguiente == null -> canal.receive()
                siguiente.siguienteIntentoTs > reloj.ahora() ->
                    withTimeoutOrNull(siguiente.siguienteIntentoTs - reloj.ahora()) { canal.receive() }
                else -> averia = procesar(siguiente, impresora, averia?.takeIf { it.first == siguiente.id })
            }
        }
    }

    /** Devuelve la avería que sigue abierta, o null. */
    private suspend fun procesar(t: TrabajoImpresion, impresora: Impresora, averia: Averia?): Averia? {
        try {
            val documento = documento(t, impresora.columnas) ?: return null
            when (val estado = puerto.estado(impresora)) {
                EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR ->
                    return aplazarPorAveria(t, estado.texto, averia)
                // §6.4: si no responde al estado, se envía igualmente.
                EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
            }
            val r = puerto.enviar(impresora, codificador.codificar(documento, impresora.columnas))
            return when (r) {
                ResultadoEnvio.OK -> {
                    val ahora = reloj.ahora()
                    tx.ejecutar {
                        trabajos.actualizar(t.impreso(impresora.id, ahora))
                        trabajos.marcarComandaImpresa(t.origenId, ahora)
                    }
                    null
                }
                ResultadoEnvio.SIN_PAPEL, ResultadoEnvio.TAPA_ABIERTA, ResultadoEnvio.CON_ERROR -> aplazarPorAveria(t, r.texto, averia)
                // Si se corta, se repite el trabajo entero (§6.4).
                ResultadoEnvio.NO_CONECTA, ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO -> {
                    trabajos.actualizar(t.trasFallo(r.texto, reloj.ahora()))
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            trabajos.actualizar(t.fallido(e.message ?: "Error al imprimir"))
            return null
        }
    }

    /** null si el trabajo ya ha quedado fallido. */
    private suspend fun documento(t: TrabajoImpresion, columnas: Int): Documento? = when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
            val d = trabajos.datosComanda(t.origenId)
            if (d == null) trabajos.actualizar(t.fallido("No se encuentra la comanda"))
            d?.let { maquetaComanda(it, columnas, zona) }
        }
        TipoTrabajo.PRECUENTA, TipoTrabajo.TICKET, TipoTrabajo.PRUEBA, TipoTrabajo.CAJON -> {
            trabajos.actualizar(t.fallido("Aún no se imprime"))
            null
        }
    }

    /** §6.4: se espera sin gastar intentos, hasta 2 minutos por trabajo. */
    private suspend fun aplazarPorAveria(t: TrabajoImpresion, texto: String, averia: Averia?): Averia? {
        val ahora = reloj.ahora()
        val desde = averia?.second ?: ahora
        if (ahora - desde >= LIMITE_AVERIA_MS) {
            trabajos.actualizar(t.fallido(texto))
            return null
        }
        trabajos.actualizar(t.aplazar(texto, ahora + ESPERA_AVERIA_MS))
        return t.id to desde
    }
}
```

Notas para quien lo implemente:
- `marcarComandaImpresa` se llama solo para COMANDA y ANULACION, que son los únicos tipos que llegan a `OK` en esta entrega; cuando se impriman otros tipos (entrega 3), habrá que condicionarlo al tipo.
- El canal es `CONFLATED`: varios avisos seguidos despiertan una sola vez y el bucle vuelve a mirar los pendientes, así que no se pierde ninguno.
- Si `actualizar` falla dentro del `catch` (la base no responde), la excepción sube, para la cola y `LaTerrazaApp` lo deja en el log (Task 6). Se acepta así en esta entrega.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: PASS (16 tests).

- [ ] **Step 5: Commit**

```bash
F="$M/application/impresion/ColaImpresion.kt $T/application/impresion/ColaImpresionTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Impresión: la cola, en serie por impresora, con reintentos y espera por avería

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Arrancar la cola con la aplicación

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/LaTerrazaApp.kt`

**Interfaces:**
- Consumes: `ColaImpresion.arrancar()` (Task 5); en `LaTerrazaApp` ya existen `alcance` (un `CoroutineScope` de la aplicación) y `datosListos` (un `Deferred`/`CompletableDeferred` que se completa cuando la base está lista). Comprobarlo con `grep -n "alcance\|datosListos" $M/LaTerrazaApp.kt` antes de tocar nada.
- Produces: nada nuevo para otras tareas.

- [ ] **Step 1: Write the change**

En `LaTerrazaApp.kt`, junto a los demás `@Inject lateinit var`:

```kotlin
    @Inject lateinit var cola: Provider<ColaImpresion>
```

Y al final de `onCreate`:

```kotlin
        // La cola necesita la base abierta; si se para, que quede en el log y la caja siga.
        alcance.launch {
            datosListos.await()
            try {
                cola.get().arrancar()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e("LaTerrazaApp", "La cola de impresión se ha parado", e)
            }
        }
```

Imports: `es.laterraza.tpv.application.impresion.ColaImpresion`, `javax.inject.Provider`, `kotlinx.coroutines.launch` y `android.util.Log` (los que falten).

`Provider` evita que Hilt construya la cola (y abra la base) antes de que los datos estén listos.

- [ ] **Step 2: Build and run the whole battery**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL; Hilt resuelve `ColaImpresion` (necesita `ZoneId`, `CatalogRepository` y `PrintJobRepository` en el grafo: si falta alguno, el error de KSP lo nombra).

- [ ] **Step 3: Commit**

```bash
sed -i 's/\r$//' $M/LaTerrazaApp.kt
file $M/LaTerrazaApp.kt
git add $M/LaTerrazaApp.kt
git commit -m "Impresión: la cola arranca con la aplicación cuando los datos están listos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Elegir las impresoras de cada puesto (caso de uso)

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/CatalogDao.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/GestionDao.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/repo/RoomGestionCartaRepository.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt` (`GestionCartaRepository`, `TipoEvento`, `TipoEntidad`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/impresion/Impresoras.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt` (`CasosGestion`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModel.kt:68`
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt` (`FakeGestionCarta`)
- Modify: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/CasosDePrueba.kt:96`
- Test: `app/src/test/java/es/laterraza/tpv/application/impresion/ImpresorasCasosTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/RoomPrintJobRepositoryTest.kt` (no se toca) y uno nuevo en `RepositoriosRoomTest` o en un fichero propio para el repositorio de Gestión.

**Interfaces:**
- Consumes: `Puesto.impresoraId`, `Puesto.respaldoId` (Task 2); `exigirEncargado`, `nuevoEvento(ids, ts, actor, tipo, tipoEntidad, entidadId, datos)`, `SesionEncargado`, `ErrorCuenta.NoEncontrado(que)`, `ErrorCuenta.TransicionInvalida(detalle)`.
- Produces:
  - `GestionCartaRepository.cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?)`
  - `TipoEvento.PUESTO_CAMBIADO = "STATION_UPDATED"`, `TipoEntidad.PUESTO = "prep_station"`
  - `class ElegirImpresorasPuesto @Inject constructor(tx, gestionCarta, impresoras, sesion, auditoria, reloj, ids)` con `suspend operator fun invoke(puestoId: String, principalId: String?, respaldoId: String?)`
  - `CasosGestion.elegirImpresorasPuesto`

- [ ] **Step 1: Write the failing tests**

Añadir a `ImpresorasCasosTest` (con los imports `es.laterraza.tpv.domain.Ejemplos` y `kotlinx.coroutines.flow.first` si faltan):

```kotlin
    private val elegirPuesto by lazy { ElegirImpresorasPuesto(e.tx, e.gestionCarta, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids) }

    private suspend fun puesto(id: String) = e.gestionCarta.carta().puestos.single { it.id == id }

    @Test
    fun `elegir la principal y el respaldo de un puesto`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        elegirPuesto(Ejemplos.COCINA.id, idCocina, idBarra)
        val p = puesto(Ejemplos.COCINA.id)
        assertEquals(idCocina, p.impresoraId)
        assertEquals(idBarra, p.respaldoId)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.PUESTO_CAMBIADO, ev.tipo)
        assertEquals(TipoEntidad.PUESTO, ev.tipoEntidad)
        assertEquals(Ejemplos.COCINA.id, ev.entidadId)
        assertEquals("Cocina", ev.datos["puesto"])
        assertEquals("Principal: ninguna · Respaldo: ninguna", ev.datos["antes"])
        assertEquals("Principal: Cocina · Respaldo: Barra", ev.datos["despues"])
    }

    @Test
    fun `volver a la de caja y no tocar nada si no cambia`() = runTest {
        val idCocina = guardar(null, cocina)
        elegirPuesto(Ejemplos.COCINA.id, idCocina, null)
        val eventos = e.auditoria.eventos.size
        elegirPuesto(Ejemplos.COCINA.id, idCocina, null)
        assertEquals(eventos, e.auditoria.eventos.size)
        elegirPuesto(Ejemplos.COCINA.id, null, null)
        assertNull(puesto(Ejemplos.COCINA.id).impresoraId)
    }

    @Test
    fun `no vale una de baja, la misma dos veces ni un puesto que no existe`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        esperaError<ErrorCuenta.TransicionInvalida> { elegirPuesto(Ejemplos.COCINA.id, idCocina, idCocina) }
        baja(idCocina)
        esperaError<ErrorCuenta.TransicionInvalida> { elegirPuesto(Ejemplos.COCINA.id, idCocina, null) }
        esperaError<ErrorCuenta.NoEncontrado> { elegirPuesto(Ejemplos.COCINA.id, "imp-x", null) }
        esperaError<ErrorCuenta.NoEncontrado> { elegirPuesto("puesto-x", null, null) }
        assertNull(puesto(Ejemplos.COCINA.id).impresoraId)
    }

    @Test
    fun `sin el PIN no se eligen las de un puesto`() = runTest {
        val idCocina = guardar(null, cocina)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { elegirPuesto(Ejemplos.COCINA.id, idCocina, null) }
    }
```

Y un test de Room para el repositorio de Gestión, en `app/src/test/java/es/laterraza/tpv/data/PuestosGestionRoomTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
class PuestosGestionRoomTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomGestionCartaRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomGestionCartaRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `guardar las impresoras de un puesto se ve al observar`() = runTest {
        repo.cambiarImpresorasPuesto(Ejemplos.COCINA.id, "imp-a", "imp-b")
        val p = repo.observar().first().puestos.single { it.id == Ejemplos.COCINA.id }
        assertEquals("imp-a", p.impresoraId)
        assertEquals("imp-b", p.respaldoId)
        repo.cambiarImpresorasPuesto(Ejemplos.COCINA.id, null, null)
        assertNull(repo.carta().puestos.single { it.id == Ejemplos.COCINA.id }.impresoraId)
    }
}
```

Si `prep_stations.printer_id` tiene clave ajena a `printers`, «imp-a» fallará: en ese caso, insertar antes dos impresoras con `RoomPrinterRepository(db).insertar(Impresora("imp-a", "A", "192.168.1.60", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0))` y su pareja «imp-b» en .61. Si el constructor de `RoomGestionCartaRepository` pide más que `db`, copiarlo de cómo lo construye `RepositoriosRoomTest`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.ImpresorasCasosTest' --tests 'es.laterraza.tpv.data.PuestosGestionRoomTest' -q`
Expected: FAIL de compilación («Unresolved reference: ElegirImpresorasPuesto», «cambiarImpresorasPuesto»).

- [ ] **Step 3: Write minimal implementation**

`application/Puertos.kt`:
- En `GestionCartaRepository`, al final:

```kotlin
    /** La impresora principal y la de respaldo del puesto; null = ninguna. */
    suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?)
```

- En `TipoEvento`, junto a los de impresoras:

```kotlin
    const val PUESTO_CAMBIADO = "STATION_UPDATED"
```

- En `TipoEntidad`, junto a `IMPRESORA`:

```kotlin
    const val PUESTO = "prep_station"
```

Buscar `when` que tengan que conocer los nuevos valores: `grep -rn "TipoEntidad\.\|TipoEvento\.IMPRESORA_BAJA" $M --include=*.kt | grep -v "Puertos.kt"`.

`data/db/CatalogDao.kt`:

```kotlin
    @Query("SELECT * FROM prep_stations ORDER BY name")
    fun observeStations(): Flow<List<PrepStationEntity>>
```

`data/db/GestionDao.kt`:

```kotlin
    @Query("UPDATE prep_stations SET printer_id = :principal, backup_printer_id = :respaldo WHERE id = :id")
    suspend fun updateStationPrinters(id: String, principal: String?, respaldo: String?): Int
```

`data/repo/RoomGestionCartaRepository.kt`:
- En `observar()`, sustituir las dos líneas

```kotlin
        // Los puestos aún no se editan en Gestión: basta leerlos una vez.
        flow { emit(dao.stations()) },
```

por

```kotlin
        dao.observeStations(),
```

  y quitar el import de `kotlinx.coroutines.flow.flow` si ya no se usa.
- Añadir:

```kotlin
    override suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?) {
        check(gestionDao.updateStationPrinters(id, principal, respaldo) == 1) { "puesto que no existe: $id" }
    }
```

  (con el nombre real del DAO de Gestión dentro de esa clase; mirar cómo se llama en sus otras escrituras).

`test/.../application/Fakes.kt`, en `FakeGestionCarta`:

```kotlin
    override suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?) {
        val c = flujo.value
        check(c.puestos.any { it.id == id }) { "puesto que no existe: $id" }
        flujo.value = c.copy(puestos = c.puestos.map { if (it.id == id) it.copy(impresoraId = principal, respaldoId = respaldo) else it })
    }
```

(si el estado de `FakeGestionCarta` no se llama `flujo`, usar el suyo).

`application/impresion/Impresoras.kt`, detrás de `ElegirImpresoraCaja` (imports `es.laterraza.tpv.application.GestionCartaRepository`):

```kotlin
/** §7.4: cada puesto elige su principal y su respaldo entre las activas; sin principal, imprime en la de caja. */
class ElegirImpresorasPuesto @Inject constructor(
    private val tx: Transaccion,
    private val gestionCarta: GestionCartaRepository,
    private val impresoras: PrinterRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(puestoId: String, principalId: String?, respaldoId: String?): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val puesto = gestionCarta.carta().puestos.firstOrNull { it.id == puestoId } ?: throw ErrorCuenta.NoEncontrado("ese puesto")
        for (id in listOfNotNull(principalId, respaldoId)) {
            val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
            if (!i.activa) throw ErrorCuenta.TransicionInvalida("Esa impresora está dada de baja")
        }
        if (principalId != null && principalId == respaldoId) {
            throw ErrorCuenta.TransicionInvalida("La principal y el respaldo no pueden ser la misma")
        }
        if (puesto.impresoraId == principalId && puesto.respaldoId == respaldoId) return@ejecutar
        val antes = fichaPuesto(puesto.impresoraId, puesto.respaldoId)
        val despues = fichaPuesto(principalId, respaldoId)
        gestionCarta.cambiarImpresorasPuesto(puestoId, principalId, respaldoId)
        val datos = buildMap {
            put("puesto", puesto.nombre)
            put("antes", antes)
            put("despues", despues)
            principalId?.let { put("principalId", it) }
            respaldoId?.let { put("respaldoId", it) }
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PUESTO_CAMBIADO, TipoEntidad.PUESTO, puestoId, datos))
    }

    private suspend fun nombre(id: String?) = id?.let { impresoras.impresora(it)?.nombre ?: it } ?: "ninguna"

    private suspend fun fichaPuesto(principal: String?, respaldo: String?) = "Principal: ${nombre(principal)} · Respaldo: ${nombre(respaldo)}"
}
```

`ui/core/gestion/GestionViewModel.kt`, en `CasosGestion`, detrás de `val imprimirPrueba: ImprimirPrueba,`:

```kotlin
    val elegirImpresorasPuesto: ElegirImpresorasPuesto,
```

(con su import).

`test/.../ui/core/gestion/CasosDePrueba.kt`, detrás de la línea 96 (`imprimirPrueba = …`):

```kotlin
    elegirImpresorasPuesto = ElegirImpresorasPuesto(e.tx, e.gestionCarta, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids),
```

(con su import).

`ui/core/gestion/RegistroViewModel.kt`, detrás de la línea 68 (los textos de los eventos de impresoras):

```kotlin
        TipoEvento.PUESTO_CAMBIADO -> "Puesto cambiado"
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.*' --tests 'es.laterraza.tpv.data.*' --tests 'es.laterraza.tpv.ui.*' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
F="$M/data/db/CatalogDao.kt $M/data/db/GestionDao.kt $M/data/repo/RoomGestionCartaRepository.kt $M/application/Puertos.kt $M/application/impresion/Impresoras.kt $M/ui/core/gestion/GestionViewModel.kt $M/ui/core/gestion/RegistroViewModel.kt $T/application/Fakes.kt $T/ui/core/gestion/CasosDePrueba.kt $T/application/impresion/ImpresorasCasosTest.kt $T/data/PuestosGestionRoomTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Gestión: elegir la impresora principal y la de respaldo de cada puesto

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: El diálogo «Puestos» en Sala

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/SalaGestionViewModel.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/SalaGestionPantalla.kt:75`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/Dialogos.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/SalaGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `CasosGestion.gestionCarta.observar(): Flow<CartaGestion>` (con `puestos`), `CasosGestion.consultarImpresoras(): Flow<ImpresorasGestion>` (`impresoras`, `cajaId`, `caja`), `CasosGestion.elegirImpresorasPuesto` (Task 7); `VistaModeloBase` (`mensaje`, `avisar`, `lanzar`, en `ui/core/Comun.kt`); `Elegir(etiqueta, opciones, elegido, error, modifier, alElegir)` (`CartaGestionPantalla.kt:292`, `internal`); `SIN_TOQUE_FUERA` (`Dialogos.kt:38`).
- Produces: `VistaSalaGestion.verPuestos`, `.puestos`, `.impresoras`, `.caja`; `SalaGestionViewModel.abrirPuestos()`, `.cerrarPuestos()`, `.elegirImpresoras(puestoId, principal, respaldo)`; `@Composable fun PuestosDialogo(v: VistaSalaGestion, vm: SalaGestionViewModel)`.

- [ ] **Step 1: Write the failing test**

Añadir a `SalaGestionViewModelTest` (imports `es.laterraza.tpv.domain.impresion.BorradorImpresora`, `kotlinx.coroutines.test.advanceUntilIdle` si faltan):

```kotlin
    @Test
    fun `el diálogo de puestos elige las impresoras y avisa`() = runTest {
        val casos = casosGestion(e)
        val vm = SalaGestionViewModel(casos)
        val idBarra = casos.guardarImpresora(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true))
        val idCocina = casos.guardarImpresora(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        vm.abrirPuestos()
        advanceUntilIdle()
        var v = vm.estado.value
        assertTrue(v.verPuestos)
        assertEquals(setOf("Cocina", "Barra"), v.puestos.map { it.nombre }.toSet())
        assertEquals(setOf(idBarra, idCocina), v.impresoras.map { it.id }.toSet())
        assertEquals(idBarra, v.caja?.id)

        vm.elegirImpresoras(Ejemplos.COCINA.id, idCocina, idBarra)
        advanceUntilIdle()
        v = vm.estado.value
        assertEquals(idCocina, v.puestos.single { it.id == Ejemplos.COCINA.id }.impresoraId)
        assertEquals("Puesto «Cocina» guardado", vm.mensaje.value)

        vm.elegirImpresoras(Ejemplos.COCINA.id, idCocina, idCocina)
        advanceUntilIdle()
        assertEquals("La principal y el respaldo no pueden ser la misma", vm.mensaje.value)

        vm.cerrarPuestos()
        assertFalse(vm.estado.value.verPuestos)
    }
```

Si `lanzar` muestra los errores de otra forma (por ejemplo en un diálogo y no en `mensaje`), ajustar la penúltima comprobación a lo que hace `VistaModeloBase.lanzar` con un `ErrorCuenta.TransicionInvalida`. Si el `stateIn` es `Eagerly` con el dispatcher de `ReglaMain`, `advanceUntilIdle` basta; si no, mirar cómo esperan los otros tests del fichero.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.SalaGestionViewModelTest' -q`
Expected: FAIL de compilación («Unresolved reference: abrirPuestos»).

- [ ] **Step 3: Write minimal implementation**

`SalaGestionViewModel.kt`:
- `VistaSalaGestion` gana, al final de sus parámetros:

```kotlin
    val verPuestos: Boolean = false,
    val puestos: List<Puesto> = emptyList(),
    /** Solo las activas: entre ellas se elige. */
    val impresoras: List<Impresora> = emptyList(),
    val caja: Impresora? = null,
```

  (imports `es.laterraza.tpv.domain.sala.Puesto` y `es.laterraza.tpv.domain.impresion.Impresora`).

- `estado` combina también los puestos y las impresoras:

```kotlin
    val estado: StateFlow<VistaSalaGestion> = combine(
        casos.gestionSala.observar(),
        casos.gestionCarta.observar(),
        casos.consultarImpresoras(),
        local,
    ) { sala, carta, imp, l ->
        // Si la zona elegida se da de baja, se elige la primera.
        val elegida = l.zonaId?.takeIf { id -> sala.zonasActivas.any { it.id == id } } ?: sala.zonasActivas.firstOrNull()?.id
        l.copy(
            sala = sala, zonaId = elegida,
            puestos = carta.puestos.sortedBy { it.nombre },
            impresoras = imp.impresoras.filter { it.activa },
            caja = imp.caja?.takeIf { it.activa },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaSalaGestion())
```

- Funciones nuevas:

```kotlin
    fun abrirPuestos() = fijar { it.copy(verPuestos = true) }

    fun cerrarPuestos() = fijar { it.copy(verPuestos = false) }

    fun elegirImpresoras(puestoId: String, principal: String?, respaldo: String?) = lanzar {
        casos.elegirImpresorasPuesto(puestoId, principal, respaldo)
        val nombre = estado.value.puestos.firstOrNull { it.id == puestoId }?.nombre ?: puestoId
        avisar("Puesto «$nombre» guardado")
    }
```

`Dialogos.kt`, detrás de `PasesDialogo` (imports de `Column`, `Arrangement`, `verticalScroll`, `rememberScrollState`, `Row`, `weight` y `Text` si faltan):

```kotlin
private const val NINGUNA = ""

/** §7.4: la principal y el respaldo de cada puesto. Sin principal, imprime en la de caja. */
@Composable
fun PuestosDialogo(v: VistaSalaGestion, vm: SalaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarPuestos,
    properties = SIN_TOQUE_FUERA,
    title = { Text("Impresoras de los puestos") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val activas = v.impresoras.map { it.id to it.nombre }
            val deCaja = "Ninguna (la de caja: ${v.caja?.nombre ?: "sin elegir"})"
            v.puestos.forEach { p ->
                Text(p.nombre, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Elegir(
                        "Principal", listOf(NINGUNA to deCaja) + activas, p.impresoraId ?: NINGUNA, null, Modifier.weight(1f),
                    ) { vm.elegirImpresoras(p.id, it.ifEmpty { null }, p.respaldoId) }
                    Elegir(
                        "Respaldo", listOf(NINGUNA to "Ninguna") + activas, p.respaldoId ?: NINGUNA, null, Modifier.weight(1f),
                    ) { vm.elegirImpresoras(p.id, p.impresoraId, it.ifEmpty { null }) }
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = vm::cerrarPuestos) { Text("Cerrar") } },
)
```

Si el puesto apunta a una impresora que ya está de baja, no está entre las opciones y `Elegir` mostraría el campo vacío: añadir esa opción con «(de baja)» detrás del nombre para que se vea qué tiene:

```kotlin
            fun opciones(actual: String?, primera: Pair<String, String>) =
                listOf(primera) + activas + listOfNotNull(actual?.takeIf { id -> activas.none { it.first == id } }?.let { it to "$it (de baja)" })
```

y usar `opciones(p.impresoraId, NINGUNA to deCaja)` y `opciones(p.respaldoId, NINGUNA to "Ninguna")` en lugar de las listas de arriba.

`SalaGestionPantalla.kt`:
- Detrás de `OutlinedButton(onClick = vm::nuevaZona, modifier = Modifier.fillMaxWidth()) { Text("Nueva zona") }` (línea 75):

```kotlin
        OutlinedButton(onClick = vm::abrirPuestos, modifier = Modifier.fillMaxWidth()) { Text("Puestos") }
```

- Donde la pantalla pinta sus diálogos (`v.dialogo`, `v.fichaZona`…), añadir:

```kotlin
    if (v.verPuestos) PuestosDialogo(v, vm)
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.*' -q && ./gradlew :app:assembleDebug -q`
Expected: PASS y BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
F="$M/ui/core/gestion/SalaGestionViewModel.kt $M/ui/core/gestion/SalaGestionPantalla.kt $M/ui/core/gestion/Dialogos.kt $T/ui/core/gestion/SalaGestionViewModelTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Gestión: diálogo Puestos en Sala para elegir sus impresoras

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Retoques y batería completa

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/application/impresion/Impresoras.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/domain/impresion/Impresora.kt:43-63`
- Modify: `app/src/main/java/es/laterraza/tpv/domain/impresion/Estados.kt:23-26`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionPantalla.kt:74`
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/ImpresoraTest.kt`, `app/src/test/java/es/laterraza/tpv/domain/impresion/EstadosTest.kt` (nuevo)

**Interfaces:**
- Consumes: todo lo anterior.
- Produces: `fun esIpPrivada(texto: String): Boolean`; `ResultadoPrueba.texto: String`.

- [ ] **Step 1: Tests de la IP de red local y del texto de la prueba**

En `ImpresoraTest.kt`, detrás del test `una IPv4 son cuatro números de 0 a 255 sin ceros delante`:

```kotlin
    @Test
    fun `una IP de red local es 10, 172 de 16 a 31 o 192 168`() {
        listOf("10.0.0.1", "10.255.255.254", "172.16.0.1", "172.31.255.1", "192.168.1.50", "192.168.0.1")
            .forEach { assertTrue(it, esIpPrivada(it)) }
        listOf("92.168.1.113", "8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.1.1", "11.0.0.1", "127.0.0.1", "0.0.0.0", "192.168.1")
            .forEach { assertFalse(it, esIpPrivada(it)) }
    }

    @Test
    fun `el alta no admite una IP fuera de la red local`() {
        assertEquals(
            "Esa IP no es de la red del bar: empieza por 192.168., 10. o 172.16 a 172.31.",
            errores(BorradorImpresora("Barra", "92.168.1.113", "9100", 48))["host"],
        )
        assertEquals("Escribe una IP como 192.168.1.50", errores(BorradorImpresora("Barra", "92.168.1", "9100", 48))["host"])
    }
```

Nuevo `EstadosTest.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Test

class EstadosTest {

    @Test
    fun `la última prueba no repite el estado si dice lo mismo`() {
        assertEquals("Tapa abierta", ResultadoPrueba(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA).texto)
        assertEquals("Sin papel", ResultadoPrueba(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL).texto)
        assertEquals("Impreso (estado: Lista)", ResultadoPrueba(EstadoImpresora.LISTA, ResultadoEnvio.OK).texto)
        assertEquals("No conecta (estado: Sin respuesta)", ResultadoPrueba(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA).texto)
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ImpresoraTest' --tests 'es.laterraza.tpv.domain.impresion.EstadosTest' -q`
Expected: FAIL de compilación («Unresolved reference: esIpPrivada», «Unresolved reference: texto»).

- [ ] **Step 3: Implementar**

En `Impresora.kt`, detrás de `esIpv4`:

```kotlin
/** Las de red local (RFC 1918): 10.x, 172.16 a 172.31.x y 192.168.x. Las impresoras están en la red del bar. */
fun esIpPrivada(texto: String): Boolean {
    if (!esIpv4(texto)) return false
    val (a, b) = texto.split(".").map { it.toInt() }
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}
```

Y en `erroresImpresora`, la rama de la IP queda:

```kotlin
    if (!esIpv4(host)) {
        add(ErrorCampo("host", "Escribe una IP como 192.168.1.50"))
    } else if (!esIpPrivada(host)) {
        add(ErrorCampo("host", "Esa IP no es de la red del bar: empieza por 192.168., 10. o 172.16 a 172.31."))
    } else if (puerto != null && otrasActivas.any { it.host == host && it.puerto == puerto }) {
        add(ErrorCampo("host", "Ya hay otra impresora activa en esa IP y puerto"))
    }
```

En `Estados.kt`, `ResultadoPrueba` queda:

```kotlin
/** La última prueba de una impresora, para enseñarla en su ficha. */
data class ResultadoPrueba(val estado: EstadoImpresora, val envio: ResultadoEnvio) {
    val bien: Boolean get() = envio == ResultadoEnvio.OK

    /** «Tapa abierta», o «Impreso (estado: Lista)» si el estado añade algo. */
    val texto: String get() = if (envio.texto == estado.texto) envio.texto else "${envio.texto} (estado: ${estado.texto})"
}
```

En `ImpresorasGestionPantalla.kt:74`, el texto pasa a `"Última prueba: ${it.texto}"`.

Si otro test del alta (`ImpresorasCasosTest`, `ImpresorasGestionViewModelTest`) da de alta una IP que no es de red local, cambiarla por una de `192.168.1.x`; hoy todos usan `192.168.1.x` o `10.0.0.1`. `EscPosTcpAdapterTest` construye `Impresora` con `127.0.0.1` sin pasar por el alta y no cambia.

- [ ] **Step 4: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.*' --tests 'es.laterraza.tpv.application.impresion.*' --tests 'es.laterraza.tpv.ui.core.gestion.ImpresorasGestionViewModelTest' -q`
Expected: PASS.

- [ ] **Step 5: Retoques de textos**

En `Impresoras.kt`:
- La rama `EstadoImpresora.CON_ERROR -> …` de `ImprimirPrueba` está sangrada con 4 espacios; pasarla a 12, como sus vecinas.
- KDoc de `BajaImpresora`:

```kotlin
/** La baja no toca los puestos: el que la use imprime en la de caja hasta que se le elija otra. */
```

- KDoc de `ImprimirPrueba`:

```kotlin
/**
 * «Imprimir de prueba» (§7.3). Va directa, sin cola ni evento: se quiere saber
 * en el momento si la impresora responde.
 */
```

- [ ] **Step 6: Batería completa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: BUILD SUCCESSFUL, con más tests que los 613 (debug) y 599 (release) de partida y ninguno fallido. Contarlos con `ls app/build/test-results/testDebugUnitTest/*.xml | xargs grep -ho 'tests="[0-9]*"' | awk -F'"' '{s+=$2} END {print s}'` (y lo mismo con `testReleaseUnitTest`).

- [ ] **Step 7: Prueba en la tablet (la hace el usuario o se le pide permiso)**

Instalar la debug sin desinstalar ni borrar datos:

```bash
./gradlew :app:installDebug -q || adb -d install -r app/build/outputs/apk/debug/app-debug.apk
```

Comprobar a mano en la debug `es.laterraza.tpv.debug`:
1. Gestión → Sala → «Puestos»: Cocina con principal la impresora de pruebas; Barra en «Ninguna (la de caja: …)».
2. Abrir una mesa, pedir una ensalada y una caña, enviar: sale una comanda en la impresora de Cocina (Nº, mesa y pase grandes) y otra en la de caja para Barra.
3. Abrir la tapa, enviar otra comanda: no sale; al cerrarla antes de 2 minutos, sale sola.
4. Marchar un pase con «EN ESPERA» y anular una línea enviada (PIN): salen «MARCHA» y «ANULACIÓN · NO PREPARAR».
5. Registro: aparece «Puesto cambiado».
6. Gestión → Impresoras → «Nueva»: con 92.168.1.113 sale «Esa IP no es de la red del bar…»; tras «Imprimir de prueba» con la tapa abierta la ficha dice «Última prueba: Tapa abierta», sin repetirlo.

La release `es.laterraza.tpv` no se toca.

- [ ] **Step 8: Commit**

```bash
F="$M/application/impresion/Impresoras.kt $M/domain/impresion/Impresora.kt $M/domain/impresion/Estados.kt $M/ui/core/gestion/ImpresorasGestionPantalla.kt $T/domain/impresion/ImpresoraTest.kt $T/domain/impresion/EstadosTest.kt"
sed -i 's/\r$//' $F
file $F
git add $F
git commit -m "Impresión: solo IP de red local, la prueba sin repetir el estado y textos tras la cola

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
