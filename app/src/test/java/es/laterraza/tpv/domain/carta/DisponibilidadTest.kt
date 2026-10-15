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
    fun `los motivos van en orden, de baja a sin cocina, no disponible en la franja, agotado`() {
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
