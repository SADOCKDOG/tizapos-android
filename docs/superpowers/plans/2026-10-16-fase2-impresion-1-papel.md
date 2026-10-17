# Fase 2 · Entrega 1 «Llegar al papel» — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dar de alta impresoras ESC/POS en Gestión › Impresoras y sacar por la TM-m30III una hoja de prueba con PC858 y la regla de columnas.

**Architecture:** El dominio describe la hoja como un `Documento` de bloques (texto con estilo, raya, salto, corte, cajón) sin saber nada de bytes. Un codificador ESC/POS en `data/impresion` lo pasa a bytes PC858 y un adaptador TCP los manda al puerto 9100 con tiempos fijos. Las impresoras viven en la tabla `printers` (migración 6 → 7, que crea también `print_jobs` para la entrega 2) y se gestionan con casos de uso auditados, como el resto de Gestión.

**Tech Stack:** Kotlin, Compose M3, Room + SQLCipher, Hilt + KSP, JUnit 4, Robolectric, kotlinx-coroutines-test, `java.net.Socket`.

**Spec:** `docs/superpowers/specs/2026-10-16-fase2-impresion-design.md` (§3, §4, §5.2, §6.1, §6.5, §7.3 y §9, entrega 1).

## Global Constraints

- `domain/` y `application/` sin Android, Hilt ni Room; solo `javax.inject.Inject`.
- En `data/db` están prohibidos `@Delete`, `@Query("DELETE` y `OnConflictStrategy.REPLACE` (lo comprueba `SinBorradosTest`). Las impresoras se dan de baja con `is_active`, nunca se borran.
- Toda subida de versión de Room lleva su `Migration` probada en `MigracionTest`. Nunca `fallbackToDestructiveMigration()`.
- Codificación: `ESC @`, `ESC t 19` (PC858), estilos solo con `ESC !`, corte `1D 56 42 00`, cajón `1B 70 00 19 FA`.
- Tiempos del adaptador TCP: 3 s para conectar y 5 s para escribir.
- Validaciones: IPv4 válida, puerto entre 1 y 65535, no dos activas con la misma IP y puerto, la de caja no se desactiva sin elegir otra.
- Textos de la interfaz y de los errores en español, con tildes.
- Los tests usan el PIN de fake «1234» cuando hace falta; nada de datos reales del bar, números de serie ni claves.
- El repositorio usa LF: antes de cada commit, `sed -i 's/\r$//'` en los ficheros tocados y comprobarlos con `file`.
- Pie de cada commit: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- No instalar con `uninstall` ni `pm clear` en la tablet; la release `es.laterraza.tpv` no se toca.

## Entorno

```bash
export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"
R=/c/Users/yo/repo/LA_TERRAZA
M=$R/app/src/main/java/es/laterraza/tpv
T=$R/app/src/test/java/es/laterraza/tpv
```

- Un test: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.MaquetaPruebaTest' -q`
- Batería completa: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q` (antes de empezar: 552 tests en debug y 539 en release).

## Mapa de ficheros

| Fichero | Responsabilidad |
|---|---|
| `domain/impresion/Documento.kt` | `Estilo`, `Bloque`, `Documento` |
| `domain/impresion/Impresora.kt` | `Impresora`, `BorradorImpresora`, `erroresImpresora`, `esIpv4` |
| `domain/impresion/Estados.kt` | `EstadoImpresora`, `ResultadoEnvio`, `ResultadoPrueba`, `ImpresorasGestion` |
| `domain/impresion/Columnas.kt` | `fila` (traída de `Maqueta.kt`) y `cortar` |
| `domain/impresion/Prueba.kt` | `maquetaPrueba`, `CARACTERES_PRUEBA` |
| `application/impresion/PuertosImpresion.kt` | `CodificadorImpresion`, `PrinterPort`, `PrinterRepository` |
| `application/impresion/Impresoras.kt` | casos de uso de Gestión › Impresoras e `ImprimirPrueba` |
| `application/Puertos.kt` | eventos, entidad y ajuste nuevos |
| `data/impresion/EscPosCodificador.kt` | `Documento` → bytes ESC/POS PC858 |
| `data/impresion/EscPosTcpAdapter.kt` | envío y estado por TCP 9100 |
| `data/db/ImpresionEntities.kt` | `PrinterEntity`, `PrintJobEntity` |
| `data/db/PrinterDao.kt` | consultas de `printers` |
| `data/db/Migraciones.kt` | `MIGRACION_6_7` |
| `data/db/PosDatabase.kt` | versión 7 |
| `data/repo/RoomPrinterRepository.kt`, `data/repo/Mapeos.kt` | adaptador de Room |
| `di/RepositoryModule.kt`, `di/ImpresionModule.kt` | bindings de Hilt |
| `ui/core/gestion/ImpresorasGestionViewModel.kt`, `ImpresorasGestionPantalla.kt` | pestaña Impresoras |
| `ui/core/gestion/GestionViewModel.kt`, `GestionPantalla.kt`, `RegistroViewModel.kt`, `ui/core/MainActivity.kt` | cableado |
| `ui/core/ticket/Maqueta.kt` | importa `fila` del dominio |

---

### Task 1: Dominio de impresión

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Documento.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Impresora.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Estados.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Columnas.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/impresion/Prueba.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/ticket/Maqueta.kt` (quitar `fila`, importarla)
- Modify: `app/src/test/java/es/laterraza/tpv/ui/core/ticket/MaquetaTest.kt` (importar `fila`)
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/ImpresoraTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/MaquetaPruebaTest.kt`

**Interfaces:**
- Consumes: `es.laterraza.tpv.domain.carta.ErrorCampo(campo: String, texto: String)`.
- Produces:
  - `Estilo(negrita, dobleAlto, dobleAncho, centrado)`, `Estilo.NORMAL`; `sealed interface Bloque { Texto(texto, estilo), Raya, Salto, Corte, Cajon }`; `Documento(bloques: List<Bloque>)`.
  - `Impresora(id, nombre, host, puerto, columnas, tieneCajon, activa, creadaTs)`, `Impresora.resumen(): String`, `Impresora.borrador(): BorradorImpresora`.
  - `BorradorImpresora(nombre, host, puerto: String, columnas: Int, tieneCajon)`, `aImpresora(id, ts)`, `aplicarA(i)`.
  - `erroresImpresora(b: BorradorImpresora, otrasActivas: List<Impresora>): List<ErrorCampo>`, `esIpv4(texto): Boolean`.
  - `PUERTO_ESC_POS = 9100`, `COLUMNAS_POSIBLES = listOf(48, 42, 40, 33)`.
  - `EstadoImpresora`, `ResultadoEnvio`, `ResultadoPrueba(estado, envio)` con `bien`, `ImpresorasGestion(impresoras, cajaId)` con `caja`.
  - `fila(izq, der, ancho)`, `cortar(texto, ancho)`.
  - `maquetaPrueba(impresora, estado, puestos: List<String>, ts: Long, zona: ZoneId): Documento`, `CARACTERES_PRUEBA`.

- [ ] **Step 1: Escribir los tests que fallan**

`app/src/test/java/es/laterraza/tpv/domain/impresion/ImpresoraTest.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpresoraTest {

    private val barra = Impresora("imp-1", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 0L)
    private fun errores(b: BorradorImpresora, otras: List<Impresora> = emptyList()) =
        erroresImpresora(b, otras).associate { it.campo to it.texto }

    @Test
    fun `una IPv4 son cuatro números de 0 a 255 sin ceros delante`() {
        listOf("192.168.1.50", "10.0.0.1", "0.0.0.0", "255.255.255.255").forEach { assertTrue(it, esIpv4(it)) }
        listOf("", "192.168.1", "192.168.1.256", "192.168.01.5", "a.b.c.d", "192.168.1.50.1", "192.168..1", " 192.168.1.50", "1234.1.1.1")
            .forEach { assertFalse(it, esIpv4(it)) }
    }

    @Test
    fun `un borrador bien escrito no tiene errores`() {
        assertEquals(emptyMap<String, String>(), errores(BorradorImpresora("Barra", " 192.168.1.50 ", "9100", 48, true)))
    }

    @Test
    fun `cada campo mal escrito tiene su texto`() {
        val e = errores(BorradorImpresora(nombre = "  ", host = "192.168.1", puerto = "70000", columnas = 50))
        assertEquals("Escribe un nombre", e["nombre"])
        assertEquals("Escribe una IP como 192.168.1.50", e["host"])
        assertEquals("Puerto entre 1 y 65535", e["puerto"])
        assertEquals("Elige 48, 42, 40 o 33 columnas", e["columnas"])
        assertEquals("Puerto entre 1 y 65535", errores(BorradorImpresora("B", "10.0.0.1", "0"))["puerto"])
        assertEquals("Puerto entre 1 y 65535", errores(BorradorImpresora("B", "10.0.0.1", "abc"))["puerto"])
    }

    @Test
    fun `no puede haber dos activas en la misma IP y puerto`() {
        val b = BorradorImpresora("Cocina", "192.168.1.50", "9100", 48)
        assertEquals("Ya hay otra impresora activa en esa IP y puerto", errores(b, listOf(barra))["host"])
        assertEquals(null, errores(b.copy(puerto = "9101"), listOf(barra))["host"])
    }

    @Test
    fun `el borrador se aplica recortado y conserva id, alta y estado`() {
        val b = BorradorImpresora(" Barra nueva ", " 192.168.1.60 ", " 9101 ", 42, false)
        val i = b.aplicarA(barra.copy(activa = false))
        assertEquals(Impresora("imp-1", "Barra nueva", "192.168.1.60", 9101, 42, false, activa = false, creadaTs = 0L), i)
        assertEquals(Impresora("imp-9", "Barra nueva", "192.168.1.60", 9101, 42, false, activa = true, creadaTs = 7L), b.aImpresora("imp-9", 7L))
        assertEquals(BorradorImpresora("Barra", "192.168.1.50", "9100", 48, true), barra.borrador())
    }

    @Test
    fun `el resumen dice dirección, columnas y cajón`() {
        assertEquals("192.168.1.50:9100 · 48 col · con cajón", barra.resumen())
        assertEquals("192.168.1.50:9100 · 48 col · sin cajón", barra.copy(tieneCajon = false).resumen())
    }

    @Test
    fun `fila y cortar no se pasan del ancho`() {
        assertEquals("IP        10.0.0.1:9100", fila("IP", "10.0.0.1:9100", 23))
        assertEquals("Impresora larg… Caja", fila("Impresora larguísima", "Caja", 20))
        assertEquals("Cocina", cortar("Cocina", 10))
        assertEquals("Cocina ca…", cortar("Cocina caliente", 10))
    }
}
```

`app/src/test/java/es/laterraza/tpv/domain/impresion/MaquetaPruebaTest.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class MaquetaPruebaTest {

    private val barra = Impresora("imp-1", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 0L)
    private val ts = Instant.parse("2026-10-16T08:30:00Z").toEpochMilli()
    private val zona = ZoneId.of("Europe/Madrid")

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }

    @Test
    fun `empieza por el título y acaba en salto y corte`() {
        val d = maquetaPrueba(barra, EstadoImpresora.LISTA, listOf("Barra", "Cocina"), ts, zona)
        assertEquals(Bloque.Texto("PRUEBA DE IMPRESIÓN", Estilo(negrita = true, dobleAlto = true, centrado = true)), d.bloques.first())
        assertEquals(Bloque.Raya, d.bloques[1])
        assertEquals(listOf(Bloque.Salto, Bloque.Corte), d.bloques.takeLast(2))
        assertTrue(d.bloques.none { it == Bloque.Cajon })
    }

    @Test
    fun `lleva los datos de la impresora, los puestos y la fecha`() {
        val t = textos(maquetaPrueba(barra, EstadoImpresora.SIN_RESPUESTA, listOf("Barra", "Cocina"), ts, zona))
        assertTrue(t.contains(fila("Impresora", "Barra", 48)))
        assertTrue(t.contains(fila("IP", "192.168.1.50:9100", 48)))
        assertTrue(t.contains(fila("Columnas", "48", 48)))
        assertTrue(t.contains(fila("Estado", "Sin respuesta", 48)))
        val i = t.indexOf("Puestos que la usan:")
        assertEquals(listOf("  Barra", "  Cocina"), t.subList(i + 1, i + 3))
        assertTrue(t.contains(fila("Fecha", "16/10/2026 10:30", 48)))
    }

    @Test
    fun `sin puestos dice Ninguno`() {
        val t = textos(maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona))
        assertEquals("  Ninguno", t[t.indexOf("Puestos que la usan:") + 1])
    }

    @Test
    fun `lleva los caracteres de PC858 y los tres estilos`() {
        val d = maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona)
        assertEquals("€ ñ Ñ ¿ ¡ á é í ó ú Á É Í Ó Ú ü", CARACTERES_PRUEBA)
        assertEquals(31, CARACTERES_PRUEBA.length)
        assertTrue(d.bloques.contains(Bloque.Texto(CARACTERES_PRUEBA)))
        assertTrue(d.bloques.contains(Bloque.Texto("Negrita", Estilo(negrita = true))))
        assertTrue(d.bloques.contains(Bloque.Texto("Doble alto", Estilo(dobleAlto = true))))
        assertTrue(d.bloques.contains(Bloque.Texto("Doble ancho", Estilo(dobleAncho = true))))
    }

    @Test
    fun `la regla mide justo las columnas de la impresora`() {
        listOf(48, 42, 40, 33).forEach { n ->
            val t = textos(maquetaPrueba(barra.copy(columnas = n), EstadoImpresora.LISTA, emptyList(), ts, zona))
            val unidades = t[t.size - 1]
            val decenas = t[t.size - 2]
            assertEquals(n, unidades.length)
            assertEquals(n, decenas.length)
            assertEquals('1', unidades[0])
            assertEquals('0', unidades[9])
            assertEquals('1', decenas[9])
            assertEquals(' ', decenas[8])
            assertEquals('0' + n % 10, unidades.last())
        }
        val t = textos(maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona))
        assertEquals("         1         2         3         4        ", t[t.size - 2])
        assertEquals("123456789012345678901234567890123456789012345678", t[t.size - 1])
    }

    @Test
    fun `ninguna línea normal se pasa del ancho`() {
        val larga = barra.copy(nombre = "Impresora con un nombre larguísimo que no cabe en el papel", columnas = 33)
        val d = maquetaPrueba(larga, EstadoImpresora.LISTA, listOf("Puesto con un nombre larguísimo que tampoco cabe"), ts, zona)
        d.bloques.filterIsInstance<Bloque.Texto>().filter { it.estilo == Estilo.NORMAL }.forEach {
            assertTrue(it.texto, it.texto.length <= 33)
        }
    }
}
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.*' -q`
Expected: FAIL de compilación («Unresolved reference: Impresora», «maquetaPrueba»…).

