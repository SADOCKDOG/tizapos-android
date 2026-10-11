# Gestión de la carta: franjas, no disponibles y agotados — plan de implementación

> **Para agentes:** SUB-SKILL OBLIGATORIA: usar superpowers:subagent-driven-development (recomendada) o superpowers:executing-plans para ejecutar este plan tarea a tarea. Los pasos usan casillas (`- [ ]`) para el seguimiento.

**Objetivo:** el encargado gestiona la carta (platos, familias y precios), un calendario de franjas con sus no disponibles y el permiso de marcar agotados, todo protegido por un PIN; el camarero solo ve y pide lo que se puede servir ahora.

**Arquitectura:** las reglas (franja en curso, choques, disponibilidad, fin de un agotado, validación de un plato, espera del PIN) son funciones puras en `domain/`. Los casos de uso de `application/` comprueban el permiso, guardan y auditan en la misma transacción. La base pasa a la versión 2 con una migración probada con datos; la interfaz se añade a la actividad única con el destino `Gestion`.

**Tecnología:** Kotlin, Jetpack Compose (Material 3), Hilt, Room 2.7.1 con SQLCipher, kotlinx.serialization, JUnit 4, Robolectric 4.14.1, kotlinx-coroutines-test, room-testing (nuevo).

**Especificación:** `docs/superpowers/specs/2026-10-11-gestion-carta-franjas-agotados-design.md`. Leerla antes de empezar: este plan la desarrolla y, si algo choca, manda la especificación salvo en las desviaciones anotadas abajo.

## Restricciones globales

- Todo el texto visible, los comentarios y los mensajes de commit, en español con la ortografía correcta (tildes, «ñ», signos de apertura).
- `domain/` y `application/` no importan nada de Android, Hilt ni Room. Solo se permite `javax.inject.Inject` (y `java.time`, `kotlinx.coroutines.flow`).
- Los datos de negocio no se borran, se anulan. `SinBorradosTest` lee el texto de `data/db/*.kt` (salvo `OutboxDao.kt`) y falla si aparece `@Delete`, `@Query("DELETE` u `OnConflictStrategy.REPLACE`, **también dentro de comentarios**. `@Upsert` sí está permitido.
- `PRIVATE/` nunca va a git. `PRIVATE/carta/carta-sala.json` se cambia solo en local.
- El PIN nunca se guarda en claro ni en la base: PBKDF2 con sal, cifrado con el Keystore.
- Antes de cada `./gradlew`: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`; ejecutar desde `C:/Users/yo/repo/LA_TERRAZA`.
- Pruebas: `./gradlew :app:testDebugUnitTest` (210 hoy) y `./gradlew :app:testReleaseUnitTest` (203 hoy). Ninguna prueba existente puede romperse; si cambia un texto que una prueba compara, la tarea lo dice expresamente.
- Commits: solo con la autorización del usuario para ejecutar este plan. Cada mensaje termina con la línea `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de push, merge ni reescritura de historial.
- No tocar el emulador si el usuario está probando.
- Textos fijados por la especificación (copiar tal cual):
  - choque: `«<franja> choca con <otra> el <día> de <H:mm> a <H:mm>»`, p. ej. «Cenas viernes choca con Cenas fin de semana el viernes de 20:30 a 0:00»;
  - cabecera del camarero: «Comidas · hasta las 16:30», «Fuera de servicio · sin cocina»;
  - etiqueta «Agotado», aviso «Agotado hoy», menú «Marcar agotado» / «Ya hay otra vez»;
  - «PIN incorrecto»; ajuste «Los camareros pueden marcar agotado»; botón «Gestión»; «Cambiar PIN»; «No disponibles en esta franja»; «Copiar de…»; «Recuperar».
- Franjas de partida: Comidas, todos los días, 13:00–16:30, con cocina; Cenas, todos los días, 20:30–0:00, con cocina; Fuera de servicio, sin días, sin cocina.
- Agotado: dura hasta las 6:00 siguientes a la marca, en la zona `Europe/Madrid`.
- PIN: 4 a 6 cifras, escrito dos veces la primera vez; sesión de 5 minutos sin tocar; tras 5 fallos seguidos, espera de 1 minuto que se dobla en cada bloqueo hasta 30 minutos; un acierto pone el contador a cero; el contador sobrevive a reiniciar.

## Desviaciones de la especificación (decididas, anotar también en el ledger)

1. Los puertos van en `application/Puertos.kt`, donde ya están todos, y no en `domain/Puertos.kt`.
2. `slot_unavailable` lleva `is_active`: quitar un plato de los no disponibles es poner `is_active = 0`, no borrar la fila.
3. Las pruebas «de interfaz» de §8 se hacen sobre los ViewModel con `ReglaMain` y `Escenario`, y se completan con una comprobación manual en el emulador (Tarea 13). No hay pruebas instrumentadas.
4. Olvido del PIN: además de documentarlo, un `BorrarPinReceiver` protegido por `android.permission.DUMP` (solo lo puede lanzar `adb shell`) borra el PIN y deja el evento `PIN_RESET` en la auditoría.
5. La documentación del olvido va en `docs/runbook.md` (el documento de operación que ya existe), no en un `docs/operacion.md` nuevo.
6. Los casos de uso existentes siguen firmando con el `Actor` inyectado (encargado). Los casos nuevos firman con `SesionEncargado.actor()`: «emp-encargado» con sesión abierta y «emp-camarero» sin ella.
7. `slot_unavailable` y `sold_out` no llevan claves foráneas: nada se borra y así la migración es más simple.

## Mapa de ficheros

| Fichero | Qué hace | Tarea |
|---|---|---|
| `domain/carta/ErrorCampo.kt` | Error de un campo de formulario | 1 |
| `domain/carta/Franja.kt` | Franja, Calendario, choques, cabecera, horas | 1 |
| `domain/carta/Disponibilidad.kt` | Motivos, disponibilidad, `finDeAgotado`, `Agotado` | 2 |
| `domain/sala/Sala.kt` | `Puesto.esCocina` | 2 |
| `domain/carta/EdicionCarta.kt` | Reglas de un plato y de una familia, borrador, resumen | 3 |
| `domain/carta/CargaCarta.kt` | Reutiliza `erroresProducto` | 3 |
| `domain/gestion/Pin.kt` | Formato del PIN y estado de la espera | 4 |
| `domain/cuenta/ErrorCuenta.kt` | Errores nuevos | 2, 3, 4 |
| `data/db/GestionEntities.kt`, `GestionDao.kt`, `Migraciones.kt` | Tablas nuevas y migración 1 → 2 | 5 |
| `data/db/*` existentes | `is_kitchen`, `is_active` en alérgenos, consultas nuevas | 5 |
| `data/seed/*` | Campo `cocina`, franjas y ajuste de partida | 5 |
| `application/Puertos.kt` | Puertos nuevos | 6 |
| `application/gestion/SesionEncargado.kt` | Sesión de 5 minutos y actor | 6 |
| `data/repo/Room*Repository.kt` nuevos | Implementaciones Room | 6 |
| `application/carta/Disponibles.kt`, `application/gestion/Agotados.kt` | Comprobación al pedir, marcar y quitar | 7 |
| `ui/core/cuenta/*` | Carta filtrada, tachado y pulsación larga | 8 |
| `data/gestion/*`, `application/gestion/Pin.kt` | Almacén del PIN, casos de uso, receptor adb | 9 |
| `application/gestion/EdicionCarta.kt` | Casos de edición de la carta | 10 |
| `ui/core/gestion/*` | Pantallas de Gestión | 11, 12, 13 |
| `docs/*`, memoria | Impacto en las fases 2–6 | 14 |

Rutas: `main` = `app/src/main/java/es/laterraza/tpv`, `test` = `app/src/test/java/es/laterraza/tpv`.

---

## Bloque 1 de la especificación: dominio y base v2

### Tarea 1: Franja y Calendario

**Ficheros:**
- Crear: `main/domain/carta/ErrorCampo.kt`
- Crear: `main/domain/carta/Franja.kt`
- Prueba: `test/domain/carta/FranjaTest.kt`

**Interfaces:**
- Produce:
  - `data class ErrorCampo(val campo: String, val texto: String)`
  - `const val MINUTOS_DIA = 1440`, `const val MINUTOS_SEMANA = 10080`
  - `data class Franja(id, nombre, dias: Set<DayOfWeek>, inicioMin: Int, finMin: Int, conCocina: Boolean, fueraDeServicio: Boolean = false, noDisponibles: Set<String> = emptySet(), orden: Int = 0)` con `duracionMin`, `tramos()`, `cubre(minutoSemana)`, `mascara()`, `cabecera()`, `Franja.diasDe(mascara)`, `Franja.TODOS_LOS_DIAS`, `Franja.FUERA_DE_SERVICIO`
  - `data class Calendario(val franjas: List<Franja>)` con `fueraDeServicio`, `normales`, `enCurso(t: Long, zona: ZoneId): Franja`, `choques(nueva: Franja): List<String>`, `franja(id): Franja?`
  - `fun minutoDeLaSemana(t: Long, zona: ZoneId): Int`, `fun horaMinuto(min: Int): String`, `fun erroresFranja(f: Franja): List<ErrorCampo>`

- [ ] **Paso 1: escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.domain.carta

import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FranjaTest {

    private val zona = ZoneId.of("Europe/Madrid")
    private fun t(texto: String): Long = LocalDateTime.parse(texto).atZone(zona).toInstant().toEpochMilli()

    private val comidas = Franja("f-comidas", "Comidas", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60 + 30, conCocina = true, orden = 1)
    private val cenas = Franja("f-cenas", "Cenas", Franja.TODOS_LOS_DIAS, 20 * 60 + 30, 0, conCocina = true, orden = 2)
    private val calendario = Calendario(listOf(comidas, cenas, Franja.FUERA_DE_SERVICIO))

    @Test
    fun `la franja que cruza la medianoche dura hasta las 0 y pertenece al día de inicio`() {
        assertEquals(210, cenas.duracionMin)
        // 2026-10-09 es viernes.
        assertEquals("Cenas", calendario.enCurso(t("2026-10-09T23:59"), zona).nombre)
        assertEquals("Fuera de servicio", calendario.enCurso(t("2026-10-10T00:00"), zona).nombre)
    }

    @Test
    fun `cambia de franja en el minuto exacto`() {
        assertEquals("Fuera de servicio", calendario.enCurso(t("2026-10-09T12:59"), zona).nombre)
        assertEquals("Comidas", calendario.enCurso(t("2026-10-09T13:00"), zona).nombre)
        assertEquals("Comidas", calendario.enCurso(t("2026-10-09T16:29"), zona).nombre)
        assertEquals("Fuera de servicio", calendario.enCurso(t("2026-10-09T16:30"), zona).nombre)
    }

    @Test
    fun `fin de semana frente a entre semana`() {
        val entreSemana = cenas.copy(id = "f-1", nombre = "Cenas entre semana", dias = Franja.TODOS_LOS_DIAS - setOf(SATURDAY, SUNDAY))
        val finde = Franja("f-2", "Cenas fin de semana", setOf(SATURDAY, SUNDAY), 21 * 60, 1 * 60, conCocina = true, orden = 3)
        val c = Calendario(listOf(entreSemana, finde, Franja.FUERA_DE_SERVICIO))
        assertEquals("Cenas entre semana", c.enCurso(t("2026-10-09T20:45"), zona).nombre)
        assertEquals("Fuera de servicio", c.enCurso(t("2026-10-10T20:45"), zona).nombre)
        assertEquals("Cenas fin de semana", c.enCurso(t("2026-10-11T00:30"), zona).nombre) // sábado noche, ya domingo
        assertEquals("Cenas fin de semana", c.enCurso(t("2026-10-12T00:30"), zona).nombre) // domingo noche, ya lunes
        assertEquals("Fuera de servicio", c.enCurso(t("2026-10-13T00:30"), zona).nombre)   // lunes noche
    }

    @Test
    fun `una franja de 24 horas cubre todo el día`() {
        val todo = Franja("f-todo", "Todo el día", setOf(MONDAY), 0, 0, conCocina = true)
        assertEquals(MINUTOS_DIA, todo.duracionMin)
        assertTrue(todo.cubre(0))
        assertTrue(todo.cubre(MINUTOS_DIA - 1))
        assertEquals("Todo el día", todo.cabecera())
    }

    @Test
    fun `dos franjas que se pisan dicen cuál choca con cuál`() {
        val viernes = Franja("f-v", "Cenas viernes", setOf(FRIDAY), 20 * 60 + 30, 0, conCocina = true)
        val finde = Franja("f-fs", "Cenas fin de semana", setOf(FRIDAY, SATURDAY), 20 * 60 + 30, 0, conCocina = true)
        val c = Calendario(listOf(finde, Franja.FUERA_DE_SERVICIO))
        assertEquals(listOf("Cenas viernes choca con Cenas fin de semana el viernes de 20:30 a 0:00"), c.choques(viernes))
    }

    @Test
    fun `una franja no choca consigo misma ni con Fuera de servicio`() {
        assertEquals(emptyList<String>(), calendario.choques(cenas.copy(inicioMin = 20 * 60)))
        assertEquals(emptyList<String>(), calendario.choques(Franja.FUERA_DE_SERVICIO))
    }

    @Test
    fun `las cabeceras del camarero`() {
        assertEquals("Comidas · hasta las 16:30", comidas.cabecera())
        assertEquals("Cenas · hasta las 0:00", cenas.cabecera())
        assertEquals("Fuera de servicio · sin cocina", Franja.FUERA_DE_SERVICIO.cabecera())
        assertEquals("Desayunos · hasta las 12:00 · sin cocina", Franja("f-d", "Desayunos", Franja.TODOS_LOS_DIAS, 7 * 60, 12 * 60, conCocina = false).cabecera())
    }

    @Test
    fun `la máscara de días tiene el lunes en el bit 0`() {
        assertEquals(1, Franja("x", "x", setOf(MONDAY), 0, 60, true).mascara())
        assertEquals(127, comidas.mascara())
        assertEquals(setOf(SATURDAY, SUNDAY), Franja.diasDe(0b1100000))
    }

    @Test
    fun `una franja sin nombre ni días no es válida`() {
        val mala = Franja("x", " ", emptySet(), 0, 1500, true)
        assertEquals(listOf("nombre", "dias", "horas"), erroresFranja(mala).map { it.campo })
        assertEquals(emptyList<ErrorCampo>(), erroresFranja(Franja.FUERA_DE_SERVICIO))
    }

    @Test
    fun `sin franja de fuera de servicio el calendario usa la de partida`() {
        assertEquals(Franja.FUERA_DE_SERVICIO, Calendario(listOf(comidas)).enCurso(t("2026-10-09T10:00"), zona))
    }
}
```

- [ ] **Paso 2: comprobar que falla**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.FranjaTest"`
Esperado: FALLA al compilar (`Unresolved reference: Franja`).

- [ ] **Paso 3: escribir el código**

`main/domain/carta/ErrorCampo.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

/**
 * Un error de un formulario, ligado a su campo para enseñarlo al lado.
 * [campo] es una clave estable: «nombre», «familia», «formato.0.precio»…
 */
data class ErrorCampo(val campo: String, val texto: String)
```

`main/domain/carta/Franja.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

const val MINUTOS_DIA = 1440
const val MINUTOS_SEMANA = 7 * MINUTOS_DIA

/**
 * Una franja de servicio del calendario (especificación, §3.1). Parte de la
 * carta entera: [noDisponibles] es lo único que el encargado quita.
 *
 * Si [finMin] no es mayor que [inicioMin], la franja cruza la medianoche y esa
 * parte pertenece al día de inicio; con los dos iguales dura 24 horas.
 * Fuera de servicio no tiene días ni horas: cubre lo que no cubre ninguna otra.
 */
data class Franja(
    val id: String,
    val nombre: String,
    val dias: Set<DayOfWeek>,
    val inicioMin: Int,
    val finMin: Int,
    val conCocina: Boolean,
    val fueraDeServicio: Boolean = false,
    val noDisponibles: Set<String> = emptySet(),
    val orden: Int = 0,
) {
    val duracionMin: Int
        get() = if (finMin > inicioMin) finMin - inicioMin else finMin + MINUTOS_DIA - inicioMin

    /** Tramos `[desde, hasta)` en minutos de la semana (el lunes a las 0:00 es el 0); pueden pasar del domingo. */
    fun tramos(): List<IntRange> =
        if (fueraDeServicio) emptyList()
        else dias.sorted().map { d ->
            val desde = (d.value - 1) * MINUTOS_DIA + inicioMin
            desde until desde + duracionMin
        }

    fun cubre(minutoSemana: Int): Boolean =
        tramos().any { minutoSemana in it || minutoSemana + MINUTOS_SEMANA in it }

    /** Lunes en el bit 0, domingo en el 6. */
    fun mascara(): Int = dias.fold(0) { m, d -> m or (1 shl (d.value - 1)) }

    /** La cabecera de la carta del camarero. */
    fun cabecera(): String {
        val sinCocina = if (conCocina) "" else " · sin cocina"
        return when {
            fueraDeServicio -> "$nombre · sin cocina"
            duracionMin == MINUTOS_DIA -> nombre + sinCocina
            else -> "$nombre · hasta las ${horaMinuto(finMin)}$sinCocina"
        }
    }

    companion object {
        val TODOS_LOS_DIAS: Set<DayOfWeek> = DayOfWeek.entries.toSet()

        fun diasDe(mascara: Int): Set<DayOfWeek> =
            DayOfWeek.entries.filter { mascara and (1 shl (it.value - 1)) != 0 }.toSet()

        val FUERA_DE_SERVICIO = Franja(
            "franja-fuera", "Fuera de servicio", emptySet(), 0, 0,
            conCocina = false, fueraDeServicio = true, orden = 99,
        )
    }
}

/** El calendario del encargado: sus franjas más Fuera de servicio. */
data class Calendario(val franjas: List<Franja>) {

    val fueraDeServicio: Franja
        get() = franjas.firstOrNull { it.fueraDeServicio } ?: Franja.FUERA_DE_SERVICIO

    val normales: List<Franja>
        get() = franjas.filter { !it.fueraDeServicio }.sortedBy { it.orden }

    fun franja(id: String): Franja? = franjas.firstOrNull { it.id == id }

    fun enCurso(t: Long, zona: ZoneId): Franja {
        val m = minutoDeLaSemana(t, zona)
        return normales.firstOrNull { it.cubre(m) } ?: fueraDeServicio
    }

    /** Un texto por cada franja con la que [nueva] se pisa; vacío si no choca con ninguna. */
    fun choques(nueva: Franja): List<String> {
        if (nueva.fueraDeServicio) return emptyList()
        return normales.filter { it.id != nueva.id }.mapNotNull { otra ->
            primerSolape(nueva, otra)?.let { (desde, hasta) ->
                "${nueva.nombre} choca con ${otra.nombre} el ${nombreDia(desde)} de ${horaMinuto(desde)} a ${horaMinuto(hasta)}"
            }
        }
    }
}

fun minutoDeLaSemana(t: Long, zona: ZoneId): Int {
    val l = Instant.ofEpochMilli(t).atZone(zona)
    return (l.dayOfWeek.value - 1) * MINUTOS_DIA + l.hour * 60 + l.minute
}

/** «H:mm»; 1440 es «0:00». */
fun horaMinuto(min: Int): String {
    val m = ((min % MINUTOS_DIA) + MINUTOS_DIA) % MINUTOS_DIA
    return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
}

fun erroresFranja(f: Franja): List<ErrorCampo> = buildList {
    if (f.nombre.isBlank()) add(ErrorCampo("nombre", "Falta el nombre"))
    if (f.fueraDeServicio) return@buildList
    if (f.dias.isEmpty()) add(ErrorCampo("dias", "Elige al menos un día"))
    if (f.inicioMin !in 0 until MINUTOS_DIA || f.finMin !in 0 until MINUTOS_DIA) add(ErrorCampo("horas", "Hora no válida"))
}

private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

private fun nombreDia(minutoSemana: Int): String = DIAS[(minutoSemana / MINUTOS_DIA) % 7]

private fun primerSolape(x: Franja, y: Franja): Pair<Int, Int>? {
    val ys = y.tramos().flatMap { listOf(it, it.desplazado(MINUTOS_SEMANA), it.desplazado(-MINUTOS_SEMANA)) }
    return x.tramos()
        .flatMap { a ->
            ys.mapNotNull { b ->
                val desde = maxOf(a.first, b.first)
                val hasta = minOf(a.last, b.last) + 1
                if (desde < hasta) desde to hasta else null
            }
        }
        .minByOrNull { it.first }
}

private fun IntRange.desplazado(d: Int): IntRange = (first + d)..(last + d)
```

- [ ] **Paso 4: comprobar que pasa**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.FranjaTest"`
Esperado: PASA (10 pruebas).

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/carta/ErrorCampo.kt app/src/main/java/es/laterraza/tpv/domain/carta/Franja.kt app/src/test/java/es/laterraza/tpv/domain/carta/FranjaTest.kt
git commit -m "Franjas de servicio y calendario en el dominio

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 2: Disponibilidad, fin del agotado y puesto de cocina

**Ficheros:**
- Crear: `main/domain/carta/Disponibilidad.kt`
- Modificar: `main/domain/sala/Sala.kt:19` (`Puesto`)
- Modificar: `main/domain/cuenta/ErrorCuenta.kt` (añadir `NoDisponible` y `SinPermiso`)
- Prueba: `test/domain/carta/DisponibilidadTest.kt`

**Interfaces:**
- Consume: `Franja` (Tarea 1), `Producto` y `Puesto` existentes.
- Produce:
  - `data class Puesto(val id: String, val nombre: String, val avisaPedidosBarra: Boolean, val esCocina: Boolean = false)`
  - `enum class MotivoNoDisponible { DADO_DE_BAJA, SIN_COCINA, NO_DISPONIBLE_EN_FRANJA, AGOTADO }`
  - `sealed interface Disponibilidad { data object Disponible; data class NoDisponible(val motivo: MotivoNoDisponible) }`
  - `fun disponibilidad(producto: Producto, activo: Boolean, franja: Franja, puestos: Map<String, Puesto>, agotados: Set<String>): Disponibilidad`
  - `fun finDeAgotado(t: Long, zona: ZoneId): Long`
  - `data class Agotado(val id: String, val productoId: String, val desde: Long, val hasta: Long, val marcadoPor: String, val quitadoTs: Long? = null, val quitadoPor: String? = null)` con `vigente(ahora: Long): Boolean`
  - `ErrorCuenta.NoDisponible(nombre: String, motivo: MotivoNoDisponible)`, `ErrorCuenta.SinPermiso(que: String)`

