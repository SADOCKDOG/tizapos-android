package es.laterraza.tpv.domain.caja

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ResumenCajaTest {
    private val turno = Turno(
        id = "t1", jornada = LocalDate.parse("2026-11-05"), abiertoTs = 1000, abiertoPor = "emp-1",
        fondo = Cents(15000), fondoEsperado = Cents(15000), motivoFondo = null, cerrado = null,
    )

    private fun linea(id: String, producto: String, precio: Long, cantidad: Int = 1, iva: Int = 10, invitada: Boolean = false) =
        LineaVenta(
            id = id, productoId = producto, formatoId = "f", nombre = producto, nombreFormato = "", cantidad = cantidad,
            precioUnitario = Cents(precio), costeUnitario = null, iva = VatRate(iva), esInvitacion = invitada,
        )

    private fun venta(n: Long, cuenta: String, ts: Long, lineas: List<LineaVenta>): Venta {
        val total = lineas.fold(Cents.ZERO) { a, l -> a + l.importe }
        return Venta("v$n", "T", n, cuenta, ts, "emp-1", "core", lineas, Pago.efectivo(total, total))
    }

    private val familia = { p: String -> if (p == "cana") "Bebidas" else "Comida" }
    private val zona = { c: String -> if (c == "c1") "Interior" else "Barra" }

    private val v1 = venta(1, "c1", 2000, listOf(linea("l1", "cana", 250, 2), linea("l2", "plato", 1500)))
    private val v2 = venta(2, "c2", 3000, listOf(linea("l3", "cana", 250), linea("l4", "copa", 0, 1, invitada = true)))
    private val entrada = Movimiento("m1", "t1", 2500, MotivoMovimiento.CAMBIO, Cents(2000), null, "emp-1")
    private val salida = Movimiento("m2", "t1", 2600, MotivoMovimiento.PAGO_PROVEEDOR, Cents(5000), null, "emp-1")

    private fun resumen(ventas: List<Venta>, movs: List<Movimiento>, cajon: List<Pair<Long, String>> = emptyList()) =
        resumir(turno, ventas, movs, cajon, familia, zona, hastaTs = 9000)

    @Test fun `dos ventas, una invitación, una entrada y una salida`() {
        val r = resumen(listOf(v2, v1), listOf(entrada, salida), listOf(3000L to "Cambio para el vecino"))
        assertEquals(2, r.numeroTickets)
        assertEquals("T-000001", r.primerTicket)
        assertEquals("T-000002", r.ultimoTicket)
        assertEquals(Cents(2250), r.total)
        assertEquals(listOf(LineaResumen("Efectivo", 2, Cents(2250))), r.porPago)
        assertEquals(
            listOf(LineaResumen("Bebidas", 2, Cents(750)), LineaResumen("Comida", 2, Cents(1500))),
            r.porFamilia,
        )
        assertEquals(listOf(LineaResumen("Barra", 1, Cents(250)), LineaResumen("Interior", 1, Cents(2000))), r.porZona)
        assertEquals(1 to Cents.ZERO, r.invitaciones)
        assertEquals(0 to Cents.ZERO, r.anulaciones)
        assertEquals(listOf(3000L to "Cambio para el vecino"), r.aperturasCajon)
        assertEquals(Arqueo(Cents(15000), Cents(2250), Cents(2000), Cents(5000)), r.arqueo)
        assertEquals(Cents(14250), r.arqueo.esperado)
        // IVA: 22,50 € al 10 % repartidos en dos tickets, sumados ticket a ticket.
        val base = v1.base + v2.base
        assertEquals(listOf(Triple(10, base, Cents(2250) - base)), r.iva)
    }

    @Test fun `las invitaciones y anulaciones externas se reflejan`() {
        val r = resumir(
            turno, listOf(v2), emptyList(), emptyList(), familia, zona, 9000,
            anulaciones = 2 to Cents(600), precioDeCarta = { Cents(400) * 1 },
        )
        assertEquals(1 to Cents(400), r.invitaciones)
        assertEquals(2 to Cents(600), r.anulaciones)
    }

    @Test fun `solo el efectivo cuenta para el arqueo`() {
        val tarjeta = venta(3, "c1", 4000, listOf(linea("l5", "cana", 1000)))
            .let { it.copy(pago = it.pago.copy(metodo = MetodoPago.TARJETA)) }
        val r = resumen(listOf(v1, tarjeta), emptyList())
        assertEquals(Cents(2000), r.arqueo.ventasEfectivo)
        assertEquals(Cents(3000), r.total)
        assertEquals(listOf("Efectivo", "Tarjeta"), r.porPago.map { it.nombre })
    }

    @Test fun `sin ventas todo son ceros y tickets nulos`() {
        val r = resumen(emptyList(), emptyList())
        assertEquals(0, r.numeroTickets)
        assertNull(r.primerTicket); assertNull(r.ultimoTicket)
        assertEquals(Cents.ZERO, r.total)
        assertEquals(emptyList<Triple<Int, Cents, Cents>>(), r.iva)
        assertEquals(0 to Cents.ZERO, r.invitaciones)
        assertEquals(Arqueo(Cents(15000), Cents.ZERO, Cents.ZERO, Cents.ZERO), r.arqueo)
    }

    @Test fun `ida y vuelta por JSON`() {
        val r = resumen(listOf(v1, v2), listOf(entrada, salida), listOf(3000L to "Otro"))
        val json = Json.encodeToString(ResumenCaja.serializer(), r)
        assertEquals(r, Json.decodeFromString(ResumenCaja.serializer(), json))
    }

    @Test fun `ida y vuelta por JSON de un turno vacío`() {
        val r = resumen(emptyList(), emptyList())
        assertEquals(r, Json.decodeFromString(ResumenCaja.serializer(), Json.encodeToString(ResumenCaja.serializer(), r)))
    }

    @Test fun `el cierre y el recuento van y vienen por JSON`() {
        val c = Cierre(9000, "emp-1", Recuento.dePiezas(mapOf(100L to 3)), Cents(400), Cents(-100), MotivoDescuadre.OTRO, "x", 1)
        assertEquals(c, Json.decodeFromString(Cierre.serializer(), Json.encodeToString(Cierre.serializer(), c)))
    }
}