- [ ] **Step 3: Escribir el dominio**

`app/src/main/java/es/laterraza/tpv/domain/impresion/Documento.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

/** Cómo sale una línea. Las impresoras ESC/POS lo hacen con un solo `ESC !`. */
data class Estilo(
    val negrita: Boolean = false,
    val dobleAlto: Boolean = false,
    val dobleAncho: Boolean = false,
    val centrado: Boolean = false,
) {
    companion object {
        val NORMAL = Estilo()
    }
}

/** Una pieza del papel. El dominio no sabe de bytes: eso es cosa del codificador. */
sealed interface Bloque {
    /** Una línea; las maquetas se encargan de que quepa en el ancho. */
    data class Texto(val texto: String, val estilo: Estilo = Estilo.NORMAL) : Bloque
    data object Raya : Bloque
    data object Salto : Bloque
    data object Corte : Bloque
    data object Cajon : Bloque
}

/** Lo que se manda a imprimir, de arriba abajo. */
data class Documento(val bloques: List<Bloque>)
```

`app/src/main/java/es/laterraza/tpv/domain/impresion/Impresora.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.carta.ErrorCampo

const val PUERTO_ESC_POS = 9100

/** Columnas de papel que se pueden elegir: 80 mm (48 y 42), 76 mm de matricial (40) y 58 mm (33). */
val COLUMNAS_POSIBLES = listOf(48, 42, 40, 33)

/** Una impresora ESC/POS en la red del bar. No se borra: se da de baja. */
data class Impresora(
    val id: String,
    val nombre: String,
    val host: String,
    val puerto: Int = PUERTO_ESC_POS,
    val columnas: Int,
    val tieneCajon: Boolean,
    val activa: Boolean = true,
    val creadaTs: Long,
) {
    fun resumen(): String = "$host:$puerto · $columnas col · " + if (tieneCajon) "con cajón" else "sin cajón"

    fun borrador() = BorradorImpresora(nombre, host, puerto.toString(), columnas, tieneCajon)
}

/** Lo que se escribe en la ficha; el puerto es texto porque así llega del teclado. */
data class BorradorImpresora(
    val nombre: String = "",
    val host: String = "",
    val puerto: String = PUERTO_ESC_POS.toString(),
    val columnas: Int = 48,
    val tieneCajon: Boolean = false,
) {
    /** Solo para un borrador sin errores. */
    fun aImpresora(id: String, ts: Long) =
        Impresora(id, nombre.trim(), host.trim(), puerto.trim().toInt(), columnas, tieneCajon, activa = true, creadaTs = ts)

    /** Solo para un borrador sin errores: conserva id, alta y si está activa. */
    fun aplicarA(i: Impresora) =
        i.copy(nombre = nombre.trim(), host = host.trim(), puerto = puerto.trim().toInt(), columnas = columnas, tieneCajon = tieneCajon)
}

/** Cuatro números de 0 a 255 separados por puntos, sin ceros a la izquierda. */
fun esIpv4(texto: String): Boolean {
    val partes = texto.split(".")
    return partes.size == 4 && partes.all { p ->
        p.length in 1..3 && p.all { it in '0'..'9' } && (p == "0" || !p.startsWith("0")) && p.toInt() <= 255
    }
}

/** Errores por campo; [otrasActivas] son las demás impresoras activas, para no repetir IP y puerto. */
fun erroresImpresora(b: BorradorImpresora, otrasActivas: List<Impresora>): List<ErrorCampo> = buildList {
    if (b.nombre.isBlank()) add(ErrorCampo("nombre", "Escribe un nombre"))
    val host = b.host.trim()
    val puerto = b.puerto.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    if (!esIpv4(host)) {
        add(ErrorCampo("host", "Escribe una IP como 192.168.1.50"))
    } else if (puerto != null && otrasActivas.any { it.host == host && it.puerto == puerto }) {
        add(ErrorCampo("host", "Ya hay otra impresora activa en esa IP y puerto"))
    }
    if (puerto == null) add(ErrorCampo("puerto", "Puerto entre 1 y 65535"))
    if (b.columnas !in COLUMNAS_POSIBLES) add(ErrorCampo("columnas", "Elige 48, 42, 40 o 33 columnas"))
}
```

`app/src/main/java/es/laterraza/tpv/domain/impresion/Estados.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

/** Lo que contesta la impresora a `DLE EOT`. */
enum class EstadoImpresora(val texto: String) {
    LISTA("Lista"),
    SIN_PAPEL("Sin papel"),
    TAPA_ABIERTA("Tapa abierta"),
    SIN_RESPUESTA("Sin respuesta"),
}

/** Cómo acabó un envío. OK quiere decir que la impresora aceptó los bytes. */
enum class ResultadoEnvio(val texto: String) {
    OK("Impreso"),
    NO_CONECTA("No conecta"),
    TIEMPO_AGOTADO("No responde a tiempo"),
    CORTADO("Conexión cortada"),
    SIN_PAPEL("Sin papel"),
    TAPA_ABIERTA("Tapa abierta"),
}

/** La última prueba de una impresora, para enseñarla en su ficha. */
data class ResultadoPrueba(val estado: EstadoImpresora, val envio: ResultadoEnvio) {
    val bien: Boolean get() = envio == ResultadoEnvio.OK
}

/** Lo que enseña Gestión › Impresoras: todas, y cuál es la de caja. */
data class ImpresorasGestion(val impresoras: List<Impresora>, val cajaId: String?) {
    val caja: Impresora? get() = impresoras.firstOrNull { it.id == cajaId }
}
```

`app/src/main/java/es/laterraza/tpv/domain/impresion/Columnas.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}

/** El texto entero si cabe; si no, cortado con «…» para que mida justo [ancho]. */
fun cortar(texto: String, ancho: Int): String = if (texto.length <= ancho) texto else texto.take(ancho - 1) + "…"
```

`app/src/main/java/es/laterraza/tpv/domain/impresion/Prueba.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Los caracteres que la página PC858 tiene que sacar bien en un ticket en español. */
const val CARACTERES_PRUEBA = "€ ñ Ñ ¿ ¡ á é í ó ú Á É Í Ó Ú ü"

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * La hoja de «Imprimir de prueba» (§7.3): datos de la impresora, estado, puestos
 * que la usan, fecha, caracteres, estilos y una regla de columnas que tiene que
 * llenar justo una línea del papel.
 */
fun maquetaPrueba(impresora: Impresora, estado: EstadoImpresora, puestos: List<String>, ts: Long, zona: ZoneId): Documento {
    val n = impresora.columnas
    return Documento(buildList {
        add(Bloque.Texto("PRUEBA DE IMPRESIÓN", Estilo(negrita = true, dobleAlto = true, centrado = true)))
        add(Bloque.Raya)
        add(Bloque.Texto(fila("Impresora", cortar(impresora.nombre, n - 10), n)))
        add(Bloque.Texto(fila("IP", "${impresora.host}:${impresora.puerto}", n)))
        add(Bloque.Texto(fila("Columnas", n.toString(), n)))
        add(Bloque.Texto(fila("Estado", estado.texto, n)))
        add(Bloque.Texto("Puestos que la usan:"))
        if (puestos.isEmpty()) add(Bloque.Texto("  Ninguno"))
        puestos.forEach { add(Bloque.Texto("  " + cortar(it, n - 2))) }
        add(Bloque.Texto(fila("Fecha", FECHA.format(Instant.ofEpochMilli(ts).atZone(zona)), n)))
        add(Bloque.Raya)
        add(Bloque.Texto(CARACTERES_PRUEBA))
        add(Bloque.Texto("Negrita", Estilo(negrita = true)))
        add(Bloque.Texto("Doble alto", Estilo(dobleAlto = true)))
        add(Bloque.Texto("Doble ancho", Estilo(dobleAncho = true)))
        add(Bloque.Texto((1..n).map { if (it % 10 == 0) '0' + (it / 10) % 10 else ' ' }.joinToString("")))
        add(Bloque.Texto((1..n).map { '0' + it % 10 }.joinToString("")))
        add(Bloque.Salto)
        add(Bloque.Corte)
    })
}
```

- [ ] **Step 4: Llevar `fila` al dominio**

En `app/src/main/java/es/laterraza/tpv/ui/core/ticket/Maqueta.kt`, borrar estas líneas (el comentario y la función, hacia la línea 69):

```kotlin
/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
internal fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}
```

y añadir a sus imports, en orden alfabético:

```kotlin
import es.laterraza.tpv.domain.impresion.fila
```

En `app/src/test/java/es/laterraza/tpv/ui/core/ticket/MaquetaTest.kt`, añadir el mismo import. Comprobar que no queda otro uso sin importar:

Run: `rtk proxy grep -rln "fila(" app/src | xargs rtk proxy grep -L "domain.impresion.fila\|^package es.laterraza.tpv.domain.impresion"`
Expected: ninguna línea de salida.

- [ ] **Step 5: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.*' --tests 'es.laterraza.tpv.ui.core.ticket.*' -q`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/domain/impresion app/src/test/java/es/laterraza/tpv/domain/impresion app/src/main/java/es/laterraza/tpv/ui/core/ticket/Maqueta.kt app/src/test/java/es/laterraza/tpv/ui/core/ticket/MaquetaTest.kt"
find $F -name '*.kt' -exec sed -i 's/\r$//' {} + && find $F -name '*.kt' -exec file {} +
git add $F
git commit -m "Impresión: documento, impresora y hoja de prueba en el dominio

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Codificador ESC/POS con PC858

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/impresion/EscPosCodificador.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/impresion/EscPosCodificadorTest.kt`

**Interfaces:**
- Consumes: `Documento`, `Bloque`, `Estilo`, `Impresora`, `EstadoImpresora`, `ResultadoEnvio` (Task 1).
- Produces:
  - `fun interface CodificadorImpresion { fun codificar(documento: Documento, columnas: Int): ByteArray }`
  - `interface PrinterPort { suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio; suspend fun estado(impresora: Impresora): EstadoImpresora }`
  - `class EscPosCodificador @Inject constructor() : CodificadorImpresion`, con `internal fun byteDe(c: Char): Byte`, `internal fun transliterar(c: Char): Char` e `internal val TABLA_PC858_ALTA: String`.

- [ ] **Step 1: Escribir el test que falla**

`app/src/test/java/es/laterraza/tpv/data/impresion/EscPosCodificadorTest.kt`:

```kotlin
package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.Estilo
import org.junit.Assert.assertEquals
import org.junit.Test

class EscPosCodificadorTest {

    private val cod = EscPosCodificador()
    private val inicio = listOf(0x1B, 0x40, 0x1B, 0x74, 0x13)