- [ ] **Paso 1: escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.AGOTADO
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.DADO_DE_BAJA
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.SIN_COCINA
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisponibilidadTest {

    private val zona = ZoneId.of("Europe/Madrid")
    private fun t(texto: String): Long = LocalDateTime.parse(texto).atZone(zona).toInstant().toEpochMilli()

    private val cocina = Ejemplos.COCINA.copy(esCocina = true)
    private val puestos = listOf(cocina, Ejemplos.PUESTO_BARRA).associateBy { it.id }
    private val conCocina = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 780, 990, conCocina = true)
    private val plato = Ejemplos.ENSALADA.copy(puestoId = cocina.id)

    @Test
    fun `sin motivos el plato está disponible`() {
        assertEquals(Disponibilidad.Disponible, disponibilidad(plato, true, conCocina, puestos, emptySet()))
    }

    @Test
    fun `los motivos van en orden: baja, sin cocina, no disponible en la franja, agotado`() {
        val todo = Franja.FUERA_DE_SERVICIO.copy(noDisponibles = setOf(plato.id))
        val agotados = setOf(plato.id)
        assertEquals(Disponibilidad.NoDisponible(DADO_DE_BAJA), disponibilidad(plato, false, todo, puestos, agotados))
        assertEquals(Disponibilidad.NoDisponible(SIN_COCINA), disponibilidad(plato, true, todo, puestos, agotados))
        val franja = conCocina.copy(noDisponibles = setOf(plato.id))
        assertEquals(Disponibilidad.NoDisponible(NO_DISPONIBLE_EN_FRANJA), disponibilidad(plato, true, franja, puestos, agotados))
        assertEquals(Disponibilidad.NoDisponible(AGOTADO), disponibilidad(plato, true, conCocina, puestos, agotados))
    }

    @Test
    fun `lo de barra se sirve sin cocina`() {
        val cana = Ejemplos.CANA.copy(puestoId = Ejemplos.PUESTO_BARRA.id)
        assertEquals(Disponibilidad.Disponible, disponibilidad(cana, true, Franja.FUERA_DE_SERVICIO, puestos, emptySet()))
    }

    @Test
    fun `marcado a las 3 dura hasta las 6 de ese día`() {
        assertEquals(t("2026-10-10T06:00"), finDeAgotado(t("2026-10-10T03:00"), zona))
    }

    @Test
    fun `marcado a las 14 dura hasta las 6 del día siguiente`() {
        assertEquals(t("2026-10-11T06:00"), finDeAgotado(t("2026-10-10T14:00"), zona))
        assertEquals(t("2026-10-11T06:00"), finDeAgotado(t("2026-10-10T06:00"), zona))
    }

    @Test
    fun `un agotado deja de valer al llegar su hora o al quitarlo`() {
        val a = Agotado("a", plato.id, desde = 0, hasta = 100, marcadoPor = "emp-camarero")
        assertTrue(a.vigente(99))
        assertFalse(a.vigente(100))
        assertFalse(a.copy(quitadoTs = 50, quitadoPor = "emp-encargado").vigente(60))
    }
}
```

Si `Ejemplos.ENSALADA` o `Ejemplos.CANA` no existen con esos nombres, usar los productos de `test/domain/Ejemplos.kt` equivalentes (un plato de cocina y una bebida de barra).

- [ ] **Paso 2: comprobar que falla**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.DisponibilidadTest"`
Esperado: FALLA al compilar (`esCocina`, `disponibilidad`, `finDeAgotado`, `Agotado`).

- [ ] **Paso 3: escribir el código**

En `main/domain/sala/Sala.kt`, la línea 19 pasa a:

```kotlin
/** Puesto de preparación. Sin cocina abierta, lo de un puesto con [esCocina] no se puede pedir. */
data class Puesto(val id: String, val nombre: String, val avisaPedidosBarra: Boolean, val esCocina: Boolean = false)
```

`main/domain/carta/Disponibilidad.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.sala.Puesto
import java.time.Instant
import java.time.ZoneId

/** Por qué no se puede pedir un plato, en el orden en que se comprueba (especificación, §3.2). */
enum class MotivoNoDisponible { DADO_DE_BAJA, SIN_COCINA, NO_DISPONIBLE_EN_FRANJA, AGOTADO }

sealed interface Disponibilidad {
    data object Disponible : Disponibilidad
    data class NoDisponible(val motivo: MotivoNoDisponible) : Disponibilidad
}

fun disponibilidad(
    producto: Producto,
    activo: Boolean,
    franja: Franja,
    puestos: Map<String, Puesto>,
    agotados: Set<String>,
): Disponibilidad = when {
    !activo -> Disponibilidad.NoDisponible(MotivoNoDisponible.DADO_DE_BAJA)
    !franja.conCocina && puestos[producto.puestoId]?.esCocina == true ->
        Disponibilidad.NoDisponible(MotivoNoDisponible.SIN_COCINA)
    producto.id in franja.noDisponibles -> Disponibilidad.NoDisponible(MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA)
    producto.id in agotados -> Disponibilidad.NoDisponible(MotivoNoDisponible.AGOTADO)
    else -> Disponibilidad.Disponible
}

/** Un agotado vale hasta las 6:00 siguientes a [t] (especificación, §3.3). */
fun finDeAgotado(t: Long, zona: ZoneId): Long {
    val l = Instant.ofEpochMilli(t).atZone(zona)
    val seis = l.toLocalDate().atTime(6, 0).atZone(zona)
    return (if (l.isBefore(seis)) seis else seis.plusDays(1)).toInstant().toEpochMilli()
}

/** Un plato agotado. Nunca se borra: al desmarcarlo se cierra con la hora y quién lo hizo. */
data class Agotado(
    val id: String,
    val productoId: String,
    val desde: Long,
    val hasta: Long,
    val marcadoPor: String,
    val quitadoTs: Long? = null,
    val quitadoPor: String? = null,
) {
    fun vigente(ahora: Long): Boolean = quitadoTs == null && ahora < hasta
}
```

En `main/domain/cuenta/ErrorCuenta.kt`, dentro de `sealed class ErrorCuenta`, añadir:

```kotlin
    class NoDisponible(val nombre: String, val motivo: MotivoNoDisponible) : ErrorCuenta(
        when (motivo) {
            MotivoNoDisponible.AGOTADO -> "Agotado hoy: $nombre"
            MotivoNoDisponible.SIN_COCINA -> "$nombre: ahora no hay cocina"
            MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA -> "$nombre no está disponible en esta franja"
            MotivoNoDisponible.DADO_DE_BAJA -> "$nombre está dado de baja"
        },
    )

    class SinPermiso(que: String) : ErrorCuenta("No tienes permiso para $que")
```

con `import es.laterraza.tpv.domain.carta.MotivoNoDisponible`.

- [ ] **Paso 4: comprobar que pasa, y que no se rompe nada**

Ejecutar: `./gradlew :app:testDebugUnitTest`
Esperado: PASA todo (210 + 10 + 6).

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain app/src/test/java/es/laterraza/tpv/domain/carta/DisponibilidadTest.kt
git commit -m "Disponibilidad de un plato y fin del agotado en el dominio

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 3: reglas de edición de la carta

**Ficheros:**
- Crear: `main/domain/carta/EdicionCarta.kt`
- Modificar: `main/domain/carta/CargaCarta.kt` (bucle de productos de `errores()`)
- Modificar: `main/domain/cuenta/ErrorCuenta.kt` (añadir `DatosNoValidos`)
- Prueba: `test/domain/carta/EdicionCartaTest.kt`; las pruebas existentes de `CargaCarta` y `FicheroCarta` no cambian y tienen que seguir pasando.

**Interfaces:**
- Consume: `ErrorCampo` (Tarea 1), `CargaCarta.IVA_ADMITIDOS`, `precioEnEuros`, `Alergeno.TODOS`.
- Produce:
  - `fun erroresProducto(p: Producto, familiaIds: Set<String>, puestoIds: Set<String>, paseIds: Set<String>): List<ErrorCampo>`
  - `fun erroresFamilia(nombre: String): List<ErrorCampo>`
  - `data class BorradorFormato(val id: String?, val nombre: String, val precio: String, val coste: String = "")`
  - `data class BorradorPlato(val id: String?, val nombre: String, val familiaId: String, val puestoId: String, val paseId: String, val iva: Int, val formatos: List<BorradorFormato>, val alergenos: Set<Alergeno>)` con `companion fun desde(p: Producto): BorradorPlato`
  - `sealed interface ResultadoBorrador { data class Valido(val producto: Producto); data class NoValido(val errores: List<ErrorCampo>) }`
  - `fun BorradorPlato.aProducto(nuevoId: () -> String, orden: Int, familiaIds: Set<String>, puestoIds: Set<String>, paseIds: Set<String>): ResultadoBorrador`
  - `fun Producto.resumen(): String`, `fun Familia.resumen(): String`
  - `ErrorCuenta.DatosNoValidos(val errores: List<ErrorCampo>)`

