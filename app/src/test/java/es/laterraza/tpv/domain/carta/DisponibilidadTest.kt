package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.AGOTADO
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.DADO_DE_BAJA
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA
import es.laterraza.tpv.domain.carta.MotivoNoDisponible.NO_OFRECIDO_HOY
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
        assertEquals(Disponibilidad.Disponible, disponibilidad(plato, true, conCocina, puestos, emptySet(), emptySet()))
    }

    @Test
    fun `los motivos van en orden, de baja a sin cocina, no disponible en la franja, agotado`() {
        val todo = Franja.FUERA_DE_SERVICIO.copy(noDisponibles = setOf(plato.id))
        val agotados = setOf(plato.id)
        assertEquals(Disponibilidad.NoDisponible(DADO_DE_BAJA), disponibilidad(plato, false, todo, puestos, agotados, emptySet()))
        assertEquals(Disponibilidad.NoDisponible(SIN_COCINA), disponibilidad(plato, true, todo, puestos, agotados, emptySet()))
        val franja = conCocina.copy(noDisponibles = setOf(plato.id))
        assertEquals(Disponibilidad.NoDisponible(NO_DISPONIBLE_EN_FRANJA), disponibilidad(plato, true, franja, puestos, agotados, emptySet()))
        assertEquals(Disponibilidad.NoDisponible(AGOTADO), disponibilidad(plato, true, conCocina, puestos, agotados, emptySet()))
    }

    @Test
    fun `lo de barra se sirve sin cocina`() {
        val cana = Ejemplos.CANA.copy(puestoId = Ejemplos.PUESTO_BARRA.id)
        assertEquals(Disponibilidad.Disponible, disponibilidad(cana, true, Franja.FUERA_DE_SERVICIO, puestos, emptySet(), emptySet()))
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

    @Test
    fun `fuera de carta sin ofrecer solo cede ante la baja, por delante de la cocina`() {
        val especial = plato.copy(fueraDeCarta = true)
        val todo = Franja.FUERA_DE_SERVICIO.copy(noDisponibles = setOf(plato.id))
        val suyo = setOf(plato.id)
        assertEquals(Disponibilidad.NoDisponible(DADO_DE_BAJA), disponibilidad(especial, false, todo, puestos, suyo, emptySet()))
        assertEquals(Disponibilidad.NoDisponible(NO_OFRECIDO_HOY), disponibilidad(especial, true, todo, puestos, suyo, emptySet()))
        assertEquals(Disponibilidad.NoDisponible(SIN_COCINA), disponibilidad(especial, true, todo, puestos, suyo, suyo))
        assertEquals(Disponibilidad.NoDisponible(AGOTADO), disponibilidad(especial, true, conCocina, puestos, suyo, suyo))
        assertEquals(Disponibilidad.Disponible, disponibilidad(especial, true, conCocina, puestos, emptySet(), suyo))
    }

    @Test
    fun `un plato de la carta no depende de lo que se ofrece`() {
        assertEquals(Disponibilidad.Disponible, disponibilidad(plato, true, conCocina, puestos, emptySet(), emptySet()))
        assertEquals(Disponibilidad.Disponible, disponibilidad(plato, true, conCocina, puestos, emptySet(), setOf(plato.id)))
    }
}
