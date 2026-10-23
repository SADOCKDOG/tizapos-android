# Fase 2 impresión, entrega 4 («Respaldo y avisos»): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Si la impresora de un puesto deja de responder, sus comandas salen por la de respaldo con la cabecera «RESPALDO · PARA <PUESTO>»; el camarero ve en Sala y en Cuenta el estado de cada impresora, puede reintentar y reimprimir lo que no salió, y la pantalla de Tickets enseña lo que quedó sin imprimir en el día.

**Architecture:** El dominio cambia `destino` por `ruta`, que devuelve la impresora y si el trabajo va desviado, con el conjunto de impresoras caídas como entrada. Un `SaludImpresoras` singleton (en memoria, sin Android) guarda qué impresoras están caídas y el último estado de cada una; la cola lo alimenta, lo sondea cada 30 s y desvía al respaldo el trabajo que agota sus intentos. La UI lee la salud, los pendientes y los fallidos del día en un `AvisosImpresionViewModel` compartido por Sala y Cuenta.

**Tech Stack:** Kotlin, Room/SQLCipher, Hilt (KSP), Jetpack Compose, corrutinas, JUnit 4 + kotlinx-coroutines-test y Robolectric.

**Spec:** `docs/superpowers/specs/2026-10-16-fase2-impresion-design.md` (§4.4, §5.2, §6.4, §7, §8.2.3–8.2.4).

## Global Constraints

- La rama `feat/impresion-respaldo` sale de `main` (f74b3f9).
- Finales de línea LF.
- Commits solo con la aprobación del usuario, con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- Nada de Android en `domain/` ni en `application/`.
- Los textos de la UI, exactos, tal como vienen en el plan.
- En los tests, IPs 192.168.1.x y PIN «1234».
- Antes de Gradle: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`.
- Batería: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`.
- Abreviaturas de rutas: `M=app/src/main/java/es/laterraza/tpv`, `T=app/src/test/java/es/laterraza/tpv`.
- El esquema de Room no cambia: no hay migración.

---

### Task 1: `ruta` sustituye a `destino` (dominio)

**Files:**
- Modify: `M/domain/impresion/Trabajo.kt`
- Modify: `M/domain/sala/Sala.kt:34` (KDoc de `respaldoId`)
- Modify: `M/application/impresion/ColaImpresion.kt` (solo el import y `Contexto.destinoDe`)
- Test: `T/domain/impresion/TrabajoTest.kt`

**Interfaces:**
- Consumes: `TrabajoImpresion`, `Impresora`, `Puesto(impresoraId, respaldoId)`.
- Produces:
  - `data class Ruta(val impresora: Impresora, val desviado: Boolean)`
  - `fun ruta(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?, caidas: Set<String>): Ruta?`
  - `TrabajoImpresion.desviar(ahora: Long): TrabajoImpresion`
  - `TrabajoImpresion.reencolar(ahora: Long): TrabajoImpresion`
  - `const val SONDEO_CAIDAS_MS = 30_000L`
  - `destino` desaparece.

- [ ] **Step 1: Escribir los tests que fallan**

En `T/domain/impresion/TrabajoTest.kt`, añade la fixture `barra` debajo de `cocina`:

```kotlin
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)
```

Sustituye el test «destino de cada tipo» entero por este y añade los nuevos detrás:

```kotlin
    @Test
    fun `ruta de cada tipo`() {
        val todas = listOf(caja, cocina)
        fun r(t: TrabajoImpresion, l: List<Impresora> = todas, cajaId: String? = caja.id) = ruta(t, l, puestos, cajaId, emptySet())
        assertEquals(cocina, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id))?.impresora)
        assertEquals(cocina, r(trabajo(TipoTrabajo.ANULACION, Ejemplos.COCINA.id))?.impresora)
        // Puesto sin impresora: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id))?.impresora)
        // Principal de baja: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false)))?.impresora)
        // Puesto que no existe: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, "puesto-x"))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.TICKET))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.PRECUENTA))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.CAJON))?.impresora)
        assertEquals(cocina, r(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id))?.impresora)
        assertFalse(r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id))!!.desviado)
        assertFalse(r(trabajo(TipoTrabajo.TICKET))!!.desviado)
        // Sin caja ni impresora del puesto: ninguna.
        assertNull(r(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), cajaId = null))
        assertNull(r(trabajo(TipoTrabajo.TICKET), listOf(caja.copy(activa = false))))
        assertNull(r(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), listOf(caja, cocina.copy(activa = false))))
    }

    private val conRespaldo = mapOf(
        Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id),
        Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
    )

    @Test
    fun `con la principal caída la comanda va al respaldo desviada`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina, barra), conRespaldo, caja.id, setOf(cocina.id))
        assertEquals(Ruta(barra, desviado = true), r)
    }

    @Test
    fun `con la principal de baja la comanda va al respaldo desviada`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false), barra), conRespaldo, null, emptySet())
        assertEquals(Ruta(barra, desviado = true), r)
    }

    @Test
    fun `un trabajo desviado va siempre al respaldo`() {
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertEquals(Ruta(barra, desviado = true), ruta(t, listOf(caja, cocina, barra), conRespaldo, caja.id, emptySet()))
    }

    @Test
    fun `desviado sin respaldo o con el respaldo de baja no tiene ruta`() {
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertNull(ruta(t, listOf(caja, cocina, barra), puestos, caja.id, emptySet()))
        assertNull(ruta(t, listOf(caja, cocina, barra.copy(activa = false)), conRespaldo, caja.id, emptySet()))
    }

    @Test
    fun `si el respaldo es la misma impresora no desvía`() {
        val mismo = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = cocina.id))
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina), mismo, caja.id, setOf(cocina.id))
        assertEquals(Ruta(cocina, desviado = false), r)
    }

    @Test
    fun `con la principal caída y sin respaldo se queda en la principal`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina), puestos, caja.id, setOf(cocina.id))
        assertEquals(Ruta(cocina, desviado = false), r)
    }

    @Test
    fun `los de caja no se desvían aunque la caja esté caída`() {
        val r = ruta(trabajo(TipoTrabajo.TICKET), listOf(caja, cocina, barra), conRespaldo, caja.id, setOf(caja.id))
        assertEquals(Ruta(caja, desviado = false), r)
    }

    @Test
    fun `desviar y reencolar`() {
        val f = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(intentos = 3, estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta")
        val d = f.desviar(Ejemplos.T0 + 9)
        assertEquals(EstadoTrabajo.PENDIENTE, d.estado)
        assertTrue(d.desviado)
        assertEquals(0, d.intentos)
        assertEquals(Ejemplos.T0 + 9, d.siguienteIntentoTs)
        // El error se guarda: la UI enseña por qué se desvió.
        assertEquals("No conecta", d.ultimoError)

        val r = d.copy(estado = EstadoTrabajo.FALLIDO, intentos = 3).reencolar(Ejemplos.T0 + 20)
        assertEquals(EstadoTrabajo.PENDIENTE, r.estado)
        assertFalse(r.desviado)
        assertEquals(0, r.intentos)
        assertNull(r.ultimoError)
        assertEquals(Ejemplos.T0 + 20, r.siguienteIntentoTs)
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.TrabajoTest' -q`
Expected: FAIL al compilar: `Unresolved reference: ruta`, `Ruta`, `desviar`, `reencolar`.

- [ ] **Step 3: Implementar**

En `M/domain/impresion/Trabajo.kt`, dentro de `TrabajoImpresion`, detrás de `trasFallo`:

```kotlin
    /** §6.4: la principal no responde; sale por el respaldo con los intentos a cero. */
    fun desviar(ahora: Long) = copy(estado = EstadoTrabajo.PENDIENTE, desviado = true, intentos = 0, siguienteIntentoTs = ahora)

    /** Reimprimir un fallido: vuelve a empezar por la principal, como si fuera nuevo. */
    fun reencolar(ahora: Long) =
        copy(estado = EstadoTrabajo.PENDIENTE, intentos = 0, desviado = false, ultimoError = null, siguienteIntentoTs = ahora)
```

Detrás de `LIMITE_AVERIA_MS`:

```kotlin
/** Cada cuánto se mira si una impresora caída vuelve a responder (§6.4). */
const val SONDEO_CAIDAS_MS = 30_000L
```

Sustituye el KDoc y la función `destino` enteros por:

```kotlin
/** Por dónde sale un trabajo y si va desviado al respaldo de su puesto. */
data class Ruta(val impresora: Impresora, val desviado: Boolean)

/**
 * La impresora a la que va el trabajo, solo entre las activas (§4.4).
 * Comanda y anulación: la principal del puesto o, si no hay, la de caja; si esa está
 * en [caidas] (o de baja) y el puesto tiene un respaldo activo distinto, el respaldo (§6.4).
 * Un trabajo ya desviado solo sale por el respaldo. Ticket, precuenta y cajón no se desvían.
 */
fun ruta(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?, caidas: Set<String>): Ruta? {
    val activas = impresoras.filter { it.activa }.associateBy { it.id }
    val caja = cajaId?.let { activas[it] }
    return when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
            val puesto = t.puestoId?.let { puestos[it] }
            val principal = puesto?.impresoraId?.let { activas[it] } ?: caja
            val respaldo = puesto?.respaldoId?.let { activas[it] }?.takeIf { it.id != principal?.id }
            when {
                t.desviado -> respaldo?.let { Ruta(it, true) }
                (principal == null || principal.id in caidas) && respaldo != null -> Ruta(respaldo, true)
                else -> principal?.let { Ruta(it, false) }
            }
        }
        TipoTrabajo.TICKET, TipoTrabajo.PRECUENTA, TipoTrabajo.CAJON -> caja?.let { Ruta(it, false) }
        TipoTrabajo.PRUEBA -> activas[t.origenId]?.let { Ruta(it, false) }
    }
}
```

En `M/domain/sala/Sala.kt`, cambia el KDoc de `respaldoId`:

```kotlin
    /** La de respaldo: recibe las comandas si la principal no responde (§6.4). */
    val respaldoId: String? = null,
```

En `M/application/impresion/ColaImpresion.kt`, cambia el import `es.laterraza.tpv.domain.impresion.destino` por `es.laterraza.tpv.domain.impresion.ruta` y `Contexto` por:

```kotlin
    private class Contexto(val impresoras: List<Impresora>, val puestos: Map<String, Puesto>, val cajaId: String?) {
        fun destinoDe(t: TrabajoImpresion) = ruta(t, impresoras, puestos, cajaId, emptySet())?.impresora
    }
```

(La cola aún no desvía: lo hace la tarea 4.)

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.TrabajoTest' --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: PASS. `grep -rn "destino(" $M $T` no devuelve nada.

- [ ] **Step 5: Commit**

