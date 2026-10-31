package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import org.junit.Assert.assertEquals
import org.junit.Test

/** El botón «Enviar» y el «N sin enviar» cuentan solo el borrador de este móvil (spec de la entrega 2, §6.2). */
class LineasSinEnviarTest {

    private val movil = Actor("emp-paco", "dev-1")
    private val caja = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)

    private fun linea(id: String, actor: Actor, estado: EstadoLinea = EstadoLinea.PENDIENTE): LineaCuenta =
        LineaCuenta.nueva(id, Ejemplos.CANA, Ejemplos.CANA.formatos.first(), 1, null, Ejemplos.T0, actor).copy(estado = estado)

    @Test
    fun `solo cuentan las pendientes creadas en el móvil`() {
        val cuenta = Ejemplos.mesaI1().copy(
            lineas = listOf(
                linea("mia", movil),
                linea("de-la-caja", caja),
                linea("enviada", movil, EstadoLinea.EN_ESPERA),
                linea("servida", movil, EstadoLinea.SERVIDA),
            ),
        )
        assertEquals(listOf("mia"), cuenta.lineasSinEnviarDelMovil().map { it.id })
    }

    @Test
    fun `una cuenta con solo lo pedido en la caja no deja enviar`() {
        val cuenta = Ejemplos.mesaI1().copy(lineas = listOf(linea("de-la-caja", caja)))
        assertEquals(0, cuenta.lineasSinEnviarDelMovil().size)
    }
}
