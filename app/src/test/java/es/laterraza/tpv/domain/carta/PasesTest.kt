package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasesTest {

    private val donde: (Cuenta) -> String = { "la mesa I1" }
    private val s = Ejemplos.SECRETO

    private fun mesaCon(vararg estados: EstadoLinea) =
        Ejemplos.mesaI1().let { c -> c.copy(lineas = estados.mapIndexed { i, e -> Ejemplos.linea(s, s.formatos[0], id = "l-$i").copy(estado = e) }) }

    @Test
    fun `el nombre del pase es obligatorio, corto y sin repetir`() {
        assertEquals(listOf("falta el nombre"), erroresNombrePase(" ", emptyList()).map { it.texto })
        assertEquals(listOf("como mucho 30 letras"), erroresNombrePase("x".repeat(31), emptyList()).map { it.texto })
        assertEquals(listOf("ya hay un pase con ese nombre"), erroresNombrePase("postres", listOf("Postres")).map { it.texto })
        assertTrue(erroresNombrePase("Postres", listOf("Entrantes")).isEmpty())
    }

    @Test
    fun `el último pase activo no se da de baja`() {
        val b = bloqueoBajaPase(Ejemplos.SEGUNDOS.id, emptyList(), emptyList(), donde, quedanActivos = 1)!!
        assertEquals(listOf("es el único pase activo"), b.vinculos)
    }

    @Test
    fun `un pase con platos activos no se da de baja`() {
        val b = bloqueoBajaPase(Ejemplos.SEGUNDOS.id, listOf(s), emptyList(), donde, quedanActivos = 3)!!
        assertEquals(listOf("lo usa 1 producto activo: ${s.nombre}"), b.vinculos)
        assertEquals("Pon otro pase a esos productos antes.", b.queHacer)
    }

    @Test
    fun `lo pendiente o en espera de ese pase bloquea la baja, lo marchado no`() {
        val b = bloqueoBajaPase(Ejemplos.SEGUNDOS.id, emptyList(), listOf(mesaCon(EstadoLinea.PENDIENTE, EstadoLinea.EN_ESPERA, EstadoLinea.MARCHADA)), donde, 3)!!
        assertEquals(listOf("tiene 2 líneas sin marchar en la cuenta abierta de la mesa I1"), b.vinculos)
        assertEquals("Envía y marcha esas líneas, anúlalas o cobra antes.", b.queHacer)
        assertNull(bloqueoBajaPase(Ejemplos.SEGUNDOS.id, emptyList(), listOf(mesaCon(EstadoLinea.MARCHADA, EstadoLinea.SERVIDA)), donde, 3))
        assertNull(bloqueoBajaPase(Ejemplos.PRIMEROS.id, listOf(s), listOf(mesaCon(EstadoLinea.PENDIENTE)), donde, 3))
    }

    @Test
    fun `un plato con su pase de baja no se recupera`() {
        val b = bloqueoRecuperarPlato(s, null, true, emptyList(), pase = Ejemplos.SEGUNDOS.copy(activo = false))!!
        assertEquals(listOf("su pase «Segundos» está de baja"), b.vinculos)
        assertEquals("Recupera antes el pase o ponle otro al producto.", b.queHacer)
        assertNull(bloqueoRecuperarPlato(s, null, true, emptyList(), pase = Ejemplos.SEGUNDOS))
    }
}