- [ ] **Paso 1: escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaTest {

    private val familias = setOf("fam-carnes")
    private val puestos = setOf("puesto-cocina")
    private val pases = setOf("pase-principales")
    private var n = 0
    private val ids = { "id-${++n}" }

    private fun borrador(vararg formatos: BorradorFormato, nombre: String = "Secreto") = BorradorPlato(
        id = null, nombre = nombre, familiaId = "fam-carnes", puestoId = "puesto-cocina",
        paseId = "pase-principales", iva = 10, formatos = formatos.toList(), alergenos = emptySet(),
    )

    @Test
    fun `un borrador correcto da el producto con sus formatos en orden`() {
        val r = borrador(BorradorFormato(null, "Plato", "9,00"), BorradorFormato(null, "Ración", "18", "6,5"))
            .aProducto(ids, orden = 3, familias, puestos, pases)
        val p = (r as ResultadoBorrador.Valido).producto
        assertEquals("id-1", p.id)
        assertEquals(listOf("Plato", "Ración"), p.formatos.map { it.nombre })
        assertEquals(listOf(Cents(900), Cents(1800)), p.formatos.map { it.precio })
        assertEquals(Cents(650), p.formatos[1].coste)
        assertEquals(listOf(1, 2), p.formatos.map { it.orden })
        assertEquals(3, p.orden)
    }

    @Test
    fun `los errores van ligados a su campo`() {
        val r = borrador(BorradorFormato(null, "", "0"), BorradorFormato(null, "Ración", "x"), nombre = " ")
            .aProducto(ids, 1, familias, puestos, pases)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("formato.1.precio"), errores.map { it.campo }) // primero, lo que no se puede leer
    }

    @Test
    fun `con los precios legibles se aplican las reglas de la carta`() {
        val r = borrador(BorradorFormato(null, "", "0"), nombre = " ").copy(familiaId = "fam-x", iva = 7)
            .aProducto(ids, 1, familias, puestos, pases)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("nombre", "familia", "iva", "formato.0.nombre", "formato.0.precio"), errores.map { it.campo })
        assertEquals("el precio tiene que ser mayor que 0", errores.last().texto)
    }

    @Test
    fun `sin formatos no se puede guardar`() {
        val r = borrador().aProducto(ids, 1, familias, puestos, pases)
        assertEquals(listOf(ErrorCampo("formatos", "hace falta al menos un formato")), (r as ResultadoBorrador.NoValido).errores)
    }

    @Test
    fun `al editar se conservan los identificadores`() {
        val p = (borrador(BorradorFormato(null, "Plato", "9")).aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        val otra = BorradorPlato.desde(p).copy(nombre = "Secreto ibérico")
        val q = (otra.aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        assertEquals(p.id, q.id)
        assertEquals(p.formatos.map { it.id }, q.formatos.map { it.id })
        assertEquals("9,00", BorradorPlato.desde(p).formatos.single().precio)
    }

    @Test
    fun `el resumen sirve para el antes y el después de la auditoría`() {
        val p = (borrador(BorradorFormato(null, "Plato", "9")).aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        assertTrue(p.resumen().contains("formatos=Plato 900"))
    }

    @Test
    fun `una familia necesita nombre`() {
        assertEquals(listOf(ErrorCampo("nombre", "falta el nombre")), erroresFamilia("  "))
        assertEquals(emptyList<ErrorCampo>(), erroresFamilia("Carnes"))
    }
}
```

- [ ] **Paso 2: comprobar que falla**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.EdicionCartaTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

`main/domain/carta/EdicionCarta.kt`:

```kotlin
package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Las reglas de un plato, las mismas para el fichero de carta y para la
 * edición en Gestión. Los textos son cortos porque van junto al campo;
 * `CargaCarta` les pone delante de quién son.
 */
fun erroresProducto(
    p: Producto,
    familiaIds: Set<String>,
    puestoIds: Set<String>,
    paseIds: Set<String>,
): List<ErrorCampo> = buildList {
    if (p.nombre.isBlank()) add(ErrorCampo("nombre", "falta el nombre"))
    if (p.familiaId !in familiaIds) add(ErrorCampo("familia", "no existe la familia ${p.familiaId}"))
    if (p.puestoId !in puestoIds) add(ErrorCampo("puesto", "no existe el puesto ${p.puestoId}"))
    if (p.paseId !in paseIds) add(ErrorCampo("pase", "no existe el pase ${p.paseId}"))
    if (p.iva.percent !in CargaCarta.IVA_ADMITIDOS) {
        add(ErrorCampo("iva", "el IVA ${p.iva.percent} % no es un tipo admitido (${CargaCarta.IVA_ADMITIDOS.joinToString()})"))
    }
    (p.alergenos - Alergeno.TODOS.toSet()).forEach { add(ErrorCampo("alergenos", "alérgeno desconocido ${it.codigo}")) }
    p.formatos.forEachIndexed { i, f ->
        if (f.nombre.isBlank()) add(ErrorCampo("formato.$i.nombre", "un formato no tiene nombre"))
        if (!f.precio.isPositive()) add(ErrorCampo("formato.$i.precio", "el precio tiene que ser mayor que 0"))
        if (f.coste != null && f.coste.value < 0) add(ErrorCampo("formato.$i.coste", "el coste no puede ser negativo"))
    }
}

fun erroresFamilia(nombre: String): List<ErrorCampo> =
    if (nombre.isBlank()) listOf(ErrorCampo("nombre", "falta el nombre")) else emptyList()

/** Un formato tal como está en el formulario: el precio y el coste, como texto en euros. */
data class BorradorFormato(val id: String?, val nombre: String, val precio: String, val coste: String = "")

/** Un plato tal como está en el formulario. Sin [id], es un alta. */
data class BorradorPlato(
    val id: String?,
    val nombre: String,
    val familiaId: String,
    val puestoId: String,
    val paseId: String,
    val iva: Int,
    val formatos: List<BorradorFormato>,
    val alergenos: Set<Alergeno>,
) {
    companion object {
        fun desde(p: Producto) = BorradorPlato(
            p.id, p.nombre, p.familiaId, p.puestoId, p.paseId, p.iva.percent,
            p.formatos.sortedBy { it.orden }.map { BorradorFormato(it.id, it.nombre, euros(it.precio), it.coste?.let(::euros).orEmpty()) },
            p.alergenos,
        )
    }
}

sealed interface ResultadoBorrador {
    data class Valido(val producto: Producto) : ResultadoBorrador
    data class NoValido(val errores: List<ErrorCampo>) : ResultadoBorrador
}

/**
 * Convierte el formulario en un plato. Primero lo que no se puede leer (un
 * precio mal escrito, ningún formato); si todo se lee, las reglas de la carta.
 */
fun BorradorPlato.aProducto(
    nuevoId: () -> String,
    orden: Int,
    familiaIds: Set<String>,
    puestoIds: Set<String>,
    paseIds: Set<String>,
): ResultadoBorrador {
    val errores = mutableListOf<ErrorCampo>()
    if (formatos.isEmpty()) errores += ErrorCampo("formatos", "hace falta al menos un formato")
    val productoId = id ?: nuevoId()
    val leidos = formatos.mapIndexedNotNull { i, f ->
        val precio = precioEnEuros(f.precio.trim())
        val coste = f.coste.trim().takeIf { it.isNotEmpty() }?.let { precioEnEuros(it) }
        if (precio == null) errores += ErrorCampo("formato.$i.precio", "precio no válido «${f.precio}»")
        if (f.coste.isNotBlank() && coste == null) errores += ErrorCampo("formato.$i.coste", "coste no válido «${f.coste}»")
        if (precio == null) null else Formato(f.id ?: nuevoId(), productoId, f.nombre.trim(), precio, coste, orden = i + 1)
    }
    if (errores.isNotEmpty()) return ResultadoBorrador.NoValido(errores)
    val p = Producto(productoId, familiaId, nombre.trim(), VatRate(iva), puestoId, paseId, leidos, alergenos, orden)
    val reglas = erroresProducto(p, familiaIds, puestoIds, paseIds)
    return if (reglas.isEmpty()) ResultadoBorrador.Valido(p) else ResultadoBorrador.NoValido(reglas)
}

/** El plato en una línea, para el antes y el después de la auditoría. Los importes, en céntimos. */
fun Producto.resumen(): String = listOf(
    "nombre=$nombre",
    "familia=$familiaId",
    "puesto=$puestoId",
    "pase=$paseId",
    "iva=${iva.percent}",
    "formatos=" + formatos.sortedBy { it.orden }.joinToString(" | ") { f ->
        "${f.nombre} ${f.precio.value}" + (f.coste?.let { " (coste ${it.value})" } ?: "")
    },
    "alergenos=" + alergenos.map { it.codigo }.sorted().joinToString(","),
).joinToString("; ")

fun Familia.resumen(): String = "nombre=$nombre; orden=$orden"

private fun euros(c: Cents): String = "%d,%02d".format(c.value / 100, c.value % 100)
```

Si `precioEnEuros("9")` no devuelve `Cents(900)` (comprobar en `CargaCartaTest`), ajustar solo la prueba, no la función existente.

En `main/domain/carta/CargaCarta.kt`, sustituir el bucle de productos de `errores()` (el bloque que empieza por `val quien = "${p.nombre} (${p.id})"`) por:

```kotlin
        productos.forEach { p ->
            val quien = "${p.nombre} (${p.id})"
            erroresProducto(p, familiaIds, puestoIds, paseIds).forEach { e -> add(textoDeCarga(p, quien, e)) }
        }
```

(usar los nombres de los conjuntos de ids que ya tenga `errores()`; si son listas, pasarlas con `.toSet()`), y añadir al final del fichero:

```kotlin
/** Los textos de siempre del fichero de carta: «Producto X: …», «Nombre (id): …», «Nombre (id), Formato: …». */
private fun textoDeCarga(p: Producto, quien: String, e: ErrorCampo): String = when {
    e.campo == "nombre" -> "Producto ${p.id}: ${e.texto}"
    e.campo.endsWith(".precio") || e.campo.endsWith(".coste") ->
        "$quien, ${p.formatos[e.campo.split('.')[1].toInt()].nombre}: ${e.texto}"
    else -> "$quien: ${e.texto}"
}
```

En `main/domain/cuenta/ErrorCuenta.kt`:

```kotlin
    class DatosNoValidos(val errores: List<ErrorCampo>) : ErrorCuenta("Revisa los datos marcados")
```

con `import es.laterraza.tpv.domain.carta.ErrorCampo`.

- [ ] **Paso 4: comprobar que pasa, también la carga del fichero**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.carta.*" --tests "es.laterraza.tpv.data.FicheroCartaTest" --tests "es.laterraza.tpv.data.SemillaDesdeFicheroTest"`
Esperado: PASA todo; ningún texto de error de la carga ha cambiado.

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain app/src/test/java/es/laterraza/tpv/domain/carta/EdicionCartaTest.kt
git commit -m "Reglas de edición de un plato compartidas con la carga del fichero

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 4: reglas del PIN

**Ficheros:**
- Crear: `main/domain/gestion/Pin.kt`
- Modificar: `main/domain/cuenta/ErrorCuenta.kt` (añadir `PinIncorrecto`, `PinBloqueado`, `FranjasSePisan`)
- Prueba: `test/domain/gestion/PinTest.kt`

**Interfaces:**
- Produce:
  - `object ReglasPin { fun errorDeFormato(pin: String): String? }`
  - `data class EstadoPin(val fallosSeguidos: Int = 0, val bloqueos: Int = 0, val bloqueadoHasta: Long = 0)` con `bloqueado(ahora)`, `fallo(ahora)`, `acierto()`, `companion FALLOS_POR_BLOQUEO = 5`, `ESPERA_MAXIMA_MIN = 30`
  - `ErrorCuenta.PinIncorrecto()`, `ErrorCuenta.PinBloqueado(val esperaMs: Long)`, `ErrorCuenta.FranjasSePisan(val choques: List<String>)`

- [ ] **Paso 1: escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.domain.gestion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinTest {

    private val minuto = 60_000L

    @Test
    fun `el PIN tiene de 4 a 6 cifras`() {
        assertNull(ReglasPin.errorDeFormato("1234"))
        assertNull(ReglasPin.errorDeFormato("123456"))
        assertEquals("Entre 4 y 6 cifras", ReglasPin.errorDeFormato("123"))
        assertEquals("Entre 4 y 6 cifras", ReglasPin.errorDeFormato("1234567"))
        assertEquals("Solo cifras", ReglasPin.errorDeFormato("12a4"))
    }

    private fun fallar(e: EstadoPin, veces: Int, ahora: Long): EstadoPin = (1..veces).fold(e) { s, _ -> s.fallo(ahora) }

    @Test
    fun `tras 5 fallos espera un minuto`() {
        val cuatro = fallar(EstadoPin(), 4, 0)
        assertFalse(cuatro.bloqueado(0))
        val cinco = cuatro.fallo(0)
        assertTrue(cinco.bloqueado(minuto - 1))
        assertFalse(cinco.bloqueado(minuto))
        assertEquals(0, cinco.fallosSeguidos)
    }

    @Test
    fun `la espera se dobla en cada bloqueo hasta 30 minutos`() {
        var e = EstadoPin()
        var ahora = 0L
        val esperas = (1..7).map {
            e = fallar(e, 5, ahora)
            val espera = (e.bloqueadoHasta - ahora) / minuto
            ahora = e.bloqueadoHasta
            espera
        }
        assertEquals(listOf(1L, 2L, 4L, 8L, 16L, 30L, 30L), esperas)
    }

    @Test
    fun `un acierto lo pone todo a cero`() {
        assertEquals(EstadoPin(), fallar(EstadoPin(), 7, 0).acierto())
    }
}
```

- [ ] **Paso 2: comprobar que falla**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.gestion.PinTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

`main/domain/gestion/Pin.kt`:

```kotlin
package es.laterraza.tpv.domain.gestion

/** Formato del PIN del encargado (especificación, §4). */
object ReglasPin {
    fun errorDeFormato(pin: String): String? = when {
        !pin.all { it in '0'..'9' } -> "Solo cifras"
        pin.length !in 4..6 -> "Entre 4 y 6 cifras"
        else -> null
    }
}

/**
 * Los fallos seguidos y la espera. Tras [FALLOS_POR_BLOQUEO] fallos, la espera
 * es de 1 minuto y se dobla en cada bloqueo, hasta [ESPERA_MAXIMA_MIN].
 * Se guarda fuera de la base para que sobreviva a reiniciar la app.
 */
data class EstadoPin(val fallosSeguidos: Int = 0, val bloqueos: Int = 0, val bloqueadoHasta: Long = 0) {

    fun bloqueado(ahora: Long): Boolean = ahora < bloqueadoHasta

    fun fallo(ahora: Long): EstadoPin {
        val fallos = fallosSeguidos + 1
        if (fallos < FALLOS_POR_BLOQUEO) return copy(fallosSeguidos = fallos)
        val minutos = minOf(1L shl minOf(bloqueos, 10), ESPERA_MAXIMA_MIN)
        return EstadoPin(0, bloqueos + 1, ahora + minutos * 60_000L)
    }

    fun acierto(): EstadoPin = EstadoPin()

    companion object {
        const val FALLOS_POR_BLOQUEO = 5
        const val ESPERA_MAXIMA_MIN = 30L
    }
}
```

En `main/domain/cuenta/ErrorCuenta.kt`:

```kotlin
    class PinIncorrecto : ErrorCuenta("PIN incorrecto")

    class PinBloqueado(val esperaMs: Long) :
        ErrorCuenta("Demasiados intentos. Espera ${(esperaMs + 59_999) / 60_000} min")

    class FranjasSePisan(val choques: List<String>) : ErrorCuenta(choques.joinToString("\n"))
```

- [ ] **Paso 4: comprobar que pasa**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.gestion.PinTest"`
Esperado: PASA (4 pruebas).

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain app/src/test/java/es/laterraza/tpv/domain/gestion/PinTest.kt
git commit -m "Reglas del PIN del encargado: formato y espera tras los fallos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 5: base v2 con su migración

**Ficheros:**
- Modificar: `gradle/libs.versions.toml` y `app/build.gradle.kts` (room-testing y los esquemas como assets de prueba)
- Crear: `main/data/db/GestionEntities.kt`, `main/data/db/GestionDao.kt`, `main/data/db/Migraciones.kt`
- Modificar: `main/data/db/SalaEntities.kt` (`PrepStationEntity.isKitchen`), `main/data/db/CartaEntities.kt` (`ProductAllergenEntity.isActive`)
- Modificar: `main/data/db/CatalogDao.kt`, `main/data/db/AuditDao.kt`, `main/data/db/Daos.kt` (`SaleDao`), `main/data/db/PosDatabase.kt`
- Modificar: `main/data/repo/Mapeos.kt:82` (`PrepStationEntity.aDominio`)
- Modificar: `main/data/seed/FicheroCarta.kt:52,118`, `main/data/seed/SemillaDesdeFichero.kt:32`, `main/data/seed/DatosDeReferencia.kt`
- Modificar (pruebas): `test/data/BaseDePrueba.kt`, `test/data/FicheroCartaTest.kt` (`EJEMPLO`)
- Crear (pruebas): `test/data/MigracionTest.kt`, `test/data/GestionDaoTest.kt`
- Generado: `app/schemas/es.laterraza.tpv.data.db.PosDatabase/2.json` (se commitea)
- Local, sin git: `PRIVATE/carta/carta-sala.json`

**Interfaces:**
- Consume: `Puesto.esCocina` (Tarea 2).
- Produce (para la Tarea 6):
  - `ServiceSlotEntity(id, name, daysMask, startMin, endMin, hasKitchen, isDefault, sortOrder)` → tabla `service_slots`
  - `SlotUnavailableEntity(slotId, productId, isActive)` → `slot_unavailable`
  - `SoldOutEntity(id, productId, fromTs, untilTs, markedBy, clearedTs, clearedBy)` → `sold_out`
  - `SettingEntity(key, value)` → `settings`
  - `GestionDao` con `observeSlots()`, `slots()`, `slot(id)`, `upsertSlot(row)`, `insertSlotsIgnore(rows)`, `observeUnavailable()`, `unavailable()`, `insertUnavailableIgnore(row)`, `setUnavailable(slotId, productId, active)`, `observeSoldOut(since)`, `activeSoldOut(productId, now)`, `insertSoldOut(row)`, `clearSoldOut(id, ts, by)`, `observeSetting(key)`, `setting(key)`, `upsertSetting(row)`, `insertSettingsIgnore(rows)`
  - `CatalogDao`: `observeAllFamilies()`, `observeAllProducts()`, `allFamilies()`, `allProducts()`, `familyAny(id)`, `productAny(id)`, `formatAny(id)`, `updateFamily(row)`, `updateProduct(row)`, `updateFormat(row)`, `setFamilyActive(id, active)`, `setProductActive(id, active)`, `insertAllergensIgnore(rows)`, `setAllergensActive(productId, codes)`, `observeAllFormats()`, `allFormats()`, `allAllergens()`
  - `AuditDao.recent(limit)`, `SaleDao.lastSaleTs()`
  - `MIGRACION_1_2`, `PosDatabase.gestion()`, `DatosDeReferencia.FRANJAS`, `DatosDeReferencia.AJUSTES`, `DatosDeReferencia.CAMARERO`

- [ ] **Paso 1: dependencias de prueba**

En `gradle/libs.versions.toml`, sección `[libraries]`, debajo de `androidx-room-compiler`:

```toml
androidx-room-testing = { module = "androidx.room:room-testing", version.ref = "room" }
```

En `app/build.gradle.kts`, en `dependencies`, junto a `testImplementation(libs.robolectric)`:

```kotlin
    testImplementation(libs.androidx.room.testing)
```

y dentro de `android { }`:

```kotlin
    sourceSets {
        getByName("test").assets.srcDir("$projectDir/schemas")
    }
```

- [ ] **Paso 2: escribir las pruebas que fallan**

`test/data/MigracionTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.data.db.MIGRACION_1_2
import es.laterraza.tpv.data.db.PosDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La migración 1 → 2 con datos dentro, sin destructive fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigracionTest {

    @get:Rule
    val ayudante = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PosDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val nombre = "migracion-test"

    @Test
    fun `de la 1 a la 2 conserva la carta y añade franjas, ajuste y cocina`() {
        ayudante.createDatabase(nombre, 1).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders) VALUES ('puesto-cocina', 'Cocina', 1), ('puesto-barra', 'Barra', 0)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 1, 1)",
            )
            execSQL("INSERT INTO product_allergens (product_id, allergen) VALUES ('secreto', 'GLUTEN')")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 2, true, MIGRACION_1_2)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        assertEquals(listOf("puesto-barra:0", "puesto-cocina:1"), texto("SELECT id || ':' || is_kitchen FROM prep_stations ORDER BY id"))
        assertEquals(listOf("secreto:GLUTEN:1"), texto("SELECT product_id || ':' || allergen || ':' || is_active FROM product_allergens"))
        assertEquals(listOf("Secreto"), texto("SELECT name FROM products"))
        assertEquals(
            listOf("franja-comidas:127:780:990:1:0", "franja-cenas:127:1230:0:1:0", "franja-fuera:0:0:0:0:1"),
            texto("SELECT id || ':' || days_mask || ':' || start_min || ':' || end_min || ':' || has_kitchen || ':' || is_default FROM service_slots ORDER BY sort_order"),
        )
        assertEquals(listOf("1"), texto("SELECT value FROM settings WHERE `key` = 'waiters_can_mark_sold_out'"))
        assertEquals(listOf("0", "0"), texto("SELECT (SELECT COUNT(*) FROM slot_unavailable) UNION ALL SELECT (SELECT COUNT(*) FROM sold_out)"))
    }
}
```

Los nombres de columna de `products` (`vat_rate`, `station_id`, `default_course_id`) y de `courses` hay que contrastarlos con `app/schemas/.../1.json` antes de ejecutar; si alguno difiere, se corrige la prueba, no el esquema 1.

`test/data/GestionDaoTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ServiceSlotEntity
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.db.SlotUnavailableEntity
import es.laterraza.tpv.data.db.SoldOutEntity
import es.laterraza.tpv.data.seed.DatosDeReferencia
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class GestionDaoTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking { cargarFixture(db) }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `una base nueva trae las franjas y el ajuste de partida`() = runBlocking<Unit> {
        DatosDeReferencia.cargar(db)
        assertEquals(listOf("franja-comidas", "franja-cenas", "franja-fuera"), db.gestion().slots().map { it.id })
        assertEquals("1", db.gestion().setting("waiters_can_mark_sold_out"))
        DatosDeReferencia.cargar(db) // con IGNORE, una segunda vez no cambia nada
        assertEquals(3, db.gestion().slots().size)
    }

    @Test
    fun `guardar una franja dos veces la cambia sin duplicarla`() = runBlocking<Unit> {
        val f = ServiceSlotEntity("f-1", "Comidas", 127, 780, 990, hasKitchen = true, isDefault = false, sortOrder = 1)
        db.gestion().upsertSlot(f)
        db.gestion().upsertSlot(f.copy(endMin = 1000))
        assertEquals(1000, db.gestion().slot("f-1")!!.endMin)
    }

    @Test
    fun `quitar un no disponible no borra la fila`() = runBlocking<Unit> {
        db.gestion().insertUnavailableIgnore(SlotUnavailableEntity("f-1", "prod-secreto", isActive = true))
        db.gestion().setUnavailable("f-1", "prod-secreto", active = false)
        assertEquals(listOf(SlotUnavailableEntity("f-1", "prod-secreto", isActive = false)), db.gestion().unavailable())
    }

    @Test
    fun `el agotado vigente es el que no se ha quitado ni ha caducado`() = runBlocking<Unit> {
        db.gestion().insertSoldOut(SoldOutEntity("a-1", "prod-secreto", 0, 100, "emp-camarero"))
        assertEquals("a-1", db.gestion().activeSoldOut("prod-secreto", 50)?.id)
        assertNull(db.gestion().activeSoldOut("prod-secreto", 100))
        assertEquals(1, db.gestion().observeSoldOut(50).first().size)
        db.gestion().clearSoldOut("a-1", 60, "emp-encargado")
        assertNull(db.gestion().activeSoldOut("prod-secreto", 70))
    }

    @Test
    fun `el ajuste se cambia sin REPLACE`() = runBlocking<Unit> {
        db.gestion().upsertSetting(SettingEntity("waiters_can_mark_sold_out", "0"))
        db.gestion().upsertSetting(SettingEntity("waiters_can_mark_sold_out", "1"))
        assertEquals("1", db.gestion().observeSetting("waiters_can_mark_sold_out").first())
    }

    @Test
    fun `una familia dada de baja oculta sus platos`() = runBlocking<Unit> {
        val antes = db.catalog().observeProducts().first().size
        val familia = db.catalog().allProducts().first().familyId
        db.catalog().setFamilyActive(familia, false)
        assertTrue(db.catalog().observeProducts().first().size < antes)
        assertTrue(db.catalog().observeProducts().first().none { it.familyId == familia })
        assertEquals(antes, db.catalog().allProducts().size)
    }

    @Test
    fun `la última venta de una base vacía es nula y el registro reciente está vacío`() = runBlocking<Unit> {
        assertNull(db.sales().lastSaleTs())
        assertEquals(0, db.audit().recent(10).size)
    }
}
```

Usar los identificadores reales de `cargarFixture` (`BaseDePrueba.kt`) donde la prueba dice `prod-secreto`.

En `test/data/FicheroCartaTest.kt`, en `EJEMPLO`, el puesto de cocina gana `"cocina": true`, y se añade:

```kotlin
    @Test
    fun `el puesto de cocina se marca en el fichero`() {
        val carga = leerFicheroCarta(EJEMPLO)
        assertEquals(setOf("puesto-cocina"), carga.puestos.filter { it.esCocina }.map { it.id }.toSet())
    }
```

(si el puesto de cocina de `EJEMPLO` tiene otro id, usar ese).

En `test/data/BaseDePrueba.kt`, `PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true)` pasa a `PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true, isKitchen = true)`.

- [ ] **Paso 3: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.*"`
Esperado: FALLA al compilar (`MIGRACION_1_2`, `gestion()`, `isKitchen`…).

- [ ] **Paso 4: entidades**

`main/data/db/GestionEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Gestión de la carta. Ver la especificación de la gestión de la carta, §6.3.

/** Franja del calendario. [daysMask]: lunes en el bit 0. [isDefault]: Fuera de servicio. */
@Entity(tableName = "service_slots")
data class ServiceSlotEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "days_mask") val daysMask: Int,
    @ColumnInfo(name = "start_min") val startMin: Int,
    @ColumnInfo(name = "end_min") val endMin: Int,
    @ColumnInfo(name = "has_kitchen") val hasKitchen: Boolean,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

/** Plato no disponible en una franja. Con [isActive] falso ya vuelve a estarlo: la fila no se borra. */
@Entity(tableName = "slot_unavailable", primaryKeys = ["slot_id", "product_id"])
data class SlotUnavailableEntity(
    @ColumnInfo(name = "slot_id") val slotId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
)

/** Plato agotado hasta [untilTs]. Al desmarcarlo se rellenan [clearedTs] y [clearedBy]. */
@Entity(
    tableName = "sold_out",
    indices = [Index(value = ["product_id"]), Index(value = ["until_ts"])],
)
data class SoldOutEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "from_ts") val fromTs: Long,
    @ColumnInfo(name = "until_ts") val untilTs: Long,
    @ColumnInfo(name = "marked_by") val markedBy: String,
    @ColumnInfo(name = "cleared_ts") val clearedTs: Long? = null,
    @ColumnInfo(name = "cleared_by") val clearedBy: String? = null,
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
)
```

En `PrepStationEntity` (`SalaEntities.kt`), como último campo:

```kotlin
    /** Sin cocina abierta, lo de este puesto no se puede pedir. */
    @ColumnInfo(name = "is_kitchen", defaultValue = "0") val isKitchen: Boolean = false,
```

En `ProductAllergenEntity` (`CartaEntities.kt`), como último campo:

```kotlin
    /** Un alérgeno quitado del plato se queda con [isActive] falso: la fila no se borra. */
    @ColumnInfo(name = "is_active", defaultValue = "1") val isActive: Boolean = true,
```

- [ ] **Paso 5: DAO**

`main/data/db/GestionDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Franjas, no disponibles, agotados y ajustes. Nada se borra: los no
 * disponibles se desactivan y los agotados se cierran con hora y autor.
 */
@Dao
interface GestionDao {

    @Query("SELECT * FROM service_slots ORDER BY sort_order")
    fun observeSlots(): Flow<List<ServiceSlotEntity>>

    @Query("SELECT * FROM service_slots ORDER BY sort_order")
    suspend fun slots(): List<ServiceSlotEntity>

    @Query("SELECT * FROM service_slots WHERE id = :id")
    suspend fun slot(id: String): ServiceSlotEntity?

    @Upsert
    suspend fun upsertSlot(row: ServiceSlotEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSlotsIgnore(rows: List<ServiceSlotEntity>)

    @Query("SELECT * FROM slot_unavailable WHERE is_active = 1")
    fun observeUnavailable(): Flow<List<SlotUnavailableEntity>>

    @Query("SELECT * FROM slot_unavailable")
    suspend fun unavailable(): List<SlotUnavailableEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUnavailableIgnore(row: SlotUnavailableEntity)

    @Query("UPDATE slot_unavailable SET is_active = :active WHERE slot_id = :slotId AND product_id = :productId")
    suspend fun setUnavailable(slotId: String, productId: String, active: Boolean)

    @Query("SELECT * FROM sold_out WHERE cleared_ts IS NULL AND until_ts > :since")
    fun observeSoldOut(since: Long): Flow<List<SoldOutEntity>>

    @Query("SELECT * FROM sold_out WHERE product_id = :productId AND cleared_ts IS NULL AND until_ts > :now ORDER BY from_ts DESC LIMIT 1")
    suspend fun activeSoldOut(productId: String, now: Long): SoldOutEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSoldOut(row: SoldOutEntity)

    @Query("UPDATE sold_out SET cleared_ts = :ts, cleared_by = :by WHERE id = :id AND cleared_ts IS NULL")
    suspend fun clearSoldOut(id: String, ts: Long, by: String)

    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observeSetting(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun setting(key: String): String?

    @Upsert
    suspend fun upsertSetting(row: SettingEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSettingsIgnore(rows: List<SettingEntity>)
}
```

En `CatalogDao.kt`:

- el comentario de la clase cambia la frase «No hay `@Update` ni borrados en la fase 1: la carta se edita en la fase 2.» por «La carta se edita con `@Update` y las bajas son `is_active = 0`: aquí no se borra nada.» (sin escribir la anotación de borrado ni la palabra en mayúsculas de SQL);
- `observeProducts` y `product` pasan a filtrar también la familia:

```kotlin
    @Query(
        "SELECT p.* FROM products p JOIN families f ON f.id = p.family_id " +
            "WHERE p.is_active = 1 AND f.is_active = 1 ORDER BY p.sort_order, p.name",
    )
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT p.* FROM products p JOIN families f ON f.id = p.family_id WHERE p.id = :id AND p.is_active = 1 AND f.is_active = 1")
    suspend fun product(id: String): ProductEntity?
```

- `observeAllergens` y `allergensOf` añaden `WHERE is_active = 1` (`... WHERE product_id = :productId AND is_active = 1`);
- y se añaden:

```kotlin
    // Gestión: también lo dado de baja.

    @Query("SELECT * FROM families ORDER BY sort_order, name")
    fun observeAllFamilies(): Flow<List<FamilyEntity>>

    @Query("SELECT * FROM products ORDER BY sort_order, name")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product_formats WHERE is_active = 1 ORDER BY product_id, sort_order")
    fun observeAllFormats(): Flow<List<ProductFormatEntity>>

    @Query("SELECT * FROM product_allergens WHERE is_active = 1")
    fun observeActiveAllergens(): Flow<List<ProductAllergenEntity>>

    @Query("SELECT * FROM families ORDER BY sort_order, name")
    suspend fun allFamilies(): List<FamilyEntity>

    @Query("SELECT * FROM products ORDER BY sort_order, name")
    suspend fun allProducts(): List<ProductEntity>

    @Query("SELECT * FROM product_formats WHERE is_active = 1 ORDER BY product_id, sort_order")
    suspend fun allFormats(): List<ProductFormatEntity>

    @Query("SELECT * FROM product_allergens WHERE is_active = 1")
    suspend fun allAllergens(): List<ProductAllergenEntity>

    @Query("SELECT * FROM families WHERE id = :id")
    suspend fun familyAny(id: String): FamilyEntity?

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun productAny(id: String): ProductEntity?

    @Query("SELECT * FROM product_formats WHERE id = :id")
    suspend fun formatAny(id: String): ProductFormatEntity?

    @Update
    suspend fun updateFamily(row: FamilyEntity)

    @Update
    suspend fun updateProduct(row: ProductEntity)

    @Update
    suspend fun updateFormat(row: ProductFormatEntity)

    @Query("UPDATE families SET is_active = :active WHERE id = :id")
    suspend fun setFamilyActive(id: String, active: Boolean)

    @Query("UPDATE products SET is_active = :active WHERE id = :id")
    suspend fun setProductActive(id: String, active: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllergensIgnore(rows: List<ProductAllergenEntity>)

    @Query("UPDATE product_allergens SET is_active = CASE WHEN allergen IN (:codes) THEN 1 ELSE 0 END WHERE product_id = :productId")
    suspend fun setAllergensActive(productId: String, codes: List<String>)
```

(con `import androidx.room.Update`).

En `AuditDao.kt`:

```kotlin
    @Query("SELECT * FROM audit_events ORDER BY ts DESC, rowid DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AuditEventEntity>
```

En `SaleDao` (`Daos.kt`), usando la columna real `ts`:

```kotlin
    @Query("SELECT MAX(ts) FROM sales")
    suspend fun lastSaleTs(): Long?
```

- [ ] **Paso 6: migración y base**

`main/data/db/Migraciones.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 1 → 2: gestión de la carta (franjas, no disponibles, agotados y ajustes),
 * puesto de cocina y alérgenos que se pueden quitar sin borrar la fila.
 * Cada CREATE es copia del `createSql` de `schemas/.../2.json`.
 */
val MIGRACION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `service_slots` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `days_mask` INTEGER NOT NULL, " +
                "`start_min` INTEGER NOT NULL, `end_min` INTEGER NOT NULL, `has_kitchen` INTEGER NOT NULL, " +
                "`is_default` INTEGER NOT NULL, `sort_order` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `slot_unavailable` (`slot_id` TEXT NOT NULL, `product_id` TEXT NOT NULL, " +
                "`is_active` INTEGER NOT NULL, PRIMARY KEY(`slot_id`, `product_id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sold_out` (`id` TEXT NOT NULL, `product_id` TEXT NOT NULL, `from_ts` INTEGER NOT NULL, " +
                "`until_ts` INTEGER NOT NULL, `marked_by` TEXT NOT NULL, `cleared_ts` INTEGER, `cleared_by` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sold_out_product_id` ON `sold_out` (`product_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sold_out_until_ts` ON `sold_out` (`until_ts`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")

        db.execSQL("ALTER TABLE `prep_stations` ADD COLUMN `is_kitchen` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `product_allergens` ADD COLUMN `is_active` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("UPDATE `prep_stations` SET `is_kitchen` = 1 WHERE `id` = 'puesto-cocina'")

        db.execSQL(
            "INSERT OR IGNORE INTO `service_slots` VALUES " +
                "('franja-comidas', 'Comidas', 127, 780, 990, 1, 0, 1), " +
                "('franja-cenas', 'Cenas', 127, 1230, 0, 1, 0, 2), " +
                "('franja-fuera', 'Fuera de servicio', 0, 0, 0, 0, 1, 99)",
        )
        db.execSQL("INSERT OR IGNORE INTO `settings` VALUES ('waiters_can_mark_sold_out', '1')")
    }
}
```

En `PosDatabase.kt`:
- añadir `ServiceSlotEntity::class, SlotUnavailableEntity::class, SoldOutEntity::class, SettingEntity::class` a `entities`;
- `version = 2`;
- `abstract fun gestion(): GestionDao`;
- en `obtener(context)`, `.addMigrations(MIGRACION_1_2)` antes de `.build()`;
- el comentario «Sigue en 1: …» pasa a: «Versión 2: gestión de la carta (ver `MIGRACION_1_2`). Toda subida de versión lleva su migración probada en `MigracionTest`; nunca destructive fallback.»

- [ ] **Paso 7: semilla y referencia**

`FicheroCarta.kt`, línea 118:

```kotlin
private data class PuestoJson(val id: String, val nombre: String, val avisaPedidosBarra: Boolean = true, val cocina: Boolean = false)
```

línea 52: `puestos = fichero.puestos.map { Puesto(it.id, it.nombre, it.avisaPedidosBarra, esCocina = it.cocina) },`

`SemillaDesdeFichero.kt`, línea 32: `PrepStationEntity(it.id, it.nombre, notifyBarOrders = it.avisaPedidosBarra, isKitchen = it.esCocina)`

`Mapeos.kt`, línea 82: `internal fun PrepStationEntity.aDominio() = Puesto(id, name, notifyBarOrders, isKitchen)`

En `DatosDeReferencia.kt`:

```kotlin
    const val CAMARERO_ID = "emp-camarero"

    val CAMARERO = EmployeeEntity(CAMARERO_ID, "Camarero", role = "CAMARERO")

    /** Las franjas de partida (especificación, §3.1); las mismas que inserta `MIGRACION_1_2`. */
    val FRANJAS = listOf(
        ServiceSlotEntity("franja-comidas", "Comidas", 127, 780, 990, hasKitchen = true, isDefault = false, sortOrder = 1),
        ServiceSlotEntity("franja-cenas", "Cenas", 127, 1230, 0, hasKitchen = true, isDefault = false, sortOrder = 2),
        ServiceSlotEntity("franja-fuera", "Fuera de servicio", 0, 0, 0, hasKitchen = false, isDefault = true, sortOrder = 99),
    )

    val AJUSTES = listOf(SettingEntity("waiters_can_mark_sold_out", "1"))
```

y en `cargar(db)`: `insertEmployees(listOf(ENCARGADO, CAMARERO))`, `db.gestion().insertSlotsIgnore(FRANJAS)`, `db.gestion().insertSettingsIgnore(AJUSTES)`. Ajustar el comentario del objeto: «… y los dos empleados de la fase 1: el encargado (con PIN) y el camarero genérico; las franjas y el ajuste de partida».

Si alguna prueba existente cuenta empleados, actualizar el número esperado a 2 y decirlo en el informe.

Local, sin git: en `PRIVATE/carta/carta-sala.json`, línea 13, `{ "id": "puesto-cocina", "nombre": "Cocina", "cocina": true }`.

- [ ] **Paso 8: generar el esquema 2 y contrastarlo**

Ejecutar: `./gradlew :app:kspDebugKotlin`
Comprobar que existe `app/schemas/es.laterraza.tpv.data.db.PosDatabase/2.json`, que `1.json` **no** ha cambiado (`git diff --stat app/schemas` solo muestra el 2) y que cada `createSql` de las cuatro tablas nuevas coincide con el SQL de `MIGRACION_1_2` (sustituyendo `${TABLE_NAME}`). Si difiere, se corrige la migración.

- [ ] **Paso 9: comprobar que pasa todo**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:testReleaseUnitTest`
Esperado: PASA todo, `SinBorradosTest` incluido.

- [ ] **Paso 10: commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/schemas app/src/main/java/es/laterraza/tpv/data app/src/test/java/es/laterraza/tpv/data
git commit -m "Base v2: franjas, no disponibles, agotados, ajustes y puesto de cocina

Migración 1 → 2 probada con datos de la v1.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Bloque 2 de la especificación: agotado y carta filtrada

### Tarea 6: puertos, repositorios y sesión del encargado

**Ficheros:**
- Modificar: `main/application/Puertos.kt`
- Crear: `main/application/gestion/SesionEncargado.kt`, `main/application/gestion/Auditar.kt`
- Crear: `main/data/repo/RoomCalendarioRepository.kt`, `RoomAgotadosRepository.kt`, `RoomAjustesRepository.kt`, `RoomGestionCartaRepository.kt`
- Modificar: `main/data/repo/RoomAuditLog.kt`, `main/data/repo/RoomSaleRepository.kt`
- Modificar: `main/di/RepositoryModule.kt`, `main/di/ClockModule.kt`
- Modificar (pruebas): `test/application/Fakes.kt`
- Crear (pruebas): `test/data/RepositoriosGestionTest.kt`, `test/application/gestion/SesionEncargadoTest.kt`

**Interfaces:**
- Consume: Tareas 1–5.
- Produce:

```kotlin
interface CalendarioRepository {
    fun observar(): Flow<Calendario>
    suspend fun calendario(): Calendario
    /** Guarda los datos de la franja; sus no disponibles se cambian aparte. */
    suspend fun guardarFranja(f: Franja)
    suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean)
}

interface AgotadosRepository {
    fun observarVigentes(desde: Long): Flow<List<Agotado>>
    suspend fun vigente(productoId: String, ahora: Long): Agotado?
    suspend fun marcar(a: Agotado)
    suspend fun quitar(id: String, ts: Long, por: String)
}

interface AjustesRepository {
    fun observar(clave: String): Flow<String?>
    suspend fun valor(clave: String): String?
    suspend fun guardar(clave: String, valor: String)
}

object Ajuste { const val CAMAREROS_MARCAN_AGOTADO = "waiters_can_mark_sold_out" }

data class FamiliaGestion(val familia: Familia, val activa: Boolean)
data class PlatoGestion(val producto: Producto, val activo: Boolean)
data class CartaGestion(
    val familias: List<FamiliaGestion>,
    val platos: List<PlatoGestion>,
    val puestos: List<Puesto>,
    val pases: List<Pase>,
)

interface GestionCartaRepository {
    fun observar(): Flow<CartaGestion>
    suspend fun carta(): CartaGestion
    suspend fun guardarPlato(p: Producto)
    suspend fun guardarFamilia(f: Familia)
    suspend fun activarPlato(id: String, activo: Boolean)
    suspend fun activarFamilia(id: String, activa: Boolean)
}

interface AlmacenPin {
    suspend fun hayPin(): Boolean
    suspend fun guardar(pin: String)
    suspend fun comprueba(pin: String): Boolean
    suspend fun estado(): EstadoPin
    suspend fun guardarEstado(e: EstadoPin)
    suspend fun olvidar()
}
```

- `AuditLog.recientes(limite: Int): List<EventoAuditoria>`; `SaleRepository.ultimaVentaTs(): Long?`
- `TipoEvento`: `PRODUCTO_CREADO = "PRODUCT_CREATED"`, `PRODUCTO_CAMBIADO = "PRODUCT_UPDATED"`, `PRODUCTO_BAJA = "PRODUCT_DEACTIVATED"`, `PRODUCTO_RECUPERADO = "PRODUCT_REACTIVATED"`, `FAMILIA_CREADA = "FAMILY_CREATED"`, `FAMILIA_CAMBIADA = "FAMILY_UPDATED"`, `FAMILIA_BAJA = "FAMILY_DEACTIVATED"`, `FAMILIA_RECUPERADA = "FAMILY_REACTIVATED"`, `FRANJA_GUARDADA = "SLOT_SAVED"`, `NO_DISPONIBLES_CAMBIADOS = "SLOT_UNAVAILABLE_CHANGED"`, `AGOTADO_MARCADO = "SOLD_OUT_MARKED"`, `AGOTADO_QUITADO = "SOLD_OUT_CLEARED"`, `AJUSTE_CAMBIADO = "SETTING_CHANGED"`, `PIN_CREADO = "PIN_CREATED"`, `PIN_CAMBIADO = "PIN_CHANGED"`, `PIN_FALLIDO = "PIN_FAILED"`, `PIN_BORRADO = "PIN_RESET"`
- `TipoEntidad`: `PRODUCTO = "product"`, `FAMILIA = "family"`, `FRANJA = "slot"`, `AJUSTE = "setting"`, `PIN = "pin"`
- `class SesionEncargado(reloj: Clock, base: Actor)` con `abrir()`, `tocar()`, `cerrar()`, `activa(): Boolean`, `actor(): Actor`, `companion DURACION_MS = 300_000L`, `ENCARGADO_ID = "emp-encargado"`, `CAMARERO_ID = "emp-camarero"`
- `internal fun nuevoEvento(ids: IdGenerator, ts: Long, actor: Actor, tipo: String, entidad: String, entidadId: String, datos: Map<String, String>, motivo: String? = null): EventoAuditoria` y `fun exigirEncargado(sesion: SesionEncargado, que: String)` en `application/gestion/Auditar.kt`
- Fakes: `FakeCalendario`, `FakeAgotados`, `FakeAjustes`, `FakeGestionCarta`, `FakeAlmacenPin`; `FakeAuditoria.recientes`, `FakeVentas.ultimaVentaTs`; `Escenario` gana `zona`, `calendario`, `agotados`, `ajustes`, `gestionCarta`, `almacenPin`, `sesion`.
- `ClockModule`: `@Provides fun zona(): ZoneId = RelojDelSistema.ZONA_BAR` y `@Provides @Singleton fun sesion(reloj: Clock, actor: Actor) = SesionEncargado(reloj, actor)`.

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/application/gestion/SesionEncargadoTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SesionEncargadoTest {

    private val reloj = FakeReloj()
    private val sesion = SesionEncargado(reloj, Ejemplos.ACTOR)

    @Test
    fun `sin abrir firma el camarero`() {
        assertFalse(sesion.activa())
        assertEquals("emp-camarero", sesion.actor().empleadoId)
    }

    @Test
    fun `abierta firma el encargado y caduca a los 5 minutos sin tocar`() {
        sesion.abrir()
        assertEquals("emp-encargado", sesion.actor().empleadoId)
        reloj.ts += 4 * 60_000
        sesion.tocar()
        reloj.ts += 4 * 60_000
        assertTrue(sesion.activa())
        reloj.ts += 60_000
        assertFalse(sesion.activa())
        sesion.tocar() // tocar no reabre una sesión caducada
        assertFalse(sesion.activa())
    }

    @Test
    fun `al salir de Gestión se cierra`() {
        sesion.abrir()
        sesion.cerrar()
        assertFalse(sesion.activa())
    }
}
```

`test/data/RepositoriosGestionTest.kt` (Robolectric, como `GestionDaoTest`):

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Alergeno
import java.time.DayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoriosGestionTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `el calendario de partida y sus no disponibles`() = runBlocking<Unit> {
        val repo = RoomCalendarioRepository(db)
        val cal = repo.calendario()
        assertEquals(listOf("Comidas", "Cenas", "Fuera de servicio"), cal.franjas.map { it.nombre })
        assertEquals(DayOfWeek.entries.toSet(), cal.franja("franja-comidas")!!.dias)
        repo.cambiarNoDisponible("franja-cenas", "x", true)
        assertEquals(setOf("x"), repo.calendario().franja("franja-cenas")!!.noDisponibles)
        repo.cambiarNoDisponible("franja-cenas", "x", false)
        assertEquals(emptySet<String>(), repo.observar().first().franja("franja-cenas")!!.noDisponibles)
        repo.guardarFranja(cal.franja("franja-cenas")!!.copy(nombre = "Noches"))
        assertEquals("Noches", repo.calendario().franja("franja-cenas")!!.nombre)
    }

    @Test
    fun `agotados y ajustes`() = runBlocking<Unit> {
        val agotados = RoomAgotadosRepository(db)
        agotados.marcar(Agotado("a", "p", 0, 100, "emp-camarero"))
        assertEquals("a", agotados.vigente("p", 10)?.id)
        assertEquals(1, agotados.observarVigentes(10).first().size)
        agotados.quitar("a", 20, "emp-encargado")
        assertNull(agotados.vigente("p", 30))

        val ajustes = RoomAjustesRepository(db)
        assertEquals("1", ajustes.valor("waiters_can_mark_sold_out"))
        ajustes.guardar("waiters_can_mark_sold_out", "0")
        assertEquals("0", ajustes.observar("waiters_can_mark_sold_out").first())
    }

    @Test
    fun `editar un plato cambia sus formatos y alérgenos sin borrar filas`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val plato = gestion.carta().platos.first().producto
        val nuevo = plato.copy(
            nombre = plato.nombre + " editado",
            formatos = listOf(plato.formatos.first().copy(nombre = "Media")),
            alergenos = setOf(Alergeno("GLUTEN")),
        )
        gestion.guardarPlato(nuevo)
        val leido = RoomCatalogRepository(db).producto(plato.id)!!
        assertEquals(nuevo.nombre, leido.nombre)
        assertEquals(listOf("Media"), leido.formatos.map { it.nombre })
        assertEquals(setOf(Alergeno("GLUTEN")), leido.alergenos)

        gestion.guardarPlato(nuevo.copy(alergenos = emptySet()))
        assertEquals(emptySet<Alergeno>(), RoomCatalogRepository(db).producto(plato.id)!!.alergenos)
        val inactivos = db.query("SELECT COUNT(*) FROM product_allergens WHERE product_id = ? AND is_active = 0", arrayOf(plato.id))
            .use { it.moveToFirst(); it.getInt(0) }
        assertEquals(1, inactivos) // la fila sigue, inactiva

        gestion.activarPlato(plato.id, false)
        assertNull(RoomCatalogRepository(db).producto(plato.id))
        assertFalse(gestion.carta().platos.first { it.producto.id == plato.id }.activo)
    }

    @Test
    fun `registro reciente y última venta`() = runBlocking<Unit> {
        assertEquals(emptyList<Any>(), RoomAuditLog(db).recientes(5))
    }
}
```

Si `Alergeno("GLUTEN")` no es un código válido, usar `Alergeno.TODOS.first()`.

En `test/application/Fakes.kt`, añadir:

```kotlin
/** Por defecto, una franja de 24 horas con cocina todos los días: las pruebas de pedir no cambian. */
val TODO_EL_DIA = Franja("franja-todo", "Todo el día", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, orden = 1)

class FakeCalendario(inicial: Calendario = Calendario(listOf(TODO_EL_DIA, Franja.FUERA_DE_SERVICIO))) : CalendarioRepository {
    val flujo = MutableStateFlow(inicial)
    override fun observar(): Flow<Calendario> = flujo
    override suspend fun calendario(): Calendario = flujo.value
    override suspend fun guardarFranja(f: Franja) {
        val viejas = flujo.value.franjas
        val conservadas = viejas.firstOrNull { it.id == f.id }?.noDisponibles ?: emptySet()
        flujo.value = Calendario(viejas.filter { it.id != f.id } + f.copy(noDisponibles = conservadas))
    }
    override suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean) {
        flujo.value = Calendario(flujo.value.franjas.map {
            if (it.id != franjaId) it
            else it.copy(noDisponibles = if (noDisponible) it.noDisponibles + productoId else it.noDisponibles - productoId)
        })
    }
}

class FakeAgotados : AgotadosRepository {
    val todos = MutableStateFlow<List<Agotado>>(emptyList())
    override fun observarVigentes(desde: Long): Flow<List<Agotado>> = todos.map { l -> l.filter { it.vigente(desde) } }
    override suspend fun vigente(productoId: String, ahora: Long): Agotado? =
        todos.value.lastOrNull { it.productoId == productoId && it.vigente(ahora) }
    override suspend fun marcar(a: Agotado) { todos.value = todos.value + a }
    override suspend fun quitar(id: String, ts: Long, por: String) {
        todos.value = todos.value.map { if (it.id == id && it.quitadoTs == null) it.copy(quitadoTs = ts, quitadoPor = por) else it }
    }
}

class FakeAjustes(valores: Map<String, String> = mapOf(Ajuste.CAMAREROS_MARCAN_AGOTADO to "1")) : AjustesRepository {
    val flujo = MutableStateFlow(valores)
    override fun observar(clave: String): Flow<String?> = flujo.map { it[clave] }
    override suspend fun valor(clave: String): String? = flujo.value[clave]
    override suspend fun guardar(clave: String, valor: String) { flujo.value = flujo.value + (clave to valor) }
}

class FakeGestionCarta(catalogo: FakeCatalogo) : GestionCartaRepository {
    val flujo = MutableStateFlow(
        CartaGestion(
            familias = catalogo.carta.value.familias.map { FamiliaGestion(it, true) },
            platos = catalogo.carta.value.productos.map { PlatoGestion(it, true) },
            puestos = catalogo.puestosLista,
            pases = catalogo.pasesLista,
        ),
    )
    override fun observar(): Flow<CartaGestion> = flujo
    override suspend fun carta(): CartaGestion = flujo.value
    override suspend fun guardarPlato(p: Producto) {
        val c = flujo.value
        val activo = c.platos.firstOrNull { it.producto.id == p.id }?.activo ?: true
        flujo.value = c.copy(platos = c.platos.filter { it.producto.id != p.id } + PlatoGestion(p, activo))
    }
    override suspend fun guardarFamilia(f: Familia) {
        val c = flujo.value
        val activa = c.familias.firstOrNull { it.familia.id == f.id }?.activa ?: true
        flujo.value = c.copy(familias = c.familias.filter { it.familia.id != f.id } + FamiliaGestion(f, activa))
    }
    override suspend fun activarPlato(id: String, activo: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == id) it.copy(activo = activo) else it })
    }
    override suspend fun activarFamilia(id: String, activa: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(familias = c.familias.map { if (it.familia.id == id) it.copy(activa = activa) else it })
    }
}

class FakeAlmacenPin : AlmacenPin {
    var pin: String? = null
    var estadoGuardado = EstadoPin()
    override suspend fun hayPin() = pin != null
    override suspend fun guardar(pin: String) { this.pin = pin }
    override suspend fun comprueba(pin: String) = this.pin == pin
    override suspend fun estado() = estadoGuardado
    override suspend fun guardarEstado(e: EstadoPin) { estadoGuardado = e }
    override suspend fun olvidar() { pin = null; estadoGuardado = EstadoPin() }
}
```

`FakeCatalogo` necesita exponer `carta` (su `MutableStateFlow<Carta>`), `puestosLista` y `pasesLista` (los valores de sus mapas `puestos` y `pases`); si ya tiene esas propiedades con otro nombre, usar ese nombre. En `FakeAuditoria`: `override suspend fun recientes(limite: Int) = eventos.sortedByDescending { it.ts }.take(limite)`. En `FakeVentas`: `override suspend fun ultimaVentaTs(): Long? = ventas.values.maxOfOrNull { it.ts }` (adaptar a cómo guarde las ventas). En `Escenario`:

```kotlin
    val zona: ZoneId = ZoneId.of("Europe/Madrid")
    val calendario = FakeCalendario()
    val agotados = FakeAgotados()
    val ajustes = FakeAjustes()
    val gestionCarta = FakeGestionCarta(catalogo)
    val almacenPin = FakeAlmacenPin()
    val sesion = SesionEncargado(reloj, actor)
```

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.*" --tests "es.laterraza.tpv.data.RepositoriosGestionTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código de `application/`**

Añadir a `Puertos.kt` las interfaces y clases del bloque «Produce» (con sus imports de `domain`), `recientes` en `AuditLog`, `ultimaVentaTs` en `SaleRepository` y las constantes nuevas de `TipoEvento` y `TipoEntidad`.

`main/application/gestion/SesionEncargado.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.Actor

/**
 * La sesión del encargado tras escribir el PIN (especificación, §4). Se
 * cierra a los 5 minutos sin tocar nada o al salir de Gestión. Con ella
 * abierta firma el encargado; sin ella, el camarero genérico.
 *
 * Una por aplicación: el módulo de Hilt la da como singleton.
 */
class SesionEncargado(private val reloj: Clock, private val base: Actor) {

    @Volatile private var ultimoToque: Long? = null

    fun abrir() { ultimoToque = reloj.ahora() }

    fun tocar() { if (activa()) ultimoToque = reloj.ahora() }

    fun cerrar() { ultimoToque = null }

    fun activa(): Boolean = ultimoToque?.let { reloj.ahora() - it < DURACION_MS } ?: false

    fun actor(): Actor = base.copy(empleadoId = if (activa()) ENCARGADO_ID else CAMARERO_ID)

    companion object {
        const val DURACION_MS = 5 * 60_000L
        const val ENCARGADO_ID = "emp-encargado"
        const val CAMARERO_ID = "emp-camarero"
    }
}
```

`DatosDeReferencia.ENCARGADO_ID` y `CAMARERO_ID` pasan a apuntar a estas constantes (`const val ENCARGADO_ID = SesionEncargado.ENCARGADO_ID`).

`main/application/gestion/Auditar.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta

internal fun nuevoEvento(
    ids: IdGenerator,
    ts: Long,
    actor: Actor,
    tipo: String,
    entidad: String,
    entidadId: String,
    datos: Map<String, String>,
    motivo: String? = null,
) = EventoAuditoria(ids.nuevo(), ts, actor.empleadoId, actor.dispositivoId, tipo, entidad, entidadId, motivo, datos)

/** Lo que solo hace el encargado necesita la sesión abierta con el PIN. */
fun exigirEncargado(sesion: SesionEncargado, que: String) {
    if (!sesion.activa()) throw ErrorCuenta.SinPermiso(que)
}
```

- [ ] **Paso 4: escribir los repositorios Room**

`main/data/repo/RoomCalendarioRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ServiceSlotEntity
import es.laterraza.tpv.data.db.SlotUnavailableEntity
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomCalendarioRepository @Inject constructor(db: PosDatabase) : CalendarioRepository {

    private val dao = db.gestion()

    override fun observar(): Flow<Calendario> =
        combine(dao.observeSlots(), dao.observeUnavailable()) { franjas, no -> calendario(franjas, no) }

    override suspend fun calendario(): Calendario = calendario(dao.slots(), dao.unavailable().filter { it.isActive })

    override suspend fun guardarFranja(f: Franja) = dao.upsertSlot(f.aEntidad())

    override suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean) {
        dao.insertUnavailableIgnore(SlotUnavailableEntity(franjaId, productoId, noDisponible))
        dao.setUnavailable(franjaId, productoId, noDisponible)
    }

    private fun calendario(franjas: List<ServiceSlotEntity>, no: List<SlotUnavailableEntity>): Calendario {
        val porFranja = no.groupBy({ it.slotId }, { it.productId })
        return Calendario(franjas.map { it.aDominio(porFranja[it.id].orEmpty().toSet()) })
    }
}

internal fun ServiceSlotEntity.aDominio(noDisponibles: Set<String>) = Franja(
    id, name, Franja.diasDe(daysMask), startMin, endMin, hasKitchen, isDefault, noDisponibles, sortOrder,
)

internal fun Franja.aEntidad() = ServiceSlotEntity(id, nombre, mascara(), inicioMin, finMin, conCocina, fueraDeServicio, orden)
```

`main/data/repo/RoomAgotadosRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SoldOutEntity
import es.laterraza.tpv.domain.carta.Agotado
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomAgotadosRepository @Inject constructor(db: PosDatabase) : AgotadosRepository {

    private val dao = db.gestion()

    override fun observarVigentes(desde: Long): Flow<List<Agotado>> = dao.observeSoldOut(desde).map { l -> l.map { it.aDominio() } }

    override suspend fun vigente(productoId: String, ahora: Long): Agotado? = dao.activeSoldOut(productoId, ahora)?.aDominio()

    override suspend fun marcar(a: Agotado) =
        dao.insertSoldOut(SoldOutEntity(a.id, a.productoId, a.desde, a.hasta, a.marcadoPor, a.quitadoTs, a.quitadoPor))

    override suspend fun quitar(id: String, ts: Long, por: String) = dao.clearSoldOut(id, ts, por)
}

private fun SoldOutEntity.aDominio() = Agotado(id, productId, fromTs, untilTs, markedBy, clearedTs, clearedBy)
```

`main/data/repo/RoomAjustesRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class RoomAjustesRepository @Inject constructor(db: PosDatabase) : AjustesRepository {
    private val dao = db.gestion()
    override fun observar(clave: String): Flow<String?> = dao.observeSetting(clave)
    override suspend fun valor(clave: String): String? = dao.setting(clave)
    override suspend fun guardar(clave: String, valor: String) = dao.upsertSetting(SettingEntity(clave, valor))
}
```

`main/data/repo/RoomGestionCartaRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.FamiliaGestion
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/**
 * La carta tal como la ve el encargado: también lo dado de baja. Editar no
 * borra nada: los formatos y alérgenos quitados se quedan con `is_active = 0`.
 * Las transacciones las abre el caso de uso.
 */
class RoomGestionCartaRepository @Inject constructor(db: PosDatabase) : GestionCartaRepository {

    private val dao = db.catalog()

    override fun observar(): Flow<CartaGestion> = combine(
        dao.observeAllFamilies(),
        dao.observeAllProducts(),
        dao.observeAllFormats(),
        dao.observeActiveAllergens(),
        flow { emit(dao.stations() to dao.courses()) },
    ) { familias, productos, formatos, alergenos, (puestos, pases) ->
        montar(familias, productos, formatos, alergenos, puestos, pases)
    }

    override suspend fun carta(): CartaGestion =
        montar(dao.allFamilies(), dao.allProducts(), dao.allFormats(), dao.allAllergens(), dao.stations(), dao.courses())

    private fun montar(
        familias: List<FamilyEntity>,
        productos: List<ProductEntity>,
        formatos: List<ProductFormatEntity>,
        alergenos: List<ProductAllergenEntity>,
        puestos: List<es.laterraza.tpv.data.db.PrepStationEntity>,
        pases: List<es.laterraza.tpv.data.db.CourseEntity>,
    ): CartaGestion {
        val formatosDe = formatos.groupBy { it.productId }
        val alergenosDe = alergenos.groupBy { it.productId }
        return CartaGestion(
            familias = familias.map { FamiliaGestion(it.aDominio(), it.isActive) },
            platos = productos.mapNotNull { p ->
                p.aDominio(formatosDe[p.id].orEmpty(), alergenosDe[p.id].orEmpty())?.let { PlatoGestion(it, p.isActive) }
            },
            puestos = puestos.map { it.aDominio() },
            pases = pases.map { it.aDominio() },
        )
    }

    override suspend fun guardarPlato(p: Producto) {
        val antes = dao.productAny(p.id)
        val fila = ProductEntity(
            id = p.id, familyId = p.familiaId, name = p.nombre, vatRate = p.iva.percent,
            stationId = p.puestoId, defaultCourseId = p.paseId,
            barcode = antes?.barcode, qrCode = antes?.qrCode,
            sortOrder = p.orden, isActive = antes?.isActive ?: true,
        )
        if (antes == null) dao.insertProducts(listOf(fila)) else dao.updateProduct(fila)

        val quedan = p.formatos.map { it.id }.toSet()
        dao.formatsOf(p.id).filter { it.id !in quedan }.forEach { dao.updateFormat(it.copy(isActive = false)) }
        p.formatos.forEach { f ->
            val previo = dao.formatAny(f.id)
            val nueva = ProductFormatEntity(
                f.id, p.id, f.nombre, f.precio.value, f.coste?.value,
                stockRatioMilli = previo?.stockRatioMilli, sortOrder = f.orden, isActive = true,
            )
            if (previo == null) dao.insertFormats(listOf(nueva)) else dao.updateFormat(nueva)
        }

        val codigos = p.alergenos.map { it.codigo }
        dao.insertAllergensIgnore(codigos.map { ProductAllergenEntity(p.id, it) })
        dao.setAllergensActive(p.id, codigos)
    }

    override suspend fun guardarFamilia(f: Familia) {
        val antes = dao.familyAny(f.id)
        val fila = FamilyEntity(f.id, f.nombre, f.orden, isActive = antes?.isActive ?: true)
        if (antes == null) dao.insertFamilies(listOf(fila)) else dao.updateFamily(fila)
    }

    override suspend fun activarPlato(id: String, activo: Boolean) = dao.setProductActive(id, activo)

    override suspend fun activarFamilia(id: String, activa: Boolean) = dao.setFamilyActive(id, activa)
}
```

Si `ProductEntity` tiene campos con nombre distinto a los usados (comprobar `ProductEntity.kt:45-77`), usar los reales. `ProductFormatEntity` no guarda IVA: va en el producto.

`RoomAuditLog`: extraer el mapeo de `eventosDe` a `private fun AuditEventEntity.aEvento()` y añadir `override suspend fun recientes(limite: Int) = dao.recent(limite).map { it.aEvento() }`.
`RoomSaleRepository`: `override suspend fun ultimaVentaTs(): Long? = db.sales().lastSaleTs()`.

`RepositoryModule`: `@Binds` de `RoomCalendarioRepository` → `CalendarioRepository`, `RoomAgotadosRepository` → `AgotadosRepository`, `RoomAjustesRepository` → `AjustesRepository`, `RoomGestionCartaRepository` → `GestionCartaRepository`. (`AlmacenPin` se enlaza en la Tarea 9.)

`ClockModule`, en el `companion`:

```kotlin
        @Provides
        fun zona(): ZoneId = RelojDelSistema.ZONA_BAR

        @Provides
        @Singleton
        fun sesion(reloj: Clock, actor: Actor): SesionEncargado = SesionEncargado(reloj, actor)
```

- [ ] **Paso 5: comprobar que pasa todo**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo y Hilt compila el grafo.

- [ ] **Paso 6: commit**

```bash
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Puertos y repositorios de la gestión de la carta, y sesión del encargado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 7: pedir solo lo disponible, marcar y quitar agotados

**Ficheros:**
- Crear: `main/application/carta/Disponibles.kt`, `main/application/gestion/Agotados.kt`
- Modificar: `main/application/cuenta/Pedir.kt` (`AnadirLinea`)
- Modificar (pruebas): `test/application/Fakes.kt` (`Escenario`)
- Crear (pruebas): `test/application/gestion/AgotadosTest.kt`, `test/application/carta/DisponiblesTest.kt`

**Interfaces:**
- Consume: Tarea 6.
- Produce:
  - `class Disponibles @Inject constructor(catalogo: CatalogRepository, calendario: CalendarioRepository, agotados: AgotadosRepository, reloj: Clock, zona: ZoneId)` con `suspend fun comprobar(producto: Producto)` (lanza `ErrorCuenta.NoDisponible`)
  - `class MarcarAgotado @Inject constructor(tx, agotados, ajustes, sesion, auditoria, reloj, ids, zona)`: `suspend operator fun invoke(productoId: String, nombre: String)`
  - `class QuitarAgotado @Inject constructor(tx, agotados, ajustes, sesion, auditoria, reloj, ids)`: `suspend operator fun invoke(productoId: String, nombre: String)`
  - `suspend fun puedeMarcarAgotado(sesion: SesionEncargado, ajustes: AjustesRepository): Boolean`
  - `AnadirLinea` gana el parámetro `disponibles: Disponibles` (tras `catalogo`).
  - `Escenario` gana `disponibles`, `marcarAgotado`, `quitarAgotado`.

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/application/gestion/AgotadosTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgotadosTest {

    private val e = Escenario()
    private val plato = Ejemplos.SECRETO

    @Test
    fun `un camarero con permiso lo marca hasta las 6 y queda auditado`() = runTest {
        e.marcarAgotado(plato.id, plato.nombre)
        val a = e.agotados.vigente(plato.id, e.reloj.ts)
        assertNotNull(a)
        assertEquals("emp-camarero", a!!.marcadoPor)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.AGOTADO_MARCADO, ev.tipo)
        assertEquals(plato.id, ev.entidadId)
    }

    @Test
    fun `sin permiso ni sesión no se marca y no se audita`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        esperaError<ErrorCuenta.SinPermiso> { e.marcarAgotado(plato.id, plato.nombre) }
        assertNull(e.agotados.vigente(plato.id, e.reloj.ts))
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `el encargado puede aunque los camareros no puedan`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        e.sesion.abrir()
        e.marcarAgotado(plato.id, plato.nombre)
        assertEquals("emp-encargado", e.agotados.vigente(plato.id, e.reloj.ts)!!.marcadoPor)
    }

    @Test
    fun `marcar dos veces no duplica y quitar lo cierra con hora y autor`() = runTest {
        e.marcarAgotado(plato.id, plato.nombre)
        e.marcarAgotado(plato.id, plato.nombre)
        assertEquals(1, e.agotados.todos.value.size)
        e.reloj.ts += 60_000
        e.quitarAgotado(plato.id, plato.nombre)
        val cerrado = e.agotados.todos.value.single()
        assertEquals(e.reloj.ts, cerrado.quitadoTs)
        assertEquals("emp-camarero", cerrado.quitadoPor)
        assertEquals(listOf(TipoEvento.AGOTADO_MARCADO, TipoEvento.AGOTADO_QUITADO), e.auditoria.eventos.map { it.tipo })
        e.quitarAgotado(plato.id, plato.nombre) // sin agotado vigente no hace nada
        assertEquals(2, e.auditoria.eventos.size)
    }
}
```

`test/application/carta/DisponiblesTest.kt`:

```kotlin
package es.laterraza.tpv.application.carta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DisponiblesTest {

    private val e = Escenario()

    @Test
    fun `un plato agotado no se añade y lo ya pedido no cambia`() = runTest {
        val cuenta = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val conLinea = e.anadir(cuenta.id, cuenta.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)

        val err = esperaError<ErrorCuenta.NoDisponible> {
            e.anadir(cuenta.id, conLinea.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        }
        assertEquals(MotivoNoDisponible.AGOTADO, err.motivo)
        assertEquals(1, e.cuenta(cuenta.id)!!.lineas.size)
    }

    @Test
    fun `fuera de franja no se puede pedir un plato no disponible`() = runTest {
        val franja = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(franja, Franja.FUERA_DE_SERVICIO))
        val cuenta = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val err = esperaError<ErrorCuenta.NoDisponible> {
            e.anadir(cuenta.id, cuenta.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        }
        assertEquals(MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA, err.motivo)
    }
}
```

Adaptar a la firma real de `e.abrirMesa` y `e.anadir` (qué devuelven y cómo se llama a la versión); el `Escenario` actual es la referencia.

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.AgotadosTest" --tests "es.laterraza.tpv.application.carta.DisponiblesTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

`main/application/carta/Disponibles.kt`:

```kotlin
package es.laterraza.tpv.application.carta

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.time.ZoneId
import javax.inject.Inject

/**
 * Comprueba, al pedir, que el plato se puede servir ahora. La carta del
 * camarero ya lo filtra; esto es la red por si cambia entre que se ve y se toca.
 * Lo dado de baja ya no llega aquí: `CatalogRepository.producto` no lo devuelve.
 */
class Disponibles @Inject constructor(
    private val catalogo: CatalogRepository,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend fun comprobar(producto: Producto) {
        val ahora = reloj.ahora()
        val franja = calendario.calendario().enCurso(ahora, zona)
        val agotado = if (agotados.vigente(producto.id, ahora) != null) setOf(producto.id) else emptySet()
        val d = disponibilidad(producto, activo = true, franja, catalogo.puestos(), agotado)
        if (d is Disponibilidad.NoDisponible) throw ErrorCuenta.NoDisponible(producto.nombre, d.motivo)
    }
}
```

En `AnadirLinea` (`Pedir.kt`), añadir `private val disponibles: Disponibles,` tras `catalogo` y, justo después de obtener `producto`:

```kotlin
        disponibles.comprobar(producto)
```

`main/application/gestion/Agotados.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.finDeAgotado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.time.ZoneId
import javax.inject.Inject

/** Con la sesión del encargado, siempre; sin ella, si el encargado lo permite a los camareros. */
suspend fun puedeMarcarAgotado(sesion: SesionEncargado, ajustes: AjustesRepository): Boolean =
    sesion.activa() || ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO) == "1"

private suspend fun exigirPermisoAgotado(sesion: SesionEncargado, ajustes: AjustesRepository) {
    if (!puedeMarcarAgotado(sesion, ajustes)) throw ErrorCuenta.SinPermiso("marcar agotados")
}

/** Marca un plato agotado hasta las 6:00 siguientes. Si ya lo está, no hace nada. */
class MarcarAgotado @Inject constructor(
    private val tx: Transaccion,
    private val agotados: AgotadosRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val zona: ZoneId,
) {
    suspend operator fun invoke(productoId: String, nombre: String): Unit = tx.ejecutar {
        exigirPermisoAgotado(sesion, ajustes)
        val ahora = reloj.ahora()
        if (agotados.vigente(productoId, ahora) != null) return@ejecutar
        val actor = sesion.actor()
        val a = Agotado(ids.nuevo(), productoId, ahora, finDeAgotado(ahora, zona), actor.empleadoId)
        agotados.marcar(a)
        auditoria.registrar(
            nuevoEvento(ids, ahora, actor, TipoEvento.AGOTADO_MARCADO, TipoEntidad.PRODUCTO, productoId,
                mapOf("producto" to nombre, "hasta" to a.hasta.toString())),
        )
    }
}

/** «Ya hay otra vez»: cierra el agotado vigente con la hora y quién lo hizo. */
class QuitarAgotado @Inject constructor(
    private val tx: Transaccion,
    private val agotados: AgotadosRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, nombre: String): Unit = tx.ejecutar {
        exigirPermisoAgotado(sesion, ajustes)
        val ahora = reloj.ahora()
        val a = agotados.vigente(productoId, ahora) ?: return@ejecutar
        val actor = sesion.actor()
        agotados.quitar(a.id, ahora, actor.empleadoId)
        auditoria.registrar(
            nuevoEvento(ids, ahora, actor, TipoEvento.AGOTADO_QUITADO, TipoEntidad.PRODUCTO, productoId,
                mapOf("producto" to nombre, "marcadoPor" to a.marcadoPor)),
        )
    }
}
```

En `Escenario`:

```kotlin
    val disponibles = Disponibles(catalogo, calendario, agotados, reloj, zona)
    val marcarAgotado = MarcarAgotado(tx, agotados, ajustes, sesion, auditoria, reloj, ids, zona)
    val quitarAgotado = QuitarAgotado(tx, agotados, ajustes, sesion, auditoria, reloj, ids)
```

y `anadir = AnadirLinea(editor, catalogo, disponibles, auditoria, reloj, ids, actor)` (las propiedades nuevas, declaradas antes de `anadir`). Si `FakeCatalogo.puestos` no marca la cocina, da igual: `TODO_EL_DIA` tiene cocina.

- [ ] **Paso 4: comprobar que pasa todo**

Ejecutar: `./gradlew :app:testDebugUnitTest`
Esperado: PASA todo; las pruebas de pedir existentes no cambian.

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application app/src/test/java/es/laterraza/tpv/application
git commit -m "Marcar y quitar agotados, y no pedir lo que no se puede servir

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 8: la carta del camarero, filtrada

**Ficheros:**
- Modificar: `main/ui/core/cuenta/CuentaViewModel.kt`, `main/ui/core/cuenta/CuentaPantalla.kt`
- Modificar: `main/ui/core/CasosCore.kt`, `main/ui/core/MainActivity.kt`
- Modificar (pruebas): `test/ui/core/cuenta/CuentaViewModelTest.kt` (construcción del vm) y nuevas pruebas en el mismo fichero

**Interfaces:**
- Consume: Tareas 6 y 7.
- Produce:
  - `class CuentaViewModel(catalogo, cuentas, casos: CasosCuenta, gestion: GestionCuenta, tic: Flow<Long>)`
  - `class GestionCuenta(val calendario: CalendarioRepository, val agotados: AgotadosRepository, val ajustes: AjustesRepository, val sesion: SesionEncargado, val reloj: Clock, val zona: ZoneId, val marcarAgotado: MarcarAgotado, val quitarAgotado: QuitarAgotado)` (en `CuentaViewModel.kt`)
  - `fun cadaMinuto(reloj: Clock): Flow<Long>` (en `ui/core/Comun.kt`)
  - `VistaCuenta` gana `agotados: Set<String> = emptySet()`, `cabeceraFranja: String = ""`, `puedeMarcarAgotado: Boolean = false`; su `carta` ya viene filtrada.
  - `CuentaViewModel.marcarAgotado(producto: Producto)`, `quitarAgotado(producto: Producto)`
  - `CasosCore` gana `gestionCuenta: GestionCuenta` (con `@Inject constructor` en `GestionCuenta`).

- [ ] **Paso 1: escribir las pruebas que fallan**

En `CuentaViewModelTest`, el vm se construye así:

```kotlin
    private val tic = MutableStateFlow(e.reloj.ts)
    private val vm by lazy {
        CuentaViewModel(
            e.catalogo, e.cuentas,
            CasosCuenta(/* los diez casos de siempre */),
            GestionCuenta(e.calendario, e.agotados, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
            tic,
        )
    }
```

y se añaden:

```kotlin
    @Test
    fun `un plato no disponible en la franja no aparece`() = runTest {
        val franja = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(franja, Franja.FUERA_DE_SERVICIO))
        abrirI1()
        val v = vm.estado.value
        assertTrue(v.carta.productos.none { it.id == Ejemplos.SECRETO.id })
        assertEquals("Comidas", v.cabeceraFranja)
    }

    @Test
    fun `un plato agotado sale tachado y tocarlo avisa sin añadir`() = runTest {
        abrirI1()
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        assertTrue(Ejemplos.SECRETO.id in vm.estado.value.agotados)
        assertTrue(vm.estado.value.carta.productos.any { it.id == Ejemplos.SECRETO.id })

        vm.anadir(Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)

        assertEquals("Agotado hoy: ${Ejemplos.SECRETO.nombre}", vm.mensaje.value)
        assertTrue(vm.estado.value.cuenta!!.lineas.isEmpty())
    }

    @Test
    fun `la pulsación larga marca y desmarca, si hay permiso`() = runTest {
        abrirI1()
        assertTrue(vm.estado.value.puedeMarcarAgotado)
        vm.marcarAgotado(Ejemplos.SECRETO)
        assertTrue(Ejemplos.SECRETO.id in vm.estado.value.agotados)
        vm.quitarAgotado(Ejemplos.SECRETO)
        assertTrue(Ejemplos.SECRETO.id !in vm.estado.value.agotados)
    }

    @Test
    fun `sin permiso no se ofrece el menú`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        abrirI1()
        assertFalse(vm.estado.value.puedeMarcarAgotado)
    }

    @Test
    fun `al cambiar de franja la carta se recalcula`() = runTest {
        val comidas = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60 + 30, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(comidas, Franja.FUERA_DE_SERVICIO))
        abrirI1()
        val antes = vm.estado.value.cabeceraFranja
        e.reloj.ts += 12 * 60 * 60_000L
        tic.value = e.reloj.ts
        assertTrue(antes != vm.estado.value.cabeceraFranja)
    }
```

(Si `Ejemplos.SECRETO` no está en la carta de `FakeCatalogo` por defecto, usar uno que sí esté. La última prueba solo exige que la cabecera cambie al pasar doce horas: una de las dos horas cae dentro de Comidas y la otra fuera.)

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.cuenta.CuentaViewModelTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

En `ui/core/Comun.kt`:

```kotlin
/** La hora de ahora y luego una vez por minuto, para recalcular la franja y los agotados. */
fun cadaMinuto(reloj: Clock): Flow<Long> = flow {
    while (true) {
        emit(reloj.ahora())
        delay(60_000L - reloj.ahora() % 60_000L)
    }
}
```

En `CuentaViewModel.kt`:

```kotlin
/** Lo que la carta del camarero necesita de la gestión: franja, agotados y permiso. */
class GestionCuenta @Inject constructor(
    val calendario: CalendarioRepository,
    val agotados: AgotadosRepository,
    val ajustes: AjustesRepository,
    val sesion: SesionEncargado,
    val reloj: Clock,
    val zona: ZoneId,
    val marcarAgotado: MarcarAgotado,
    val quitarAgotado: QuitarAgotado,
)
```

`VistaCuenta` gana los tres campos. Dentro de `CuentaViewModel`, con `gestion: GestionCuenta` y `tic: Flow<Long>` como parámetros:

```kotlin
    private val puestos = flow { emit(catalogo.puestos()) }

    /** Franja en curso, agotados vigentes y permiso, recalculados cada minuto. */
    private val servicio = tic.flatMapLatest { ahora ->
        combine(
            gestion.calendario.observar(),
            gestion.agotados.observarVigentes(ahora),
            gestion.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO),
            puestos,
        ) { cal, agotados, permiso, puestos ->
            val franja = cal.enCurso(ahora, gestion.zona)
            Servicio(
                franja = franja,
                agotados = agotados.filter { it.vigente(ahora) }.map { it.productoId }.toSet(),
                puedeMarcar = gestion.sesion.activa() || permiso == "1",
                puestos = puestos,
            )
        }
    }

    private data class Servicio(val franja: Franja, val agotados: Set<String>, val puedeMarcar: Boolean, val puestos: Map<String, Puesto>)
```

El `combine` de `estado` añade `servicio` como quinta fuente y, al montar la `VistaCuenta`:

```kotlin
                val visibles = carta.productos.filter { p ->
                    val d = disponibilidad(p, activo = true, s.franja, s.puestos, agotados = emptySet())
                    d == Disponibilidad.Disponible
                }
                VistaCuenta(
                    /* … lo de siempre … */,
                    carta = carta.copy(productos = visibles),
                    agotados = s.agotados,
                    cabeceraFranja = s.franja.cabecera(),
                    puedeMarcarAgotado = s.puedeMarcar,
                )
```

(los motivos 1 a 3 no aparecen; el agotado sí, tachado). Al principio de `anadir`:

```kotlin
    fun anadir(productoId: String, formatoId: String, cantidad: Int = 1) {
        val v = estado.value
        if (productoId in v.agotados) {
            val nombre = v.carta.productos.firstOrNull { it.id == productoId }?.nombre ?: productoId
            lanzar { throw ErrorCuenta.NoDisponible(nombre, MotivoNoDisponible.AGOTADO) }
            return
        }
        operar { casos.anadir(it.id, it.version, productoId, formatoId, cantidad) }
    }

    fun marcarAgotado(p: Producto) = lanzar { gestion.marcarAgotado(p.id, p.nombre) }

    fun quitarAgotado(p: Producto) = lanzar { gestion.quitarAgotado(p.id, p.nombre) }
```

En `CuentaPantalla.kt`, función privada `Carta`:
- encima de las familias, `Text(v.cabeceraFranja, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))`;
- cada plato deja de usar `Surface(onClick = …)` y pasa a:

```kotlin
                val agotado = p.id in v.agotados
                var menu by remember { mutableStateOf(false) }
                Box {
                    Surface(
                        color = if (agotado) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer,
                        shape = /* el de siempre */,
                        modifier = Modifier.combinedClickable(
                            onClick = { if (toqueDeCartaValido(visibleDesde, SystemClock.uptimeMillis())) alTocarProducto(p) },
                            onLongClick = { if (v.puedeMarcarAgotado) menu = true },
                        ),
                    ) {
                        Column(/* lo de siempre */) {
                            Text(
                                p.nombre,
                                textDecoration = if (agotado) TextDecoration.LineThrough else null,
                                /* estilo de siempre */
                            )
                            if (agotado) Text("Agotado", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            /* IconoAlergenos, MarcaPendiente y precio, como antes */
                        }
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (agotado) {
                            DropdownMenuItem(text = { Text("Ya hay otra vez") }, onClick = { menu = false; alQuitarAgotado(p) })
                        } else {
                            DropdownMenuItem(text = { Text("Marcar agotado") }, onClick = { menu = false; alMarcarAgotado(p) })
                        }
                    }
                }
```

con `@OptIn(ExperimentalFoundationApi::class)` en la función y dos parámetros nuevos `alMarcarAgotado: (Producto) -> Unit`, `alQuitarAgotado: (Producto) -> Unit`, que `CuentaPantalla` enlaza con `vm::marcarAgotado` y `vm::quitarAgotado`. Al tocar un agotado se llama igual a `alTocarProducto`: el vm enseña «Agotado hoy: …» y no añade.

En `CasosCore`, añadir `val gestionCuenta: GestionCuenta` al constructor. En `MainActivity.Core`, `CuentaViewModel(casos.catalogo, casos.cuentas, CasosCuenta(...), casos.gestionCuenta, cadaMinuto(casos.reloj))`.

- [ ] **Paso 4: comprobar que pasa todo y compila**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo.

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui app/src/test/java/es/laterraza/tpv/ui
git commit -m "Carta del camarero según la franja, con agotados tachados y pulsación larga

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Bloque 3 de la especificación: PIN y edición de la carta

### Tarea 9: almacén del PIN y sus casos de uso

**Ficheros:**
- Crear: `main/data/gestion/Cifrador.kt`, `main/data/gestion/AlmacenPinAndroid.kt`, `main/data/gestion/BorrarPinReceiver.kt`
- Crear: `main/application/gestion/Pin.kt`
- Modificar: `main/di/RepositoryModule.kt` (o un `GestionModule` nuevo en `di/`), `app/src/main/AndroidManifest.xml`
- Crear (pruebas): `test/data/AlmacenPinAndroidTest.kt`, `test/application/gestion/PinCasosTest.kt`

**Interfaces:**
- Consume: `AlmacenPin`, `EstadoPin`, `ReglasPin`, `SesionEncargado`.
- Produce:
  - `interface Cifrador { fun cifrar(datos: ByteArray): ByteArray; fun descifrar(datos: ByteArray): ByteArray }`, `class CifradorKeystore @Inject constructor() : Cifrador`
  - `class AlmacenPinAndroid(preferencias: SharedPreferences, cifrador: Cifrador) : AlmacenPin`, con `companion PREFERENCIAS = "terraza_pin"`
  - `class CrearPin @Inject constructor(almacen, sesion, auditoria, reloj, ids)`: `invoke(pin: String, repetido: String)`
  - `class ComprobarPin @Inject constructor(almacen, sesion, auditoria, reloj, ids)`: `invoke(pin: String)`
  - `class CambiarPin @Inject constructor(almacen, sesion, auditoria, reloj, ids)`: `invoke(actual: String, nuevo: String, repetido: String)`
  - `class BorrarPinReceiver : BroadcastReceiver`, acción `es.laterraza.tpv.BORRAR_PIN`

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/application/gestion/PinCasosTest.kt`:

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
import org.junit.Test

class PinCasosTest {

    private val e = Escenario()
    private val crear = CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)
    private val comprobar = ComprobarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)
    private val cambiar = CambiarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)

    @Test
    fun `crear el PIN pide escribirlo dos veces y abre la sesión`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { crear("1234", "1243") }
        assertEquals("repetido", err.errores.single().campo)
        crear("1234", "1234")
        assertTrue(e.sesion.activa())
        assertEquals(TipoEvento.PIN_CREADO, e.auditoria.eventos.last().tipo)
        assertTrue(e.auditoria.eventos.none { "1234" in it.datos.values.joinToString() })
    }

    @Test
    fun `un PIN de 3 cifras no vale`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { crear("123", "123") }
        assertEquals("Entre 4 y 6 cifras", err.errores.single().texto)
    }

    @Test
    fun `no se crea un segundo PIN`() = runTest {
        crear("1234", "1234")
        esperaError<ErrorCuenta.SinPermiso> { crear("5678", "5678") }
    }

    @Test
    fun `PIN incorrecto, y al quinto fallo la espera`() = runTest {
        crear("1234", "1234")
        e.sesion.cerrar()
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { comprobar("0000") } }
        val bloqueo = esperaError<ErrorCuenta.PinBloqueado> { comprobar("0000") }
        assertEquals(60_000L, bloqueo.esperaMs)
        esperaError<ErrorCuenta.PinBloqueado> { comprobar("1234") } // ni el bueno durante la espera
        assertFalse(e.sesion.activa())
        assertEquals(5, e.auditoria.eventos.count { it.tipo == TipoEvento.PIN_FALLIDO })

        e.reloj.ts += 60_000
        comprobar("1234")
        assertTrue(e.sesion.activa())
        assertEquals(0, e.almacenPin.estadoGuardado.fallosSeguidos)
        assertEquals(0, e.almacenPin.estadoGuardado.bloqueos)
    }

    @Test
    fun `cambiar el PIN pide el actual y la sesión`() = runTest {
        crear("1234", "1234")
        esperaError<ErrorCuenta.PinIncorrecto> { cambiar("9999", "5678", "5678") }
        cambiar("1234", "5678", "5678")
        e.sesion.cerrar()
        comprobar("5678")
        assertEquals(TipoEvento.PIN_CAMBIADO, e.auditoria.eventos.first { it.tipo == TipoEvento.PIN_CAMBIADO }.tipo)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { cambiar("5678", "1111", "1111") }
    }
}
```

`test/data/AlmacenPinAndroidTest.kt` (Robolectric):

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.gestion.AlmacenPinAndroid
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.domain.gestion.EstadoPin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenPinAndroidTest {

    /** En las pruebas no hay Keystore: un cifrado reversible basta para ver que se usa. */
    private val falso = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray) = cifrar(datos)
    }

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenPinAndroid.PREFERENCIAS, Context.MODE_PRIVATE)

    @Test
    fun `guarda el PIN sin dejarlo en claro y lo comprueba`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        assertFalse(almacen.hayPin())
        almacen.guardar("482915")
        assertTrue(almacen.hayPin())
        assertTrue(almacen.comprueba("482915"))
        assertFalse(almacen.comprueba("482916"))
        assertTrue(prefs.all.values.none { it.toString().contains("482915") })
    }

    @Test
    fun `el estado de la espera sobrevive a otra instancia`() = runBlocking<Unit> {
        AlmacenPinAndroid(prefs, falso).guardarEstado(EstadoPin(3, 2, 123_456L))
        assertEquals(EstadoPin(3, 2, 123_456L), AlmacenPinAndroid(prefs, falso).estado())
    }

    @Test
    fun `olvidar deja la app sin PIN`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        almacen.guardar("1234")
        almacen.olvidar()
        assertFalse(almacen.hayPin())
        assertEquals(EstadoPin(), almacen.estado())
    }
}
```

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.PinCasosTest" --tests "es.laterraza.tpv.data.AlmacenPinAndroidTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: casos de uso**

`main/application/gestion/Pin.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.ReglasPin
import javax.inject.Inject