```bash
git add $M/domain/impresion/Trabajo.kt $M/domain/sala/Sala.kt $M/application/impresion/ColaImpresion.kt $T/domain/impresion/TrabajoTest.kt
git commit -m "Impresión: ruta con respaldo y caídas en lugar de destino

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: cabecera de respaldo en la comanda

**Files:**
- Modify: `M/domain/impresion/Comanda.kt:40-52`
- Test: `T/domain/impresion/ComandaTest.kt`

**Interfaces:**
- Consumes: `maquetaComanda(d, columnas, zona)`.
- Produces: `fun maquetaComanda(d: DatosComanda, columnas: Int, zona: ZoneId, respaldo: Boolean = false): Documento`.

- [ ] **Step 1: Escribir los tests que fallan**

Al final de `ComandaTest`:

```kotlin
    @Test
    fun `por el respaldo la primera línea dice para quién es`() {
        val d = maquetaComanda(datos(), 48, zona, respaldo = true)
        assertEquals("RESPALDO · PARA COCINA", textos(d).first())
        assertEquals(grande, estilo(d, "RESPALDO · PARA COCINA"))
        assertEquals("Mesa I1", textos(d)[1])
    }

    @Test
    fun `por el respaldo a 33 columnas la cabecera se parte`() {
        val d = maquetaComanda(datos(tipo = TipoComanda.ANULACION), 33, zona, respaldo = true)
        assertEquals(listOf("RESPALDO · PARA", "COCINA"), textos(d).take(2))
    }

    @Test
    fun `sin respaldo no cambia nada`() {
        assertEquals(maquetaComanda(datos(), 48, zona), maquetaComanda(datos(), 48, zona, respaldo = false))
        assertFalse(textos(maquetaComanda(datos(), 48, zona)).any { it.startsWith("RESPALDO") })
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ComandaTest' -q`
Expected: FAIL al compilar: `Cannot find a parameter with this name: respaldo`.

- [ ] **Step 3: Implementar**

En `M/domain/impresion/Comanda.kt`, cambia el KDoc y la firma, y añade la línea antes del `when (d.tipo)`:

```kotlin
/**
 * La comanda de un puesto (§6.2): la mesa y el pase grandes, las líneas a doble alto.
 * Nunca corta un texto: lo parte en varias líneas. Por el [respaldo], empieza diciendo
 * para qué puesto es (§6.4).
 */
fun maquetaComanda(d: DatosComanda, columnas: Int, zona: ZoneId, respaldo: Boolean = false): Documento {
    val n = columnas
    val bloques = mutableListOf<Bloque>()
    fun grande(texto: String) = partir(texto, n / 2).forEach { bloques += Bloque.Texto(it, GRANDE) }
    fun normal(texto: String) { bloques += Bloque.Texto(texto, Estilo.NORMAL) }

    if (respaldo) grande("RESPALDO · PARA ${d.puesto.uppercase()}")
    when (d.tipo) {
```

El resto de la función no cambia.

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.ComandaTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/domain/impresion/Comanda.kt $T/domain/impresion/ComandaTest.kt
git commit -m "Impresión: cabecera RESPALDO · PARA en la comanda desviada

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: `SaludImpresoras`

**Files:**
- Create: `M/application/impresion/SaludImpresoras.kt`
- Test: `T/application/impresion/SaludImpresorasTest.kt`

**Interfaces:**
- Consumes: `EstadoImpresora`.
- Produces:
  - `data class Salud(val caidas: Set<String> = emptySet(), val estados: Map<String, EstadoImpresora> = emptyMap())`
  - `@Singleton class SaludImpresoras @Inject constructor()` con `val estado: StateFlow<Salud>`, `fun caidas(): Set<String>`, `fun caer(id: String)`, `fun recuperar(id: String)`, `fun anotar(id: String, e: EstadoImpresora)`.

- [ ] **Step 1: Escribir el test que falla**

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaludImpresorasTest {

    private val s = SaludImpresoras()

    @Test
    fun `empieza sin caídas ni estados`() {
        assertEquals(Salud(), s.estado.value)
        assertTrue(s.caidas().isEmpty())
    }

    @Test
    fun `caer y recuperar`() {
        s.caer("imp-cocina")
        s.caer("imp-barra")
        s.caer("imp-cocina")
        assertEquals(setOf("imp-cocina", "imp-barra"), s.caidas())
        s.recuperar("imp-cocina")
        assertEquals(setOf("imp-barra"), s.estado.value.caidas)
        s.recuperar("imp-x")
        assertEquals(setOf("imp-barra"), s.caidas())
    }

    @Test
    fun `anotar guarda el último estado de cada impresora`() {
        s.anotar("imp-caja", EstadoImpresora.LISTA)
        s.anotar("imp-cocina", EstadoImpresora.SIN_PAPEL)
        s.anotar("imp-caja", EstadoImpresora.TAPA_ABIERTA)
        assertEquals(
            mapOf("imp-caja" to EstadoImpresora.TAPA_ABIERTA, "imp-cocina" to EstadoImpresora.SIN_PAPEL),
            s.estado.value.estados,
        )
        assertTrue(s.caidas().isEmpty())
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.SaludImpresorasTest' -q`
Expected: FAIL al compilar: `Unresolved reference: SaludImpresoras`.

- [ ] **Step 3: Implementar**

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [caidas]: impresoras que agotaron los intentos y aún no han vuelto a responder (§6.4).
 * [estados]: lo último que se sabe de cada una.
 */
data class Salud(val caidas: Set<String> = emptySet(), val estados: Map<String, EstadoImpresora> = emptyMap())

/** Lo que la cola sabe de las impresoras, en memoria: al reiniciar se empieza sin caídas. */
@Singleton
class SaludImpresoras @Inject constructor() {
    private val _estado = MutableStateFlow(Salud())
    val estado: StateFlow<Salud> = _estado.asStateFlow()

    fun caidas(): Set<String> = _estado.value.caidas

    fun caer(id: String) = _estado.update { it.copy(caidas = it.caidas + id) }

    fun recuperar(id: String) = _estado.update { it.copy(caidas = it.caidas - id) }

    fun anotar(id: String, e: EstadoImpresora) = _estado.update { it.copy(estados = it.estados + (id to e)) }
}
```

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.SaludImpresorasTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/impresion/SaludImpresoras.kt $T/application/impresion/SaludImpresorasTest.kt
git commit -m "Impresión: SaludImpresoras con caídas y último estado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: la cola desvía al respaldo

**Files:**
- Modify: `M/domain/impresion/Estados.kt` (extensión `comoEstado`)
- Modify: `M/application/impresion/ColaImpresion.kt` (se reescribe entero; abajo va completo)
- Modify: `T/application/Fakes.kt` (`FakePrinterPort.resultadoPorImpresora`)
- Test: `T/domain/impresion/EstadosTest.kt`, `T/application/impresion/ColaImpresionTest.kt`

**Interfaces:**
- Consumes: `ruta`, `Ruta`, `desviar` (T1); `maquetaComanda(…, respaldo)` (T2); `SaludImpresoras` (T3).
- Produces:
  - `fun ResultadoEnvio.comoEstado(): EstadoImpresora`
  - `const val NO_SE_PUEDE_MAQUETAR = "No se puede maquetar"` (en `ColaImpresion.kt`)
  - Constructor `ColaImpresion(tx, trabajos, impresoras, catalogo, ajustes, cuentas, ventas, emisores, codificador, puerto, salud: SaludImpresoras, reloj, zona)`.
  - `FakePrinterPort.resultadoPorImpresora: MutableMap<String, ResultadoEnvio>`.

- [ ] **Step 1: Escribir los tests que fallan**

En `T/domain/impresion/EstadosTest.kt`, añade:

```kotlin
    @Test
    fun `cada resultado de envío dice cómo está la impresora`() {
        assertEquals(EstadoImpresora.LISTA, ResultadoEnvio.OK.comoEstado())
        assertEquals(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL.comoEstado())
        assertEquals(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA.comoEstado())
        assertEquals(EstadoImpresora.CON_ERROR, ResultadoEnvio.CON_ERROR.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.TIEMPO_AGOTADO.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.CORTADO.comoEstado())
    }
```

(Si `EstadosTest` no importa `assertEquals` o `Test`, añádelos.)

En `T/application/Fakes.kt`, dentro de `FakePrinterPort`, debajo de `porImpresora`:

```kotlin
    /** El resultado de enviar a una impresora concreta, por id: manda sobre lo demás. */
    val resultadoPorImpresora = mutableMapOf<String, ResultadoEnvio>()
```

y cambia `enviar` por:

```kotlin
    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio {
        envios += impresora.id to bytes
        return resultadoPorImpresora[impresora.id] ?: siguientes.removeFirstOrNull() ?: resultado
    }
```

En `T/application/impresion/ColaImpresionTest.kt`:

1. Imports nuevos: `es.laterraza.tpv.application.CatalogRepository`, `org.junit.Assert.assertFalse`.
2. Debajo de `cocina`:

```kotlin
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)
```

3. Debajo de `codificador`:

```kotlin
    private val salud = SaludImpresoras()
```

4. Debajo de `catalogo`:

```kotlin
    private val conRespaldo = FakeCatalogo(
        puestos = mapOf(
            Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id),
            Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
        ),
    )

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
```

5. Sustituye `cola`, `lanzar` y `arrancar` (l.184-196) por:

```kotlin
    private fun TestScope.cola(
        p: PrinterPort = puerto,
        t: PrintJobRepository = trabajos,
        tx: Transaccion = FakeTransaccion(),
        cat: CatalogRepository = catalogo,
    ) = ColaImpresion(
        tx, t, impresoras, cat, ajustes, e.cuentas, e.ventas, e.emisores, codificador, p, salud,
        RelojVirtual(testScheduler), madrid,
    )

    private fun TestScope.lanzar(cola: ColaImpresion): Job {
        val j = backgroundScope.launch { cola.arrancar() }
        runCurrent()
        return j
    }

    private fun TestScope.arrancar(
        p: PrinterPort = puerto,
        t: PrintJobRepository = trabajos,
        tx: Transaccion = FakeTransaccion(),
        cat: CatalogRepository = catalogo,
    ): Job = lanzar(cola(p, t, tx, cat))
```

6. Tests nuevos al final de la clase:

```kotlin
    @Test
    fun `si la principal no conecta al tercer intento sale por el respaldo con la cabecera`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(barra.id, t.impresoEnId)
        assertTrue(t.desviado)
        assertEquals(listOf(cocina.id, cocina.id, cocina.id, barra.id), puerto.envios.map { it.first })
        assertEquals("RESPALDO · PARA COCINA", textos(codificador.documentos.last()).first())
        assertEquals(setOf(cocina.id), salud.caidas())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[barra.id])
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `con la principal caída los trabajos nuevos van directos al respaldo`() = runTest {
        conImpresoras(caja, cocina, barra)
        salud.caer(cocina.id)
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(barra.id, t.impresoEnId)
        assertTrue(t.desviado)
        assertEquals(listOf(barra.id), puerto.envios.map { it.first })
    }

    @Test
    fun `si el respaldo tampoco conecta queda fallido`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.resultado = ResultadoEnvio.NO_CONECTA
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertTrue(t.desviado)
        assertEquals(3, t.intentos)
        assertEquals(6, puerto.envios.size)
        assertEquals(setOf(cocina.id, barra.id), salud.caidas())
        advanceTimeBy(20_000); runCurrent()
        assertEquals(6, puerto.envios.size)
    }

    @Test
    fun `dos minutos sin papel en la principal la desvían al respaldo`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(115_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoImpresora.SIN_PAPEL, salud.estado.value.estados[cocina.id])
        advanceTimeBy(5_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(barra.id, t.impresoEnId)
        assertEquals(setOf(cocina.id), salud.caidas())
    }

    @Test
    fun `sin respaldo la principal caída deja el trabajo fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertFalse(t.desviado)
        assertEquals(setOf(cocina.id), salud.caidas())
    }

    @Test
    fun `si no se puede maquetar queda fallido y la impresora sigue con el siguiente`() = runTest {
        // El puesto de barra no tiene impresora: su comanda va a la caja, que aquí tiene 1 columna.
        conImpresoras(caja.copy(columnas = 1), cocina)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        encolarCaja("pj-2", TipoTrabajo.CAJON, "ev-1", creado = Ejemplos.T0 + 1)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(NO_SE_PUEDE_MAQUETAR, t.ultimoError)
        // El cajón no lleva texto: sale por la misma impresora justo después.
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(listOf(caja.id), puerto.envios.map { it.first })
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.EstadosTest' --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: FAIL al compilar: `Unresolved reference: comoEstado`, `Too many arguments for constructor ColaImpresion` (por `salud`), `Unresolved reference: NO_SE_PUEDE_MAQUETAR`.

- [ ] **Step 3: Implementar**

En `M/domain/impresion/Estados.kt`, detrás de `enum class ResultadoEnvio`:

```kotlin
/** Lo que un envío dice del estado de la impresora: si no contesta, «Sin respuesta». */
fun ResultadoEnvio.comoEstado(): EstadoImpresora = when (this) {
    ResultadoEnvio.OK -> EstadoImpresora.LISTA
    ResultadoEnvio.SIN_PAPEL -> EstadoImpresora.SIN_PAPEL
    ResultadoEnvio.TAPA_ABIERTA -> EstadoImpresora.TAPA_ABIERTA
    ResultadoEnvio.CON_ERROR -> EstadoImpresora.CON_ERROR
    ResultadoEnvio.NO_CONECTA, ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO -> EstadoImpresora.SIN_RESPUESTA
}
```

Sustituye `M/application/impresion/ColaImpresion.kt` entero por:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.CADUCIDAD_CAJON_MS
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LIMITE_AVERIA_MS
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.Ruta
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.comoEstado
import es.laterraza.tpv.domain.impresion.maquetaComanda
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.impresion.ruta
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.sala.Puesto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** El trabajo no cabe en el ancho de la impresora (p. ej., una impresora de 1 columna). */
const val NO_SE_PUEDE_MAQUETAR = "No se puede maquetar"

/** Una avería que dura: qué trabajo la sufre y desde cuándo. */
private typealias Averia = Pair<String, Long>

/**
 * La cola de impresión (§5.2). Una corrutina por impresora activa saca sus trabajos
 * en serie, por hora de creación; las impresoras no se esperan entre sí.
 * Los pendientes siguen en la base: tras reiniciar se vuelven a intentar (puede salir algún duplicado).
 * Una impresora que agota los intentos queda caída en [SaludImpresoras]; sus comandas salen
 * por el respaldo del puesto hasta que vuelve a responder (§6.4).
 */
@Singleton
class ColaImpresion @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val catalogo: CatalogRepository,
    private val ajustes: AjustesRepository,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val codificador: CodificadorImpresion,
    private val puerto: PrinterPort,
    private val salud: SaludImpresoras,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    private class Contexto(
        val impresoras: List<Impresora>,
        val puestos: Map<String, Puesto>,
        val cajaId: String?,
        val caidas: Set<String>,
    ) {
        fun rutaDe(t: TrabajoImpresion) = ruta(t, impresoras, puestos, cajaId, caidas)
    }

    /** Ids de los trabajos que ahora mismo están dentro de una impresora: ninguna otra los coge. */
    private val enCurso = ConcurrentHashMap.newKeySet<String>()

    /** Un canal por impresora atendida: despertarlas es mandar algo a todos. */
    private val canales = ConcurrentHashMap<String, Channel<Unit>>()

    private fun despertar() = canales.values.forEach { it.trySend(Unit) }

    private suspend fun contexto() =
        Contexto(impresoras.todas(), catalogo.puestos(), ajustes.valor(Ajuste.IMPRESORA_CAJA), salud.caidas())

    /**
     * No vuelve mientras no se cancele. Un error de la base no la para: se pasa a [alFallar],
     * se espera [ESPERA_AVERIA_MS] y se sigue.
     */
    suspend fun arrancar(alFallar: (Exception) -> Unit = {}): Unit = coroutineScope {
        // Lo que quedó reclamado en un arranque cancelado ya no está en ninguna impresora.
        enCurso.clear()
        canales.clear()

        launch {
            siempre(alFallar) {
                impresoras.observar().collect { lista ->
                    for (i in lista) {
                        if (!i.activa || canales.containsKey(i.id)) continue
                        val canal = Channel<Unit>(Channel.CONFLATED)
                        canales[i.id] = canal
                        launch { atender(i.id, canal, alFallar) }
                    }
                    despertar()
                }
            }
        }
        // Cambiar la impresora de caja puede mandar un trabajo a otra impresora.
        launch { siempre(alFallar) { ajustes.observar(Ajuste.IMPRESORA_CAJA).collect { despertar() } } }
        siempre(alFallar) {
            trabajos.observarPendientes().collect { pendientes ->
                val c = contexto()
                // §4.4: sin impresora, fallido y sin reintento automático. El que está en una impresora no se toca,
                // y se relee por si ha cambiado desde la lista.
                for (t in pendientes) {
                    if (t.id in enCurso || c.rutaDe(t) != null) continue
                    val actual = trabajos.trabajoPorId(t.id) ?: continue
                    if (actual.estado == EstadoTrabajo.PENDIENTE && actual.id !in enCurso) trabajos.actualizar(actual.fallido(SIN_IMPRESORA))
                }
                despertar()
            }
        }
    }

    /** Repite [bloque] sin fin: si lanza, lo pasa a [alFallar], espera y vuelve a empezar. */
    private suspend fun siempre(alFallar: (Exception) -> Unit, bloque: suspend () -> Unit) {
        while (true) aguantando(alFallar, bloque)
    }

    /** Ejecuta [bloque]; un error que no sea cancelar se pasa a [alFallar] y se espera [ESPERA_AVERIA_MS]. */
    private suspend fun aguantando(alFallar: (Exception) -> Unit, bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            alFallar(e)
            delay(ESPERA_AVERIA_MS)
        }
    }

    /** Atiende una impresora. Si está de baja, espera a que la recuperen. */
    private suspend fun atender(id: String, canal: Channel<Unit>, alFallar: (Exception) -> Unit) {
        var averia: Averia? = null
        while (true) aguantando(alFallar) {
            val impresora = impresoras.impresora(id)?.takeIf { it.activa }
            val siguiente = impresora?.let { reclamarSiguiente(id) }
            when {
                // CatalogRepository no avisa si cambia la impresora de un puesto: se mira de nuevo cada cierto tiempo.
                impresora == null || siguiente == null -> withTimeoutOrNull(ESPERA_AVERIA_MS) { canal.receive() }
                siguiente.first.siguienteIntentoTs > reloj.ahora() -> {
                    enCurso -= siguiente.first.id
                    withTimeoutOrNull(siguiente.first.siguienteIntentoTs - reloj.ahora()) { canal.receive() }
                }
                else -> {
                    val (t, r) = siguiente
                    try {
                        averia = procesar(t, r, impresora, averia?.takeIf { it.first == t.id }, alFallar)
                    } finally {
                        enCurso -= t.id
                    }
                }
            }
        }
    }

    /**
     * Reclama (atómicamente) el primer pendiente de esta impresora y lo vuelve a leer de la base:
     * la lista pudo quedar obsoleta mientras se esperaba a Room. Quien lo recibe debe soltarlo de [enCurso].
     */
    private suspend fun reclamarSiguiente(id: String): Pair<TrabajoImpresion, Ruta>? {
        val c = contexto()
        for (candidato in trabajos.pendientes()) {
            if (c.rutaDe(candidato)?.impresora?.id != id || !enCurso.add(candidato.id)) continue
            val vale = try {
                val c2 = contexto()
                trabajos.trabajoPorId(candidato.id)
                    ?.takeIf { it.estado == EstadoTrabajo.PENDIENTE }
                    ?.let { t -> c2.rutaDe(t)?.takeIf { it.impresora.id == id }?.let { t to it } }
            } catch (e: Throwable) {
                enCurso -= candidato.id
                throw e
            }
            if (vale != null) return vale
            enCurso -= candidato.id
        }
        return null
    }

    /**
     * Devuelve la avería que sigue abierta, o null. No captura errores de la base: suben a
     * [aguantando], que avisa y espera; el trabajo sigue PENDIENTE y se vuelve a intentar.
     * El cajón no se repite si pudo abrirse (corte, tiempo agotado) ni espera averías: un cajón tardío no sirve.
     */
    private suspend fun procesar(t0: TrabajoImpresion, ruta: Ruta, impresora: Impresora, averia: Averia?, alFallar: (Exception) -> Unit): Averia? {
        // Se guarda el desvío antes de enviar: si la principal vuelve, este ya no se mueve.
        val t = if (ruta.desviado && !t0.desviado) t0.copy(desviado = true).also { trabajos.actualizar(it) } else t0
        val cajon = t.tipo == TipoTrabajo.CAJON
        if (cajon && reloj.ahora() - t.creadoTs > CADUCIDAD_CAJON_MS) return fallar(t, "Caducado")
        val documento = documento(t, impresora.columnas, respaldo = ruta.desviado) ?: return null
        val estado = puerto.estado(impresora)
        salud.anotar(impresora.id, estado)
        when (estado) {
            EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR ->
                return if (cajon) fallar(t, estado.texto) else aplazarPorAveria(t, impresora, estado.texto, averia)
            // §6.4: si no responde al estado, se envía igualmente.
            EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
        }
        val r = puerto.enviar(impresora, codificador.codificar(documento, impresora.columnas))
        salud.anotar(impresora.id, r.comoEstado())
        return when (r) {
            ResultadoEnvio.OK -> {
                salud.recuperar(impresora.id)
                marcarImpreso(t, impresora.id, reloj.ahora(), alFallar)
                null
            }
            ResultadoEnvio.SIN_PAPEL, ResultadoEnvio.TAPA_ABIERTA, ResultadoEnvio.CON_ERROR ->
                if (cajon) fallar(t, r.texto) else aplazarPorAveria(t, impresora, r.texto, averia)
            // Si se corta, se repite el trabajo entero (§6.4); al cajón no: quizá ya se abrió.
            ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO ->
                if (cajon) fallar(t, r.texto) else trasFallo(t, impresora, r.texto)
            ResultadoEnvio.NO_CONECTA -> if (cajon) trasFalloCajon(t, impresora, r.texto) else trasFallo(t, impresora, r.texto)
        }
    }

    /** Cuenta un intento; si era el último, la impresora queda caída. */
    private suspend fun trasFallo(t: TrabajoImpresion, impresora: Impresora, texto: String): Averia? {
        val n = t.trasFallo(texto, reloj.ahora())
        return if (n.estado == EstadoTrabajo.FALLIDO) agotado(n, impresora) else { trabajos.actualizar(n); null }
    }

    /** Al cajón que no conecta también se le dan sus intentos, pero nunca se desvía. */
    private suspend fun trasFalloCajon(t: TrabajoImpresion, impresora: Impresora, texto: String): Averia? {
        val n = t.trasFallo(texto, reloj.ahora())
        if (n.estado == EstadoTrabajo.FALLIDO) salud.caer(impresora.id)
        trabajos.actualizar(n)
        return null
    }

    /**
     * El trabajo ha agotado sus intentos o sus 2 minutos de avería: la impresora queda caída.
     * Si su puesto tiene un respaldo que responde, el trabajo sale por él desde cero (§6.4).
     */
    private suspend fun agotado(fallido: TrabajoImpresion, impresora: Impresora): Averia? {
        salud.caer(impresora.id)
        if (!fallido.desviado && contexto().rutaDe(fallido)?.desviado == true) {
            trabajos.actualizar(fallido.desviar(reloj.ahora()))
            despertar()
        } else {
            trabajos.actualizar(fallido)
        }
        return null
    }

    private suspend fun fallar(t: TrabajoImpresion, texto: String): Averia? {
        trabajos.actualizar(t.fallido(texto))
        return null
    }

    /**
     * El papel ya ha salido: si la base falla, se reintenta el marcado sin volver a enviar.
     * No lanza (salvo al cancelar), así que el trabajo nunca queda FALLIDO por esto.
     */
    private suspend fun marcarImpreso(t: TrabajoImpresion, impresoraId: String, ts: Long, alFallar: (Exception) -> Unit) {
        while (true) {
            try {
                tx.ejecutar {
                    trabajos.actualizar(t.impreso(impresoraId, ts))
                    if (t.tipo == TipoTrabajo.COMANDA || t.tipo == TipoTrabajo.ANULACION) trabajos.marcarComandaImpresa(t.origenId, ts)
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                alFallar(e)
                delay(ESPERA_AVERIA_MS)
            }
        }
    }

    /** null si el trabajo ya ha quedado fallido. */
    private suspend fun documento(t: TrabajoImpresion, columnas: Int, respaldo: Boolean): Documento? {
        return when (t.tipo) {
            TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
                val d = trabajos.datosComanda(t.origenId) ?: return noEncontrado(t, "No se encuentra la comanda")
                maquetar(t) { maquetaComanda(d, columnas, zona, respaldo) }
            }
            TipoTrabajo.TICKET -> {
                val v = ventas.venta(t.origenId) ?: return noEncontrado(t, "No se encuentra el ticket")
                val emisor = v.emisorId?.let { emisores.emisor(it) }
                maquetar(t) { maquetaTicket(v, emisor, zona, columnas, copia = t.esCopia) }
            }
            TipoTrabajo.PRECUENTA -> {
                val c = cuentas.cuenta(t.origenId) ?: return noEncontrado(t, "No se encuentra la cuenta")
                val emisor = emisores.vigente()
                maquetar(t) { maquetaPrecuenta(c, tituloCuenta(c), c.precuentaTs ?: c.abiertaTs, emisor, zona, columnas) }
            }
            TipoTrabajo.CAJON -> Documento(listOf(Bloque.Cajon))
            TipoTrabajo.PRUEBA -> noEncontrado(t, "Aún no se imprime")
        }
    }

    /**
     * Una maqueta que lanza (p. ej., `partir` con un ancho imposible) deja el trabajo fallido
     * en vez de parar la impresora en un bucle: la impresora sigue con el siguiente.
     */
    private suspend fun maquetar(t: TrabajoImpresion, hacer: () -> Documento): Documento? =
        try {
            hacer()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            noEncontrado(t, NO_SE_PUEDE_MAQUETAR)
        }

    private suspend fun noEncontrado(t: TrabajoImpresion, texto: String): Documento? {
        trabajos.actualizar(t.fallido(texto))
        return null
    }

    /** §6.4: se espera sin gastar intentos, hasta 2 minutos por trabajo; luego la impresora queda caída. */
    private suspend fun aplazarPorAveria(t: TrabajoImpresion, impresora: Impresora, texto: String, averia: Averia?): Averia? {
        val ahora = reloj.ahora()
        val desde = averia?.second ?: ahora
        if (ahora - desde >= LIMITE_AVERIA_MS) return agotado(t.fallido(texto), impresora)
        trabajos.actualizar(t.aplazar(texto, ahora + ESPERA_AVERIA_MS))
        return t.id to desde
    }
}
```

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.impresion.*' --tests 'es.laterraza.tpv.application.impresion.*' -q`
Expected: PASS, incluidos los 39 tests previos de `ColaImpresionTest`. Si falla algún test previo de cajón con NO_CONECTA, compara: el cajón que no conecta sigue con sus 3 intentos (como antes), y ahora además deja la caja caída.