    private fun bytes(vararg b: Bloque, columnas: Int = 10): List<Int> =
        cod.codificar(Documento(b.toList()), columnas).map { it.toInt() and 0xFF }

    private fun ascii(s: String) = s.map { it.code }

    @Test
    fun `empieza siempre por ESC arroba y la página PC858`() {
        assertEquals(inicio, bytes())
    }

    @Test
    fun `un texto normal lleva ESC ! 0 y salto de línea`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("Hola") + 0x0A, bytes(Bloque.Texto("Hola")))
    }

    @Test
    fun `los estilos se suman en un solo ESC !`() {
        assertEquals(0x08, bytes(Bloque.Texto("A", Estilo(negrita = true)))[7])
        assertEquals(0x10, bytes(Bloque.Texto("A", Estilo(dobleAlto = true)))[7])
        assertEquals(0x20, bytes(Bloque.Texto("A", Estilo(dobleAncho = true)))[7])
        assertEquals(0x38, bytes(Bloque.Texto("A", Estilo(negrita = true, dobleAlto = true, dobleAncho = true)))[7])
    }

    @Test
    fun `centrado con espacios, y en doble ancho sobre la mitad de columnas`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("    AB") + 0x0A, bytes(Bloque.Texto("AB", Estilo(centrado = true))))
        assertEquals(inicio + listOf(0x1B, 0x21, 0x20) + ascii(" AB") + 0x0A, bytes(Bloque.Texto("AB", Estilo(dobleAncho = true, centrado = true))))
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("ABCDEFGHIJKL") + 0x0A, bytes(Bloque.Texto("ABCDEFGHIJKL", Estilo(centrado = true))))
    }

    @Test
    fun `raya, salto, corte y cajón`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("-".repeat(10)) + 0x0A, bytes(Bloque.Raya))
        assertEquals(inicio + 0x0A, bytes(Bloque.Salto))
        assertEquals(inicio + listOf(0x1D, 0x56, 0x42, 0x00), bytes(Bloque.Corte))
        assertEquals(inicio + listOf(0x1B, 0x70, 0x00, 0x19, 0xFA), bytes(Bloque.Cajon))
    }

    @Test
    fun `la tabla alta de PC858 tiene 128 caracteres distintos`() {
        assertEquals(128, TABLA_PC858_ALTA.length)
        assertEquals(128, TABLA_PC858_ALTA.toSet().size)
    }

    @Test
    fun `los caracteres del español van a su byte de PC858`() {
        mapOf(
            '€' to 0xD5, 'ñ' to 0xA4, 'Ñ' to 0xA5, '¿' to 0xA8, '¡' to 0xAD,
            'á' to 0xA0, 'é' to 0x82, 'í' to 0xA1, 'ó' to 0xA2, 'ú' to 0xA3,
            'Á' to 0xB5, 'É' to 0x90, 'Í' to 0xD6, 'Ó' to 0xE0, 'Ú' to 0xE9,
            'ü' to 0x81, 'Ü' to 0x9A, 'ç' to 0x87, 'º' to 0xA7, '·' to 0xFA,
        ).forEach { (c, b) -> assertEquals("$c", b, byteDe(c).toInt() and 0xFF) }
        assertEquals('A'.code, byteDe('A').toInt())
        assertEquals(' '.code, byteDe(' ').toInt())
    }

    @Test
    fun `lo que no está en PC858 se cambia por un solo carácter`() {
        assertEquals('\'', transliterar('’'))
        assertEquals('\'', transliterar('‘'))
        assertEquals('"', transliterar('“'))
        assertEquals('"', transliterar('„'))
        assertEquals('-', transliterar('—'))
        assertEquals('-', transliterar('–'))
        assertEquals('.', transliterar('…'))
        assertEquals(' ', transliterar('\t'))
        assertEquals(' ', transliterar('\n'))
        assertEquals('z', transliterar('ź'))
        assertEquals('?', transliterar('Ł'))
        assertEquals('?', transliterar('漢'))
    }

    @Test
    fun `un texto ocupa en bytes lo mismo que en caracteres`() {
        val t = "“Café”—Łódź…\tñ"
        val b = bytes(Bloque.Texto(t), columnas = 48)
        assertEquals(inicio.size + 3 + t.length + 1, b.size)
        assertEquals(listOf('"'.code, 'C'.code, 'a'.code, 'f'.code, 0x82, '"'.code, '-'.code, '?'.code, 0xA2, 'd'.code, 'z'.code, '.'.code, ' '.code, 0xA4), b.subList(8, 8 + t.length))
    }
}
```

- [ ] **Step 2: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.impresion.EscPosCodificadorTest' -q`
Expected: FAIL de compilación («Unresolved reference: EscPosCodificador»).

- [ ] **Step 3: Escribir los puertos y el codificador**

`app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio

/** Pasa un documento a los bytes que entiende la impresora. */
fun interface CodificadorImpresion {
    fun codificar(documento: Documento, columnas: Int): ByteArray
}

/** La impresora de verdad. Nunca lanza: lo que falle vuelve como resultado o estado. */
interface PrinterPort {
    suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio
    suspend fun estado(impresora: Impresora): EstadoImpresora
}
```

`app/src/main/java/es/laterraza/tpv/data/impresion/EscPosCodificador.kt`:

```kotlin
package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.Estilo
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import javax.inject.Inject

private const val ESC: Byte = 0x1B
private const val LF: Int = 0x0A
private val INICIO = byteArrayOf(ESC, 0x40, ESC, 0x74, 19)
private val CORTE = byteArrayOf(0x1D, 0x56, 0x42, 0x00)
private val CAJON = byteArrayOf(ESC, 0x70, 0x00, 0x19, 0xFA.toByte())

/** Los caracteres de 0x80 a 0xFF de la página 858 (la 850 con € en 0xD5), fila a fila. */
internal val TABLA_PC858_ALTA: String =
    "ÇüéâäàåçêëèïîìÄÅ" +
        "ÉæÆôöòûùÿÖÜø£Ø×ƒ" +
        "áíóúñÑªº¿®¬½¼¡«»" +
        "░▒▓│┤ÁÂÀ©╣║╗╝¢¥┐" +
        "└┴┬├─┼ãÃ╚╔╩╦╠═╬¤" +
        "ðÐÊËÈ€ÍÎÏ┘┌█▄¦Ì▀" +
        "ÓßÔÒõÕµþÞÚÛÙýÝ¯´" +
        "­±‗¾¶§÷¸°¨·¹³²■ "

/**
 * ESC/POS para la TM-m30III y la TM-U220IIB (§6.1): `ESC @`, `ESC t 19`,
 * estilos solo con `ESC !` (lo entienden las dos), corte parcial con avance y
 * pulso de cajón. Cada carácter es un byte: lo que no está en PC858 se cambia por
 * otro, uno por uno, para no descuadrar las columnas de las maquetas.
 */
class EscPosCodificador @Inject constructor() : CodificadorImpresion {

    override fun codificar(documento: Documento, columnas: Int): ByteArray {
        val salida = ByteArrayOutputStream()
        salida.write(INICIO)
        documento.bloques.forEach { b ->
            when (b) {
                is Bloque.Texto -> linea(salida, modo(b.estilo), colocar(b.texto, b.estilo, columnas))
                Bloque.Raya -> linea(salida, 0, "-".repeat(columnas))
                Bloque.Salto -> salida.write(LF)
                Bloque.Corte -> salida.write(CORTE)
                Bloque.Cajon -> salida.write(CAJON)
            }
        }
        return salida.toByteArray()
    }

    private fun linea(salida: ByteArrayOutputStream, modo: Int, texto: String) {
        salida.write(byteArrayOf(ESC, 0x21, modo.toByte()))
        salida.write(ByteArray(texto.length) { byteDe(texto[it]) })
        salida.write(LF)
    }

    private fun modo(e: Estilo): Int =
        (if (e.negrita) 0x08 else 0) or (if (e.dobleAlto) 0x10 else 0) or (if (e.dobleAncho) 0x20 else 0)

    /** En doble ancho cada carácter ocupa dos columnas, así que se centra sobre la mitad. */
    private fun colocar(texto: String, e: Estilo, columnas: Int): String {
        if (!e.centrado) return texto
        val ancho = if (e.dobleAncho) columnas / 2 else columnas
        return if (texto.length >= ancho) texto else " ".repeat((ancho - texto.length) / 2) + texto
    }
}

/** El byte de PC858 de [c]; si no tiene, el de su sustituto. */
internal fun byteDe(c: Char): Byte {
    if (c.code in 0x20..0x7E) return c.code.toByte()
    val i = TABLA_PC858_ALTA.indexOf(c)
    if (i >= 0) return (0x80 + i).toByte()
    return transliterar(c).code.toByte()
}

/** Un carácter ASCII que ocupa el sitio de [c]: comillas rectas, guion, punto, la letra sin tilde o «?». */
internal fun transliterar(c: Char): Char = when (c) {
    '‘', '’', '‚', '‛' -> '\''
    '“', '”', '„' -> '"'
    '–', '—' -> '-'
    '…' -> '.'
    else -> if (c.code < 0x20 || c.code == 0x7F) {
        ' '
    } else {
        Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull { it.code in 0x20..0x7E } ?: '?'
    }
}
```

- [ ] **Step 4: Comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.impresion.EscPosCodificadorTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/application/impresion app/src/main/java/es/laterraza/tpv/data/impresion app/src/test/java/es/laterraza/tpv/data/impresion"
find $F -name '*.kt' -exec sed -i 's/\r$//' {} + && find $F -name '*.kt' -exec file {} +
git add $F
git commit -m "Impresión: codificador ESC/POS con PC858

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Tablas `printers` y `print_jobs`, migración 6 → 7

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/db/ImpresionEntities.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/db/PrinterDao.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/Migraciones.kt` (añadir `MIGRACION_6_7` al final)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt`
- Create (generado): `app/schemas/es.laterraza.tpv.data.db.PosDatabase/7.json`
- Test: `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt`

**Interfaces:**
- Consumes: nada de tareas anteriores.
- Produces:
  - `PrinterEntity(id, name, host, port: Int, columns: Int, hasDrawer: Boolean, isActive: Boolean, createdTs: Long)`.
  - `PrintJobEntity(...)` sin DAO (la usa la entrega 2).
  - `PrinterDao`: `observeAll(): Flow<List<PrinterEntity>>`, `all(): List<PrinterEntity>`, `byId(id): PrinterEntity?`, `insert(row)`, `update(row)`, `stationsUsing(id): List<String>`.
  - `PosDatabase.printers(): PrinterDao`, `MIGRACION_6_7`.

- [ ] **Step 1: Escribir el test de la migración que falla**

En `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt`, añadir el import junto a los demás:

```kotlin
import es.laterraza.tpv.data.db.MIGRACION_6_7
```

y este test al final de la clase:

```kotlin
    @Test
    fun `de la 6 a la 7 crea impresoras y trabajos vacíos y deja los puestos como estaban`() {
        ayudante.createDatabase(nombre, 6).apply {
            execSQL(
                "INSERT INTO prep_stations (id, name, printer_id, backup_printer_id, notify_bar_orders, is_kitchen) " +
                    "VALUES ('puesto-cocina', 'Cocina', NULL, NULL, 1, 1), ('puesto-barra', 'Barra', NULL, NULL, 0, 0)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 7, true, MIGRACION_6_7)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf("puesto-barra:Barra:NULL:0", "puesto-cocina:Cocina:NULL:1"),
            texto("SELECT id || ':' || name || ':' || COALESCE(printer_id, 'NULL') || ':' || is_kitchen FROM prep_stations ORDER BY id"),
        )
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM printers"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM print_jobs"))
        db.close()
    }
```

- [ ] **Step 2: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.MigracionTest' -q`
Expected: FAIL de compilación («Unresolved reference: MIGRACION_6_7»).

- [ ] **Step 3: Escribir entidades, DAO y migración**

`app/src/main/java/es/laterraza/tpv/data/db/ImpresionEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una impresora ESC/POS por TCP. No se borra: `is_active` a 0 es la baja. */
@Entity(tableName = "printers")
data class PrinterEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "host") val host: String,
    @ColumnInfo(name = "port") val port: Int,
    @ColumnInfo(name = "columns") val columns: Int,
    @ColumnInfo(name = "has_drawer") val hasDrawer: Boolean,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
)

/**
 * Un trabajo de la cola de impresión (§4). La tabla nace en la versión 7 para no
 * migrar dos veces; la usa la entrega 2. `kind` y `status` son los nombres de
 * los enum del dominio.
 */
@Entity(
    tableName = "print_jobs",
    indices = [Index(value = ["status", "next_attempt_ts"]), Index(value = ["source_id"])],
)
data class PrintJobEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "station_id") val stationId: String?,
    @ColumnInfo(name = "is_copy") val isCopy: Boolean,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "attempts") val attempts: Int,
    @ColumnInfo(name = "next_attempt_ts") val nextAttemptTs: Long,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "diverted") val diverted: Boolean,
    @ColumnInfo(name = "printed_on_printer_id") val printedOnPrinterId: String?,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "printed_ts") val printedTs: Long?,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
)
```

