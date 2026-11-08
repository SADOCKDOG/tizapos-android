package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** El resumen de fichajes a papel (spec §6): por empleado y jornada, tramos, totales y marcas. */
class FichajesMaquetaTest {

    private val zona = ZoneId.of("Europe/Madrid")
    private val dia7 = LocalDate.of(2026, 11, 7)
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(zona).toInstant().toEpochMilli()

    private fun tramo(
        id: String,
        empleadoId: String,
        jornada: LocalDate,
        entrada: String,
        salida: String?,
        origen: OrigenTramo = OrigenTramo.FICHADO,
        sustituido: Boolean = false,
        estado: EstadoTramo = EstadoTramo.VIGENTE,
        motivo: MotivoCorreccion? = null,
    ) = Tramo(
        id = id, empleadoId = empleadoId, jornada = jornada, entrada = ts(entrada), salida = salida?.let(::ts),
        origen = origen, relojSospechoso = false, sustituyeA = if (motivo != null) "antiguo" else null,
        sustituido = sustituido, estado = estado, motivo = motivo, nota = null, corregidoPor = null, corregidoTs = null,
    )

    private val nombre: (String) -> String = { id -> mapOf("emp-paco" to "Paco", "emp-inigo" to "Íñigo")[id] ?: id }

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }

    private fun maqueta(tramos: List<Tramo>, periodo: String = "Todos") =
        maquetaFichajes(tramos, dia7, dia8, nombre, periodo, zona, columnas = 48, hoy = dia8)

    @Test
    fun `empieza por el título, el periodo y acaba en salto y corte`() {
        val d = maqueta(listOf(tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00")), periodo = "Paco")
        assertEquals("FICHAJES", textos(d).first())
        assertEquals(listOf(Bloque.Salto, Bloque.Corte), d.bloques.takeLast(2))
        val t = textos(d)
        assertTrue(t.contains(fila("Periodo", "Paco", 48)))
        assertTrue(t.contains(fila("Desde", "07/11/2026", 48)))
        assertTrue(t.contains(fila("Hasta", "08/11/2026", 48)))
    }

    @Test
    fun `sin fichajes lo dice y no suma nada`() {
        val t = textos(maqueta(emptyList()))
        assertTrue(t.contains("Sin fichajes"))
        assertTrue(t.none { it.startsWith("Total") || it.startsWith("  Total día") })
    }

    @Test
    fun `por empleado y jornada, con los tramos, el total del día y del periodo`() {
        val d = maqueta(
            listOf(
                tramo("t2", "emp-paco", dia8, "2026-11-08T17:00", "2026-11-08T19:30"),
                tramo("t1", "emp-paco", dia7, "2026-11-07T20:00", "2026-11-08T02:00"),
                tramo("t3", "emp-inigo", dia8, "2026-11-08T10:00", "2026-11-08T11:00"),
            ),
        )
        val t = textos(d)
        // Orden por nombre dentro del periodo y por jornada dentro del empleado.
        assertEquals(listOf("Paco", "Íñigo"), t.filter { it == "Íñigo" || it == "Paco" })
        assertTrue(t.contains("08/11/2026"))
        assertTrue(t.contains(fila("  10:00–11:00", "60 min", 48)))
        assertTrue(t.contains(fila("  20:00–02:00", "360 min", 48)))
        assertTrue(t.contains(fila("  17:00–19:30", "150 min", 48)))
        assertTrue(t.contains(fila("  Total día", "60 min", 48)))
        assertTrue(t.contains(fila("  Total día", "360 min", 48)))
        assertTrue(t.contains(fila("  Total día", "150 min", 48)))
        assertTrue(t.contains(fila("Total Todos", "60 min", 48)))
        assertTrue(t.contains(fila("Total Todos", "510 min", 48)))
        assertTrue(t.contains(fila("Total periodo", "570 min", 48)))
    }

    @Test
    fun `las marcas salen, y un anulado no suma`() {
        val d = maqueta(
            listOf(
                tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T14:00"),
                tramo(
                    "t2", "emp-paco", dia8, "2026-11-08T15:00", "2026-11-08T16:00",
                    origen = OrigenTramo.ANADIDO, motivo = MotivoCorreccion.OTRA_HORA,
                ),
                tramo("t3", "emp-paco", dia8, "2026-11-08T17:00", "2026-11-08T18:00", estado = EstadoTramo.ANULADO),
            ),
        )
        val t = textos(d)
        assertTrue(t.contains(fila("  12:00–14:00", "120 min", 48)))
        assertTrue(t.contains(fila("  15:00–16:00 (Añadido/Corregido)", "60 min", 48)))
        assertTrue(t.contains(fila("  17:00–18:00 (Anulado)", "0 min", 48)))
        assertTrue(t.contains(fila("  Total día", "180 min", 48)))
    }

    @Test
    fun `un tramo abierto de una jornada pasada sale Sin salida y el de hoy En curso, sin minutos`() {
        val d = maqueta(
            listOf(
                tramo("t1", "emp-paco", dia7, "2026-11-07T20:00", null),
                tramo("t2", "emp-inigo", dia8, "2026-11-08T18:00", null),
            ),
        )
        val t = textos(d)
        assertTrue(t.contains(fila("  20:00–Sin salida", "", 48)))
        assertTrue(t.contains(fila("  18:00–En curso", "", 48)))
        assertTrue(t.contains(fila("  Total día", "0 min", 48)))
    }
}
