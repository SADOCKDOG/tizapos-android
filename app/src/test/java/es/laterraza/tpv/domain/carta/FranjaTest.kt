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