`app/src/main/java/es/laterraza/tpv/data/db/PrinterDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PrinterDao {
    /** Las activas primero; dentro, por nombre. */
    @Query("SELECT * FROM printers ORDER BY is_active DESC, name, created_ts")
    fun observeAll(): Flow<List<PrinterEntity>>

    @Query("SELECT * FROM printers ORDER BY is_active DESC, name, created_ts")
    suspend fun all(): List<PrinterEntity>

    @Query("SELECT * FROM printers WHERE id = :id")
    suspend fun byId(id: String): PrinterEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: PrinterEntity)

    @Update
    suspend fun update(row: PrinterEntity)

    /** Los puestos que la tienen como principal o de respaldo. */
    @Query("SELECT name FROM prep_stations WHERE printer_id = :id OR backup_printer_id = :id ORDER BY name")
    suspend fun stationsUsing(id: String): List<String>
}
```

Al final de `app/src/main/java/es/laterraza/tpv/data/db/Migraciones.kt`:

```kotlin

/** Impresión: impresoras y cola de trabajos, las dos vacías. Los puestos no cambian. */
val MIGRACION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `printers` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `host` TEXT NOT NULL, " +
                "`port` INTEGER NOT NULL, `columns` INTEGER NOT NULL, `has_drawer` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, " +
                "`created_ts` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `print_jobs` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `source_id` TEXT NOT NULL, " +
                "`station_id` TEXT, `is_copy` INTEGER NOT NULL, `status` TEXT NOT NULL, `attempts` INTEGER NOT NULL, " +
                "`next_attempt_ts` INTEGER NOT NULL, `last_error` TEXT, `diverted` INTEGER NOT NULL, `printed_on_printer_id` TEXT, " +
                "`created_ts` INTEGER NOT NULL, `printed_ts` INTEGER, `created_by_employee_id` TEXT NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_jobs_status_next_attempt_ts` ON `print_jobs` (`status`, `next_attempt_ts`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_jobs_source_id` ON `print_jobs` (`source_id`)")
    }
}
```

- [ ] **Step 4: Subir `PosDatabase` a la versión 7**

En `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt`:

1. Tras `IssuerVersionEntity::class,` añadir:

```kotlin
        // Impresión (versión 7)
        PrinterEntity::class,
        PrintJobEntity::class,
```

2. Tras el comentario de la versión 6 añadir:

```kotlin
    // Versión 7: impresoras y cola de impresión (ver `MIGRACION_6_7`).
```

3. Cambiar `version = 6,` por `version = 7,`.
4. Tras `abstract fun issuers(): IssuerDao` añadir `abstract fun printers(): PrinterDao`.
5. Cambiar `.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4, MIGRACION_4_5, MIGRACION_5_6)` por `.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4, MIGRACION_4_5, MIGRACION_5_6, MIGRACION_6_7)`.

- [ ] **Step 5: Generar el esquema 7 y contrastarlo con la migración**

Run: `./gradlew :app:kspDebugKotlin -q && rtk proxy grep -n '"createSql"' app/schemas/es.laterraza.tpv.data.db.PosDatabase/7.json | grep -i "printers\|print_jobs"`
Expected: existe `7.json` y sus `createSql` de `printers`, `print_jobs` y los dos índices coinciden, columna a columna y en el mismo orden, con el SQL de `MIGRACION_6_7` (cambiando `${TABLE_NAME}` por el nombre de la tabla). Si no coinciden, corregir la migración, nunca el JSON.

- [ ] **Step 6: Comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.*' -q`
Expected: PASS, incluidos `MigracionTest` y `SinBorradosTest`.

- [ ] **Step 7: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/data/db/ImpresionEntities.kt app/src/main/java/es/laterraza/tpv/data/db/PrinterDao.kt app/src/main/java/es/laterraza/tpv/data/db/Migraciones.kt app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt app/schemas/es.laterraza.tpv.data.db.PosDatabase/7.json app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt"
sed -i 's/\r$//' $F && file $F
git add $F
git commit -m "Impresión: tablas de impresoras y cola, migración 6 a 7

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Repositorio de impresoras, eventos y fakes

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt` (añadir `PrinterRepository`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt` (eventos, entidad, ajuste)
- Modify: `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomPrinterRepository.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt`
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/RoomPrinterRepositoryTest.kt`

**Interfaces:**
- Consumes: `Impresora` (Task 1), `PrinterPort`, `CodificadorImpresion` (Task 2), `PrinterDao`, `PrinterEntity`, `PosDatabase.printers()` (Task 3).
- Produces:
  - `interface PrinterRepository { fun observar(): Flow<List<Impresora>>; suspend fun todas(): List<Impresora>; suspend fun impresora(id: String): Impresora?; suspend fun insertar(i: Impresora); suspend fun actualizar(i: Impresora); suspend fun puestosQueUsan(id: String): List<String> }`
  - `TipoEvento.IMPRESORA_CREADA`, `IMPRESORA_CAMBIADA`, `IMPRESORA_BAJA`, `IMPRESORA_RECUPERADA`, `CAJON_ABIERTO`, `TICKET_REIMPRESO`; `TipoEntidad.IMPRESORA`; `Ajuste.IMPRESORA_CAJA`.
  - `RoomPrinterRepository @Inject constructor(db: PosDatabase)`.
  - Fakes: `FakeImpresoras` (`flujo: MutableStateFlow<List<Impresora>>`, `puestos: MutableMap<String, List<String>>`), `FakePrinterPort` (`estado`, `resultado`, `envios: MutableList<Pair<String, ByteArray>>`, `consultas: Int`), `FakeCodificador` (`ultimo: Documento?`, devuelve `byteArrayOf(1, 2, 3)`); en `Escenario`: `impresoras`, `impresion`, `codificador`.

- [ ] **Step 1: Escribir el test del repositorio que falla**

`app/src/test/java/es/laterraza/tpv/data/RoomPrinterRepositoryTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.domain.impresion.Impresora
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
class RoomPrinterRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomPrinterRepository

    private val barra = Impresora("imp-barra", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 1L)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", 9100, 40, tieneCajon = false, activa = true, creadaTs = 2L)

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomPrinterRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `guarda y devuelve la impresora tal cual`() = runBlocking<Unit> {
        repo.insertar(barra)
        assertEquals(barra, repo.impresora("imp-barra"))
        assertNull(repo.impresora("no-existe"))
    }

    @Test
    fun `las activas primero y por nombre`() = runBlocking<Unit> {
        repo.insertar(cocina)
        repo.insertar(barra.copy(activa = false))
        repo.insertar(barra.copy(id = "imp-aux", nombre = "Auxiliar", host = "192.168.1.52"))
        assertEquals(listOf("Auxiliar", "Cocina", "Barra"), repo.todas().map { it.nombre })
        assertEquals(listOf("Auxiliar", "Cocina", "Barra"), repo.observar().first().map { it.nombre })
    }

    @Test
    fun `actualizar cambia los datos y la baja no borra`() = runBlocking<Unit> {
        repo.insertar(barra)
        repo.actualizar(barra.copy(nombre = "Barra nueva", puerto = 9101, activa = false))
        assertEquals(barra.copy(nombre = "Barra nueva", puerto = 9101, activa = false), repo.impresora("imp-barra"))
        assertEquals(1, repo.todas().size)
    }

    @Test
    fun `dice qué puestos la usan, de principal o de respaldo`() = runBlocking<Unit> {
        cargarFixture(db)
        repo.insertar(barra)
        db.openHelper.writableDatabase.execSQL("UPDATE prep_stations SET printer_id = 'imp-barra' WHERE id = 'puesto-barra'")
        db.openHelper.writableDatabase.execSQL("UPDATE prep_stations SET backup_printer_id = 'imp-barra' WHERE id = 'puesto-cocina'")
        assertEquals(listOf("Barra", "Cocina"), repo.puestosQueUsan("imp-barra"))
        assertEquals(emptyList<String>(), repo.puestosQueUsan("imp-cocina"))
    }
}
```

- [ ] **Step 2: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.RoomPrinterRepositoryTest' -q`
Expected: FAIL de compilación («Unresolved reference: RoomPrinterRepository»).

- [ ] **Step 3: Añadir el puerto del repositorio**

Al final de `app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt`, y añadiendo `import kotlinx.coroutines.flow.Flow` a sus imports:

```kotlin

/** Las impresoras dadas de alta. Las transacciones las abre el caso de uso. */
interface PrinterRepository {
    /** Las activas primero; dentro, por nombre. */
    fun observar(): Flow<List<Impresora>>
    suspend fun todas(): List<Impresora>
    suspend fun impresora(id: String): Impresora?
    suspend fun insertar(i: Impresora)
    suspend fun actualizar(i: Impresora)

    /** Los nombres de los puestos que la tienen como principal o de respaldo. */
    suspend fun puestosQueUsan(id: String): List<String>
}
```

- [ ] **Step 4: Eventos, entidad y ajuste nuevos**

En `app/src/main/java/es/laterraza/tpv/application/Puertos.kt`:

1. En `object TipoEvento`, tras `const val PASE_RECUPERADO = "COURSE_REACTIVATED"`:

```kotlin
    const val IMPRESORA_CREADA = "PRINTER_CREATED"
    const val IMPRESORA_CAMBIADA = "PRINTER_UPDATED"
    const val IMPRESORA_BAJA = "PRINTER_DEACTIVATED"
    const val IMPRESORA_RECUPERADA = "PRINTER_REACTIVATED"
    const val CAJON_ABIERTO = "DRAWER_OPENED"
    const val TICKET_REIMPRESO = "TICKET_REPRINTED"
```

2. En `object TipoEntidad`, tras `const val PASE = "course"`:

```kotlin
    const val IMPRESORA = "printer"
```

3. En `object Ajuste`, tras `CIERRE_GESTION_MIN`:

```kotlin

    /** Id de la impresora de caja: ticket, precuenta y cajón (§4). Null hasta dar de alta la primera. */
    const val IMPRESORA_CAJA = "receipt_printer_id"
```

- [ ] **Step 5: Mapeos y repositorio de Room**

Al final de `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt` (añadiendo los imports `es.laterraza.tpv.data.db.PrinterEntity` y `es.laterraza.tpv.domain.impresion.Impresora`):

```kotlin

internal fun PrinterEntity.aDominio() = Impresora(id, name, host, port, columns, hasDrawer, isActive, createdTs)

internal fun Impresora.aEntidad() = PrinterEntity(id, nombre, host, puerto, columnas, tieneCajon, activa, creadaTs)
```

`app/src/main/java/es/laterraza/tpv/data/repo/RoomPrinterRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.impresion.Impresora
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomPrinterRepository @Inject constructor(db: PosDatabase) : PrinterRepository {
    private val dao = db.printers()

    override fun observar(): Flow<List<Impresora>> = dao.observeAll().map { filas -> filas.map { it.aDominio() } }
    override suspend fun todas(): List<Impresora> = dao.all().map { it.aDominio() }
    override suspend fun impresora(id: String): Impresora? = dao.byId(id)?.aDominio()
    override suspend fun insertar(i: Impresora) = dao.insert(i.aEntidad())
    override suspend fun actualizar(i: Impresora) = dao.update(i.aEntidad())
    override suspend fun puestosQueUsan(id: String): List<String> = dao.stationsUsing(id)
}
```

En `app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt`, añadir los imports `es.laterraza.tpv.application.impresion.PrinterRepository` y `es.laterraza.tpv.data.repo.RoomPrinterRepository`, y tras el binding de `gestionSala`:

```kotlin
    @Binds abstract fun impresoras(impl: RoomPrinterRepository): PrinterRepository
```

- [ ] **Step 6: Comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.RoomPrinterRepositoryTest' -q`
Expected: PASS.

- [ ] **Step 7: Fakes para los casos de uso**

En `app/src/test/java/es/laterraza/tpv/application/Fakes.kt`, añadir los imports:

```kotlin
import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
```

y tras `class FakeEmisores`:

```kotlin
class FakeImpresoras : PrinterRepository {
    val flujo = MutableStateFlow<List<Impresora>>(emptyList())

    /** Puestos que usan cada impresora, por id. */
    val puestos = mutableMapOf<String, List<String>>()

    private fun ordenadas(l: List<Impresora>) = l.sortedWith(compareBy<Impresora>({ !it.activa }, { it.nombre }, { it.creadaTs }))
    override fun observar(): Flow<List<Impresora>> = flujo.map { ordenadas(it) }
    override suspend fun todas(): List<Impresora> = ordenadas(flujo.value)
    override suspend fun impresora(id: String): Impresora? = flujo.value.firstOrNull { it.id == id }
    override suspend fun insertar(i: Impresora) {
        check(flujo.value.none { it.id == i.id }) { "impresora repetida: ${i.id}" }
        flujo.value = flujo.value + i
    }
    override suspend fun actualizar(i: Impresora) {
        check(flujo.value.any { it.id == i.id }) { "impresora que no existe: ${i.id}" }
        flujo.value = flujo.value.map { if (it.id == i.id) i else it }
    }
    override suspend fun puestosQueUsan(id: String): List<String> = puestos[id].orEmpty()
}

class FakePrinterPort : PrinterPort {
    var estado = EstadoImpresora.LISTA
    var resultado = ResultadoEnvio.OK
    var consultas = 0
    val envios = mutableListOf<Pair<String, ByteArray>>()

    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio {
        envios += impresora.id to bytes
        return resultado
    }

    override suspend fun estado(impresora: Impresora): EstadoImpresora {
        consultas++
        return estado
    }
}

class FakeCodificador : CodificadorImpresion {
    var ultimo: Documento? = null
    var columnas: Int? = null
    override fun codificar(documento: Documento, columnas: Int): ByteArray {
        ultimo = documento
        this.columnas = columnas
        return byteArrayOf(1, 2, 3)
    }
}
```

En `class Escenario`, tras `val cobrar = ...`:

```kotlin
    val impresoras = FakeImpresoras()
    val impresion = FakePrinterPort()
    val codificador = FakeCodificador()
```

- [ ] **Step 8: Comprobar que todo compila y pasa**

Run: `./gradlew :app:testDebugUnitTest -q`
Expected: PASS (las pruebas que ya había siguen pasando).

- [ ] **Step 9: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/application/impresion/PuertosImpresion.kt app/src/main/java/es/laterraza/tpv/application/Puertos.kt app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt app/src/main/java/es/laterraza/tpv/data/repo/RoomPrinterRepository.kt app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt app/src/test/java/es/laterraza/tpv/application/Fakes.kt app/src/test/java/es/laterraza/tpv/data/RoomPrinterRepositoryTest.kt"
sed -i 's/\r$//' $F && file $F
git add $F
git commit -m "Impresión: repositorio de impresoras, eventos y fakes

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Adaptador TCP 9100

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapter.kt`
- Create: `app/src/main/java/es/laterraza/tpv/di/ImpresionModule.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/impresion/ImpresoraFalsa.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapterTest.kt`

**Interfaces:**
- Consumes: `PrinterPort`, `CodificadorImpresion` (Task 2), `EscPosCodificador` (Task 2), `Impresora`, `EstadoImpresora`, `ResultadoEnvio` (Task 1).
- Produces: `class EscPosTcpAdapter(tiempos: Tiempos) : PrinterPort` con `@Inject constructor()`, `data class Tiempos(conectarMs: Int = 3000, escribirMs: Long = 5000, leerMs: Int = 1500)` anidada, `internal fun estadoDe(offline: Int, papel: Int): EstadoImpresora`; Hilt une `PrinterPort` y `CodificadorImpresion`.

- [ ] **Step 1: Escribir la impresora falsa**

`app/src/test/java/es/laterraza/tpv/data/impresion/ImpresoraFalsa.kt`:

```kotlin
package es.laterraza.tpv.data.impresion

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Un servidor en loopback que hace de impresora ESC/POS. Atiende una conexión
 * cada vez y guarda lo recibido en cada una cuando se cierra.
 *
 * @param offline respuesta a `DLE EOT 2`; null es no contestar.
 * @param papel respuesta a `DLE EOT 4`; null es no contestar.
 * @param cortarTras si no es null, corta con RST tras recibir esos bytes.
 * @param sinLeer acepta la conexión y no lee nada, para llenar el búfer del cliente.
 */
class ImpresoraFalsa(
    private val offline: Int? = 0x12,
    private val papel: Int? = 0x12,
    private val cortarTras: Int? = null,
    private val sinLeer: Boolean = false,
) : AutoCloseable {

    private val servidor = ServerSocket().apply {
        receiveBufferSize = 1024
        bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
    }
    private val recibidos = LinkedBlockingQueue<ByteArray>()

    val host: String = InetAddress.getLoopbackAddress().hostAddress!!
    val puerto: Int = servidor.localPort

    init {
        thread(isDaemon = true, name = "impresora-falsa-$puerto") {
            while (!servidor.isClosed) {
                val s = try { servidor.accept() } catch (e: IOException) { break }
                atender(s)
            }
        }
    }

    private fun atender(s: Socket) {
        val datos = ByteArrayOutputStream()
        try {
            if (sinLeer) {
                while (!servidor.isClosed) Thread.sleep(20)
                return
            }
            val entrada = s.getInputStream()
            val salida = s.getOutputStream()
            var previo2 = -1
            var previo1 = -1
            while (true) {
                val b = entrada.read()
                if (b < 0) break
                datos.write(b)
                if (cortarTras != null && datos.size() >= cortarTras) {
                    s.setSoLinger(true, 0)
                    break
                }
                if (previo2 == 0x10 && previo1 == 0x04) {
                    val respuesta = when (b) {
                        2 -> offline
                        4 -> papel
                        else -> null
                    }
                    if (respuesta != null) {
                        salida.write(respuesta)
                        salida.flush()
                    }
                }
                previo2 = previo1
                previo1 = b
            }
        } catch (e: IOException) {
            // El cliente cortó: se guarda lo que llegó.
        } finally {
            try { s.close() } catch (e: IOException) { }
            recibidos.put(datos.toByteArray())
        }
    }

    /** Lo recibido en la siguiente conexión terminada; falla si no llega en 2 s. */
    fun siguiente(): ByteArray = recibidos.poll(2, TimeUnit.SECONDS) ?: error("la impresora falsa no recibió nada")

    override fun close() = servidor.close()
}
```

- [ ] **Step 2: Escribir el test que falla**

`app/src/test/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapterTest.kt`:

```kotlin
package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket

class EscPosTcpAdapterTest {

    private val falsas = mutableListOf<ImpresoraFalsa>()
    private val rapido = EscPosTcpAdapter(EscPosTcpAdapter.Tiempos(conectarMs = 1000, escribirMs = 5000, leerMs = 300))

    private fun falsa(f: ImpresoraFalsa) = f.also { falsas += it }
    private fun impresora(f: ImpresoraFalsa) = Impresora("imp-${f.puerto}", "Falsa", f.host, f.puerto, 48, tieneCajon = false, creadaTs = 0L)

    @After
    fun cerrar() = falsas.forEach { it.close() }

    @Test
    fun `manda los bytes tal cual`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa())
        val bytes = byteArrayOf(0x1B, 0x40, 0x41, 0x0A, 0x1D, 0x56, 0x42, 0x00)
        assertEquals(ResultadoEnvio.OK, rapido.enviar(impresora(f), bytes))
        assertArrayEquals(bytes, f.siguiente())
    }

    @Test
    fun `el estado lee DLE EOT 2 y 4`() = runBlocking<Unit> {
        assertEquals(EstadoImpresora.LISTA, rapido.estado(impresora(falsa(ImpresoraFalsa()))))
        assertEquals(EstadoImpresora.SIN_PAPEL, rapido.estado(impresora(falsa(ImpresoraFalsa(papel = 0x12 or 0x60)))))
        assertEquals(EstadoImpresora.SIN_PAPEL, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x20)))))
        assertEquals(EstadoImpresora.TAPA_ABIERTA, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x04)))))
        val f = falsa(ImpresoraFalsa())
        rapido.estado(impresora(f))
        assertArrayEquals(byteArrayOf(0x10, 0x04, 0x02, 0x10, 0x04, 0x04), f.siguiente())
    }

    @Test
    fun `una impresora que no contesta queda sin respuesta`() = runBlocking<Unit> {
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = null)))))
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(impresora(falsa(ImpresoraFalsa(papel = null)))))
    }

    @Test
    fun `sin nadie escuchando no conecta`() = runBlocking<Unit> {
        val libre = ServerSocket(0).use { it.localPort }
        val i = Impresora("imp-x", "Nadie", "127.0.0.1", libre, 48, tieneCajon = false, creadaTs = 0L)
        assertEquals(ResultadoEnvio.NO_CONECTA, rapido.enviar(i, byteArrayOf(1)))
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(i))
    }

    @Test
    fun `si no recibe a tiempo se agota`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa(sinLeer = true))
        val lento = EscPosTcpAdapter(EscPosTcpAdapter.Tiempos(conectarMs = 1000, escribirMs = 500, leerMs = 300))
        assertEquals(ResultadoEnvio.TIEMPO_AGOTADO, lento.enviar(impresora(f), ByteArray(32 * 1024 * 1024)))
    }

    @Test
    fun `si corta a mitad la conexión queda cortada`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa(cortarTras = 1000))
        assertEquals(ResultadoEnvio.CORTADO, rapido.enviar(impresora(f), ByteArray(32 * 1024 * 1024)))
    }

    @Test
    fun `dos impresoras reciben cada una lo suyo`() = runBlocking<Unit> {
        val a = falsa(ImpresoraFalsa())
        val b = falsa(ImpresoraFalsa())
        rapido.enviar(impresora(a), byteArrayOf(0x41))
        rapido.enviar(impresora(b), byteArrayOf(0x42))
        assertArrayEquals(byteArrayOf(0x41), a.siguiente())
        assertArrayEquals(byteArrayOf(0x42), b.siguiente())
    }

    @Test
    fun `los bits de estado`() {
        assertEquals(EstadoImpresora.LISTA, estadoDe(0x12, 0x12))
        assertEquals(EstadoImpresora.LISTA, estadoDe(0x12, 0x12 or 0x0C))
        assertEquals(EstadoImpresora.TAPA_ABIERTA, estadoDe(0x12 or 0x04 or 0x20, 0x12 or 0x60))
        assertEquals(EstadoImpresora.SIN_PAPEL, estadoDe(0x12 or 0x20, 0x12))
        assertEquals(EstadoImpresora.SIN_PAPEL, estadoDe(0x12, 0x12 or 0x60))
    }
}
```

- [ ] **Step 3: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.impresion.EscPosTcpAdapterTest' -q`
Expected: FAIL de compilación («Unresolved reference: EscPosTcpAdapter»).

- [ ] **Step 4: Escribir el adaptador**

`app/src/main/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapter.kt`:

```kotlin
package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * ESC/POS en crudo por TCP (puerto 9100), una conexión por envío (§5.2).
 * Nunca lanza: lo que falla vuelve como [ResultadoEnvio] o [EstadoImpresora].
 * OK quiere decir que la impresora aceptó los bytes; el papel lo confirma la
 * consulta de estado.
 */
class EscPosTcpAdapter(private val tiempos: Tiempos) : PrinterPort {

    @Inject constructor() : this(Tiempos())

    /** Los de producción son los del §5.2; las pruebas los acortan. */
    data class Tiempos(val conectarMs: Int = 3000, val escribirMs: Long = 5000, val leerMs: Int = 1500)

    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            try {
                socket.connect(InetSocketAddress(impresora.host, impresora.puerto), tiempos.conectarMs)
            } catch (e: IOException) {
                return@withContext ResultadoEnvio.NO_CONECTA
            }
            // `write` no tiene tiempo límite: si la impresora deja de leer, se cierra el socket desde fuera.
            val agotado = AtomicBoolean(false)
            val vigilante = launch {
                delay(tiempos.escribirMs)
                agotado.set(true)
                socket.close()
            }
            try {
                socket.getOutputStream().apply {
                    write(bytes)
                    flush()
                }
                ResultadoEnvio.OK
            } catch (e: IOException) {
                if (agotado.get()) ResultadoEnvio.TIEMPO_AGOTADO else ResultadoEnvio.CORTADO
            } finally {
                vigilante.cancel()
            }
        } finally {
            try { socket.close() } catch (e: IOException) { }
        }
    }

    override suspend fun estado(impresora: Impresora): EstadoImpresora = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(impresora.host, impresora.puerto), tiempos.conectarMs)
                s.soTimeout = tiempos.leerMs
                val salida = s.getOutputStream()
                val entrada = s.getInputStream()
                salida.write(byteArrayOf(0x10, 0x04, 0x02))
                salida.flush()
                val offline = entrada.read()
                if (offline < 0) return@use EstadoImpresora.SIN_RESPUESTA
                salida.write(byteArrayOf(0x10, 0x04, 0x04))
                salida.flush()
                val papel = entrada.read()
                if (papel < 0) EstadoImpresora.SIN_RESPUESTA else estadoDe(offline, papel)
            }
        } catch (e: IOException) {
            EstadoImpresora.SIN_RESPUESTA
        }
    }
}

/**
 * `DLE EOT 2` (offline): bit 2 tapa abierta, bit 5 parada por fin de papel.
 * `DLE EOT 4` (rollo): bits 5 y 6 fin de papel. Casi sin papel (bits 2 y 3) aún imprime.
 */
internal fun estadoDe(offline: Int, papel: Int): EstadoImpresora = when {
    offline and 0x04 != 0 -> EstadoImpresora.TAPA_ABIERTA
    offline and 0x20 != 0 || papel and 0x60 != 0 -> EstadoImpresora.SIN_PAPEL
    else -> EstadoImpresora.LISTA
}
```