Después, la batería completa (Hilt valida que `SaludImpresoras` se inyecta):

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/domain/impresion/Estados.kt $M/application/impresion/ColaImpresion.kt $T/application/Fakes.kt $T/domain/impresion/EstadosTest.kt $T/application/impresion/ColaImpresionTest.kt
git commit -m "Impresión: la cola desvía al respaldo cuando cae la principal

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 5: sondeo de caídas, consulta al arrancar y «Reintentar ahora»

**Files:**
- Modify: `M/application/impresion/ColaImpresion.kt`
- Modify: `M/LaTerrazaApp.kt`
- Test: `T/application/impresion/ColaImpresionTest.kt`

**Interfaces:**
- Consumes: `SaludImpresoras` (T3), la cola de T4 (`canales`, `despertar()`, `contexto()`), `SONDEO_CAIDAS_MS` (T1).
- Produces (públicas en `ColaImpresion`):
  - `suspend fun consultarEstados()`
  - `suspend fun reintentarAhora(id: String)`

- [ ] **Step 1: Escribir los tests que fallan**

Al final de `ColaImpresionTest`:

```kotlin
    @Test
    fun `una impresora caída se mira cada 30 segundos y se recupera cuando responde`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_RESPUESTA
        advanceTimeBy(24_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        // A los 30 s se mira: sigue sin responder.
        advanceTimeBy(1_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
        // A los 60 s responde: deja de estar caída.
        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(30_000); runCurrent()
        assertTrue(salud.caidas().isEmpty())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `una impresora caída que se da de baja deja de estar caída`() = runTest {
        conImpresoras(caja, cocina.copy(activa = false))
        salud.caer(cocina.id)
        arrancar()
        advanceTimeBy(30_000); runCurrent()
        assertTrue(salud.caidas().isEmpty())
    }

    @Test
    fun `reintentar ahora saca el trabajo sin esperar y quita la caída`() = runTest {
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        val c = cola()
        lanzar(c)
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(Ejemplos.T0 + ESPERA_AVERIA_MS, trabajos.trabajo("pj-1").siguienteIntentoTs)
        salud.caer(cocina.id)
        advanceTimeBy(1_000); runCurrent()
        puerto.porImpresora.remove(cocina.id)
        c.reintentarAhora(cocina.id)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(Ejemplos.T0 + 1_000, t.impresoTs)
        assertTrue(salud.caidas().isEmpty())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `al arrancar se consulta el estado de las impresoras activas`() = runTest {
        conImpresoras(caja, cocina, barra.copy(activa = false))
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        cola().consultarEstados()
        assertEquals(
            mapOf(caja.id to EstadoImpresora.LISTA, cocina.id to EstadoImpresora.SIN_PAPEL),
            salud.estado.value.estados,
        )
        assertTrue(salud.caidas().isEmpty())
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: FAIL al compilar: `Unresolved reference: reintentarAhora`, `consultarEstados`.

- [ ] **Step 3: Implementar**

En `ColaImpresion.kt`, añade el import `es.laterraza.tpv.domain.impresion.SONDEO_CAIDAS_MS`. En `arrancar`, detrás de la línea `launch { siempre(alFallar) { ajustes.observar(Ajuste.IMPRESORA_CAJA).collect { despertar() } } }`:

```kotlin
        // §6.4: una impresora caída se vuelve a mirar cada 30 s.
        launch {
            siempre(alFallar) {
                delay(SONDEO_CAIDAS_MS)
                sondear()
            }
        }
