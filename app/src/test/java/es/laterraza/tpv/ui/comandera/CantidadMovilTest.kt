package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** La ventana de cantidad del móvil corrige solo el borrador de este móvil (tarea 14). */
class CantidadMovilTest {

    private val movil = Actor("emp-paco", "dev-1")
    private val caja = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)
    private val formato = Ejemplos.CANA.formatos.first()

    private fun linea(id: String, actor: Actor, nota: String? = null, invitacion: Boolean = false, estado: EstadoLinea = EstadoLinea.PENDIENTE): LineaCuenta =
        LineaCuenta.nueva(id, Ejemplos.CANA, formato, 1, nota, Ejemplos.T0, actor).copy(estado = estado, esInvitacion = invitacion)

    private fun cuentaCon(vararg l: LineaCuenta) = Ejemplos.mesaI1().copy(lineas = l.toList())

    private fun elegida(c: es.laterraza.tpv.domain.cuenta.Cuenta?) = lineaDelBorrador(c, Ejemplos.CANA.id, formato.id)?.id

    @Test
    fun `sin cuenta no hay línea`() {
        assertNull(lineaDelBorrador(null, Ejemplos.CANA.id, formato.id))
    }

    @Test
    fun `ignora las líneas pendientes de la tablet`() {
        assertNull(elegida(cuentaCon(linea("caja", caja))))
    }

    @Test
    fun `ignora líneas con nota o invitación y las ya enviadas`() {
        val c = cuentaCon(
            linea("nota", movil, nota = "sin hielo"),
            linea("inv", movil, invitacion = true),
            linea("enviada", movil, estado = EstadoLinea.EN_ESPERA),
        )
        assertNull(elegida(c))
    }

    @Test
    fun `toma la última del borrador`() {
        val c = cuentaCon(linea("a", movil), linea("caja", caja), linea("b", movil), linea("caja2", caja))
        assertEquals("b", elegida(c))
    }

    @Test
    fun `otro producto o formato no cuenta`() {
        val c = cuentaCon(linea("a", movil))
        assertNull(lineaDelBorrador(c, "otro", formato.id))
        assertNull(lineaDelBorrador(c, Ejemplos.CANA.id, "otro"))
    }

    private fun aplicar(pendiente: LineaCuenta?, cantidad: Int): List<String> {
        val llamadas = mutableListOf<String>()
        aplicarCantidad(
            pendiente, cantidad,
            anadir = { llamadas += "anadir $it" },
            cambiar = { id, n -> llamadas += "cambiar $id $n" },
            quitar = { llamadas += "quitar $it" },
        )
        return llamadas
    }

    @Test
    fun `sin pendiente añade`() = assertEquals(listOf("anadir 3"), aplicar(null, 3))

    @Test
    fun `con pendiente y otra cantidad la modifica`() = assertEquals(listOf("cambiar a 4"), aplicar(linea("a", movil), 4))

    @Test
    fun `con pendiente y cero la quita`() = assertEquals(listOf("quitar a"), aplicar(linea("a", movil), 0))

    @Test
    fun `con la misma cantidad no hace nada`() = assertEquals(emptyList<String>(), aplicar(linea("a", movil), 1))
}