`app/src/main/java/es/laterraza/tpv/di/ImpresionModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.data.impresion.EscPosCodificador
import es.laterraza.tpv.data.impresion.EscPosTcpAdapter

/** Une los puertos de impresión con ESC/POS por TCP. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ImpresionModule {
    @Binds abstract fun impresora(impl: EscPosTcpAdapter): PrinterPort
    @Binds abstract fun codificador(impl: EscPosCodificador): CodificadorImpresion
}
```

- [ ] **Step 5: Comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.impresion.*' -q`
Expected: PASS. Si `si no recibe a tiempo se agota` diera OK porque el búfer del sistema se traga los 32 MB, subir la carga a 128 MB en ese test y en el de corte; no tocar el adaptador.

- [ ] **Step 6: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapter.kt app/src/main/java/es/laterraza/tpv/di/ImpresionModule.kt app/src/test/java/es/laterraza/tpv/data/impresion/ImpresoraFalsa.kt app/src/test/java/es/laterraza/tpv/data/impresion/EscPosTcpAdapterTest.kt"
sed -i 's/\r$//' $F && file $F
git add $F
git commit -m "Impresión: adaptador ESC/POS por TCP 9100

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Casos de uso de las impresoras y textos del Registro

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/impresion/Impresoras.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModel.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/impresion/ImpresorasCasosTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModelTest.kt`

**Interfaces:**
- Consumes: `PrinterRepository`, `PrinterPort`, `CodificadorImpresion` (Tasks 2 y 4), `Ajuste.IMPRESORA_CAJA`, eventos (Task 4), `maquetaPrueba`, `erroresImpresora` (Task 1), `exigirEncargado`, `nuevoEvento` (`application/gestion/Auditar.kt`), fakes de `Escenario` (Task 4).
- Produces (todos con `@Inject constructor`):
  - `ConsultarImpresoras(impresoras, ajustes)`: `operator fun invoke(): Flow<ImpresorasGestion>`
  - `GuardarImpresora(tx, impresoras, ajustes, sesion, auditoria, reloj, ids)`: `suspend operator fun invoke(id: String?, borrador: BorradorImpresora): String`
  - `BajaImpresora(tx, impresoras, ajustes, sesion, auditoria, reloj, ids)`: `suspend operator fun invoke(id: String)`
  - `RecuperarImpresora(tx, impresoras, sesion, auditoria, reloj, ids)`: `suspend operator fun invoke(id: String)`
  - `ElegirImpresoraCaja(tx, impresoras, ajustes, sesion, auditoria, reloj, ids)`: `suspend operator fun invoke(id: String)`
  - `ImprimirPrueba(impresoras, puerto, codificador, reloj, zona, sesion)`: `suspend operator fun invoke(id: String): ResultadoPrueba`

- [ ] **Step 1: Escribir los tests que fallan**

`app/src/test/java/es/laterraza/tpv/application/impresion/ImpresorasCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.domain.impresion.fila
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImpresorasCasosTest {

    private val e = Escenario()
    private val consultar by lazy { ConsultarImpresoras(e.impresoras, e.ajustes) }
    private val guardar by lazy { GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val baja by lazy { BajaImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperar by lazy { RecuperarImpresora(e.tx, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val elegirCaja by lazy { ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val probar by lazy { ImprimirPrueba(e.impresoras, e.impresion, e.codificador, e.reloj, e.zona, e.sesion) }

    private val barra = BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true)
    private val cocina = BorradorImpresora("Cocina", "192.168.1.51", "9100", 40)

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin el PIN no se toca nada`() = runTest {
        val id = guardar(null, barra)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardar(null, cocina) }
        esperaError<ErrorCuenta.SinPermiso> { baja(id) }
        esperaError<ErrorCuenta.SinPermiso> { recuperar(id) }
        esperaError<ErrorCuenta.SinPermiso> { elegirCaja(id) }
        esperaError<ErrorCuenta.SinPermiso> { probar(id) }
        assertEquals(1, e.impresoras.flujo.value.size)
    }

    @Test
    fun `la primera impresora queda como la de caja`() = runTest {
        val id = guardar(null, barra)
        assertEquals(id, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        val g = consultar().first()
        assertEquals("Barra", g.caja?.nombre)
        assertEquals(listOf("192.168.1.50:9100 · 48 col · con cajón"), g.impresoras.map { it.resumen() })

        val alta = e.auditoria.eventos.single { it.tipo == TipoEvento.IMPRESORA_CREADA }
        assertEquals(TipoEntidad.IMPRESORA, alta.tipoEntidad)
        assertEquals(id, alta.entidadId)
        assertEquals(mapOf("nombre" to "Barra", "despues" to "192.168.1.50:9100 · 48 col · con cajón"), alta.datos)
        val caja = e.auditoria.eventos.single { it.tipo == TipoEvento.AJUSTE_CAMBIADO }
        assertEquals(Ajuste.IMPRESORA_CAJA, caja.entidadId)
        assertEquals(mapOf("despues" to "Barra", "despuesId" to id), caja.datos)
    }

    @Test
    fun `la segunda no cambia la de caja`() = runTest {
        val id = guardar(null, barra)
        guardar(null, cocina)
        assertEquals(id, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.AJUSTE_CAMBIADO })
    }

    @Test
    fun `un borrador mal escrito no se guarda`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, barra.copy(host = "192.168.1")) }
        assertEquals(listOf("host"), err.errores.map { it.campo })
        assertTrue(e.impresoras.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `no se repite IP y puerto entre activas, pero sí con una de baja`() = runTest {
        guardar(null, barra)
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, cocina.copy(host = "192.168.1.50")) }
        assertEquals("Ya hay otra impresora activa en esa IP y puerto", err.errores.single().texto)
        val idCocina = guardar(null, cocina)
        elegirCaja(idCocina)
        baja(e.impresoras.flujo.value.first { it.nombre == "Barra" }.id)
        guardar(null, BorradorImpresora("Barra nueva", "192.168.1.50", "9100", 48))
        assertEquals(3, e.impresoras.flujo.value.size)
    }

    @Test
    fun `editar guarda los cambios con antes y después`() = runTest {
        val id = guardar(null, barra)
        e.auditoria.eventos.clear()
        assertEquals(id, guardar(id, barra.copy(nombre = "Barra 2", puerto = "9101")))
        assertEquals("Barra 2", e.impresoras.impresora(id)?.nombre)
        assertEquals(9101, e.impresoras.impresora(id)?.puerto)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.IMPRESORA_CAMBIADA, ev.tipo)
        assertEquals(
            mapOf(
                "nombre" to "Barra 2",
                "antes" to "Barra · 192.168.1.50:9100 · 48 col · con cajón",
                "despues" to "Barra 2 · 192.168.1.50:9101 · 48 col · con cajón",
            ),
            ev.datos,
        )
    }

    @Test
    fun `editar sin cambios no registra nada y editar una que no existe falla`() = runTest {
        val id = guardar(null, barra)
        e.auditoria.eventos.clear()
        guardar(id, barra.copy(nombre = " Barra "))
        assertTrue(e.auditoria.eventos.isEmpty())
        esperaError<ErrorCuenta.NoEncontrado> { guardar("no-existe", barra) }
    }

    @Test
    fun `editar la propia no choca consigo misma`() = runTest {
        val id = guardar(null, barra)
        guardar(id, barra.copy(columnas = 42))
        assertEquals(42, e.impresoras.impresora(id)?.columnas)
    }

    @Test
    fun `la de caja no se da de baja hasta elegir otra`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { baja(idBarra) }
        assertEquals("Elige antes otra impresora de caja", err.message)
        assertTrue(e.impresoras.impresora(idBarra)!!.activa)

        elegirCaja(idCocina)
        baja(idBarra)
        assertFalse(e.impresoras.impresora(idBarra)!!.activa)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.IMPRESORA_BAJA, ev.tipo)
        assertEquals(mapOf("nombre" to "Barra"), ev.datos)

        e.auditoria.eventos.clear()
        baja(idBarra)
        assertTrue(e.auditoria.eventos.isEmpty())
        esperaError<ErrorCuenta.NoEncontrado> { baja("no-existe") }
    }

    @Test
    fun `elegir la de caja guarda el ajuste con antes y después`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        e.auditoria.eventos.clear()
        elegirCaja(idCocina)
        assertEquals(idCocina, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, ev.tipo)
        assertEquals(Ajuste.IMPRESORA_CAJA, ev.entidadId)
        assertEquals(mapOf("antes" to "Barra", "antesId" to idBarra, "despues" to "Cocina", "despuesId" to idCocina), ev.datos)

        e.auditoria.eventos.clear()
        elegirCaja(idCocina)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `una de baja no puede ser la de caja`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { elegirCaja(idCocina) }
        assertEquals("Esa impresora está dada de baja", err.message)
        esperaError<ErrorCuenta.NoEncontrado> { elegirCaja("no-existe") }
    }

    @Test
    fun `recuperar la vuelve a activar si su IP está libre`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        recuperar(idCocina)
        assertTrue(e.impresoras.impresora(idCocina)!!.activa)
        assertEquals(TipoEvento.IMPRESORA_RECUPERADA, e.auditoria.eventos.last().tipo)
        assertEquals(mapOf("nombre" to "Cocina"), e.auditoria.eventos.last().datos)

        e.auditoria.eventos.clear()
        recuperar(idCocina)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `no se recupera si otra activa ocupa su IP y puerto`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        guardar(null, BorradorImpresora("Otra", "192.168.1.51", "9100", 48))
        val err = esperaError<ErrorCuenta.TransicionInvalida> { recuperar(idCocina) }
        assertEquals("Ya hay otra impresora activa en 192.168.1.51:9100", err.message)
        assertFalse(e.impresoras.impresora(idCocina)!!.activa)
    }

    @Test
    fun `la prueba consulta el estado, maqueta con los puestos y envía`() = runTest {
        val id = guardar(null, barra.copy(columnas = 42))
        e.impresoras.puestos[id] = listOf("Barra", "Cocina")
        val r = probar(id)
        assertEquals(ResultadoPrueba(EstadoImpresora.LISTA, ResultadoEnvio.OK), r)
        assertTrue(r.bien)
        assertEquals(1, e.impresion.consultas)
        assertEquals(id, e.impresion.envios.single().first)
        assertEquals(listOf<Byte>(1, 2, 3), e.impresion.envios.single().second.toList())
        assertEquals(42, e.codificador.columnas)
        val textos = e.codificador.ultimo!!.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
        assertTrue(textos.containsAll(listOf("  Barra", "  Cocina", fila("Estado", "Lista", 42))))
    }

    @Test
    fun `sin papel o con la tapa abierta no se envía`() = runTest {
        val id = guardar(null, barra)
        e.impresion.estado = EstadoImpresora.SIN_PAPEL
        assertEquals(ResultadoPrueba(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL), probar(id))
        e.impresion.estado = EstadoImpresora.TAPA_ABIERTA
        assertEquals(ResultadoPrueba(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA), probar(id))
        assertTrue(e.impresion.envios.isEmpty())
        assertNull(e.codificador.ultimo)
    }

    @Test
    fun `sin respuesta al estado se envía igual y se devuelve lo que pase`() = runTest {
        val id = guardar(null, barra)
        e.impresion.estado = EstadoImpresora.SIN_RESPUESTA
        e.impresion.resultado = ResultadoEnvio.NO_CONECTA
        val r = probar(id)
        assertEquals(ResultadoPrueba(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA), r)
        assertFalse(r.bien)
        assertEquals(1, e.impresion.envios.size)
        esperaError<ErrorCuenta.NoEncontrado> { probar("no-existe") }
    }
}
```

En `app/src/test/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModelTest.kt`, añadir los imports `es.laterraza.tpv.application.impresion.ElegirImpresoraCaja`, `es.laterraza.tpv.application.impresion.GuardarImpresora` y `es.laterraza.tpv.domain.impresion.BorradorImpresora`, y este test al final de la clase:

```kotlin
    @Test
    fun `la impresora de caja sale con su nombre y los de las impresoras`() = runTest {
        e.sesion.abrir()
        val guardar = GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
        guardar(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48))
        e.reloj.ts += 60_000
        val cocina = guardar(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        e.reloj.ts += 60_000
        ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(cocina)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals("Ajuste cambiado", l[0].que)
        assertEquals("Impresora de caja", l[0].sobre)
        assertEquals("Barra", l[0].antes)
        assertEquals("Cocina", l[0].despues)
        assertEquals("Impresora nueva", l[1].que)
        assertEquals("Cocina", l[1].sobre)
    }
```

- [ ] **Step 2: Comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.*' --tests 'es.laterraza.tpv.ui.core.gestion.RegistroViewModelTest' -q`
Expected: FAIL de compilación («Unresolved reference: GuardarImpresora»).

- [ ] **Step 3: Escribir los casos de uso**

`app/src/main/java/es/laterraza/tpv/application/impresion/Impresoras.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ImpresorasGestion
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.domain.impresion.erroresImpresora
import es.laterraza.tpv.domain.impresion.maquetaPrueba
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.ZoneId
import javax.inject.Inject

private const val QUE = "cambiar las impresoras"

private fun Impresora.ficha() = "$nombre · ${resumen()}"

class ConsultarImpresoras @Inject constructor(
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
) {
    operator fun invoke(): Flow<ImpresorasGestion> =
        combine(impresoras.observar(), ajustes.observar(Ajuste.IMPRESORA_CAJA)) { lista, caja -> ImpresorasGestion(lista, caja) }
}

/** Alta (id null) o edición. La primera que se da de alta queda como impresora de caja. Devuelve el id. */
class GuardarImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, borrador: BorradorImpresora): String = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val antes = id?.let { impresoras.impresora(it) ?: throw ErrorCuenta.NoEncontrado("esa impresora") }
        // Una de baja no ocupa su IP: se comprueba al recuperarla.
        val otras = if (antes == null || antes.activa) impresoras.todas().filter { it.activa && it.id != id } else emptyList()
        val errores = erroresImpresora(borrador, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val ts = reloj.ahora()
        val actor = sesion.actor()
        if (antes == null) {
            val nueva = borrador.aImpresora(ids.nuevo(), ts)
            impresoras.insertar(nueva)
            auditoria.registrar(
                nuevoEvento(ids, ts, actor, TipoEvento.IMPRESORA_CREADA, TipoEntidad.IMPRESORA, nueva.id, mapOf("nombre" to nueva.nombre, "despues" to nueva.resumen())),
            )
            if (ajustes.valor(Ajuste.IMPRESORA_CAJA) == null) {
                ajustes.guardar(Ajuste.IMPRESORA_CAJA, nueva.id)
                auditoria.registrar(
                    nuevoEvento(ids, ts, actor, TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.IMPRESORA_CAJA, mapOf("despues" to nueva.nombre, "despuesId" to nueva.id)),
                )
            }
            nueva.id
        } else {
            val nueva = borrador.aplicarA(antes)
            if (nueva != antes) {
                impresoras.actualizar(nueva)
                auditoria.registrar(
                    nuevoEvento(
                        ids, ts, actor, TipoEvento.IMPRESORA_CAMBIADA, TipoEntidad.IMPRESORA, nueva.id,
                        mapOf("nombre" to nueva.nombre, "antes" to antes.ficha(), "despues" to nueva.ficha()),
                    ),
                )
            }
            antes.id
        }
    }
}

/** La baja no toca los puestos: hasta la entrega 2, el que la use imprime en la de caja. */
class BajaImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (!i.activa) return@ejecutar
        if (ajustes.valor(Ajuste.IMPRESORA_CAJA) == id) throw ErrorCuenta.TransicionInvalida("Elige antes otra impresora de caja")
        impresoras.actualizar(i.copy(activa = false))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.IMPRESORA_BAJA, TipoEntidad.IMPRESORA, id, mapOf("nombre" to i.nombre)))
    }
}

class RecuperarImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (i.activa) return@ejecutar
        if (impresoras.todas().any { it.activa && it.host == i.host && it.puerto == i.puerto }) {
            throw ErrorCuenta.TransicionInvalida("Ya hay otra impresora activa en ${i.host}:${i.puerto}")
        }
        impresoras.actualizar(i.copy(activa = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.IMPRESORA_RECUPERADA, TipoEntidad.IMPRESORA, id, mapOf("nombre" to i.nombre)))
    }
}

/** La de caja saca el ticket, la precuenta y abre el cajón. */
class ElegirImpresoraCaja @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (!i.activa) throw ErrorCuenta.TransicionInvalida("Esa impresora está dada de baja")
        val antesId = ajustes.valor(Ajuste.IMPRESORA_CAJA)
        if (antesId == id) return@ejecutar
        ajustes.guardar(Ajuste.IMPRESORA_CAJA, id)
        val datos = buildMap {
            antesId?.let { a ->
                put("antes", impresoras.impresora(a)?.nombre ?: a)
                put("antesId", a)
            }
            put("despues", i.nombre)
            put("despuesId", id)
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.IMPRESORA_CAJA, datos))
    }
}

/**
 * «Imprimir de prueba» (§7.3). Va directa, sin cola ni evento: en la entrega 2
 * pasará a ser un trabajo de tipo prueba.
 */
class ImprimirPrueba @Inject constructor(
    private val impresoras: PrinterRepository,
    private val puerto: PrinterPort,
    private val codificador: CodificadorImpresion,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(id: String): ResultadoPrueba {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        val estado = puerto.estado(i)
        when (estado) {
            EstadoImpresora.SIN_PAPEL -> return ResultadoPrueba(estado, ResultadoEnvio.SIN_PAPEL)
            EstadoImpresora.TAPA_ABIERTA -> return ResultadoPrueba(estado, ResultadoEnvio.TAPA_ABIERTA)
            EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
        }
        val documento = maquetaPrueba(i, estado, impresoras.puestosQueUsan(id), reloj.ahora(), zona)
        return ResultadoPrueba(estado, puerto.enviar(i, codificador.codificar(documento, i.columnas)))
    }
}
```

- [ ] **Step 4: Textos del Registro**

En `app/src/main/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModel.kt`:

1. En `queEs`, justo antes de `else -> tipo`:

```kotlin
    TipoEvento.IMPRESORA_CREADA -> "Impresora nueva"
    TipoEvento.IMPRESORA_CAMBIADA -> "Impresora cambiada"
    TipoEvento.IMPRESORA_BAJA -> "Impresora dada de baja"
    TipoEvento.IMPRESORA_RECUPERADA -> "Impresora recuperada"
    TipoEvento.CAJON_ABIERTO -> "Cajón abierto"
    TipoEvento.TICKET_REIMPRESO -> "Ticket reimpreso"
```

2. En `nombreDeAjuste`, antes de `else -> clave`:

```kotlin
    Ajuste.IMPRESORA_CAJA -> "Impresora de caja"
```

3. En la rama `TipoEvento.AJUSTE_CAMBIADO` de `linea()`, cambiar

```kotlin
                if (ev.entidadId == Ajuste.CIERRE_GESTION_MIN) {
```

por

```kotlin
                if (ev.entidadId == Ajuste.IMPRESORA_CAJA) {
                    // Antes y después ya son nombres de impresora.
                } else if (ev.entidadId == Ajuste.CIERRE_GESTION_MIN) {
```

- [ ] **Step 5: Comprobar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.*' --tests 'es.laterraza.tpv.ui.core.gestion.RegistroViewModelTest' -q`
Expected: PASS, incluido «todos los tipos de evento tienen texto legible».

- [ ] **Step 6: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/application/impresion/Impresoras.kt app/src/main/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModel.kt app/src/test/java/es/laterraza/tpv/application/impresion/ImpresorasCasosTest.kt app/src/test/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModelTest.kt"
sed -i 's/\r$//' $F && file $F
git add $F
git commit -m "Impresión: casos de uso de las impresoras y textos del Registro

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Gestión › Impresoras

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModel.kt`
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionPantalla.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt` (`CasosGestion`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionPantalla.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`
- Modify: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/CasosDePrueba.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModelTest.kt`

**Interfaces:**
- Consumes: los seis casos de uso de Task 6, `Impresora`, `BorradorImpresora`, `ResultadoPrueba`, `COLUMNAS_POSIBLES` (Task 1), `VistaModeloBase`, `Campo`, `Elegir`, `Cargando`, `MostrarMensaje`.
- Produces: `ImpresorasGestionViewModel(casos: CasosGestion)` con `estado: StateFlow<VistaImpresoras>`, `nueva()`, `editar(i)`, `cambiar(b)`, `cerrarFicha()`, `guardar()`, `probar(i)`, `hacerCaja(i)`, `darDeBaja(i)`, `recuperar(i)`; `Pestana.IMPRESORAS`; `GestionPantalla(..., emisor, impresoras, ...)`.

- [ ] **Step 1: Escribir el test que falla**

`app/src/test/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ImpresorasGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { ImpresorasGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    private fun alta(nombre: String, host: String) {
        vm.nueva()
        vm.cambiar(BorradorImpresora(nombre, host, "9100", 48, tieneCajon = true))
        vm.guardar()
    }

    @Test
    fun `dar de alta cierra la ficha y la enseña como de caja`() = runTest {
        alta("Barra", "192.168.1.50")
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertNull(v.ficha)
        assertEquals(listOf("Barra"), v.impresoras.map { it.nombre })
        assertEquals(v.impresoras.single().id, v.cajaId)
        assertEquals("Impresora añadida", vm.mensaje.value)
    }

    @Test
    fun `un error deja la ficha abierta con el campo marcado`() = runTest {
        alta("Barra", "192.168.1")
        val ficha = vm.estado.value.ficha!!
        assertEquals(listOf("host"), ficha.errores.map { it.campo })
        assertTrue(vm.estado.value.impresoras.isEmpty())
        vm.cerrarFicha()
        assertNull(vm.estado.value.ficha)
    }

    @Test
    fun `editar abre la ficha con sus datos y guarda`() = runTest {
        alta("Barra", "192.168.1.50")
        val i = vm.estado.value.impresoras.single()
        vm.editar(i)
        assertEquals(BorradorImpresora("Barra", "192.168.1.50", "9100", 48, true), vm.estado.value.ficha!!.borrador)
        vm.cambiar(vm.estado.value.ficha!!.borrador.copy(nombre = "Barra 2"))
        vm.guardar()
        assertEquals("Barra 2", vm.estado.value.impresoras.single().nombre)
        assertEquals("Impresora guardada", vm.mensaje.value)
    }

    @Test
    fun `la prueba guarda su resultado y avisa`() = runTest {
        alta("Barra", "192.168.1.50")
        val i = vm.estado.value.impresoras.single()
        vm.probar(i)
        assertEquals(ResultadoEnvio.OK, vm.estado.value.pruebas[i.id]?.envio)
        assertEquals("Prueba enviada a Barra", vm.mensaje.value)
        assertTrue(vm.estado.value.probando.isEmpty())

        e.impresion.estado = EstadoImpresora.SIN_PAPEL
        vm.probar(i)
        assertEquals(ResultadoEnvio.SIN_PAPEL, vm.estado.value.pruebas[i.id]?.envio)
        assertEquals("Barra: Sin papel", vm.mensaje.value)
    }

    @Test
    fun `caja, baja y recuperar avisan, y la regla de caja llega como mensaje`() = runTest {
        alta("Barra", "192.168.1.50")
        alta("Cocina", "192.168.1.51")
        val barra = vm.estado.value.impresoras.first { it.nombre == "Barra" }
        val cocina = vm.estado.value.impresoras.first { it.nombre == "Cocina" }
        vm.darDeBaja(barra)
        assertEquals("Elige antes otra impresora de caja", vm.mensaje.value)
        vm.hacerCaja(cocina)
        assertEquals("Cocina es ahora la impresora de caja", vm.mensaje.value)
        vm.darDeBaja(barra)
        assertEquals("Barra dada de baja", vm.mensaje.value)
        assertEquals(listOf("Cocina", "Barra"), vm.estado.value.impresoras.map { it.nombre })
        vm.recuperar(vm.estado.value.impresoras.first { it.nombre == "Barra" })
        assertEquals("Barra recuperada", vm.mensaje.value)
    }
}
```

- [ ] **Step 2: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.ImpresorasGestionViewModelTest' -q`
Expected: FAIL de compilación («Unresolved reference: ImpresorasGestionViewModel»).

- [ ] **Step 3: Añadir los casos a `CasosGestion`**

En `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt`, añadir los imports de los seis casos (`es.laterraza.tpv.application.impresion.ConsultarImpresoras`, `GuardarImpresora`, `BajaImpresora`, `RecuperarImpresora`, `ElegirImpresoraCaja`, `ImprimirPrueba`) y, en el constructor de `CasosGestion`, tras `val guardarEmisor: GuardarEmisor,`:

```kotlin
    val consultarImpresoras: ConsultarImpresoras,
    val guardarImpresora: GuardarImpresora,
    val bajaImpresora: BajaImpresora,
    val recuperarImpresora: RecuperarImpresora,
    val elegirImpresoraCaja: ElegirImpresoraCaja,
    val imprimirPrueba: ImprimirPrueba,
```

En `app/src/test/java/es/laterraza/tpv/ui/core/gestion/CasosDePrueba.kt`, con los mismos imports, tras `guardarEmisor = GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids),`:

```kotlin
    consultarImpresoras = ConsultarImpresoras(e.impresoras, e.ajustes),
    guardarImpresora = GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaImpresora = BajaImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarImpresora = RecuperarImpresora(e.tx, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids),
    elegirImpresoraCaja = ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    imprimirPrueba = ImprimirPrueba(e.impresoras, e.impresion, e.codificador, e.reloj, e.zona, e.sesion),
```

- [ ] **Step 4: Escribir el ViewModel**

`app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** La ficha abierta: id null es un alta. */
data class FichaImpresora(val id: String?, val borrador: BorradorImpresora, val errores: List<ErrorCampo> = emptyList())

data class VistaImpresoras(
    val impresoras: List<Impresora> = emptyList(),
    val cajaId: String? = null,
    /** La última prueba de cada impresora en esta visita a Gestión, por id. */
    val pruebas: Map<String, ResultadoPrueba> = emptyMap(),
    val probando: Set<String> = emptySet(),
    val ficha: FichaImpresora? = null,
    val cargada: Boolean = false,
)

private data class LocalImpresoras(
    val pruebas: Map<String, ResultadoPrueba> = emptyMap(),
    val probando: Set<String> = emptySet(),
    val ficha: FichaImpresora? = null,
)

class ImpresorasGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(LocalImpresoras())

    val estado: StateFlow<VistaImpresoras> = combine(casos.consultarImpresoras(), local) { g, l ->
        VistaImpresoras(g.impresoras, g.cajaId, l.pruebas, l.probando, l.ficha, cargada = true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaImpresoras())

    fun nueva() = local.update { it.copy(ficha = FichaImpresora(null, BorradorImpresora())) }

    fun editar(i: Impresora) = local.update { it.copy(ficha = FichaImpresora(i.id, i.borrador())) }

    fun cambiar(b: BorradorImpresora) = local.update { it.copy(ficha = it.ficha?.copy(borrador = b)) }

    fun cerrarFicha() = local.update { it.copy(ficha = null) }

    fun guardar() {
        val f = local.value.ficha ?: return
        lanzar {
            try {
                casos.guardarImpresora(f.id, f.borrador)
                cerrarFicha()
                avisar(if (f.id == null) "Impresora añadida" else "Impresora guardada")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(ficha = it.ficha?.copy(errores = e.errores)) }
            }
        }
    }

    fun probar(i: Impresora) {
        if (i.id in local.value.probando) return
        local.update { it.copy(probando = it.probando + i.id) }
        lanzar {
            try {
                val r = casos.imprimirPrueba(i.id)
                local.update { it.copy(pruebas = it.pruebas + (i.id to r)) }
                avisar(if (r.bien) "Prueba enviada a ${i.nombre}" else "${i.nombre}: ${r.envio.texto}")
            } finally {
                local.update { it.copy(probando = it.probando - i.id) }
            }
        }
    }

    fun hacerCaja(i: Impresora) = lanzar {
        casos.elegirImpresoraCaja(i.id)
        avisar("${i.nombre} es ahora la impresora de caja")
    }

    fun darDeBaja(i: Impresora) = lanzar {
        casos.bajaImpresora(i.id)
        avisar("${i.nombre} dada de baja")
    }

    fun recuperar(i: Impresora) = lanzar {
        casos.recuperarImpresora(i.id)
        avisar("${i.nombre} recuperada")
    }
}
```

- [ ] **Step 5: Comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.*' -q`
Expected: PASS.

- [ ] **Step 6: Escribir la pantalla**

`app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.impresion.COLUMNAS_POSIBLES
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.ui.core.Cargando

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun ImpresorasGestionPantalla(vm: ImpresorasGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.cargada) return Cargando()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "La de caja saca el ticket y la precuenta y abre el cajón.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::nueva, modifier = Modifier.height(56.dp)) { Text("Añadir impresora") }
        }
        if (v.impresoras.isEmpty()) {
            Text("Aún no hay impresoras. Añade la de la barra con su IP.", style = MaterialTheme.typography.bodyLarge)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.impresoras, key = { it.id }) { i ->
                TarjetaImpresora(i, esCaja = i.id == v.cajaId, prueba = v.pruebas[i.id], probando = i.id in v.probando, vm)
            }
        }
    }
    v.ficha?.let { FichaImpresoraDialogo(it, vm) }
}

@Composable
private fun TarjetaImpresora(i: Impresora, esCaja: Boolean, prueba: ResultadoPrueba?, probando: Boolean, vm: ImpresorasGestionViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val titulo = buildString {
                append(i.nombre)
                if (esCaja) append(" · Caja")
                if (!i.activa) append(" · Dada de baja")
            }
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(i.resumen(), style = MaterialTheme.typography.bodyMedium)
            prueba?.let {
                Text(
                    "Última prueba: ${it.envio.texto} (estado: ${it.estado.texto})",
                    color = if (it.bien) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.probar(i) }, enabled = !probando, modifier = Modifier.height(48.dp)) {
                    Text(if (probando) "Imprimiendo…" else "Imprimir de prueba")
                }
                OutlinedButton(onClick = { vm.editar(i) }, modifier = Modifier.height(48.dp)) { Text("Editar") }
                if (i.activa && !esCaja) {
                    OutlinedButton(onClick = { vm.hacerCaja(i) }, modifier = Modifier.height(48.dp)) { Text("Usar para caja") }
                }
                if (i.activa) {
                    OutlinedButton(onClick = { vm.darDeBaja(i) }, modifier = Modifier.height(48.dp)) { Text("Dar de baja") }
                } else {
                    OutlinedButton(onClick = { vm.recuperar(i) }, modifier = Modifier.height(48.dp)) { Text("Recuperar") }
                }
            }
        }
    }
}

@Composable
private fun FichaImpresoraDialogo(f: FichaImpresora, vm: ImpresorasGestionViewModel) {
    val b = f.borrador
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (f.id == null) "Impresora nueva" else "Editar impresora") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Nombre", b.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nombre = it)) }
                Campo("IP", b.host, f.errores.de("host"), Modifier.fillMaxWidth(), KeyboardType.Uri) { vm.cambiar(b.copy(host = it)) }
                Campo("Puerto", b.puerto, f.errores.de("puerto"), Modifier.fillMaxWidth(), KeyboardType.Number) { vm.cambiar(b.copy(puerto = it)) }
                Elegir(
                    "Columnas",
                    COLUMNAS_POSIBLES.map { it.toString() to "$it columnas" },
                    b.columnas.toString(),
                    f.errores.de("columnas"),
                    Modifier.fillMaxWidth(),
                ) { vm.cambiar(b.copy(columnas = it.toInt())) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(b.tieneCajon, { vm.cambiar(b.copy(tieneCajon = it)) })
                    Text("Tiene cajón")
                }
            }
        },
        confirmButton = { Button(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
    )
}
```

- [ ] **Step 7: Cablear la pestaña**

En `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionPantalla.kt`:

1. Cambiar la línea de `Pestana` por:

```kotlin
/** Las pestañas crecen con cada bloque: Impresoras es la última. */
enum class Pestana(val titulo: String) { CARTA("Carta"), SALA("Sala"), CALENDARIO("Calendario"), PERMISOS("Permisos"), REGISTRO("Registro"), DATOS_BAR("Datos del bar"), IMPRESORAS("Impresoras") }
```

(sustituye también el comentario «Datos del bar es la última»).

2. En la firma de `GestionPantalla`, tras `emisor: EmisorGestionViewModel,` añadir `impresoras: ImpresorasGestionViewModel,`.
3. Tras `MostrarMensaje(emisor, avisos)` añadir `MostrarMensaje(impresoras, avisos)`.
4. Tras `Pestana.DATOS_BAR -> EmisorGestionPantalla(emisor)` añadir `Pestana.IMPRESORAS -> ImpresorasGestionPantalla(impresoras)`.

En `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt`:

1. Tras la línea 128 (`val emisorGestion = ...`):

```kotlin
        val impresorasGestion = remember { vistaModelo { ImpresorasGestionViewModel(casos.gestion) } }
```

2. En la llamada a `GestionPantalla` (línea 153), tras `emisorGestion,` añadir `impresorasGestion,`.
3. Añadir el import `es.laterraza.tpv.ui.core.gestion.ImpresorasGestionViewModel` si el fichero importa los ViewModel de Gestión uno a uno.

Comprobar que no hay otras llamadas a `GestionPantalla(`:

Run: `rtk proxy grep -rn "GestionPantalla(" app/src | grep -v "fun GestionPantalla\|ImpresorasGestionPantalla\|EmisorGestionPantalla\|CartaGestionPantalla\|SalaGestionPantalla"`
Expected: solo la de `MainActivity.kt`; si sale otra (un test de Compose), añadirle el mismo argumento.

- [ ] **Step 8: Batería completa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS y APK debug generado. Contar los tests con Python sobre `app/build/test-results/` y anotar las cifras nuevas de debug y release (deben subir sobre 552 y 539).

- [ ] **Step 9: Commit**

```bash
F="app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModel.kt app/src/main/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionPantalla.kt app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionPantalla.kt app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt app/src/test/java/es/laterraza/tpv/ui/core/gestion/CasosDePrueba.kt app/src/test/java/es/laterraza/tpv/ui/core/gestion/ImpresorasGestionViewModelTest.kt"
sed -i 's/\r$//' $F && file $F
git add $F
git commit -m "Gestión: pestaña Impresoras con alta, caja, baja y prueba

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Prueba en la tablet con la TM-m30III

Esta tarea la hace el controlador con el usuario delante de la impresora; no se delega en un subagente. No se commitea código salvo que la prueba obligue a corregir algo (y entonces, con su test).

**Files:** ninguno.

- [ ] **Step 1: Instalar la debug sin borrar datos**

```bash
adbx(){ MSYS_NO_PATHCONV=1 adb -d "$@"; }
./gradlew :app:assembleDebug -q
adbx install -r app/build/outputs/apk/debug/app-debug.apk
```

Expected: `Success`. Nunca `uninstall` ni `pm clear`; la release `es.laterraza.tpv` no se toca.

- [ ] **Step 2: Comprobar que la migración 6 → 7 abre la base**

Abrir la debug. Expected: arranca y la carta y las cuentas siguen como estaban. Si se cierra, `adbx logcat -d | grep -i "migration\|room"` y parar.

- [ ] **Step 3: Dar de alta la TM-m30III**

El usuario entra en Gestión con su PIN, abre la pestaña Impresoras y da de alta «Barra» con la IP de la TM-m30III, puerto 9100, 48 columnas y «Tiene cajón». Expected: aparece como «Barra · Caja».

- [ ] **Step 4: Imprimir de prueba y revisar el papel con el usuario**

Pulsar «Imprimir de prueba». Comprobar en el papel:

1. El estado sale «Lista».
2. La línea `€ ñ Ñ ¿ ¡ á é í ó ú Á É Í Ó Ú ü` sale entera y bien; en especial el €.
3. «Negrita», «Doble alto» y «Doble ancho» salen con su estilo.
4. La regla de unidades llena exactamente una línea (48 caracteres) sin saltar a la siguiente.
5. El papel sale cortado y el cajón no se abre.

Si el € no sale bien, anotarlo y decidir con el usuario (spec §6.1); no cambiar el codificador sin ese acuerdo.

- [ ] **Step 5: Probar los errores**

1. Abrir la tapa y pulsar «Imprimir de prueba». Expected: «Barra: Tapa abierta», sin papel impreso.
2. Cerrar la tapa y editar la IP a una que no exista en la red. Expected: «Barra: No conecta» en unos 3 s. Volver a poner la IP buena.

- [ ] **Step 6: Registro**

Abrir la pestaña Registro. Expected: «Impresora nueva», «Ajuste cambiado · Impresora de caja» e «Impresora cambiada», con sus datos.

- [ ] **Step 7: Anotar el resultado**

Contar al usuario qué salió bien y qué no, con la cifra de tests de Task 7, y preguntar si se abre la PR de la entrega 1.