private fun validarNuevo(pin: String, repetido: String) {
    ReglasPin.errorDeFormato(pin)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("pin", it))) }
    if (pin != repetido) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("repetido", "Los dos PIN no coinciden")))
}

/** La primera vez que se entra en Gestión. El PIN nunca va a la auditoría. */
class CrearPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(pin: String, repetido: String) {
        if (almacen.hayPin()) throw ErrorCuenta.SinPermiso("crear otro PIN: ya hay uno")
        validarNuevo(pin, repetido)
        almacen.guardar(pin)
        sesion.abrir()
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PIN_CREADO, TipoEntidad.PIN, "encargado", emptyMap()))
    }
}

/**
 * Comprueba el PIN y abre la sesión. Sin transacción a propósito: el fallo
 * tiene que quedar en la auditoría aunque el caso termine con error.
 */
class ComprobarPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(pin: String) {
        val ahora = reloj.ahora()
        val estado = almacen.estado()
        if (estado.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(estado.bloqueadoHasta - ahora)
        if (almacen.comprueba(pin)) {
            almacen.guardarEstado(estado.acierto())
            sesion.abrir()
            return
        }
        val nuevo = estado.fallo(ahora)
        almacen.guardarEstado(nuevo)
        auditoria.registrar(
            nuevoEvento(ids, ahora, sesion.actor(), TipoEvento.PIN_FALLIDO, TipoEntidad.PIN, "encargado",
                mapOf("bloqueos" to nuevo.bloqueos.toString())),
        )
        if (nuevo.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(nuevo.bloqueadoHasta - ahora)
        throw ErrorCuenta.PinIncorrecto()
    }
}

/** Desde Permisos: con la sesión abierta y el PIN actual. */
class CambiarPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(actual: String, nuevo: String, repetido: String) {
        exigirEncargado(sesion, "cambiar el PIN")
        if (!almacen.comprueba(actual)) throw ErrorCuenta.PinIncorrecto()
        validarNuevo(nuevo, repetido)
        almacen.guardar(nuevo)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PIN_CAMBIADO, TipoEntidad.PIN, "encargado", emptyMap()))
    }
}
```

- [ ] **Paso 4: almacén y receptor**

`main/data/gestion/Cifrador.kt`: interfaz `Cifrador` y `CifradorKeystore`, copiando el patrón de `PassphraseManager` (AES/GCM/NoPadding en `AndroidKeyStore`, alias `"terraza_pin_clave"`, IV de 12 bytes delante, etiqueta de 128 bits, `setUserAuthenticationRequired(false)`):

```kotlin
package es.laterraza.tpv.data.gestion

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(datos: ByteArray): ByteArray
}