```

Detrás de `arrancar` (antes de `siempre`):

```kotlin
    /** Al arrancar la app: los chips de la Sala dicen algo desde el principio. */
    suspend fun consultarEstados() {
        for (i in impresoras.todas()) if (i.activa) salud.anotar(i.id, puerto.estado(i))
    }

    /**
     * «Reintentar ahora» (§7): la impresora deja de estar caída, sus pendientes salen ya
     * sin esperar al siguiente intento y se vuelve a mirar su estado.
     */
    suspend fun reintentarAhora(id: String) {
        salud.recuperar(id)
        val ahora = reloj.ahora()
        val c = contexto()
        for (t in trabajos.pendientes()) {
            if (t.id in enCurso || c.rutaDe(t)?.impresora?.id != id) continue
            val actual = trabajos.trabajoPorId(t.id)?.takeIf { it.estado == EstadoTrabajo.PENDIENTE && it.id !in enCurso } ?: continue
            if (actual.siguienteIntentoTs > ahora) trabajos.actualizar(actual.copy(siguienteIntentoTs = ahora))
        }
        impresoras.impresora(id)?.takeIf { it.activa }?.let { salud.anotar(id, puerto.estado(it)) }
        despertar()
    }

    /** Las caídas que responden (o que ya no están activas) dejan de estarlo. */
    private suspend fun sondear() {
        val caidas = salud.caidas()
        if (caidas.isEmpty()) return
        for (id in caidas) {
            val i = impresoras.impresora(id)?.takeIf { it.activa }
            if (i == null) {
                salud.recuperar(id)
                continue
            }
            val estado = puerto.estado(i)
            salud.anotar(id, estado)
            if (estado == EstadoImpresora.LISTA) salud.recuperar(id)
        }
        despertar()
    }
