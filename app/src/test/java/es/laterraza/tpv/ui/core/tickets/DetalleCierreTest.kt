package es.laterraza.tpv.ui.core.tickets

import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** El Z guardado en pantalla, con y sin cobros de fiado. */
class DetalleCierreTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun resumen(cobros: List<LineaResumen>, efectivoFiado: Cents) = ResumenCaja(
        jornada = LocalDate.of(2025, 10, 9), abiertoTs = 0, abiertoPor = "emp-encargado", hastaTs = 1000,
        numeroTickets = 1, primerTicket = "T-000001", ultimoTicket = "T-000001", total = Cents.of(5),
        iva = emptyList(), porPago = listOf(LineaResumen("Efectivo", 1, Cents.of(5))), porFamilia = emptyList(), porZona = emptyList(),
        invitaciones = 0 to Cents.ZERO, anulaciones = 0 to Cents.ZERO, aperturasCajon = emptyList(), movimientos = emptyList(),
        arqueo = Arqueo(Cents.of(100), Cents.of(5), Cents.ZERO, Cents.ZERO, efectivoFiado),
        cobrosFiado = cobros,
    )

    private fun turno(esperado: Cents) = Turno(
        "t1", LocalDate.of(2025, 10, 9), 0, "emp-encargado", Cents.of(100), null, null,
        Cierre(1000, "emp-encargado", Recuento.deTotal(esperado), esperado, Cents.ZERO, null, null, 1),
    )

    @Test
    fun `el cierre enseña lo que deben los clientes`() {
        val r = resumen(emptyList(), Cents.ZERO)
        val l = detalleDeCierre(turno(r.arqueo.esperado), r.copy(fiado = TotalFiado(Cents.of(123), 4)), madrid).lineas
        val i = l.indexOf(LineaDetalle("Fiado pendiente"))
        assertTrue(i >= 0)
        assertEquals(listOf(LineaDetalle("Total pendiente", "123,00 €"), LineaDetalle("Clientes con deuda", "4")), l.subList(i + 1, i + 3))
        assertFalse(detalleDeCierre(turno(r.arqueo.esperado), r, madrid).lineas.any { it.etiqueta == "Fiado pendiente" })
    }

    @Test
    fun `los saldos por revisar se dicen aparte y no parece que no se deba nada`() {
        val r = resumen(emptyList(), Cents.ZERO)
        val solo = detalleDeCierre(turno(r.arqueo.esperado), r.copy(fiado = TotalFiado(Cents.ZERO, 0, porRevisar = 2)), madrid).lineas
        assertTrue(solo.contains(LineaDetalle("Total pendiente", "0,00 €")))
        assertTrue(solo.contains(LineaDetalle("Saldos por revisar (no suman)", "2")))
        val sin = detalleDeCierre(turno(r.arqueo.esperado), r.copy(fiado = TotalFiado(Cents.of(5), 1)), madrid).lineas
        assertFalse(sin.any { it.etiqueta.startsWith("Saldos por revisar") })
    }

    @Test
    fun `con cobros de fiado enseña el bloque y su efectivo en el arqueo`() {
        val r = resumen(listOf(LineaResumen("Efectivo", 1, Cents.of(3)), LineaResumen("Tarjeta (manual)", 1, Cents.of(2))), Cents.of(3))
        val l = detalleDeCierre(turno(r.arqueo.esperado), r, madrid).lineas
        val i = l.indexOf(LineaDetalle("Cobros de fiado"))
        assertTrue(i >= 0)
        assertEquals(LineaDetalle("Efectivo", "3,00 € (1)"), l[i + 1])
        assertEquals(LineaDetalle("Tarjeta (manual)", "2,00 € (1)"), l[i + 2])
        assertTrue(l.contains(LineaDetalle("Cobros de fiado en efectivo", "3,00 €")))
        assertTrue(l.contains(LineaDetalle("Esperado", "108,00 €")))
    }

    @Test
    fun `sin cobros de fiado, como los Z de antes, no hay bloque`() {
        val r = resumen(emptyList(), Cents.ZERO)
        val l = detalleDeCierre(turno(r.arqueo.esperado), r, madrid).lineas
        assertFalse(l.any { it.etiqueta.startsWith("Cobros de fiado") })
    }
}