/** Cifra con una clave del Keystore que no sale del dispositivo. Mismo esquema que `PassphraseManager`. */
class CifradorKeystore @Inject constructor() : Cifrador {

    override fun cifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMACION).apply { init(Cipher.ENCRYPT_MODE, clave()) }
        return c.iv + c.doFinal(datos)
    }

    override fun descifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMACION)
        c.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(TAG_GCM, datos, 0, IV))
        return c.doFinal(datos, IV, datos.size - IV)
    }

    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "terraza_pin_clave"
        const val TRANSFORMACION = "AES/GCM/NoPadding"
        const val IV = 12
        const val TAG_GCM = 128
    }
}
```

`main/data/gestion/AlmacenPinAndroid.kt`:

```kotlin
package es.laterraza.tpv.data.gestion

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.domain.gestion.EstadoPin
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * El PIN del encargado (especificación, §4): PBKDF2 con sal, y el resultado
 * cifrado con el Keystore. Ni en claro ni en la base. El estado de la espera
 * va en las mismas preferencias, en claro (no es secreto), con `commit()`
 * para que sobreviva a un cierre brusco.
 */
class AlmacenPinAndroid(private val prefs: SharedPreferences, private val cifrador: Cifrador) : AlmacenPin {

    override suspend fun hayPin(): Boolean = prefs.contains(HASH)

