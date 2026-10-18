package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EstadoImpresionTest {

    private fun t(id: String, tipo: TipoTrabajo, estado: EstadoTrabajo, ts: Long) =
        TrabajoImpresion.deCaja(id, tipo, "v1", ts, "emp-1").copy(estado = estado)

    @Test
    fun `sin ticket no hay estado`() {
        assertNull(estadoImpresion(emptyList()))
    }

    @Test
    fun `un ticket pendiente está imprimiendo`() {
        assertEquals(EstadoImpresion.IMPRIMIENDO, estadoImpresion(listOf(t("a", TipoTrabajo.TICKET, EstadoTrabajo.PENDIENTE, 1))))
    }

    @Test
    fun `un ticket impreso está impreso`() {
        assertEquals(EstadoImpresion.IMPRESO, estadoImpresion(listOf(t("a", TipoTrabajo.TICKET, EstadoTrabajo.IMPRESO, 1))))
    }

    @Test
    fun `un ticket fallido no se ha impreso`() {
        assertEquals(EstadoImpresion.NO_IMPRESO, estadoImpresion(listOf(t("a", TipoTrabajo.TICKET, EstadoTrabajo.FALLIDO, 1))))
    }

    @Test
    fun `un cajón fallido no cuenta`() {
        val l = listOf(t("c", TipoTrabajo.CAJON, EstadoTrabajo.FALLIDO, 1), t("a", TipoTrabajo.TICKET, EstadoTrabajo.IMPRESO, 1))
        assertEquals(EstadoImpresion.IMPRESO, estadoImpresion(l))
        assertNull(estadoImpresion(listOf(t("c", TipoTrabajo.CAJON, EstadoTrabajo.FALLIDO, 1))))
    }

    @Test
    fun `si el último ticket está pendiente tras uno impreso, imprimiendo`() {
        val l = listOf(t("a", TipoTrabajo.TICKET, EstadoTrabajo.IMPRESO, 1), t("b", TipoTrabajo.TICKET, EstadoTrabajo.PENDIENTE, 2))
        assertEquals(EstadoImpresion.IMPRIMIENDO, estadoImpresion(l))
    }

    @Test
    fun `con el mismo instante manda el último de la lista`() {
        val l = listOf(t("a", TipoTrabajo.TICKET, EstadoTrabajo.FALLIDO, 5), t("b", TipoTrabajo.TICKET, EstadoTrabajo.PENDIENTE, 5))
        assertEquals(EstadoImpresion.IMPRIMIENDO, estadoImpresion(l))
    }
}