```

En `M/LaTerrazaApp.kt`, dentro de `alcance.launch`, justo antes de `while (isActive) {`:

```kotlin
            launch {
                try {
                    cola.get().consultarEstados()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("ColaImpresion", "No se ha podido consultar el estado de las impresoras", e)
                }
            }
```

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.ColaImpresionTest' -q`
Expected: PASS (los previos y los 4 nuevos).

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/impresion/ColaImpresion.kt $M/LaTerrazaApp.kt $T/application/impresion/ColaImpresionTest.kt
git commit -m "Impresión: sondeo de caídas, estados al arrancar y reintentar ahora

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: fallidos del día, reimprimir un fallido y la copia fallida

**Files:**
- Modify: `M/data/db/PrintJobDao.kt` (detrás de `byId`)
- Modify: `M/application/impresion/PuertosImpresion.kt` (`PrintJobRepository`, detrás de `datosComanda`)
- Modify: `M/data/repo/RoomPrintJobRepository.kt`
- Create: `M/application/impresion/ConsultarSinImprimir.kt`
- Create: `M/application/impresion/ReimprimirFallido.kt`
- Modify: `M/application/impresion/Reimprimir.kt`
- Modify: `T/application/Fakes.kt` (`FakeTrabajos`, `Escenario`)
- Test: `T/data/RoomPrintJobRepositoryTest.kt`, `T/application/impresion/ConsultarSinImprimirTest.kt`, `T/application/impresion/ReimprimirFallidoTest.kt`, `T/application/impresion/ReimprimirTest.kt`, `T/ui/core/tickets/TicketsViewModelTest.kt:133`

**Interfaces:**
- Consumes: `ruta` (T1), `TrabajoImpresion.reencolar` (T1), `tituloCuenta`.
- Produces:
  - `PrintJobRepository.fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion>`
  - `PrintJobRepository.observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>>`
  - `data class SinImprimir(val trabajo: TrabajoImpresion, val impresoraId: String?, val que: String)`
  - `class ConsultarSinImprimir(trabajos, impresoras, catalogo, ajustes, cuentas, ventas, reloj)` con `suspend fun delDia(): List<TrabajoImpresion>`, `suspend fun impresoraDe(lista: List<TrabajoImpresion>, caidas: Set<String> = emptySet()): Map<String, String?>` y `suspend fun describir(lista: List<TrabajoImpresion>): List<SinImprimir>`
  - `class ReimprimirFallido(tx, trabajos, consultar: ConsultarSinImprimir, reloj)` con `suspend operator fun invoke(trabajoId: String)` y `suspend fun deImpresora(id: String, caidas: Set<String>): Int`
  - `const val CAJON_NO_SE_REIMPRIME = "El cajón no se reimprime: ábrelo otra vez"` y `const val YA_NO_ESTA_SIN_IMPRIMIR = "Ese papel ya no está sin imprimir"`
  - `Escenario.sinImprimir` y `Escenario.reimprimirFallido`

- [ ] **Step 1: Escribir los tests que fallan**

En `T/data/RoomPrintJobRepositoryTest.kt` (si falta, añade el import `es.laterraza.tpv.domain.impresion.EstadoTrabajo`):

```kotlin
    @Test
    fun `los fallidos de un día y desde una hora, por orden`() = runTest {
        val dia = 86_400_000L
        repo.insertar(
            listOf(
                trabajo("pj-1").copy(estado = EstadoTrabajo.FALLIDO),
                trabajo("pj-2", Ejemplos.T0 + 1),
                trabajo("pj-3", Ejemplos.T0 - 1).copy(estado = EstadoTrabajo.FALLIDO),
                trabajo("pj-4", Ejemplos.T0 + dia).copy(estado = EstadoTrabajo.FALLIDO),
            ),
        )
        assertEquals(listOf("pj-3", "pj-1"), repo.fallidosEntre(Ejemplos.T0 - 1, Ejemplos.T0 + dia).map { it.id })
        assertEquals(listOf("pj-1", "pj-4"), repo.observarFallidosDesde(Ejemplos.T0).first().map { it.id })
    }
```

Crea `T/application/impresion/ConsultarSinImprimirTest.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ConsultarSinImprimirTest {

    private val e = Escenario()
    private val dia = 86_400_000L
    private val hoy = Ejemplos.T0 - Ejemplos.T0 % dia

    private fun t(id: String, tipo: TipoTrabajo, origen: String, creado: Long = Ejemplos.T0, puestoId: String? = null, copia: Boolean = false) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = origen, puestoId = puestoId, esCopia = copia,
            estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta",
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    @Test
    fun `del día solo los fallidos de hoy, por hora`() = runTest {
        e.trabajos.insertar(
            listOf(
                t("pj-ayer", TipoTrabajo.CAJON, "ev-0", hoy - 1),
                t("pj-2", TipoTrabajo.CAJON, "ev-2", Ejemplos.T0 + 5),
                t("pj-1", TipoTrabajo.CAJON, "ev-1", hoy),
                TrabajoImpresion.deCaja("pj-p", TipoTrabajo.CAJON, "ev-3", Ejemplos.T0, Ejemplos.ACTOR.empleadoId),
                t("pj-manana", TipoTrabajo.CAJON, "ev-4", hoy + dia),
            ),
        )
        assertEquals(listOf("pj-1", "pj-2"), e.sinImprimir.delDia().map { it.id })
    }

    @Test
    fun `describe cada tipo y dice a qué impresora iba`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        // Al cobrar, la I1 queda libre: se abre otra cuenta para la precuenta.
        val otra = e.abrirMesa(Ejemplos.I1.id, comensales = 1)
        e.trabajos.datos["c1"] = DatosComanda(TipoComanda.COMANDA, "Cocina", 3, Ejemplos.T0, mesa = "4", lineas = emptyList())
        e.trabajos.datos["c2"] = DatosComanda(TipoComanda.ANULACION, "Cocina", 4, Ejemplos.T0, etiqueta = "Juan", lineas = emptyList())
        e.trabajos.datos["c3"] = DatosComanda(TipoComanda.COMANDA, "Barra", 5, Ejemplos.T0, lineas = emptyList())
        val lista = listOf(
            t("pj-1", TipoTrabajo.COMANDA, "c1", puestoId = Ejemplos.COCINA.id),
            t("pj-2", TipoTrabajo.ANULACION, "c2", puestoId = Ejemplos.COCINA.id),
            t("pj-3", TipoTrabajo.COMANDA, "c3", puestoId = Ejemplos.PUESTO_BARRA.id),
            t("pj-4", TipoTrabajo.COMANDA, "c-x", puestoId = Ejemplos.COCINA.id),
            t("pj-5", TipoTrabajo.TICKET, venta.id),
            t("pj-6", TipoTrabajo.TICKET, venta.id, copia = true),
            t("pj-7", TipoTrabajo.PRECUENTA, otra.id),
            t("pj-8", TipoTrabajo.CAJON, "ev-1"),
            t("pj-9", TipoTrabajo.PRUEBA, "imp-caja"),
        )
        val s = e.sinImprimir.describir(lista)
        assertEquals(
            listOf(
                "Comanda · Mesa 4 · Cocina",
                "Anulación · Barra · Juan · Cocina",
                "Comanda · Barra · Barra",
                "Comanda",
                "Ticket T-000001",
                "Ticket T-000001 (copia)",
                "Precuenta · ${tituloCuenta(e.cuenta(otra.id))}",
                "Cajón",
                "Prueba",
            ),
            s.map { it.que },
        )
        // Los puestos de Ejemplos no tienen impresora: todo va a la de caja.
        assertEquals(List(9) { "imp-caja" }, s.map { it.impresoraId })
        assertEquals(lista, s.map { it.trabajo })
    }

    @Test
    fun `sin impresora de caja no hay a dónde`() = runTest {
        val d = e.sinImprimir.impresoraDe(listOf(t("pj-1", TipoTrabajo.TICKET, "v-1")))
        assertEquals(mapOf("pj-1" to null), d)
    }
}
```

Crea `T/application/impresion/ReimprimirFallidoTest.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReimprimirFallidoTest {

    private val e = Escenario()

    private fun t(id: String, tipo: TipoTrabajo, estado: EstadoTrabajo = EstadoTrabajo.FALLIDO, creado: Long = Ejemplos.T0) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = "o-$id", puestoId = null, estado = estado,
            intentos = 3, desviado = true, ultimoError = "No conecta",
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    @Test
    fun `un fallido vuelve a la cola desde cero sin crear otro`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.TICKET)))
        e.reloj.ts = Ejemplos.T0 + 60_000
        e.reimprimirFallido("pj-1")
        val r = e.trabajos.flujo.value.single()
        assertEquals(EstadoTrabajo.PENDIENTE, r.estado)
        assertEquals(0, r.intentos)
        assertFalse(r.desviado)
        assertEquals(Ejemplos.T0 + 60_000, r.siguienteIntentoTs)
        assertEquals(Ejemplos.T0, r.creadoTs)
    }

    @Test
    fun `el cajón no se reimprime`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.CAJON)))
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirFallido("pj-1") }
        assertEquals(CAJON_NO_SE_REIMPRIME, err.message)
        assertEquals(EstadoTrabajo.FALLIDO, e.trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `lo que ya no está fallido o no existe avisa`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.TICKET, EstadoTrabajo.IMPRESO)))
        assertEquals(YA_NO_ESTA_SIN_IMPRIMIR, esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirFallido("pj-1") }.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirFallido("pj-x") }
    }

    @Test
    fun `de una impresora reencola sus fallidos de hoy salvo el cajón`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(
            listOf(
                t("pj-1", TipoTrabajo.TICKET),
                t("pj-2", TipoTrabajo.CAJON),
                t("pj-3", TipoTrabajo.PRECUENTA),
                t("pj-ayer", TipoTrabajo.TICKET, creado = Ejemplos.T0 - 86_400_000L),
            ),
        )
        assertEquals(2, e.reimprimirFallido.deImpresora("imp-caja", emptySet()))
        val estados = e.trabajos.flujo.value.associate { it.id to it.estado }
        assertEquals(EstadoTrabajo.PENDIENTE, estados["pj-1"])
        assertEquals(EstadoTrabajo.FALLIDO, estados["pj-2"])
        assertEquals(EstadoTrabajo.PENDIENTE, estados["pj-3"])
        assertEquals(EstadoTrabajo.FALLIDO, estados["pj-ayer"])
        assertEquals(0, e.reimprimirFallido.deImpresora("imp-cocina", emptySet()))
    }
}
```

En `T/application/impresion/ReimprimirTest.kt`, sustituye el test «si el ticket no llegó a salir se imprime el original» por estos dos:

```kotlin
    @Test
    fun `si el ticket no llegó a salir se reencola el mismo`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.FALLIDO)
        assertFalse(e.reimprimir(venta.id))
        val ticket = e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.TICKET }
        assertEquals(EstadoTrabajo.PENDIENTE, ticket.estado)
        assertEquals(0, ticket.intentos)
        assertFalse(ticket.esCopia)
        assertEquals("0", e.auditoria.eventos.single { it.tipo == TipoEvento.TICKET_REIMPRESO }.datos["copia"])
    }

    @Test
    fun `si la copia no llegó a salir se reencola la copia`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        assertTrue(e.reimprimir(venta.id))
        e.trabajos.flujo.value = e.trabajos.flujo.value.map {
            if (it.tipo == TipoTrabajo.TICKET && it.esCopia) it.copy(estado = EstadoTrabajo.FALLIDO) else it
        }
        assertTrue(e.reimprimir(venta.id))
        val tickets = e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.TICKET }
        assertEquals(listOf(EstadoTrabajo.IMPRESO, EstadoTrabajo.PENDIENTE), tickets.map { it.estado })
        assertEquals(listOf(false, true), tickets.map { it.esCopia })
        assertEquals(listOf("1", "1"), e.auditoria.eventos.filter { it.tipo == TipoEvento.TICKET_REIMPRESO }.map { it.datos["copia"] })
    }
```

En `T/ui/core/tickets/TicketsViewModelTest.kt:133`, el ticket fallido ya no se duplica: cambia

```kotlin
        assertEquals(2, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
```

por

```kotlin
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.*' --tests 'es.laterraza.tpv.data.RoomPrintJobRepositoryTest' --tests 'es.laterraza.tpv.ui.core.tickets.*' -q`
Expected: FAIL al compilar: `Unresolved reference: fallidosEntre`, `sinImprimir`, `reimprimirFallido`, `CAJON_NO_SE_REIMPRIME`.

- [ ] **Step 3: Implementar**

`M/data/db/PrintJobDao.kt`, detrás de `byId`:

```kotlin
    @Query("SELECT * FROM print_jobs WHERE status = 'FALLIDO' AND created_ts >= :desde AND created_ts < :hasta ORDER BY created_ts, rowid")
    suspend fun failedBetween(desde: Long, hasta: Long): List<PrintJobEntity>

    @Query("SELECT * FROM print_jobs WHERE status = 'FALLIDO' AND created_ts >= :desde ORDER BY created_ts, rowid")
    fun observeFailedSince(desde: Long): Flow<List<PrintJobEntity>>
```

`M/application/impresion/PuertosImpresion.kt`, en `PrintJobRepository`, detrás de `datosComanda`:

```kotlin
    /** Los fallidos creados entre [desde] (incluido) y [hasta] (excluido), por hora de creación. */
    suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion>

    /** Los fallidos creados desde [desde], por hora de creación. */
    fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>>
```

`M/data/repo/RoomPrintJobRepository.kt`, detrás de `datosComanda`:

```kotlin
    override suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion> =
        dao.failedBetween(desde, hasta).map { it.aDominio() }

    override fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>> =
        dao.observeFailedSince(desde).map { l -> l.map { it.aDominio() } }
```

`T/application/Fakes.kt`, en `FakeTrabajos`, detrás de `datosComanda`:

```kotlin
    override suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion> =
        flujo.value.filter { it.estado == EstadoTrabajo.FALLIDO && it.creadoTs >= desde && it.creadoTs < hasta }.sortedBy { it.creadoTs }

    override fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.estado == EstadoTrabajo.FALLIDO && it.creadoTs >= desde }.sortedBy { it.creadoTs } }
```

Crea `M/application/impresion/ConsultarSinImprimir.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.ruta
import es.laterraza.tpv.domain.impresion.tituloCuenta
import javax.inject.Inject

private const val HORA_MS = 3_600_000L

/** Una fila de «Sin imprimir»: el trabajo, la impresora por la que debía salir y qué era. */
data class SinImprimir(val trabajo: TrabajoImpresion, val impresoraId: String?, val que: String)

/** Lo que no salió hoy (§7): solo el día en curso, para reimprimirlo o abrir el cajón con la llave. */
class ConsultarSinImprimir @Inject constructor(
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val catalogo: CatalogRepository,
    private val ajustes: AjustesRepository,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val reloj: Clock,
) {
    /** Los fallidos creados hoy, por hora de creación. */
    suspend fun delDia(): List<TrabajoImpresion> {
        val desde = reloj.inicioDelDia(reloj.ahora())
        // 26 h pasan del día siguiente aunque el día tenga 25 (cambio de hora).
        val hasta = reloj.inicioDelDia(desde + 26 * HORA_MS)
        return trabajos.fallidosEntre(desde, hasta)
    }

    /** Por id de trabajo, la impresora por la que sale (o salía) ahora; null si no hay ninguna. */
    suspend fun impresoraDe(lista: List<TrabajoImpresion>, caidas: Set<String> = emptySet()): Map<String, String?> {
        if (lista.isEmpty()) return emptyMap()
        val todas = impresoras.todas()
        val puestos = catalogo.puestos()
        val cajaId = ajustes.valor(Ajuste.IMPRESORA_CAJA)
        return lista.associate { it.id to ruta(it, todas, puestos, cajaId, caidas)?.impresora?.id }
    }

    suspend fun describir(lista: List<TrabajoImpresion>): List<SinImprimir> {
        val donde = impresoraDe(lista)
        return lista.map { SinImprimir(it, donde[it.id], que(it)) }
    }

    private suspend fun que(t: TrabajoImpresion): String = when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
            val tipo = if (t.tipo == TipoTrabajo.ANULACION) "Anulación" else "Comanda"
            val d = trabajos.datosComanda(t.origenId)
            if (d == null) {
                tipo
            } else {
                val sitio = when {
                    d.mesa != null -> "Mesa ${d.mesa}"
                    d.etiqueta != null -> "Barra · ${d.etiqueta}"
                    else -> "Barra"
                }
                "$tipo · $sitio · ${d.puesto}"
            }
        }
        TipoTrabajo.TICKET -> ventas.venta(t.origenId)?.let { "Ticket ${it.ticket}" + if (t.esCopia) " (copia)" else "" } ?: "Ticket"
        TipoTrabajo.PRECUENTA -> cuentas.cuenta(t.origenId)?.let { "Precuenta · ${tituloCuenta(it)}" } ?: "Precuenta"
        TipoTrabajo.CAJON -> "Cajón"
        TipoTrabajo.PRUEBA -> "Prueba"
    }
}
```

Crea `M/application/impresion/ReimprimirFallido.kt`:

```kotlin
package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import javax.inject.Inject

const val CAJON_NO_SE_REIMPRIME = "El cajón no se reimprime: ábrelo otra vez"
const val YA_NO_ESTA_SIN_IMPRIMIR = "Ese papel ya no está sin imprimir"

/**
 * Vuelve a poner en la cola un papel que no salió: el mismo trabajo, desde cero y por la
 * principal (§7). No se audita: no es un papel nuevo. El cajón no: un cajón tardío no sirve.
 */
class ReimprimirFallido @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val consultar: ConsultarSinImprimir,
    private val reloj: Clock,
) {
    suspend operator fun invoke(trabajoId: String) {
        tx.ejecutar {
            val t = trabajos.trabajoPorId(trabajoId) ?: throw ErrorCuenta.NoEncontrado("el trabajo")
            if (t.estado != EstadoTrabajo.FALLIDO) throw ErrorCuenta.TransicionInvalida(YA_NO_ESTA_SIN_IMPRIMIR)
            if (t.tipo == TipoTrabajo.CAJON) throw ErrorCuenta.TransicionInvalida(CAJON_NO_SE_REIMPRIME)
            trabajos.actualizar(t.reencolar(reloj.ahora()))
        }
    }

    /** Reencola los fallidos de hoy de una impresora, salvo los cajones. Devuelve cuántos. */
    suspend fun deImpresora(id: String, caidas: Set<String>): Int {
        val lista = consultar.delDia().filter { it.tipo != TipoTrabajo.CAJON }
        val donde = consultar.impresoraDe(lista, caidas)
        val suyos = lista.filter { donde[it.id] == id }
        if (suyos.isEmpty()) return 0
        tx.ejecutar {
            val ahora = reloj.ahora()
            for (t in suyos) trabajos.actualizar(t.reencolar(ahora))
        }
        return suyos.size
    }
}
```

`M/application/impresion/Reimprimir.kt`: sustituye el KDoc de la clase por

```kotlin
/**
 * Vuelve a sacar el ticket de una venta. Nunca abre el cajón ni toca la serie:
 * es el mismo ticket otra vez (§6.2). Si el último ticket no llegó a salir, se
 * reencola ese mismo (original o copia); si no, se encola uno nuevo, que es COPIA
 * cuando el original ya salió. Devuelve si sale como COPIA.
 */
```

e `invoke` por

```kotlin
    suspend operator fun invoke(ventaId: String): Boolean {
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        // Se mira antes de la transacción: si ya hay algún ticket de esta venta, esto es una copia.
        val tickets = trabajos.observarDe(ventaId).first().filter { it.tipo == TipoTrabajo.TICKET }
        // Con el original aún en cola no se encola otro: saldría dos veces o una COPIA antes que el original.
        if (tickets.any { it.estado == EstadoTrabajo.PENDIENTE }) throw ErrorCuenta.TransicionInvalida(TICKET_AUN_IMPRIMIENDO)
        val fallido = tickets.lastOrNull()?.takeIf { it.estado == EstadoTrabajo.FALLIDO }
        val copia = fallido?.esCopia ?: tickets.any { it.estado == EstadoTrabajo.IMPRESO }
        return tx.ejecutar {
            val venta = ventas.venta(ventaId) ?: throw ErrorCuenta.NoEncontrado("el ticket")
            val ts = reloj.ahora()
            if (fallido != null) {
                trabajos.actualizar(fallido.reencolar(ts))
            } else {
                trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId, esCopia = copia)))
            }
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.TICKET_REIMPRESO, TipoEntidad.VENTA, venta.id,
                    mapOf("ticket" to venta.ticket, "copia" to if (copia) "1" else "0"),
                ),
            )
            copia
        }
    }
```

`T/application/Fakes.kt`, en `Escenario`, detrás de `val reimprimir = …`:

```kotlin
    val sinImprimir = ConsultarSinImprimir(trabajos, impresoras, catalogo, ajustes, cuentas, ventas, reloj)
    val reimprimirFallido = ReimprimirFallido(tx, trabajos, sinImprimir, reloj)
```

(con los imports `es.laterraza.tpv.application.impresion.ConsultarSinImprimir` y `es.laterraza.tpv.application.impresion.ReimprimirFallido`).

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.*' --tests 'es.laterraza.tpv.data.RoomPrintJobRepositoryTest' --tests 'es.laterraza.tpv.ui.core.tickets.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS (Room valida las consultas nuevas al compilar).

- [ ] **Step 5: Commit**

```bash
git add $M/data/db/PrintJobDao.kt $M/application/impresion/PuertosImpresion.kt $M/data/repo/RoomPrintJobRepository.kt $M/application/impresion/ConsultarSinImprimir.kt $M/application/impresion/ReimprimirFallido.kt $M/application/impresion/Reimprimir.kt $T/application/Fakes.kt $T/data/RoomPrintJobRepositoryTest.kt $T/application/impresion/ConsultarSinImprimirTest.kt $T/application/impresion/ReimprimirFallidoTest.kt $T/application/impresion/ReimprimirTest.kt $T/ui/core/tickets/TicketsViewModelTest.kt
git commit -m "Impresión: fallidos del día, reimprimir un fallido y la copia fallida

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: con la caja caída, el cajón se abre con la llave

**Files:**
- Modify: `M/application/impresion/AbrirCajon.kt`
- Modify: `T/application/Fakes.kt` (`Escenario`)
- Modify: `T/ui/core/sala/SalaViewModelTest.kt:163`
- Test: `T/application/impresion/AbrirCajonTest.kt`

**Interfaces:**
- Consumes: `SaludImpresoras` (T3).
- Produces:
  - `const val CAJA_NO_RESPONDE = "La impresora de caja no responde: abre el cajón con la llave"`
  - Constructor `AbrirCajon(tx, impresoras, ajustes, trabajos, salud: SaludImpresoras, auditoria, autorizar, reloj, ids, actor)`
  - `Escenario.salud: SaludImpresoras`

- [ ] **Step 1: Escribir el test que falla**

En `AbrirCajonTest`:

```kotlin
    @Test
    fun `con la caja caída avisa de usar la llave y no crea nada`() = runTest {
        e.configurarCaja()
        e.salud.caer("imp-caja")
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon("1234") }
        assertEquals(CAJA_NO_RESPONDE, err.message)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.impresion.AbrirCajonTest' -q`
Expected: FAIL al compilar: `Unresolved reference: salud`, `CAJA_NO_RESPONDE`.

- [ ] **Step 3: Implementar**

En `AbrirCajon.kt`, detrás de `CAJON_NO_ABIERTO`:

```kotlin
const val CAJA_NO_RESPONDE = "La impresora de caja no responde: abre el cajón con la llave"
```

En el constructor, detrás de `private val trabajos: PrintJobRepository,`:

```kotlin
    private val salud: SaludImpresoras,
```

En `invoke`, detrás de `if (!caja.tieneCajon) throw ErrorCuenta.TransicionInvalida(CAJA_SIN_CAJON)`:

```kotlin
        // §6.4: sin respuesta, el cajón no se abriría; mejor la llave ya que esperar y que no se abra.
        if (caja.id in salud.caidas()) throw ErrorCuenta.TransicionInvalida(CAJA_NO_RESPONDE)
```

En `Escenario` (`T/application/Fakes.kt`), justo antes de `val abrirCajon = …`:

```kotlin
    val salud = SaludImpresoras()
```

y `abrirCajon` queda:

```kotlin
    val abrirCajon = AbrirCajon(tx, impresoras, ajustes, trabajos, salud, auditoria, autorizar, reloj, ids, actor)
```

(import `es.laterraza.tpv.application.impresion.SaludImpresoras`).

En `T/ui/core/sala/SalaViewModelTest.kt:163`:

```kotlin
        val abrir = AbrirCajon(lenta, e.impresoras, e.ajustes, e.trabajos, e.salud, e.auditoria, e.autorizar, e.reloj, e.ids, e.actor)
```

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/impresion/AbrirCajon.kt $T/application/Fakes.kt $T/ui/core/sala/SalaViewModelTest.kt $T/application/impresion/AbrirCajonTest.kt
git commit -m "Impresión: con la caja caída, el cajón se abre con la llave

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: chips de impresoras y banda de caídas en Sala y Cuenta

**Files:**
- Create: `M/ui/core/avisos/Avisos.kt` (tipos y función pura)
- Create: `M/ui/core/avisos/AvisosImpresionViewModel.kt`
- Create: `M/ui/core/avisos/AvisosImpresion.kt` (composables)
- Modify: `M/ui/core/Tema.kt` (`ColoresSala.lista`)
- Modify: `M/ui/core/CasosCore.kt`
- Modify: `M/ui/core/MainActivity.kt`
- Modify: `M/ui/core/sala/SalaPantalla.kt`
- Modify: `M/ui/core/cuenta/CuentaPantalla.kt`
- Test: `T/ui/core/avisos/AvisosTest.kt`, `T/ui/core/avisos/AvisosImpresionViewModelTest.kt`

**Interfaces:**
- Consumes: `Salud` y `SaludImpresoras` (T3), `ColaImpresion.reintentarAhora` (T5), `ConsultarSinImprimir.impresoraDe`, `ReimprimirFallido.deImpresora` y `PrintJobRepository.observarFallidosDesde` (T6), `Escenario.salud` (T7).
- Produces:
  - `enum class Tono { BIEN, AVISO, MAL }`
  - `data class AvisoImpresora(val id: String, val nombre: String, val ip: String, val texto: String, val tono: Tono, val ultimoError: String?, val pendientes: Int, val fallidos: Int)`
  - `data class VistaAvisos(val impresoras: List<AvisoImpresora> = emptyList(), val bandas: List<String> = emptyList())`
  - `fun avisos(impresoras: List<Impresora>, cajaId: String?, puestos: Map<String, Puesto>, salud: Salud, pendientes: List<Pair<TrabajoImpresion, String?>>, fallidos: List<Pair<TrabajoImpresion, String?>>): VistaAvisos`
  - `class AvisosImpresionViewModel(salud, impresoras, ajustes, catalogo, trabajos, sinImprimir, reintentar: suspend (String) -> Unit, reimprimirFallido, minutos: Flow<Long>, reloj)` con `estado: StateFlow<VistaAvisos>`, `reintentarAhora(id)` y `reimprimirFallidos(id)`
  - `@Composable fun ChipsImpresoras(vm: AvisosImpresionViewModel)` y `@Composable fun BandaCaidas(vm: AvisosImpresionViewModel)`
  - `SalaPantalla(vm, impresion, reloj, …)` y `CuentaPantalla(vm, impresion, cuentaId, …)`

- [ ] **Step 1: Escribir los tests que fallan**

Crea `T/ui/core/avisos/AvisosTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.avisos

import es.laterraza.tpv.application.impresion.Salud
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import org.junit.Assert.assertEquals
import org.junit.Test

class AvisosTest {

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val todas = listOf(caja, cocina, barra, barra.copy(id = "imp-baja", nombre = "Vieja", activa = false))
    private val puestos = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id))

    private fun t(id: String, tipo: TipoTrabajo = TipoTrabajo.COMANDA, intentos: Int = 0, error: String? = null, creado: Long = Ejemplos.T0) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = "o-$id", puestoId = null, intentos = intentos, ultimoError = error,
            estado = if (intentos >= 3) EstadoTrabajo.FALLIDO else EstadoTrabajo.PENDIENTE,
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    private fun vista(
        salud: Salud = Salud(),
        pendientes: List<Pair<TrabajoImpresion, String?>> = emptyList(),
        fallidos: List<Pair<TrabajoImpresion, String?>> = emptyList(),
    ) = avisos(todas, caja.id, puestos, salud, pendientes, fallidos)

    @Test
    fun `solo las activas y todas listas`() {
        val v = vista()
        assertEquals(listOf("Caja", "Cocina", "Barra"), v.impresoras.map { it.nombre })
        assertEquals(List(3) { "Lista" }, v.impresoras.map { it.texto })
        assertEquals(List(3) { Tono.BIEN }, v.impresoras.map { it.tono })
        assertEquals("192.168.1.51", v.impresoras[1].ip)
        assertEquals(emptyList<String>(), v.bandas)
    }

    @Test
    fun `la prioridad del chip`() {
        val v = vista(
            salud = Salud(
                caidas = setOf(cocina.id),
                estados = mapOf(caja.id to EstadoImpresora.SIN_PAPEL, barra.id to EstadoImpresora.LISTA),
            ),
            pendientes = listOf(
                t("pj-1", intentos = 1, error = "No conecta") to barra.id,
                t("pj-2", error = "Sin papel", creado = Ejemplos.T0 + 1) to caja.id,
            ),
            fallidos = listOf(t("pj-3", intentos = 3, error = "No conecta") to cocina.id),
        )
        assertEquals(listOf("Sin papel", "Sin respuesta", "Reintentando"), v.impresoras.map { it.texto })
        assertEquals(listOf(Tono.AVISO, Tono.MAL, Tono.AVISO), v.impresoras.map { it.tono })
        assertEquals(listOf(1, 0, 1), v.impresoras.map { it.pendientes })
        assertEquals(listOf(0, 1, 0), v.impresoras.map { it.fallidos })
        assertEquals(listOf("Sin papel", "No conecta", "No conecta"), v.impresoras.map { it.ultimoError })
    }

    @Test
    fun `sin respuesta manda aunque no esté caída, y los fallidos antes que la avería`() {
        val v = vista(
            salud = Salud(estados = mapOf(caja.id to EstadoImpresora.SIN_RESPUESTA, cocina.id to EstadoImpresora.TAPA_ABIERTA)),
            fallidos = listOf(t("pj-1", intentos = 3) to cocina.id, t("pj-2", intentos = 3) to cocina.id),
        )
        assertEquals(listOf("Sin respuesta", "2 sin imprimir", "Lista"), v.impresoras.map { it.texto })
    }

    @Test
    fun `un cajón fallido no deja el chip en rojo`() {
        val v = vista(fallidos = listOf(t("pj-1", tipo = TipoTrabajo.CAJON, intentos = 3) to caja.id))
        assertEquals("Lista", v.impresoras.first().texto)
        assertEquals(0, v.impresoras.first().fallidos)
    }

    @Test
    fun `las bandas de caídas`() {
        assertEquals(
            listOf("Caja no responde", "Cocina no responde: las comandas salen por Barra"),
            vista(salud = Salud(caidas = setOf(caja.id, cocina.id))).bandas,
        )
        // Con el respaldo también caído, no hay por dónde.
        assertEquals(
            listOf("Cocina no responde", "Barra no responde"),
            vista(salud = Salud(caidas = setOf(cocina.id, barra.id))).bandas,
        )
    }
}
```

Crea `T/ui/core/avisos/AvisosImpresionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.avisos

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AvisosImpresionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val reintentadas = mutableListOf<String>()

    private val vm by lazy {
        AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            { reintentadas += it }, e.reimprimirFallido, flowOf(Ejemplos.T0), e.reloj,
        )
    }

    private fun fallido(id: String, tipo: TipoTrabajo) = TrabajoImpresion(
        id = id, tipo = tipo, origenId = "o-$id", puestoId = null, estado = EstadoTrabajo.FALLIDO, intentos = 3,
        ultimoError = "No conecta", siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `sigue la salud de la caja y saca la banda`() = runTest {
        e.configurarCaja()
        assertEquals(listOf("Lista"), vm.estado.value.impresoras.map { it.texto })
        e.salud.caer("imp-caja")
        assertEquals("Sin respuesta", vm.estado.value.impresoras.single().texto)
        assertEquals(listOf("Caja no responde"), vm.estado.value.bandas)
    }

    @Test
    fun `cuenta los fallidos de hoy y los reimprime`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(listOf(fallido("pj-1", TipoTrabajo.TICKET), fallido("pj-2", TipoTrabajo.CAJON)))
        assertEquals("1 sin imprimir", vm.estado.value.impresoras.single().texto)
        vm.reimprimirFallidos("imp-caja")
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.FALLIDO, e.trabajos.trabajo("pj-2").estado)
        assertEquals("1 enviado otra vez", vm.mensaje.value)
        // Reencolado desde cero: ni intentos ni error, así que el chip vuelve a «Lista».
        assertEquals("Lista", vm.estado.value.impresoras.single().texto)
    }

    @Test
    fun `reintentar ahora llama a la cola`() = runTest {
        e.configurarCaja()
        vm.reintentarAhora("imp-caja")
        assertEquals(listOf("imp-caja"), reintentadas)
    }
}
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.avisos.*' -q`
Expected: FAIL al compilar: `Unresolved reference: avisos`, `AvisosImpresionViewModel`, `Tono`.

- [ ] **Step 3: Implementar**

Crea `M/ui/core/avisos/Avisos.kt`:

```kotlin
package es.laterraza.tpv.ui.core.avisos

import es.laterraza.tpv.application.impresion.Salud
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.sala.Puesto

enum class Tono { BIEN, AVISO, MAL }

/** El chip de una impresora y lo que enseña su diálogo. */
data class AvisoImpresora(
    val id: String,
    val nombre: String,
    val ip: String,
    val texto: String,
    val tono: Tono,
    val ultimoError: String?,
    val pendientes: Int,
    val fallidos: Int,
)

data class VistaAvisos(val impresoras: List<AvisoImpresora> = emptyList(), val bandas: List<String> = emptyList())

private val AVERIAS = setOf(EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR)

/**
 * Los chips de las impresoras activas y las bandas de las caídas (§7). [pendientes] y
 * [fallidos] llevan, por trabajo, la impresora por la que sale. Un cajón fallido no cuenta:
 * no se reimprime y dejaría el chip en rojo todo el día.
 */
fun avisos(
    impresoras: List<Impresora>,
    cajaId: String?,
    puestos: Map<String, Puesto>,
    salud: Salud,
    pendientes: List<Pair<TrabajoImpresion, String?>>,
    fallidos: List<Pair<TrabajoImpresion, String?>>,
): VistaAvisos {
    val activas = impresoras.filter { it.activa }
    val chips = activas.map { i ->
        val suyos = pendientes.filter { it.second == i.id }.map { it.first }
        val rotos = fallidos.filter { it.second == i.id && it.first.tipo != TipoTrabajo.CAJON }.map { it.first }
        val estado = salud.estados[i.id]
        val (texto, tono) = when {
            i.id in salud.caidas || estado == EstadoImpresora.SIN_RESPUESTA -> "Sin respuesta" to Tono.MAL
            rotos.isNotEmpty() -> "${rotos.size} sin imprimir" to Tono.MAL
            estado != null && estado in AVERIAS -> estado.texto to Tono.AVISO
            suyos.any { it.intentos > 0 || it.ultimoError != null } -> "Reintentando" to Tono.AVISO
            else -> "Lista" to Tono.BIEN
        }
        val ultimoError = (suyos + rotos).filter { it.ultimoError != null }.maxByOrNull { it.creadoTs }?.ultimoError
        AvisoImpresora(i.id, i.nombre, i.host, texto, tono, ultimoError, suyos.size, rotos.size)
    }
    val porId = activas.associateBy { it.id }
    val bandas = activas.filter { it.id in salud.caidas }.map { c ->
        if (c.id == cajaId) {
            "Caja no responde"
        } else {
            val respaldo = puestos.values
                .filter { it.impresoraId == c.id }
                .mapNotNull { p -> p.respaldoId?.let { porId[it] } }
                .firstOrNull { it.id != c.id && it.id !in salud.caidas }
            if (respaldo != null) "${c.nombre} no responde: las comandas salen por ${respaldo.nombre}" else "${c.nombre} no responde"
        }
    }
    return VistaAvisos(chips, bandas)
}
```

Crea `M/ui/core/avisos/AvisosImpresionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.avisos

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.impresion.Salud
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn

/** Los chips de impresoras de Sala y Cuenta (§7): uno para las dos pantallas. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvisosImpresionViewModel(
    private val salud: SaludImpresoras,
    impresoras: PrinterRepository,
    ajustes: AjustesRepository,
    private val catalogo: CatalogRepository,
    trabajos: PrintJobRepository,
    private val sinImprimir: ConsultarSinImprimir,
    private val reintentar: suspend (String) -> Unit,
    private val reimprimirFallido: ReimprimirFallido,
    minutos: Flow<Long>,
    reloj: Clock,
) : VistaModeloBase() {

    private class Entrada(
        val salud: Salud,
        val impresoras: List<Impresora>,
        val cajaId: String?,
        val pendientes: List<TrabajoImpresion>,
        val fallidos: List<TrabajoImpresion>,
    )

    /** Al cambiar de día se deja de contar lo de ayer. */
    private val fallidos = minutos.map { reloj.inicioDelDia(it) }.distinctUntilChanged()
        .flatMapLatest { trabajos.observarFallidosDesde(it) }

    val estado: StateFlow<VistaAvisos> = combine(
        salud.estado, impresoras.observar(), ajustes.observar(Ajuste.IMPRESORA_CAJA), trabajos.observarPendientes(), fallidos,
    ) { s, l, cajaId, p, f -> Entrada(s, l, cajaId, p, f) }
        .mapLatest { x ->
            val donde = sinImprimir.impresoraDe(x.pendientes + x.fallidos, x.salud.caidas)
            avisos(
                x.impresoras, x.cajaId, catalogo.puestos(), x.salud,
                x.pendientes.map { it to donde[it.id] }, x.fallidos.map { it to donde[it.id] },
            )
        }
        // Si la base falla, los chips se quedan como estaban y se vuelve a intentar.
        .retryWhen { _, _ ->
            delay(ESPERA_AVERIA_MS)
            true
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VistaAvisos())

    fun reintentarAhora(id: String) {
        lanzar { reintentar(id) }
    }

    fun reimprimirFallidos(id: String) {
        lanzar {
            val n = reimprimirFallido.deImpresora(id, salud.caidas())
            avisar(
                when (n) {
                    0 -> "No hay nada que reimprimir"
                    1 -> "1 enviado otra vez"
                    else -> "$n enviados otra vez"
                },
            )
        }
    }
}
```

En `M/ui/core/Tema.kt`, dentro de `ColoresSala`, detrás de `espera`:

```kotlin
    /** Una impresora que responde. */
    val lista = Color(0xFF2E7D32)
```

Crea `M/ui/core/avisos/AvisosImpresion.kt`:

```kotlin
package es.laterraza.tpv.ui.core.avisos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.ColoresSala

private fun colorDe(t: Tono): Color = when (t) {
    Tono.BIEN -> ColoresSala.lista
    Tono.AVISO -> ColoresSala.precuenta
    Tono.MAL -> ColoresSala.espera
}

/** Un chip por impresora activa, para la barra superior. Tocarlo abre su estado. */
@Composable
fun ChipsImpresoras(vm: AvisosImpresionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var abierta by rememberSaveable { mutableStateOf<String?>(null) }
    for (a in v.impresoras) {
        Surface(
            color = colorDe(a.tono),
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.padding(horizontal = 4.dp).clickable { abierta = a.id },
        ) {
            Text(
                if (a.tono == Tono.BIEN) a.nombre else "${a.nombre} · ${a.texto}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    v.impresoras.firstOrNull { it.id == abierta }?.let { a ->
        DialogoImpresora(
            a,
            alCerrar = { abierta = null },
            alReintentar = {
                vm.reintentarAhora(a.id)
                abierta = null
            },
            alReimprimir = {
                vm.reimprimirFallidos(a.id)
                abierta = null
            },
        )
    }
}

@Composable
private fun DialogoImpresora(a: AvisoImpresora, alCerrar: () -> Unit, alReintentar: () -> Unit, alReimprimir: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(a.nombre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Estado: ${a.texto}")
                Text("IP: ${a.ip}")
                a.ultimoError?.let { Text("Último error: $it") }
                Text("Pendientes: ${a.pendientes}")
                Text("Sin imprimir hoy: ${a.fallidos}")
            }
        },
        confirmButton = { TextButton(onClick = alReintentar) { Text("Reintentar ahora") } },
        dismissButton = {
            Row {
                if (a.fallidos > 0) TextButton(onClick = alReimprimir) { Text("Reimprimir") }
                TextButton(onClick = alCerrar) { Text("Cerrar") }
            }
        },
    )
}

/** Una banda por impresora caída, debajo de la barra de la Sala. */
@Composable
fun BandaCaidas(vm: AvisosImpresionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    for (b in v.bandas) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Text(b, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
```

`M/ui/core/CasosCore.kt`: añade al constructor, detrás de `val trabajos: PrintJobRepository,`:

```kotlin
    val salud: SaludImpresoras,
    val impresoras: PrinterRepository,
    val ajustes: AjustesRepository,
    val cola: ColaImpresion,
    val sinImprimir: ConsultarSinImprimir,
    val reimprimirFallido: ReimprimirFallido,
```

con los imports `es.laterraza.tpv.application.AjustesRepository`, `es.laterraza.tpv.application.impresion.ColaImpresion`, `es.laterraza.tpv.application.impresion.ConsultarSinImprimir`, `es.laterraza.tpv.application.impresion.PrinterRepository`, `es.laterraza.tpv.application.impresion.ReimprimirFallido` y `es.laterraza.tpv.application.impresion.SaludImpresoras`.

`M/ui/core/sala/SalaPantalla.kt`:
- Imports: `es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel`, `es.laterraza.tpv.ui.core.avisos.BandaCaidas` y `es.laterraza.tpv.ui.core.avisos.ChipsImpresoras`.
- Firma: detrás de `vm: SalaViewModel,` añade `impresion: AvisosImpresionViewModel,`.
- Detrás de `MostrarMensaje(vm, avisos)`: `MostrarMensaje(impresion, avisos)`.
- La barra queda:

```kotlin
    Scaffold(topBar = { BarraSuperior("Sala", acciones = {
            ChipsImpresoras(impresion)
            AccionBarra("Abrir cajón") { pidiendoCajon = true }
            AccionBarra("Tickets", onClick = alTickets)
            AccionBarra("Gestión", onClick = alGestion)
            AccionBarra("Salir", onClick = { confirmandoSalir = true })
        }) }, snackbarHost = { SnackbarHost(avisos) }) { relleno ->
```

- Detrás del bloque `if (emisor.cargado && emisor.emisor == null) { … }`, dentro de la misma `Column`: `BandaCaidas(impresion)`.

`M/ui/core/cuenta/CuentaPantalla.kt`:
- Imports: `es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel` y `es.laterraza.tpv.ui.core.avisos.ChipsImpresoras`.
- Firma: detrás de `vm: CuentaViewModel,` añade `impresion: AvisosImpresionViewModel,`.
- Detrás de `MostrarMensaje(vm, avisos)`: `MostrarMensaje(impresion, avisos)`.
- La barra queda:

```kotlin
            BarraSuperior(if (cuenta != null) v.titulo else "Cuenta", alVolver = alVolver) {
                ChipsImpresoras(impresion)
                if (cuenta != null && cuenta.estado.viva) {
                    TextButton(onClick = { anulandoCuenta = true }) {
                        Text("Anular cuenta", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
```

`M/ui/core/MainActivity.kt`, en `Core`, detrás de `val tickets = …`:

```kotlin
        val impresion = remember {
            vistaModelo {
                AvisosImpresionViewModel(
                    casos.salud, casos.impresoras, casos.ajustes, casos.catalogo, casos.trabajos, casos.sinImprimir,
                    casos.cola::reintentarAhora, casos.reimprimirFallido, cadaMinuto(casos.reloj), casos.reloj,
                )
            }
        }
```

y en las llamadas: `SalaPantalla(sala, impresion, casos.reloj, …)` y `CuentaPantalla(vm = cuenta, impresion = impresion, cuentaId = d.cuentaId, …)`. Import `es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel`.

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.avisos.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS (Hilt construye `CasosCore` con los seis campos nuevos).

- [ ] **Step 5: Commit**

```bash
git add $M/ui/core/avisos $M/ui/core/Tema.kt $M/ui/core/CasosCore.kt $M/ui/core/MainActivity.kt $M/ui/core/sala/SalaPantalla.kt $M/ui/core/cuenta/CuentaPantalla.kt $T/ui/core/avisos
git commit -m "Sala y Cuenta: chips de impresoras y banda de caídas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: «Sin imprimir» en Tickets

**Files:**
- Modify: `M/ui/core/tickets/TicketsViewModel.kt`
- Modify: `M/ui/core/tickets/TicketsPantalla.kt`
- Modify: `M/ui/core/MainActivity.kt` (constructor de `TicketsViewModel`)
- Test: `T/ui/core/tickets/TicketsViewModelTest.kt`

**Interfaces:**
- Consumes: `ConsultarSinImprimir.delDia` y `describir`, `ReimprimirFallido.invoke` (T6), `Escenario.sinImprimir` y `Escenario.reimprimirFallido`.
- Produces:
  - `TicketsViewModel(consultar, zona, reimprimirCaso, sinImprimir: ConsultarSinImprimir, reimprimirFallido: ReimprimirFallido)`
  - `enum class Filtro { DIA, SIN_IMPRIMIR }`
  - `data class FilaSinImprimir(val trabajoId: String, val hora: String, val que: String, val error: String, val reimprimible: Boolean)`
  - `VistaTickets.filtro` y `VistaTickets.sinImprimir`
  - `fun ver(f: Filtro)` y `fun reimprimirTrabajo(id: String)`

- [ ] **Step 1: Escribir los tests que fallan**

En `T/ui/core/tickets/TicketsViewModelTest.kt`, los tres constructores (l.33, l.91 y l.128) pasan además `e.sinImprimir, e.reimprimirFallido` al final. Quedan así:

```kotlin
    private val vm by lazy {
        TicketsViewModel(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, e.reimprimir, e.sinImprimir, e.reimprimirFallido)
    }
```

```kotlin
        val roto = TicketsViewModel(ConsultarTickets(rota, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, e.reimprimir, e.sinImprimir, e.reimprimirFallido)
```

```kotlin
        val lento = TicketsViewModel(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, caso, e.sinImprimir, e.reimprimirFallido)
```

Añade los tests:

```kotlin
    @Test
    fun `sin imprimir enseña lo que no salió hoy y lo reimprime`() = runTest {
        e.configurarCaja()
        cobrarMesa()
        // Solo el ticket y el cajón: la comanda de la caña sí salió.
        e.trabajos.flujo.value = e.trabajos.flujo.value.map {
            if (it.tipo == TipoTrabajo.TICKET || it.tipo == TipoTrabajo.CAJON) it.copy(estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta") else it
        }
        vm.entrar()
        vm.recargar()
        vm.ver(Filtro.SIN_IMPRIMIR)
        val v = vm.estado.value
        assertEquals(Filtro.SIN_IMPRIMIR, v.filtro)
        assertEquals(mapOf("Ticket T-000001" to true, "Cajón" to false), v.sinImprimir.associate { it.que to it.reimprimible })
        val fila = v.sinImprimir.single { it.que == "Ticket T-000001" }
        // FakeReloj está en T0, que son las 08:53:20 UTC.
        assertEquals("08:53", fila.hora)
        assertEquals("No conecta", fila.error)

        vm.reimprimirTrabajo(fila.trabajoId)
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.trabajo(fila.trabajoId).estado)
        assertEquals("Enviado a la impresora", vm.mensaje.value)
        assertEquals(listOf("Cajón"), vm.estado.value.sinImprimir.map { it.que })
    }

    @Test
    fun `al entrar desde la sala vuelve a los tickets del día`() = runTest {
        vm.ver(Filtro.SIN_IMPRIMIR)
        vm.entrar()
        assertEquals(Filtro.DIA, vm.estado.value.filtro)
    }

    @Test
    fun `recargar el día no pierde el filtro`() = runTest {
        vm.ver(Filtro.SIN_IMPRIMIR)
        vm.recargar()
        assertEquals(Filtro.SIN_IMPRIMIR, vm.estado.value.filtro)
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.tickets.TicketsViewModelTest' -q`
Expected: FAIL al compilar: `Too many arguments for constructor TicketsViewModel`, `Unresolved reference: Filtro`.

- [ ] **Step 3: Implementar**

En `M/ui/core/tickets/TicketsViewModel.kt`:

Imports nuevos: `es.laterraza.tpv.application.impresion.ConsultarSinImprimir`, `es.laterraza.tpv.application.impresion.ReimprimirFallido` y `es.laterraza.tpv.domain.impresion.TipoTrabajo`.

Detrás de `FilaTicket`:

```kotlin
enum class Filtro { DIA, SIN_IMPRIMIR }

/** Un papel que no salió hoy. El cajón no se reimprime: [reimprimible] es false. */
data class FilaSinImprimir(val trabajoId: String, val hora: String, val que: String, val error: String, val reimprimible: Boolean)
```

`VistaTickets` añade al final:

```kotlin
    val filtro: Filtro = Filtro.DIA,
    val sinImprimir: List<FilaSinImprimir> = emptyList(),
```

Constructor:

```kotlin
class TicketsViewModel(
    private val consultar: ConsultarTickets,
    private val zona: ZoneId,
    private val reimprimirCaso: Reimprimir,
    private val sinImprimir: ConsultarSinImprimir,
    private val reimprimirFallido: ReimprimirFallido,
) : VistaModeloBase() {
```

`entrar` y `recargar` se sustituyen por estas funciones (las demás no cambian):

```kotlin
    /** Desde la Sala: lo siguiente que se cargue es hoy, en «Tickets del día». */
    fun entrar() {
        actual = null
        _estado.value = _estado.value.copy(filtro = Filtro.DIA)
    }

    /** Vuelve a leer el día que se está viendo (hoy si no hay ninguno): al volver de un ticket puede haber más. */
    fun recargar() {
        if (_estado.value.filtro == Filtro.SIN_IMPRIMIR) cargarSinImprimir()
        cargar { actual?.let { consultar.delDia(it.desde) } ?: consultar.delDia() }
    }

    fun ver(f: Filtro) {
        _estado.value = _estado.value.copy(filtro = f)
        if (f == Filtro.SIN_IMPRIMIR) cargarSinImprimir()
    }

    fun reimprimirTrabajo(id: String) {
        lanzar {
            reimprimirFallido(id)
            avisar("Enviado a la impresora")
            cargarSinImprimir()
        }
    }

    private fun cargarSinImprimir() {
        lanzar {
            val filas = sinImprimir.describir(sinImprimir.delDia()).map { s ->
                FilaSinImprimir(
                    s.trabajo.id,
                    Instant.ofEpochMilli(s.trabajo.creadoTs).atZone(zona).format(formatoHora),
                    s.que,
                    s.trabajo.ultimoError ?: "",
                    s.trabajo.tipo != TipoTrabajo.CAJON,
                )
            }
            _estado.value = _estado.value.copy(sinImprimir = filas)
        }
    }
```

En `cargar`, la línea `_estado.value = vista(d)` pasa a conservar el filtro y la lista:

```kotlin
                _estado.value = vista(d).copy(filtro = _estado.value.filtro, sinImprimir = _estado.value.sinImprimir)
```

En `M/ui/core/tickets/TicketsPantalla.kt`:
- Import nuevo: `androidx.compose.material3.Button`.
- Dentro de `Column(Modifier.padding(relleno).fillMaxSize().padding(16.dp)) {`, como primera cosa:

```kotlin
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                for ((f, texto) in listOf(Filtro.DIA to "Tickets del día", Filtro.SIN_IMPRIMIR to "Sin imprimir")) {
                    if (v.filtro == f) Button(onClick = {}) { Text(texto) } else OutlinedButton(onClick = { vm.ver(f) }) { Text(texto) }
                }
            }
            if (v.filtro == Filtro.SIN_IMPRIMIR) {
                SinImprimirLista(v.sinImprimir, alReimprimir = vm::reimprimirTrabajo)
                return@Column
            }
```

- Al final del archivo:

```kotlin
/** Lo que no salió hoy (§7). Solo el día en curso; el cajón se abre con la llave. */
@Composable
private fun SinImprimirLista(filas: List<FilaSinImprimir>, alReimprimir: (String) -> Unit) {
    HorizontalDivider()
    if (filas.isEmpty()) {
        Text("Hoy no hay nada sin imprimir.", modifier = Modifier.padding(vertical = 24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(filas, key = { it.trabajoId }) { f ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(f.hora, modifier = Modifier.width(64.dp))
                Text(f.que, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(f.error, modifier = Modifier.width(220.dp))
                if (f.reimprimible) {
                    TextButton(onClick = { alReimprimir(f.trabajoId) }, modifier = Modifier.height(56.dp)) { Text("Reimprimir") }
                } else {
                    Text("Ábrelo con la llave", modifier = Modifier.width(150.dp))
                }
            }
            HorizontalDivider()
        }
    }
}
```

En `M/ui/core/MainActivity.kt`:

```kotlin
        val tickets = remember { vistaModelo { TicketsViewModel(casos.tickets, RelojDelSistema.ZONA_BAR, casos.reimprimir, casos.sinImprimir, casos.reimprimirFallido) } }
```

- [ ] **Step 4: Verificar**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.tickets.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/ui/core/tickets/TicketsViewModel.kt $M/ui/core/tickets/TicketsPantalla.kt $M/ui/core/MainActivity.kt $T/ui/core/tickets/TicketsViewModelTest.kt
git commit -m "Tickets: lista de lo que no salió hoy, con reimprimir

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: documentación, batería y pruebas en la tablet

**Files:**
- Modify: `docs/hardware.md:129-131`
- Modify: `docs/runbook.md:102`
- Modify: `docs/diseno/2026-10-09-terraza-tpv-design.md` (§7.2, l.527 y l.535-540)
- Modify: `docs/planificacion.md:19` (solo tras las pruebas manuales)

**Interfaces:**
- Consumes: todo lo anterior.
- Produces: nada de código.

- [ ] **Step 1: Corregir la documentación**

El codificador usa PC858 (`ESC t 19`) desde la entrega 1; tres documentos siguen diciendo CP437. Los bytes del cajón (`1B 70 00 19 FA`) ya están bien en todos: no se tocan.

`docs/hardware.md:129-131`, el párrafo «**Codificación: CP437, no UTF-8.** …» pasa a:

```markdown
**Codificación: PC858 (`ESC t 19`), no UTF-8.** Tiene €, ñ, ¿, ¡ y las vocales
acentuadas; CP437 no tiene € ni las mayúsculas acentuadas. Enviar UTF-8 produce
`Ã±` donde debería decir `niño`. Lo que no está en PC858 se translitera.
```

`docs/runbook.md:102`, la fila queda:

```markdown
| Sale `Ã±` en vez de `ñ` | Codificación | **Debe ser PC858** (`ESC t 19`). UTF-8 rompe los acentos |
```

`docs/diseno/2026-10-09-terraza-tpv-design.md`, en §7.2: en el diagrama (l.527), `─texto CP437 ──────►` pasa a `─texto PC858 ──────►` (mismo largo: no descuadra las columnas); y los párrafos de «**Codificación:**» y «**Reintentos:**» (l.535-540) pasan a:

```markdown
**Codificación:** los textos van en **PC858** (`ESC t 19`), que tiene €, ñ y las
vocales acentuadas. Enviar UTF-8 produce `Ã±` donde debería decir `niño`. Es un
detalle que no falla en las pruebas hasta que un producto trae una `ñ`.

**Reintentos:** 3 intentos con backoff (0 s, 2 s, 5 s). Tras el tercero, la
impresora queda caída: las comandas salen por el respaldo del puesto si lo tiene
y, si no, el papel queda en «Sin imprimir» para reimprimirlo a mano. La venta se
conserva siempre.
```

Antes, comprueba las líneas con `sed -n 129,131p docs/hardware.md`, `sed -n 102p docs/runbook.md` y `sed -n '527p;535,540p' docs/diseno/2026-10-09-terraza-tpv-design.md`; si han cambiado desde f74b3f9, aplica el mismo sentido sobre el texto que haya.

- [ ] **Step 2: Batería completa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS. Cuenta los tests:

```bash
for v in Debug Release; do awk -F'"' -v v=$v '/<testsuite /{for(i=1;i<NF;i++) if($i~/ tests=$/) s+=$(i+1)} END{print v, s}' app/build/test-results/test${v}UnitTest/*.xml; done
```

Expected: más de 733 en debug y de 719 en release (los nuevos de las tareas 1–9).

- [ ] **Step 3: Commit de la documentación**

```bash
git add docs/hardware.md docs/runbook.md docs/diseno/2026-10-09-terraza-tpv-design.md
git commit -m "Docs: PC858 en lugar de CP437 y el respaldo en los reintentos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 4: Pruebas manuales §8.2.3 y §8.2.4 (las hace el usuario)**

Instalar la debug con `adb -d install -r app/build/outputs/apk/debug/app-debug.apk` y seguir el diseño:
- §8.2.3: con un puesto con principal y respaldo, apagar la principal. La comanda sale por el respaldo con «RESPALDO · PARA <PUESTO>», el chip pasa a «Sin respuesta» y la banda dice por dónde salen. Al encenderla, en 30 s como mucho el chip vuelve a «Lista».
- §8.2.4: sin respaldo, el trabajo queda en «Sin imprimir» y el chip en rojo; «Reimprimir» lo saca. Con la caja apagada, «Abrir cajón» dice «La impresora de caja no responde: abre el cajón con la llave».

- [ ] **Step 5: Marcar la entrega como hecha**

Solo cuando el usuario confirme las pruebas: en `docs/planificacion.md:19`, marca la entrega 4 como «✅ **Hecha**» y haz el commit con el mensaje «Planificación: entrega 4 de impresión hecha» y el pie Co-Authored-By.

---

## Pendientes heredados

- **Resueltos en esta entrega:**
  - La copia fallida se reencola en vez de duplicarse (tarea 6).
  - El `require` de `partir` ya no para la impresora: el trabajo queda «No se puede maquetar» (tarea 4).
- **Mejoran en parte con la tarea 7:**
  - La comprobación de la caja sigue fuera de la transacción, pero con la caja caída ya no se audita un «Cajón abierto» que no se abrió.
  - El aviso de 10–14 s del cajón que no abre: con la caja caída se avisa al momento.
- **Siguen aparcados:**
  - El índice en `print_jobs.source_id`.
  - Los tests de integración cobro ↔ cola.
  - Los tests de `TicketViewModel`.