    override suspend fun guardar(pin: String) {
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val cifrado = cifrador.cifrar(sal + derivar(pin, sal))
        prefs.edit().putString(HASH, Base64.encodeToString(cifrado, Base64.NO_WRAP)).commit()
    }

    override suspend fun comprueba(pin: String): Boolean {
        val guardado = prefs.getString(HASH, null) ?: return false
        val claro = cifrador.descifrar(Base64.decode(guardado, Base64.NO_WRAP))
        val sal = claro.copyOfRange(0, 16)
        return MessageDigest.isEqual(claro.copyOfRange(16, claro.size), derivar(pin, sal))
    }

    override suspend fun estado(): EstadoPin =
        EstadoPin(prefs.getInt(FALLOS, 0), prefs.getInt(BLOQUEOS, 0), prefs.getLong(HASTA, 0L))

    override suspend fun guardarEstado(e: EstadoPin) {
        prefs.edit().putInt(FALLOS, e.fallosSeguidos).putInt(BLOQUEOS, e.bloqueos).putLong(HASTA, e.bloqueadoHasta).commit()
    }

    override suspend fun olvidar() {
        prefs.edit().clear().commit()
    }

    private fun derivar(pin: String, sal: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), sal, ITERACIONES, 256))
            .encoded

    companion object {
        const val PREFERENCIAS = "terraza_pin"
        private const val HASH = "hash"
        private const val FALLOS = "fallos"
        private const val BLOQUEOS = "bloqueos"
        private const val HASTA = "bloqueado_hasta"
        private const val ITERACIONES = 120_000
    }
}
```

`main/data/gestion/BorrarPinReceiver.kt`:

```kotlin
package es.laterraza.tpv.data.gestion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Olvido del PIN (ver `docs/runbook.md`). Protegido con el permiso DUMP: solo
 * lo puede lanzar `adb shell`, no otra app. Borra el PIN y lo deja auditado;
 * la próxima entrada en Gestión pide crear uno nuevo.
 */
@AndroidEntryPoint
class BorrarPinReceiver : BroadcastReceiver() {

    @Inject lateinit var almacen: AlmacenPin
    @Inject lateinit var auditoria: AuditLog
    @Inject lateinit var sesion: SesionEncargado
    @Inject lateinit var reloj: Clock
    @Inject lateinit var ids: IdGenerator

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACCION) return
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                almacen.olvidar()
                sesion.cerrar()
                val actor = sesion.actor()
                auditoria.registrar(
                    EventoAuditoria(ids.nuevo(), reloj.ahora(), actor.empleadoId, actor.dispositivoId,
                        TipoEvento.PIN_BORRADO, TipoEntidad.PIN, "encargado", "adb", emptyMap()),
                )
            } finally {
                pendiente.finish()
            }
        }
    }

    companion object {
        const val ACCION = "es.laterraza.tpv.BORRAR_PIN"
    }
}
```

Enlace en Hilt (`di/`):

```kotlin
    @Provides
    @Singleton
    fun almacenPin(@ApplicationContext context: Context, cifrador: CifradorKeystore): AlmacenPin =
        AlmacenPinAndroid(context.getSharedPreferences(AlmacenPinAndroid.PREFERENCIAS, Context.MODE_PRIVATE), cifrador)
```

En `AndroidManifest.xml`, dentro de `<application>`:

```xml
        <receiver
            android:name=".data.gestion.BorrarPinReceiver"
            android:exported="true"
            android:permission="android.permission.DUMP">
            <intent-filter>
                <action android:name="es.laterraza.tpv.BORRAR_PIN" />
            </intent-filter>
        </receiver>
```

- [ ] **Paso 5: comprobar que pasa todo**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo.

- [ ] **Paso 6: commit**

```bash
git add app/src/main app/src/test
git commit -m "PIN del encargado: almacén con PBKDF2 y Keystore, casos de uso y olvido por adb

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 10: casos de uso de la edición de la carta

**Ficheros:**
- Crear: `main/application/gestion/EdicionCarta.kt`
- Crear (pruebas): `test/application/gestion/EdicionCartaCasosTest.kt`

**Interfaces:**
- Consume: `GestionCartaRepository`, `BorradorPlato.aProducto`, `erroresFamilia`, `resumen()`, `exigirEncargado`, `nuevoEvento`.
- Produce (todos con `@Inject constructor(tx: Transaccion, gestion: GestionCartaRepository, sesion: SesionEncargado, auditoria: AuditLog, reloj: Clock, ids: IdGenerator)`):
  - `GuardarPlato`: `suspend operator fun invoke(b: BorradorPlato): Producto`
  - `DarDeBajaPlato`, `RecuperarPlato`: `invoke(id: String)`
  - `GuardarFamilia`: `invoke(id: String?, nombre: String, orden: Int? = null): Familia`
  - `DarDeBajaFamilia`, `RecuperarFamilia`: `invoke(id: String)`

- [ ] **Paso 1: escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaCasosTest {

    private val e = Escenario()
    private val guardar = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val baja = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val recuperar = RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val familia = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val bajaFamilia = DarDeBajaFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)

    private val plato = Ejemplos.SECRETO

    @Test
    fun `sin la sesión del encargado no se cambia nada ni se audita`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(BorradorPlato.desde(plato).copy(nombre = "Otro")) }
        esperaError<ErrorCuenta.SinPermiso> { baja(plato.id) }
        assertEquals(0, e.auditoria.eventos.size)
        assertEquals(plato.nombre, e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto.nombre)
    }

    @Test
    fun `editar un precio guarda y deja el antes y el después`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val nuevo = guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "12,50") else f }))
        assertEquals(Cents(1250), nuevo.formatos.first().precio)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PRODUCTO_CAMBIADO, ev.tipo)
        assertTrue(ev.datos.getValue("antes") != ev.datos.getValue("despues"))
        assertEquals("emp-encargado", ev.empleadoId)
    }

    @Test
    fun `un plato no válido no se guarda ni se audita`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(BorradorPlato.desde(plato).copy(nombre = "")) }
        assertEquals("nombre", err.errores.single().campo)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `un alta nueva va al final de su familia`() = runTest {
        e.sesion.abrir()
        val p = guardar(BorradorPlato(null, "Presa", plato.familiaId, plato.puestoId, plato.paseId, 10, listOf(BorradorFormato(null, "Plato", "9")), emptySet()))
        assertEquals(TipoEvento.PRODUCTO_CREADO, e.auditoria.eventos.single().tipo)
        val hermanos = e.gestionCarta.carta().platos.map { it.producto }.filter { it.familiaId == plato.familiaId }
        assertEquals(hermanos.maxOf { it.orden }, p.orden)
    }

    @Test
    fun `dar de baja y recuperar`() = runTest {
        e.sesion.abrir()
        baja(plato.id)
        assertFalse(e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.activo)
        recuperar(plato.id)
        assertTrue(e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.activo)
        assertEquals(listOf(TipoEvento.PRODUCTO_BAJA, TipoEvento.PRODUCTO_RECUPERADO), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `familias: alta, nombre obligatorio y baja`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.DatosNoValidos> { familia(null, " ") }
        val f = familia(null, "Pizzas")
        bajaFamilia(f.id)
        assertFalse(e.gestionCarta.carta().familias.first { it.familia.id == f.id }.activa)
        assertEquals(listOf(TipoEvento.FAMILIA_CREADA, TipoEvento.FAMILIA_BAJA), e.auditoria.eventos.map { it.tipo })
    }
}
```

- [ ] **Paso 2: comprobar que falla**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.EdicionCartaCasosTest"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

`main/application/gestion/EdicionCarta.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.ResultadoBorrador
import es.laterraza.tpv.domain.carta.aProducto
import es.laterraza.tpv.domain.carta.erroresFamilia
import es.laterraza.tpv.domain.carta.resumen
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

// La carta la cambia solo el encargado (especificación, §2 y §3.4). Cada caso
// comprueba la sesión, guarda y audita en la misma transacción.

class GuardarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(b: BorradorPlato): Producto = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val antes = b.id?.let { id -> carta.platos.firstOrNull { it.producto.id == id }?.producto }
        val orden = antes?.orden
            ?: ((carta.platos.filter { it.producto.familiaId == b.familiaId }.maxOfOrNull { it.producto.orden } ?: 0) + 1)
        val r = b.aProducto(
            ids::nuevo, orden,
            carta.familias.map { it.familia.id }.toSet(),
            carta.puestos.map { it.id }.toSet(),
            carta.pases.map { it.id }.toSet(),
        )
        val p = when (r) {
            is ResultadoBorrador.Valido -> r.producto
            is ResultadoBorrador.NoValido -> throw ErrorCuenta.DatosNoValidos(r.errores)
        }
        gestion.guardarPlato(p)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", p.resumen())
        }
        val tipo = if (antes == null) TipoEvento.PRODUCTO_CREADO else TipoEvento.PRODUCTO_CAMBIADO
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, p.id, datos))
        p
    }
}

class DarDeBajaPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarPlato(tx, gestion, sesion, auditoria, reloj, ids, id, activo = false)
}

class RecuperarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarPlato(tx, gestion, sesion, auditoria, reloj, ids, id, activo = true)
}

private suspend fun activarPlato(
    tx: Transaccion, gestion: GestionCartaRepository, sesion: SesionEncargado,
    auditoria: AuditLog, reloj: Clock, ids: IdGenerator, id: String, activo: Boolean,
) = tx.ejecutar {
    exigirEncargado(sesion, "cambiar la carta")
    val plato = gestion.carta().platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el plato $id")
    if (plato.activo == activo) return@ejecutar
    gestion.activarPlato(id, activo)
    val tipo = if (activo) TipoEvento.PRODUCTO_RECUPERADO else TipoEvento.PRODUCTO_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, id,
            mapOf("antes" to "activo=${plato.activo}", "despues" to "activo=$activo", "nombre" to plato.producto.nombre)),
    )
}

class GuardarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String, orden: Int? = null): Familia = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        erroresFamilia(nombre).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.DatosNoValidos(it) }
        val familias = gestion.carta().familias.map { it.familia }
        val antes = id?.let { i -> familias.firstOrNull { it.id == i } }
        val f = Familia(
            id = antes?.id ?: ids.nuevo(),
            nombre = nombre.trim(),
            orden = orden ?: antes?.orden ?: ((familias.maxOfOrNull { it.orden } ?: 0) + 1),
        )
        gestion.guardarFamilia(f)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", f.resumen())
        }
        val tipo = if (antes == null) TipoEvento.FAMILIA_CREADA else TipoEvento.FAMILIA_CAMBIADA
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.FAMILIA, f.id, datos))
        f
    }
}

class DarDeBajaFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarFamilia(tx, gestion, sesion, auditoria, reloj, ids, id, activa = false)
}

class RecuperarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarFamilia(tx, gestion, sesion, auditoria, reloj, ids, id, activa = true)
}

private suspend fun activarFamilia(
    tx: Transaccion, gestion: GestionCartaRepository, sesion: SesionEncargado,
    auditoria: AuditLog, reloj: Clock, ids: IdGenerator, id: String, activa: Boolean,
) = tx.ejecutar {
    exigirEncargado(sesion, "cambiar la carta")
    val f = gestion.carta().familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
    if (f.activa == activa) return@ejecutar
    gestion.activarFamilia(id, activa)
    val tipo = if (activa) TipoEvento.FAMILIA_RECUPERADA else TipoEvento.FAMILIA_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.FAMILIA, id,
            mapOf("antes" to "activa=${f.activa}", "despues" to "activa=$activa", "nombre" to f.familia.nombre)),
    )
}
```

- [ ] **Paso 4: comprobar que pasa**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.*"`
Esperado: PASA.

- [ ] **Paso 5: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application/gestion/EdicionCarta.kt app/src/test/java/es/laterraza/tpv/application/gestion/EdicionCartaCasosTest.kt
git commit -m "Casos de uso para editar platos y familias, con auditoría del antes y el después

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 11: Gestión en la interfaz: PIN y carta

**Ficheros:**
- Crear: `main/ui/core/gestion/GestionViewModel.kt`, `main/ui/core/gestion/GestionPantalla.kt`, `main/ui/core/gestion/PinPantalla.kt`
- Crear: `main/ui/core/gestion/CartaGestionViewModel.kt`, `main/ui/core/gestion/CartaGestionPantalla.kt`
- Modificar: `main/ui/core/Navegacion.kt` (`Destino.Gestion`), `main/ui/core/sala/SalaPantalla.kt:66`, `main/ui/core/MainActivity.kt`, `main/ui/core/CasosCore.kt`
- Crear (pruebas): `test/ui/core/gestion/GestionViewModelTest.kt`, `test/ui/core/gestion/CartaGestionViewModelTest.kt`

**Interfaces:**
- Consume: Tareas 6, 9 y 10.
- Produce:
  - `class CasosGestion @Inject constructor(val almacen: AlmacenPin, val sesion: SesionEncargado, val crearPin: CrearPin, val comprobarPin: ComprobarPin, val cambiarPin: CambiarPin, val gestionCarta: GestionCartaRepository, val guardarPlato: GuardarPlato, val darDeBajaPlato: DarDeBajaPlato, val recuperarPlato: RecuperarPlato, val guardarFamilia: GuardarFamilia, val darDeBajaFamilia: DarDeBajaFamilia, val recuperarFamilia: RecuperarFamilia, val ventas: SaleRepository, val reloj: Clock)` (en `GestionViewModel.kt`; las Tareas 12 y 13 le añaden campos)
  - `enum class PasoPin { CARGANDO, CREAR, PEDIR, DENTRO }`
  - `class GestionViewModel(casos: CasosGestion) : VistaModeloBase()` con `paso: StateFlow<PasoPin>`, `crear(pin, repetido)`, `entrar(pin)`, `tocar()`, `comprobarSesion()`, `salir()`, `erroresPin: StateFlow<List<ErrorCampo>>`
  - `class CartaGestionViewModel(casos: CasosGestion) : VistaModeloBase()` con `estado: StateFlow<VistaCartaGestion>`, `elegirFamilia(id)`, `editar(platoId: String?)`, `cerrarFicha()`, `cambiarBorrador(b: BorradorPlato)`, `guardar()`, `darDeBaja(id)`, `recuperar(id)`, `guardarFamilia(id, nombre)`, `bajaFamilia(id)`, `recuperarFamilia(id)`
  - `data class VistaCartaGestion(val carta: CartaGestion? = null, val familiaId: String? = null, val borrador: BorradorPlato? = null, val errores: List<ErrorCampo> = emptyList())`
  - `Destino.Gestion`; `SalaPantalla(..., alGestion: () -> Unit)`

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/ui/core/gestion/GestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class GestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { GestionViewModel(casosGestion(e)) }

    @Test
    fun `la primera vez pide crear el PIN y luego entra`() = runTest {
        assertEquals(PasoPin.CREAR, vm.paso.value)
        vm.crear("1234", "1234")
        assertEquals(PasoPin.DENTRO, vm.paso.value)
    }

    @Test
    fun `con PIN lo pide y uno mal dice PIN incorrecto`() = runTest {
        e.almacenPin.pin = "1234"
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("0000")
        assertEquals("PIN incorrecto", vm.mensaje.value)
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("1234")
        assertEquals(PasoPin.DENTRO, vm.paso.value)
    }

    @Test
    fun `a los 5 minutos sin tocar vuelve a pedir el PIN, y al salir se cierra`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        e.reloj.ts += 5 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("1234")
        vm.salir()
        assertFalse(e.sesion.activa())
    }
}
```

con una función de prueba compartida en `test/ui/core/gestion/CasosDePrueba.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.*

fun casosGestion(e: Escenario) = CasosGestion(
    almacen = e.almacenPin,
    sesion = e.sesion,
    crearPin = CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids),
    comprobarPin = ComprobarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarPin = CambiarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids),
    gestionCarta = e.gestionCarta,
    guardarPlato = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    darDeBajaPlato = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarPlato = RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarFamilia = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    darDeBajaFamilia = DarDeBajaFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarFamilia = RecuperarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    ventas = e.ventas,
    reloj = e.reloj,
)
```

(las Tareas 12 y 13 añaden aquí los campos nuevos de `CasosGestion`; sustituir el import con comodín por los explícitos si el estilo del proyecto lo pide).

`test/ui/core/gestion/CartaGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CartaGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { CartaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `editar un precio`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "11") else f }))
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.producto
        assertEquals(Cents(1100), guardado.formatos.first().precio)
    }

    @Test
    fun `los errores salen junto a cada campo y la ficha sigue abierta`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = ""))
        vm.guardar()
        assertEquals(listOf("nombre"), vm.estado.value.errores.map { it.campo })
        assertEquals("", vm.estado.value.borrador!!.nombre)
    }
}
```

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.*"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: ViewModel**

`main/ui/core/gestion/GestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.gestion.*
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Todo lo que necesita Gestión. Hilt lo construye; las pruebas, a mano. */
class CasosGestion @Inject constructor(
    val almacen: AlmacenPin,
    val sesion: SesionEncargado,
    val crearPin: CrearPin,
    val comprobarPin: ComprobarPin,
    val cambiarPin: CambiarPin,
    val gestionCarta: GestionCartaRepository,
    val guardarPlato: GuardarPlato,
    val darDeBajaPlato: DarDeBajaPlato,
    val recuperarPlato: RecuperarPlato,
    val guardarFamilia: GuardarFamilia,
    val darDeBajaFamilia: DarDeBajaFamilia,
    val recuperarFamilia: RecuperarFamilia,
    val ventas: SaleRepository,
    val reloj: Clock,
)

enum class PasoPin { CARGANDO, CREAR, PEDIR, DENTRO }

/** La puerta de Gestión: crear o pedir el PIN, y vigilar la sesión de 5 minutos. */
class GestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _paso = MutableStateFlow(PasoPin.CARGANDO)
    val paso: StateFlow<PasoPin> = _paso

    private val _erroresPin = MutableStateFlow<List<ErrorCampo>>(emptyList())
    val erroresPin: StateFlow<List<ErrorCampo>> = _erroresPin

    init {
        viewModelScope.launch { _paso.value = pasoInicial() }
    }

    private suspend fun pasoInicial(): PasoPin = when {
        casos.sesion.activa() -> PasoPin.DENTRO
        casos.almacen.hayPin() -> PasoPin.PEDIR
        else -> PasoPin.CREAR
    }

    fun crear(pin: String, repetido: String) = lanzar {
        try {
            casos.crearPin(pin, repetido)
            _erroresPin.value = emptyList()
            _paso.value = PasoPin.DENTRO
        } catch (e: ErrorCuenta.DatosNoValidos) {
            _erroresPin.value = e.errores
        }
    }

    fun entrar(pin: String) = lanzar {
        casos.comprobarPin(pin)
        _paso.value = PasoPin.DENTRO
    }

    /** Cada toque en Gestión alarga la sesión. */
    fun tocar() = casos.sesion.tocar()

    /** La pantalla lo llama cada pocos segundos: si la sesión caducó, vuelve a pedir el PIN. */
    fun comprobarSesion() {
        if (_paso.value == PasoPin.DENTRO && !casos.sesion.activa()) _paso.value = PasoPin.PEDIR
    }

    fun salir() = casos.sesion.cerrar()
}
```

`main/ui/core/gestion/CartaGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaCartaGestion(
    val carta: CartaGestion? = null,
    val familiaId: String? = null,
    val borrador: BorradorPlato? = null,
    val errores: List<ErrorCampo> = emptyList(),
)

class CartaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCartaGestion())

    val estado: StateFlow<VistaCartaGestion> = combine(casos.gestionCarta.observar(), local) { carta, l ->
        l.copy(carta = carta, familiaId = l.familiaId ?: carta.familias.minByOrNull { it.familia.orden }?.familia?.id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCartaGestion())

    fun elegirFamilia(id: String) { local.value = local.value.copy(familiaId = id) }

    /** Con [platoId] nulo, un plato nuevo en la familia elegida, con los datos de la familia. */
    fun editar(platoId: String?) {
        val v = estado.value
        val carta = v.carta ?: return
        val b = if (platoId != null) {
            BorradorPlato.desde(carta.platos.first { it.producto.id == platoId }.producto)
        } else {
            val vecino = carta.platos.firstOrNull { it.producto.familiaId == v.familiaId }?.producto
            BorradorPlato(
                null, "", v.familiaId.orEmpty(),
                vecino?.puestoId ?: carta.puestos.firstOrNull()?.id.orEmpty(),
                vecino?.paseId ?: carta.pases.firstOrNull()?.id.orEmpty(),
                10, listOf(BorradorFormato(null, "Plato", "")), emptySet(),
            )
        }
        local.value = local.value.copy(borrador = b, errores = emptyList())
    }

    fun cerrarFicha() { local.value = local.value.copy(borrador = null, errores = emptyList()) }

    fun cambiarBorrador(b: BorradorPlato) { local.value = local.value.copy(borrador = b) }

    fun guardar() = lanzar {
        val b = local.value.borrador ?: return@lanzar
        try {
            casos.guardarPlato(b)
            cerrarFicha()
        } catch (e: ErrorCuenta.DatosNoValidos) {
            local.value = local.value.copy(errores = e.errores)
        }
    }

    fun darDeBaja(id: String) = lanzar { casos.darDeBajaPlato(id) }
    fun recuperar(id: String) = lanzar { casos.recuperarPlato(id) }
    fun guardarFamilia(id: String?, nombre: String) = lanzar { casos.guardarFamilia(id, nombre) }
    fun bajaFamilia(id: String) = lanzar { casos.darDeBajaFamilia(id) }
    fun recuperarFamilia(id: String) = lanzar { casos.recuperarFamilia(id) }
}
```

Si `lanzar` no admite `return@lanzar`, reescribir con `if`.

- [ ] **Paso 4: pantallas**

`main/ui/core/gestion/PinPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.ErrorCampo

@Composable
fun PinPantalla(crear: Boolean, errores: List<ErrorCampo>, alCrear: (String, String) -> Unit, alEntrar: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var repetido by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(if (crear) "Crea el PIN del encargado (de 4 a 6 cifras)" else "PIN del encargado", style = MaterialTheme.typography.titleLarge)
        CampoPin("PIN", pin, errores.firstOrNull { it.campo == "pin" }?.texto) { pin = it }
        if (crear) CampoPin("Repite el PIN", repetido, errores.firstOrNull { it.campo == "repetido" }?.texto) { repetido = it }
        Button(onClick = { if (crear) alCrear(pin, repetido) else alEntrar(pin); pin = ""; repetido = "" }) {
            Text(if (crear) "Crear PIN" else "Entrar")
        }
    }
}

@Composable
private fun CampoPin(etiqueta: String, valor: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> alCambiar(v.filter { it.isDigit() }.take(6)) },
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.width(280.dp),
    )
}
```

`main/ui/core/gestion/GestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import kotlinx.coroutines.delay

/** Las pestañas crecen con cada bloque: Calendario y Permisos (Tarea 12), Registro (Tarea 13). */
enum class Pestana(val titulo: String) { CARTA("Carta") }

@Composable
fun GestionPantalla(vm: GestionViewModel, carta: CartaGestionViewModel, alVolver: () -> Unit) {
    val paso by vm.paso.collectAsState()
    val errores by vm.erroresPin.collectAsState()
    var pestana by remember { mutableStateOf(Pestana.CARTA) }
    val avisos = remember { SnackbarHostState() }

    DisposableEffect(Unit) { onDispose { vm.salir() } }
    LaunchedEffect(paso) {
        while (paso == PasoPin.DENTRO) {
            delay(10_000)
            vm.comprobarSesion()
        }
    }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(carta, avisos)

    Scaffold(
        topBar = { BarraSuperior("Gestión", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(
            Modifier.padding(relleno).fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        vm.tocar()
                    }
                }
            },
        ) {
            when (paso) {
                PasoPin.CARGANDO -> Cargando()
                PasoPin.CREAR -> PinPantalla(crear = true, errores, vm::crear, vm::entrar)
                PasoPin.PEDIR -> PinPantalla(crear = false, errores, vm::crear, vm::entrar)
                PasoPin.DENTRO -> Column {
                    TabRow(selectedTabIndex = pestana.ordinal) {
                        Pestana.entries.forEach { p -> Tab(p == pestana, onClick = { pestana = p }, text = { Text(p.titulo) }) }
                    }
                    when (pestana) {
                        Pestana.CARTA -> CartaGestionPantalla(carta)
                    }
                }
            }
        }
    }
}
```

(Si `MostrarMensaje` o `Cargando` tienen otra firma, adaptar; ver `ui/core/Comun.kt`.)

`main/ui/core/gestion/CartaGestionPantalla.kt` (familias a la izquierda, platos a la derecha, ficha en un diálogo):

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.CargaCarta
import es.laterraza.tpv.domain.carta.ErrorCampo

@Composable
fun CartaGestionPantalla(vm: CartaGestionViewModel) {
    val v by vm.estado.collectAsState()
    val carta = v.carta ?: return
    var familiaEditada by remember { mutableStateOf<Pair<String?, String>?>(null) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(260.dp).fillMaxHeight().padding(8.dp)) {
            TextButton(onClick = { familiaEditada = null to "" }) { Text("Nueva familia") }
            LazyColumn {
                items(carta.familias.sortedBy { it.familia.orden }, key = { it.familia.id }) { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.elegirFamilia(f.familia.id) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            f.familia.nombre,
                            color = if (f.activa) Color.Unspecified else MaterialTheme.colorScheme.outline,
                            fontWeight = if (f.familia.id == v.familiaId) androidx.compose.ui.text.font.FontWeight.Bold else null,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { familiaEditada = f.familia.id to f.familia.nombre }) { Text("Nombre") }
                        if (f.activa) TextButton(onClick = { vm.bajaFamilia(f.familia.id) }) { Text("Baja") }
                        else TextButton(onClick = { vm.recuperarFamilia(f.familia.id) }) { Text("Recuperar") }
                    }
                }
            }
        }
        VerticalDivider()
        Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            TextButton(onClick = { vm.editar(null) }, enabled = v.familiaId != null) { Text("Nuevo plato") }
            LazyColumn {
                items(
                    carta.platos.filter { it.producto.familiaId == v.familiaId }.sortedBy { it.producto.orden },
                    key = { it.producto.id },
                ) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.editar(p.producto.id) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            p.producto.nombre,
                            color = if (p.activo) Color.Unspecified else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.weight(1f),
                        )
                        if (p.activo) TextButton(onClick = { vm.darDeBaja(p.producto.id) }) { Text("Dar de baja") }
                        else TextButton(onClick = { vm.recuperar(p.producto.id) }) { Text("Recuperar") }
                    }
                }
            }
        }
    }

    v.borrador?.let { b -> FichaPlato(b, v.errores, carta, vm) }
    familiaEditada?.let { (id, nombre) ->
        var texto by remember(id) { mutableStateOf(nombre) }
        AlertDialog(
            onDismissRequest = { familiaEditada = null },
            title = { Text(if (id == null) "Nueva familia" else "Nombre de la familia") },
            text = { OutlinedTextField(texto, { texto = it }, label = { Text("Nombre") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.guardarFamilia(id, texto); familiaEditada = null }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { familiaEditada = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FichaPlato(b: BorradorPlato, errores: List<ErrorCampo>, carta: es.laterraza.tpv.application.CartaGestion, vm: CartaGestionViewModel) {
    fun error(campo: String) = errores.firstOrNull { it.campo == campo }?.texto
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (b.id == null) "Nuevo plato" else b.nombre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Nombre", b.nombre, error("nombre")) { vm.cambiarBorrador(b.copy(nombre = it)) }
                Elegir("Familia", carta.familias.map { it.familia.id to it.familia.nombre }, b.familiaId, error("familia")) { vm.cambiarBorrador(b.copy(familiaId = it)) }
                Elegir("Puesto", carta.puestos.map { it.id to it.nombre }, b.puestoId, error("puesto")) { vm.cambiarBorrador(b.copy(puestoId = it)) }
                Elegir("Pase", carta.pases.map { it.id to it.nombre }, b.paseId, error("pase")) { vm.cambiarBorrador(b.copy(paseId = it)) }
                Elegir("IVA", CargaCarta.IVA_ADMITIDOS.map { it.toString() to "$it %" }, b.iva.toString(), error("iva")) { vm.cambiarBorrador(b.copy(iva = it.toInt())) }
                Text("Formatos", style = MaterialTheme.typography.titleSmall)
                error("formatos")?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                b.formatos.forEachIndexed { i, f ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        fun cambiar(nuevo: BorradorFormato) = vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { it[i] = nuevo }))
                        Campo("Nombre", f.nombre, error("formato.$i.nombre"), Modifier.weight(1f)) { cambiar(f.copy(nombre = it)) }
                        Campo("Precio (€)", f.precio, error("formato.$i.precio"), Modifier.weight(1f)) { cambiar(f.copy(precio = it)) }
                        Campo("Coste (€)", f.coste, error("formato.$i.coste"), Modifier.weight(1f)) { cambiar(f.copy(coste = it)) }
                        TextButton(onClick = { if (i > 0) vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) })) }) { Text("↑") }
                        TextButton(onClick = { vm.cambiarBorrador(b.copy(formatos = b.formatos.filterIndexed { j, _ -> j != i })) }) { Text("Quitar") }
                    }
                }
                TextButton(onClick = { vm.cambiarBorrador(b.copy(formatos = b.formatos + BorradorFormato(null, "", ""))) }) { Text("Añadir formato") }
                Text("Alérgenos", style = MaterialTheme.typography.titleSmall)
                Alergeno.TODOS.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(a in b.alergenos, { si -> vm.cambiarBorrador(b.copy(alergenos = if (si) b.alergenos + a else b.alergenos - a)) })
                        Text(a.nombreLegal)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
    )
}

@Composable
private fun Campo(etiqueta: String, valor: String, error: String?, modifier: Modifier = Modifier, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        valor, alCambiar, label = { Text(etiqueta) }, singleLine = true, isError = error != null,
        supportingText = error?.let { { Text(it) } }, modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Elegir(etiqueta: String, opciones: List<Pair<String, String>>, elegido: String, error: String?, alElegir: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(abierto, { abierto = it }) {
        OutlinedTextField(
            opciones.firstOrNull { it.first == elegido }?.second ?: elegido, {}, readOnly = true,
            label = { Text(etiqueta) }, isError = error != null, supportingText = error?.let { { Text(it) } },
            modifier = Modifier.menuAnchor(),
        )
        ExposedDropdownMenu(abierto, { abierto = false }) {
            opciones.forEach { (id, nombre) -> DropdownMenuItem(text = { Text(nombre) }, onClick = { alElegir(id); abierto = false }) }
        }
    }
}
```

`Alergeno.nombreLegal`: usar la propiedad con el nombre legal que ya tenga `Alergeno` (la usa `IconoAlergenos`); si se llama distinto, usar ese nombre.

- [ ] **Paso 5: navegación y botón en Sala**

`Navegacion.kt`: `data object Gestion : Destino` dentro de `sealed interface Destino`.

`SalaPantalla.kt`: parámetro nuevo `alGestion: () -> Unit` y, en la línea 66:

```kotlin
        topBar = { BarraSuperior("Sala", acciones = { TextButton(onClick = alGestion) { Text("Gestión") } }) },
```

`CasosCore`: añadir `val gestion: CasosGestion`. `MainActivity.Core`:

```kotlin
    val gestion = remember { vistaModelo { GestionViewModel(casos.gestion) } }
    val cartaGestion = remember { vistaModelo { CartaGestionViewModel(casos.gestion) } }
    …
        Destino.Sala -> SalaPantalla(sala, casos.reloj, alAbrirCuenta = { … }, alGestion = { nav.ir(Destino.Gestion) })
        Destino.Gestion -> GestionPantalla(gestion, cartaGestion, alVolver = { nav.volver() })
```

Como `GestionViewModel` lee el paso inicial en `init` y vive mientras viva la actividad, al entrar otra vez en Gestión hay que recalcularlo: añadir `fun reabrir() { viewModelScope.launch { _paso.value = pasoInicial() } }` y llamarlo con `LaunchedEffect(Unit) { vm.reabrir() }` al principio de `GestionPantalla`.

- [ ] **Paso 6: comprobar que pasa todo y compila**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo.

- [ ] **Paso 7: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui app/src/test/java/es/laterraza/tpv/ui
git commit -m "Gestión: PIN del encargado y edición de la carta

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Bloque 4 de la especificación: calendario, no disponibles y permisos

### Tarea 12: casos y pantallas del calendario y de los permisos

**Ficheros:**
- Crear: `main/application/gestion/Calendario.kt`
- Crear: `main/ui/core/gestion/CalendarioViewModel.kt`, `main/ui/core/gestion/CalendarioPantalla.kt`, `main/ui/core/gestion/PermisosPantalla.kt`
- Modificar: `main/ui/core/gestion/GestionViewModel.kt` (`CasosGestion` y permisos), `GestionPantalla.kt` (pestañas), `main/ui/core/MainActivity.kt`
- Modificar (pruebas): `test/ui/core/gestion/CasosDePrueba.kt`
- Crear (pruebas): `test/application/gestion/CalendarioCasosTest.kt`, `test/ui/core/gestion/CalendarioViewModelTest.kt`

**Interfaces:**
- Consume: `CalendarioRepository`, `AjustesRepository`, `erroresFranja`, `Calendario.choques`.
- Produce:
  - `class GuardarFranja @Inject constructor(tx, calendario: CalendarioRepository, sesion, auditoria, reloj, ids)`: `invoke(f: Franja): Franja` (sin id → nueva, con `orden` al final)
  - `class CambiarNoDisponibles @Inject constructor(tx, calendario, sesion, auditoria, reloj, ids)`: `invoke(franjaId: String, nuevos: Set<String>)`
  - `class CambiarPermisoAgotado @Inject constructor(tx, ajustes: AjustesRepository, sesion, auditoria, reloj, ids)`: `invoke(permitido: Boolean)`
  - `CasosGestion` gana `calendario: CalendarioRepository`, `ajustes: AjustesRepository`, `guardarFranja`, `cambiarNoDisponibles`, `cambiarPermisoAgotado`.
  - `GestionViewModel` gana `camarerosMarcanAgotado: StateFlow<Boolean>`, `cambiarPermiso(permitido)`, `cambiarPin(actual, nuevo, repetido)`.
  - `class CalendarioViewModel(casos: CasosGestion)` con `estado: StateFlow<VistaCalendario>`, `elegir(franjaId)`, `nueva()`, `cambiarFicha(f: Franja)`, `guardarFicha()`, `cerrarFicha()`, `cambiarNoDisponible(productoId, noDisponible)`, `cambiarFamilia(familiaId, noDisponible)`, `copiarDe(origenId)`
  - `data class VistaCalendario(val calendario: Calendario? = null, val carta: CartaGestion? = null, val elegida: String? = null, val ficha: Franja? = null, val errores: List<ErrorCampo> = emptyList())`
  - `Pestana` gana `CALENDARIO("Calendario")` y `PERMISOS("Permisos")`.

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/application/gestion/CalendarioCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.SATURDAY
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class CalendarioCasosTest {

    private val e = Escenario()
    private val guardar = GuardarFranja(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids)
    private val noDisponibles = CambiarNoDisponibles(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids)
    private val permiso = CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
    private val finde = Franja("f-fs", "Cenas fin de semana", setOf(FRIDAY, SATURDAY), 20 * 60 + 30, 0, conCocina = true, orden = 1)

    @Before
    fun partida() {
        e.calendario.flujo.value = Calendario(listOf(finde, Franja.FUERA_DE_SERVICIO))
    }

    @Test
    fun `sin sesión no se cambia el calendario`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(finde.copy(nombre = "x")) }
        esperaError<ErrorCuenta.SinPermiso> { permiso(false) }
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `dos franjas que se pisan no se guardan y se dice dónde`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.FranjasSePisan> {
            guardar(Franja("", "Cenas viernes", setOf(FRIDAY), 20 * 60 + 30, 0, conCocina = true))
        }
        assertEquals(listOf("Cenas viernes choca con Cenas fin de semana el viernes de 20:30 a 0:00"), err.choques)
        assertEquals(2, e.calendario.flujo.value.franjas.size)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `una franja nueva va al final y se audita`() = runTest {
        e.sesion.abrir()
        val f = guardar(Franja("", "Comidas", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60 + 30, conCocina = true))
        assertEquals(2, f.orden)
        assertEquals(TipoEvento.FRANJA_GUARDADA, e.auditoria.eventos.single().tipo)
    }

    @Test
    fun `los no disponibles se fijan de una vez con el antes y el después`() = runTest {
        e.sesion.abrir()
        noDisponibles(finde.id, setOf("a", "b"))
        noDisponibles(finde.id, setOf("b", "c"))
        assertEquals(setOf("b", "c"), e.calendario.calendario().franja(finde.id)!!.noDisponibles)
        val ultimo = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NO_DISPONIBLES_CAMBIADOS, ultimo.tipo)
        assertEquals("a,b", ultimo.datos["antes"])
        assertEquals("b,c", ultimo.datos["despues"])
    }

    @Test
    fun `el permiso de los camareros`() = runTest {
        e.sesion.abrir()
        permiso(false)
        assertEquals("0", e.ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO))
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, e.auditoria.eventos.single().tipo)
    }
}
```

`test/ui/core/gestion/CalendarioViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TODO_EL_DIA
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CalendarioViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { CalendarioViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `un interruptor por plato y uno por familia`() = runTest {
        vm.elegir(TODO_EL_DIA.id)
        vm.cambiarNoDisponible(Ejemplos.SECRETO.id, true)
        assertEquals(setOf(Ejemplos.SECRETO.id), e.calendario.calendario().franja(TODO_EL_DIA.id)!!.noDisponibles)
        vm.cambiarFamilia(Ejemplos.SECRETO.familiaId, false)
        assertTrue(e.calendario.calendario().franja(TODO_EL_DIA.id)!!.noDisponibles.isEmpty())
    }

    @Test
    fun `copiar de otra franja`() = runTest {
        vm.elegir(TODO_EL_DIA.id)
        vm.cambiarNoDisponible(Ejemplos.SECRETO.id, true)
        vm.elegir("franja-fuera")
        vm.copiarDe(TODO_EL_DIA.id)
        assertEquals(setOf(Ejemplos.SECRETO.id), e.calendario.calendario().franja("franja-fuera")!!.noDisponibles)
    }

    @Test
    fun `una franja que choca enseña el aviso y no cierra la ficha`() = runTest {
        vm.nueva()
        vm.cambiarFicha(vm.estado.value.ficha!!.copy(nombre = "Desayunos", inicioMin = 8 * 60, finMin = 11 * 60))
        vm.guardarFicha()
        assertTrue(vm.mensaje.value!!.startsWith("Desayunos choca con Todo el día"))
        assertTrue(vm.estado.value.ficha != null)
    }
}
```

En `CasosDePrueba.kt`, añadir a `casosGestion(e)`:

```kotlin
    calendario = e.calendario,
    ajustes = e.ajustes,
    guardarFranja = GuardarFranja(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarNoDisponibles = CambiarNoDisponibles(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarPermisoAgotado = CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
```

Y en `GestionViewModelTest`:

```kotlin
    @Test
    fun `permisos y cambiar PIN`() = runTest {
        vm.crear("1234", "1234")
        assertTrue(vm.camarerosMarcanAgotado.value)
        vm.cambiarPermiso(false)
        assertFalse(vm.camarerosMarcanAgotado.value)
        vm.cambiarPin("1234", "5678", "5678")
        assertEquals("5678", e.almacenPin.pin)
    }
```

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.CalendarioCasosTest" --tests "es.laterraza.tpv.ui.core.gestion.*"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: casos de uso**

`main/application/gestion/Calendario.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.erroresFranja
import es.laterraza.tpv.domain.carta.horaMinuto
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

private fun Franja.resumen(): String =
    "nombre=$nombre; dias=${mascara()}; de ${horaMinuto(inicioMin)} a ${horaMinuto(finMin)}; cocina=$conCocina"

/** Guarda los datos de una franja (no sus no disponibles). Sin [Franja.id], es nueva. */
class GuardarFranja @Inject constructor(
    private val tx: Transaccion,
    private val calendario: CalendarioRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(f: Franja): Franja = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el calendario")
        val cal = calendario.calendario()
        val antes = f.id.takeIf { it.isNotEmpty() }?.let { cal.franja(it) }
        val nueva = if (antes != null) {
            // Fuera de servicio solo cambia de nombre: siempre sin días ni cocina.
            if (antes.fueraDeServicio) antes.copy(nombre = f.nombre.trim()) else f.copy(nombre = f.nombre.trim(), fueraDeServicio = false)
        } else {
            f.copy(id = ids.nuevo(), nombre = f.nombre.trim(), fueraDeServicio = false, noDisponibles = emptySet(), orden = (cal.normales.maxOfOrNull { it.orden } ?: 0) + 1)
        }
        erroresFranja(nueva).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.DatosNoValidos(it) }
        cal.choques(nueva).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.FranjasSePisan(it) }
        calendario.guardarFranja(nueva)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", nueva.resumen())
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.FRANJA_GUARDADA, TipoEntidad.FRANJA, nueva.id, datos))
        nueva
    }
}

/** Fija la lista de no disponibles de una franja de una vez: un interruptor, una familia o «Copiar de…». */
class CambiarNoDisponibles @Inject constructor(
    private val tx: Transaccion,
    private val calendario: CalendarioRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(franjaId: String, nuevos: Set<String>): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el calendario")
        val antes = calendario.calendario().franja(franjaId)?.noDisponibles ?: throw ErrorCuenta.NoEncontrado("la franja $franjaId")
        if (antes == nuevos) return@ejecutar
        (nuevos - antes).forEach { calendario.cambiarNoDisponible(franjaId, it, true) }
        (antes - nuevos).forEach { calendario.cambiarNoDisponible(franjaId, it, false) }
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NO_DISPONIBLES_CAMBIADOS, TipoEntidad.FRANJA, franjaId,
                mapOf("antes" to antes.sorted().joinToString(","), "despues" to nuevos.sorted().joinToString(","))),
        )
    }
}

/** «Los camareros pueden marcar agotado». */
class CambiarPermisoAgotado @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(permitido: Boolean): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los permisos")
        val antes = ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO)
        val despues = if (permitido) "1" else "0"
        if (antes == despues) return@ejecutar
        ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, despues)
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.CAMAREROS_MARCAN_AGOTADO,
                mapOf("antes" to antes.orEmpty(), "despues" to despues)),
        )
    }
}
```

- [ ] **Paso 4: ViewModel y pantallas**

`GestionViewModel` gana:

```kotlin
    val camarerosMarcanAgotado: StateFlow<Boolean> = casos.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO)
        .map { it == "1" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun cambiarPermiso(permitido: Boolean) = lanzar { casos.cambiarPermisoAgotado(permitido) }

    fun cambiarPin(actual: String, nuevo: String, repetido: String) = lanzar {
        try {
            casos.cambiarPin(actual, nuevo, repetido)
            _erroresPin.value = emptyList()
        } catch (e: ErrorCuenta.DatosNoValidos) {
            _erroresPin.value = e.errores
        }
    }
```

`main/ui/core/gestion/CalendarioViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaCalendario(
    val calendario: Calendario? = null,
    val carta: CartaGestion? = null,
    val elegida: String? = null,
    val ficha: Franja? = null,
    val errores: List<ErrorCampo> = emptyList(),
) {
    val franja: Franja? get() = elegida?.let { calendario?.franja(it) }
}

class CalendarioViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCalendario())

    val estado: StateFlow<VistaCalendario> =
        combine(casos.calendario.observar(), casos.gestionCarta.observar(), local) { cal, carta, l ->
            l.copy(calendario = cal, carta = carta, elegida = l.elegida ?: cal.normales.firstOrNull()?.id)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCalendario())

    fun elegir(franjaId: String) { local.value = local.value.copy(elegida = franjaId) }

    fun editar(franjaId: String) {
        local.value = local.value.copy(elegida = franjaId, ficha = estado.value.calendario?.franja(franjaId), errores = emptyList())
    }

    fun nueva() {
        local.value = local.value.copy(
            ficha = Franja("", "", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60, conCocina = true),
            errores = emptyList(),
        )
    }

    fun cambiarFicha(f: Franja) { local.value = local.value.copy(ficha = f) }

    fun cerrarFicha() { local.value = local.value.copy(ficha = null, errores = emptyList()) }

    fun guardarFicha() = lanzar {
        val f = local.value.ficha ?: return@lanzar
        try {
            val guardada = casos.guardarFranja(f)
            local.value = local.value.copy(ficha = null, errores = emptyList(), elegida = guardada.id)
        } catch (e: ErrorCuenta.DatosNoValidos) {
            local.value = local.value.copy(errores = e.errores)
        }
    }

    private fun fijar(nuevos: (Set<String>) -> Set<String>) = lanzar {
        val f = estado.value.franja ?: return@lanzar
        casos.cambiarNoDisponibles(f.id, nuevos(f.noDisponibles))
    }

    fun cambiarNoDisponible(productoId: String, noDisponible: Boolean) =
        fijar { if (noDisponible) it + productoId else it - productoId }

    fun cambiarFamilia(familiaId: String, noDisponible: Boolean) {
        val platos = estado.value.carta?.platos.orEmpty().filter { it.producto.familiaId == familiaId }.map { it.producto.id }.toSet()
        fijar { if (noDisponible) it + platos else it - platos }
    }

    fun copiarDe(origenId: String) {
        val origen = estado.value.calendario?.franja(origenId)?.noDisponibles ?: return
        fijar { origen }
    }
}
```

`FranjasSePisan` llega a `mensaje` por `lanzar` (es un `ErrorCuenta`): la ficha queda abierta.

`main/ui/core/gestion/CalendarioPantalla.kt`: a la izquierda, la semana en siete columnas (lunes a domingo) con un bloque por franja normal en cada día que cubre (nombre y «H:mm–H:mm»), un botón «Nueva franja» y, debajo, «Fuera de servicio»; al tocar un bloque, `vm.elegir(id)`, y con «Editar», `vm.editar(id)`. A la derecha, «No disponibles en esta franja» para la franja elegida: un desplegable «Copiar de…» con las demás franjas y, por familia, una fila con su nombre y un `Switch` de familia (encendido si todos sus platos están disponibles) seguida de un `Switch` por plato activo (encendido = disponible). La ficha de franja es un `AlertDialog` con nombre, siete `FilterChip` (L, M, X, J, V, S, D), inicio y fin como texto «H:mm» y un `Switch` «Con cocina»; para Fuera de servicio solo el nombre.

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.horaMinuto
import java.time.DayOfWeek

private val LETRAS = listOf("L", "M", "X", "J", "V", "S", "D")
private val DIAS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

@Composable
fun CalendarioPantalla(vm: CalendarioViewModel) {
    val v by vm.estado.collectAsState()
    val cal = v.calendario ?: return
    val carta = v.carta ?: return

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.2f).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::nueva) { Text("Nueva franja") }
                v.franja?.let { f -> TextButton(onClick = { vm.editar(f.id) }) { Text("Editar ${f.nombre}") } }
            }
            Row(Modifier.weight(1f)) {
                DayOfWeek.entries.forEachIndexed { i, dia ->
                    Column(Modifier.weight(1f).padding(2.dp)) {
                        Text(DIAS[i], style = MaterialTheme.typography.labelMedium)
                        cal.normales.filter { dia in it.dias }.forEach { f ->
                            BloqueFranja(f, elegida = f.id == v.elegida) { vm.elegir(f.id) }
                        }
                    }
                }
            }
            BloqueFranja(cal.fueraDeServicio, elegida = cal.fueraDeServicio.id == v.elegida) { vm.elegir(cal.fueraDeServicio.id) }
        }
        VerticalDivider()
        Column(Modifier.weight(1f).padding(8.dp)) {
            val f = v.franja ?: return@Column
            Text("No disponibles en esta franja", style = MaterialTheme.typography.titleMedium)
            CopiarDe(cal.franjas.filter { it.id != f.id }) { vm.copiarDe(it) }
            LazyColumn {
                carta.familias.filter { it.activa }.sortedBy { it.familia.orden }.forEach { fam ->
                    val platos = carta.platos.filter { it.activo && it.producto.familiaId == fam.familia.id }.sortedBy { it.producto.orden }
                    item(key = "f-" + fam.familia.id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fam.familia.nombre, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Switch(platos.none { it.producto.id in f.noDisponibles }, { si -> vm.cambiarFamilia(fam.familia.id, !si) })
                        }
                    }
                    items(platos, key = { "p-" + it.producto.id }) { p ->
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.producto.nombre, modifier = Modifier.weight(1f))
                            Switch(p.producto.id !in f.noDisponibles, { si -> vm.cambiarNoDisponible(p.producto.id, !si) })
                        }
                    }
                }
            }
        }
    }

    v.ficha?.let { FichaFranja(it, v.errores.associate { e -> e.campo to e.texto }, vm) }
}

@Composable
private fun BloqueFranja(f: Franja, elegida: Boolean, alTocar: () -> Unit) {
    Surface(
        color = if (elegida) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable(onClick = alTocar),
    ) {
        Column(Modifier.padding(4.dp)) {
            Text(f.nombre, style = MaterialTheme.typography.labelLarge)
            if (!f.fueraDeServicio) Text("${horaMinuto(f.inicioMin)}–${horaMinuto(f.finMin)}", style = MaterialTheme.typography.labelSmall)
            if (!f.conCocina) Text("sin cocina", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CopiarDe(otras: List<Franja>, alCopiar: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { abierto = true }) { Text("Copiar de…") }
        DropdownMenu(abierto, { abierto = false }) {
            otras.forEach { o -> DropdownMenuItem(text = { Text(o.nombre) }, onClick = { abierto = false; alCopiar(o.id) }) }
        }
    }
}

/** «H:mm» o «HH:mm» a minutos; nulo si no se entiende. */
internal fun minutosDe(texto: String): Int? {
    val partes = texto.trim().split(":")
    if (partes.size != 2) return null
    val h = partes[0].toIntOrNull() ?: return null
    val m = partes[1].toIntOrNull() ?: return null
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FichaFranja(f: Franja, errores: Map<String, String>, vm: CalendarioViewModel) {
    var inicio by remember(f.id) { mutableStateOf(horaMinuto(f.inicioMin)) }
    var fin by remember(f.id) { mutableStateOf(horaMinuto(f.finMin)) }
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (f.id.isEmpty()) "Nueva franja" else f.nombre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(f.nombre, { vm.cambiarFicha(f.copy(nombre = it)) }, label = { Text("Nombre") },
                    isError = "nombre" in errores, supportingText = errores["nombre"]?.let { { Text(it) } }, singleLine = true)
                if (!f.fueraDeServicio) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEachIndexed { i, d ->
                            FilterChip(d in f.dias, { vm.cambiarFicha(f.copy(dias = if (d in f.dias) f.dias - d else f.dias + d)) }, label = { Text(LETRAS[i]) })
                        }
                    }
                    errores["dias"]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(inicio, { inicio = it; minutosDe(it)?.let { m -> vm.cambiarFicha(f.copy(inicioMin = m)) } },
                            label = { Text("Desde") }, singleLine = true, modifier = Modifier.width(120.dp), isError = minutosDe(inicio) == null)
                        OutlinedTextField(fin, { fin = it; minutosDe(it)?.let { m -> vm.cambiarFicha(f.copy(finMin = m)) } },
                            label = { Text("Hasta") }, singleLine = true, modifier = Modifier.width(120.dp), isError = minutosDe(fin) == null)
                    }
                    errores["horas"]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(f.conCocina, { vm.cambiarFicha(f.copy(conCocina = it)) })
                        Text("Con cocina")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::guardarFicha) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
    )
}
```

`main/ui/core/gestion/PermisosPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun PermisosPantalla(vm: GestionViewModel) {
    val permitido by vm.camarerosMarcanAgotado.collectAsState()
    val errores by vm.erroresPin.collectAsState()
    var cambiando by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Los camareros pueden marcar agotado", modifier = Modifier.weight(1f))
            Switch(permitido, vm::cambiarPermiso)
        }
        Button(onClick = { cambiando = true }) { Text("Cambiar PIN") }
    }
    if (cambiando) {
        var actual by remember { mutableStateOf("") }
        var nuevo by remember { mutableStateOf("") }
        var repetido by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cambiando = false },
            title = { Text("Cambiar PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("PIN actual", actual) { s: String -> actual = s },
                        Triple("PIN nuevo", nuevo) { s: String -> nuevo = s },
                        Triple("Repite el PIN nuevo", repetido) { s: String -> repetido = s },
                    ).forEachIndexed { i, (etiqueta, valor, alCambiar) ->
                        val error = errores.firstOrNull { it.campo == listOf("actual", "pin", "repetido")[i] }?.texto
                        OutlinedTextField(
                            valor, { v -> alCambiar(v.filter { it.isDigit() }.take(6)) }, label = { Text(etiqueta) },
                            singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.cambiarPin(actual, nuevo, repetido); cambiando = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { cambiando = false }) { Text("Cancelar") } },
        )
    }
}
```

`GestionPantalla`: `Pestana` pasa a `CARTA("Carta"), CALENDARIO("Calendario"), PERMISOS("Permisos")`; el `when` gana `Pestana.CALENDARIO -> CalendarioPantalla(calendario)` y `Pestana.PERMISOS -> PermisosPantalla(vm)`, y la función recibe `calendario: CalendarioViewModel` (con su `MostrarMensaje`). `MainActivity` crea `CalendarioViewModel(casos.gestion)` y se lo pasa.

- [ ] **Paso 5: comprobar que pasa todo y compila**

Ejecutar: `./gradlew :app:testDebugUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo.

- [ ] **Paso 6: commit**

```bash
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Gestión: calendario de franjas, no disponibles y permisos

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Bloque 5 de la especificación: registro

### Tarea 13: registro, aviso de reloj y olvido del PIN

**Ficheros:**
- Crear: `main/ui/core/gestion/RegistroViewModel.kt`, `main/ui/core/gestion/RegistroPantalla.kt`
- Modificar: `main/ui/core/gestion/GestionViewModel.kt` (`CasosGestion.auditoria`, aviso de reloj), `GestionPantalla.kt`, `main/ui/core/MainActivity.kt`
- Modificar: `docs/runbook.md`
- Modificar (pruebas): `test/ui/core/gestion/CasosDePrueba.kt`, `GestionViewModelTest.kt`
- Crear (pruebas): `test/ui/core/gestion/RegistroViewModelTest.kt`

**Interfaces:**
- Consume: `AuditLog.recientes`, `SaleRepository.ultimaVentaTs`.
- Produce:
  - `CasosGestion` gana `auditoria: AuditLog` y `zona: ZoneId`.
  - `GestionViewModel.avisoReloj: StateFlow<String?>` y `revisarReloj()`.
  - `class RegistroViewModel(casos: CasosGestion)` con `lineas: StateFlow<List<LineaRegistro>>` y `recargar()`.
  - `data class LineaRegistro(val cuando: String, val quien: String, val que: String, val sobre: String?, val antes: String?, val despues: String?)`
  - `fun queEs(tipo: String): String` (texto legible de cada tipo de evento)
  - `Pestana.REGISTRO("Registro")`

- [ ] **Paso 1: escribir las pruebas que fallan**

`test/ui/core/gestion/RegistroViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RegistroViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()

    @Test
    fun `del más reciente al más antiguo, con quién, qué, antes y después`() = runTest {
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.reloj.ts += 60_000
        e.sesion.abrir()
        CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(false)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Permiso cambiado", "Agotado"), l.map { it.que })
        assertEquals("Encargado", l[0].quien)
        assertEquals("1", l[0].antes)
        assertEquals("0", l[0].despues)
        assertEquals("Camarero", l[1].quien)
    }
}
```

(con `import es.laterraza.tpv.application.gestion.CambiarPermisoAgotado`).

En `GestionViewModelTest`:

```kotlin
    @Test
    fun `avisa si la hora es anterior a la última venta`() = runTest {
        e.ventas.registrar(/* una venta de Ejemplos con ts = e.reloj.ts + 3_600_000 */)
        vm.revisarReloj()
        assertTrue(vm.avisoReloj.value!!.startsWith("La hora de la tablet es anterior a la última venta"))
    }
```

(construir la venta como lo hagan las pruebas de cobro existentes; si es más simple, que `FakeVentas` tenga un `var ultima: Long?` que `ultimaVentaTs` devuelva cuando no sea nulo).

- [ ] **Paso 2: comprobar que fallan**

Ejecutar: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.*"`
Esperado: FALLA al compilar.

- [ ] **Paso 3: escribir el código**

En `GestionViewModel.kt`, `CasosGestion` gana `val auditoria: AuditLog` y `val zona: ZoneId`, y el ViewModel:

```kotlin
    private val _avisoReloj = MutableStateFlow<String?>(null)
    val avisoReloj: StateFlow<String?> = _avisoReloj

    /** Si la hora de la tablet va por detrás de la última venta, algo pasa con el reloj (especificación, §5). */
    fun revisarReloj() = lanzar {
        val ultima = casos.ventas.ultimaVentaTs()
        _avisoReloj.value = if (ultima != null && casos.reloj.ahora() < ultima) {
            val cuando = Instant.ofEpochMilli(ultima).atZone(casos.zona).format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))
            "La hora de la tablet es anterior a la última venta ($cuando). Revisa la fecha y la hora."
        } else null
    }
```

y `reabrir()` llama también a `revisarReloj()`.

`main/ui/core/gestion/RegistroViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LineaRegistro(val cuando: String, val quien: String, val que: String, val sobre: String?, val antes: String?, val despues: String?)

fun queEs(tipo: String): String = when (tipo) {
    TipoEvento.PRODUCTO_CREADO -> "Plato nuevo"
    TipoEvento.PRODUCTO_CAMBIADO -> "Plato cambiado"
    TipoEvento.PRODUCTO_BAJA -> "Plato dado de baja"
    TipoEvento.PRODUCTO_RECUPERADO -> "Plato recuperado"
    TipoEvento.FAMILIA_CREADA -> "Familia nueva"
    TipoEvento.FAMILIA_CAMBIADA -> "Familia cambiada"
    TipoEvento.FAMILIA_BAJA -> "Familia dada de baja"
    TipoEvento.FAMILIA_RECUPERADA -> "Familia recuperada"
    TipoEvento.FRANJA_GUARDADA -> "Franja guardada"
    TipoEvento.NO_DISPONIBLES_CAMBIADOS -> "No disponibles cambiados"
    TipoEvento.AGOTADO_MARCADO -> "Agotado"
    TipoEvento.AGOTADO_QUITADO -> "Ya hay otra vez"
    TipoEvento.AJUSTE_CAMBIADO -> "Permiso cambiado"
    TipoEvento.PIN_CREADO -> "PIN creado"
    TipoEvento.PIN_CAMBIADO -> "PIN cambiado"
    TipoEvento.PIN_FALLIDO -> "PIN incorrecto"
    TipoEvento.PIN_BORRADO -> "PIN borrado por adb"
    else -> tipo
}

/** El registro de Gestión: los últimos 200 eventos, del más reciente al más antiguo. */
class RegistroViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _lineas = MutableStateFlow<List<LineaRegistro>>(emptyList())
    val lineas: StateFlow<List<LineaRegistro>> = _lineas

    private val formato = DateTimeFormatter.ofPattern("dd/MM HH:mm")

    fun recargar() = lanzar {
        _lineas.value = casos.auditoria.recientes(200).map { ev ->
            LineaRegistro(
                cuando = Instant.ofEpochMilli(ev.ts).atZone(casos.zona).format(formato),
                quien = when (ev.empleadoId) {
                    SesionEncargado.ENCARGADO_ID -> "Encargado"
                    SesionEncargado.CAMARERO_ID -> "Camarero"
                    else -> ev.empleadoId
                },
                que = queEs(ev.tipo),
                sobre = ev.datos["producto"] ?: ev.datos["nombre"],
                antes = ev.datos["antes"],
                despues = ev.datos["despues"],
            )
        }
    }
}
```

`main/ui/core/gestion/RegistroPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RegistroPantalla(vm: RegistroViewModel) {
    LaunchedEffect(Unit) { vm.recargar() }
    val lineas by vm.lineas.collectAsState()
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        items(lineas) { l ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text("${l.cuando} · ${l.quien} · ${l.que}" + (l.sobre?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                l.antes?.let { Text("Antes: $it", style = MaterialTheme.typography.bodySmall) }
                l.despues?.let { Text("Después: $it", style = MaterialTheme.typography.bodySmall) }
            }
            HorizontalDivider()
        }
    }
}
```

`GestionPantalla`: `Pestana.REGISTRO("Registro")`, `Pestana.REGISTRO -> RegistroPantalla(registro)`; recibe `registro: RegistroViewModel`. Encima de las pestañas, si `avisoReloj` no es nulo:

```kotlin
                    val aviso by vm.avisoReloj.collectAsState()
                    aviso?.let {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
```

`MainActivity` crea `RegistroViewModel(casos.gestion)` y lo pasa. En `CasosDePrueba.kt`, `auditoria = e.auditoria, zona = e.zona`.

En `docs/runbook.md`, una sección nueva:

```markdown
## Olvido del PIN del encargado

El PIN no se puede recuperar: se guarda derivado con PBKDF2 y cifrado con el
Keystore de la tablet. Si se olvida, se borra y la próxima entrada en Gestión
pide crear uno nuevo. Hace falta la tablet conectada por USB con la depuración
activada.

    adb shell am broadcast -a es.laterraza.tpv.BORRAR_PIN -n es.laterraza.tpv/.data.gestion.BorrarPinReceiver

En la versión de depuración el paquete es `es.laterraza.tpv.debug`. El receptor
está protegido con el permiso `DUMP`: ninguna otra app puede lanzarlo. Queda el
evento «PIN borrado por adb» (`PIN_RESET`) en el registro. Los fallos y la
espera también se ponen a cero.
```

- [ ] **Paso 4: comprobar que pasa todo y compila**

Ejecutar: `./gradlew :app:testDebugUnitTest`, `./gradlew :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`
Esperado: PASA todo.

- [ ] **Paso 5: comprobación manual en el emulador (solo si el usuario no lo está usando; si lo está, pedirle permiso)**

Instalar la debug y recorrer:
1. Sala → «Gestión» → crear PIN (4 cifras, dos veces) → pestaña Carta: cambiar el precio de un plato, guardar; dejar un nombre vacío y ver el error junto al campo.
2. Calendario: crear «Cenas viernes» de 20:30 a 0:00 el viernes y ver el aviso de choque con Cenas; en Comidas, apagar un plato.
3. Permisos: apagar «Los camareros pueden marcar agotado».
4. Volver a Sala, abrir una mesa: la cabecera dice la franja; el plato apagado no sale si estamos en Comidas; con el permiso apagado, la pulsación larga no saca menú; encenderlo de nuevo y marcar un plato agotado: sale tachado con «Agotado» y al tocarlo, «Agotado hoy: …».
5. Registro: los cambios, del más reciente al más antiguo.
6. Tras 5 PIN incorrectos, la espera; el `adb` del runbook borra el PIN.

Apuntar en el informe lo que se vio y cualquier fallo.

- [ ] **Paso 6: commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui app/src/test/java/es/laterraza/tpv/ui docs/runbook.md
git commit -m "Gestión: registro de cambios, aviso de reloj y olvido del PIN documentado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 14: impacto en las fases 2 a 6

**Ficheros:**
- Modificar: `docs/planificacion.md`, `docs/modulos.md`, `docs/modelo-datos.md`
- Modificar (memoria, fuera del repositorio): `C:/Users/yo/.claude/projects/C--Users-yo-repo-LA-TERRAZA/memory/fases-posteriores-impacto-esquema.md`

- [ ] **Paso 1: leer lo que hay**

Leer las tres páginas de `docs/` y la memoria `fases-posteriores-impacto-esquema.md` enteras.

- [ ] **Paso 2: `docs/modelo-datos.md`**

Añadir las tablas `service_slots`, `slot_unavailable`, `sold_out` y `settings` con sus columnas y su regla de «no se borra», las columnas `prep_stations.is_kitchen` y `product_allergens.is_active`, la versión 2 de la base y la migración 1 → 2. Mismo formato que las tablas que ya documenta.

- [ ] **Paso 3: `docs/modulos.md` y `docs/planificacion.md`**

- La gestión de la carta (alta y edición de platos, familias y precios; calendario de franjas; no disponibles; agotados; PIN del encargado; registro) pasa a la fase 1. Quitarla de la fase a la que estuviera asignada («la carta se edita en la fase 2») y dejar una nota de que se adelantó, con la fecha 2026-10-11.
- Fase 2 (comanderas y cocina): el agotado lo podrá marcar cocina desde su propio dispositivo con el mismo caso `MarcarAgotado`; los empleados con nombre sustituirán al «camarero genérico» y al PIN único (actor por empleado); la comanda puede avisar si un plato se agota con líneas pendientes.
- Fase de alta e inventario: los alérgenos en la tarjeta del producto (aplazado por decisión del usuario); el agotado automático por existencias usará `sold_out` con otro `marked_by` (el sistema).
- Fase 5 (escandallos): el coste del formato ya se puede editar a mano en Gestión; el escandallo lo calculará y la ficha lo enseñará como calculado.
- Caja y cierres: el aviso de reloj de Gestión y `ultimaVentaTs` sirven también para el cierre.
- Windows (proyecto aparte): `domain/` y `application/` de esta funcionalidad no dependen de Android, salvo el almacén del PIN, que tendrá su propia implementación.

- [ ] **Paso 4: memoria**

Actualizar `fases-posteriores-impacto-esquema.md` con lo anterior en forma breve (qué añadió esta funcionalidad al esquema y qué cambia para cada fase), sin repetir lo que ya está en `docs/`. No crear una memoria nueva.

- [ ] **Paso 5: commit de los documentos (la memoria no va al repositorio)**

```bash
git add docs/planificacion.md docs/modulos.md docs/modelo-datos.md
git commit -m "Documenta la gestión de la carta y su impacto en las fases 2 a 6

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Cobertura de la especificación

| Especificación | Tareas |
|---|---|
| §1 Alcance | 1–13 |
| §2 Permisos (encargado, camareros con permiso, cocina en fase 2) | 6, 7, 10, 12, 14 |
| §3.1 Franjas, Fuera de servicio, choques, franjas de partida | 1, 5, 12 |
| §3.2 Motivos en orden y puesto de cocina | 2, 5, 7, 8 |
| §3.3 Agotado hasta las 6:00, desmarcar, gana lo pedido | 2, 7, 8 |
| §3.4 Snapshot, bajas recuperables, familia que oculta | 5, 10, 11 |
| §4 PIN | 4, 9, 11, 13 |
| §5 Pantallas | 8, 11, 12, 13 |
| §6 Arquitectura, tablas, auditoría, fichero | 1–10 |
| §7 Errores | 2, 3, 4, 7, 10, 12, 13 |
| §8 Pruebas | todas; migración en 5; interfaz sobre ViewModel (desviación 3) |
| §9 Orden de entrega | bloques 1 a 5 |
