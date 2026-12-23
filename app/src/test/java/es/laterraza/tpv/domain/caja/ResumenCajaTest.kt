package es.laterraza.tpv.domain.caja

import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val camarero = { c: String -> if (c == "c1") "emp-paco" else "emp-encargado" }

    private val v1 = venta(1, "c1", 2000, listOf(linea("l1", "cana", 250, 2), linea("l2", "plato", 1500)))
    private val v2 = venta(2, "c2", 3000, listOf(linea("l3", "cana", 250), linea("l4", "copa", 0, 1, invitada = true)))
    private val entrada = Movimiento("m1", "t1", 2500, MotivoMovimiento.CAMBIO, Cents(2000), null, "emp-1")
    private val salida = Movimiento("m2", "t1", 2600, MotivoMovimiento.PAGO_PROVEEDOR, Cents(5000), null, "emp-1")

    private val anuladas = 3 to Cents(750)
    private val carta = Cents(400)

    private fun resumen(ventas: List<Venta>, movs: List<Movimiento>, cajon: List<Pair<Long, String>> = emptyList()) =
        resumir(turno, ventas, movs, cajon, familia, zona, camarero, hastaTs = 9000, anulaciones = anuladas, precioDeCarta = { carta })

    @Test fun `el resumen lleva lo que deben los clientes si se le da, y si no, nada`() {
        val total = TotalFiado(Cents(12300), clientesConDeuda = 4, porRevisar = 1)
        val con = resumir(
            turno, listOf(v1), emptyList(), emptyList(), familia, zona, camarero, hastaTs = 9000, anulaciones = anuladas,
            precioDeCarta = { carta }, fiado = total,
        )
        assertEquals(total, con.fiado)
        assertNull(resumen(listOf(v1), emptyList()).fiado)
        // Se guarda y se lee tal cual: el Z reimpreso lleva el mismo total.
        assertEquals(total, Json.decodeFromString(ResumenCaja.serializer(), Json.encodeToString(ResumenCaja.serializer(), con)).fiado)
    }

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
        assertEquals(1 to Cents(400), r.invitaciones)
        assertEquals(anuladas, r.anulaciones)
        assertEquals(listOf(3000L to "Cambio para el vecino"), r.aperturasCajon)
        assertEquals(Arqueo(Cents(15000), Cents(2250), Cents(2000), Cents(5000)), r.arqueo)
        assertEquals(Cents(14250), r.arqueo.esperado)
        // IVA: 22,50 € al 10 %, sumado ticket a ticket (v1: 2000 -> 1818+182; v2: 250 -> 227+23).
        assertEquals(listOf(Triple(10, Cents(2045), Cents(205))), r.iva)
    }

    @Test fun `las invitaciones se valoran por unidad a precio de carta`() {
        val v = venta(4, "c1", 5000, listOf(linea("l6", "copa", 0, 3, invitada = true), linea("l7", "cana", 250)))
        val r = resumir(turno, listOf(v), emptyList(), emptyList(), familia, zona, camarero, 9000, 0 to Cents.ZERO, { Cents(400) })
        assertEquals(3 to Cents(1200), r.invitaciones)
    }

    @Test fun `las anulaciones pasadas llegan al resumen`() {
        val r = resumir(turno, emptyList(), emptyList(), emptyList(), familia, zona, camarero, 9000, 2 to Cents(600), { Cents.ZERO })
        assertEquals(2 to Cents(600), r.anulaciones)
    }

    @Test fun `los cobros con tarjeta sin número llegan al resumen, y por defecto son 0`() {
        val r = resumir(turno, emptyList(), emptyList(), emptyList(), familia, zona, camarero, 9000, 0 to Cents.ZERO, { Cents.ZERO })
        assertEquals(0, r.sinNumeroOperacion)
        val con = resumir(
            turno, emptyList(), emptyList(), emptyList(), familia, zona, camarero, 9000, 0 to Cents.ZERO, { Cents.ZERO }, sinNumeroOperacion = 2,
        )
        assertEquals(2, con.sinNumeroOperacion)
    }

    @Test fun `dos tipos de IVA con valores literales, del mayor al menor`() {
        val v = venta(5, "c1", 6000, listOf(linea("a", "cana", 1100, 1, iva = 10), linea("b", "plato", 1210, 1, iva = 21)))
        val r = resumen(listOf(v), emptyList())
        assertEquals(listOf(Triple(21, Cents(1000), Cents(210)), Triple(10, Cents(1000), Cents(100))), r.iva)
    }

    @Test fun `por pago sale en el orden del enum`() {
        val tarjeta = venta(6, "c1", 1500, listOf(linea("l8", "cana", 1000)))
            .let { it.copy(pago = it.pago.copy(metodo = MetodoPago.TARJETA)) }
        val r = resumen(listOf(tarjeta, v1), emptyList())
        assertEquals(listOf("Efectivo", "Tarjeta"), r.porPago.map { it.nombre })
    }

    @Test fun `solo el efectivo cuenta para el arqueo`() {
        val tarjeta = venta(3, "c1", 4000, listOf(linea("l5", "cana", 1000)))
            .let { it.copy(pago = it.pago.copy(metodo = MetodoPago.TARJETA)) }
        val r = resumen(listOf(v1, tarjeta), emptyList())
        assertEquals(Cents(2000), r.arqueo.ventasEfectivo)
        assertEquals(Cents(3000), r.total)
        assertEquals(listOf("Efectivo", "Tarjeta"), r.porPago.map { it.nombre })
    }

    @Test fun `a cuenta sale en por pago y no entra en el arqueo`() {
        val cuenta = venta(7, "c1", 7000, listOf(linea("l10", "cana", 1000)))
            .let { it.copy(pago = Pago(MetodoPago.A_CUENTA, Cents(1000), null, null)) }
        val r = resumen(listOf(cuenta, v1), emptyList())
        assertEquals(
            listOf(LineaResumen("Efectivo", 1, Cents(2000)), LineaResumen("A cuenta", 1, Cents(1000))),
            r.porPago,
        )
        assertEquals(Cents(2000), r.arqueo.ventasEfectivo)
        assertEquals(Cents(3000), r.total)
    }

    @Test fun `sin ventas todo son ceros y tickets nulos`() {
        val r = resumen(emptyList(), emptyList())
        assertEquals(0, r.numeroTickets)
        assertNull(r.primerTicket); assertNull(r.ultimoTicket)
        assertEquals(Cents.ZERO, r.total)
        assertEquals(emptyList<Triple<Int, Cents, Cents>>(), r.iva)
        assertEquals(0 to Cents.ZERO, r.invitaciones)
        assertEquals(anuladas, r.anulaciones)
        assertEquals(Arqueo(Cents(15000), Cents.ZERO, Cents.ZERO, Cents.ZERO), r.arqueo)
    }

    @Test fun `por camarero cuenta para quien abrió la cuenta, del importe mayor al menor`() {
        // v1 (c1, 20,00 €) la abrió Paco; v2 (c2, 2,50 €) y v3 (c2, 1,00 €), el encargado. El que cobra no cuenta.
        val v3 = venta(3, "c2", 4000, listOf(linea("l9", "cana", 100)))
        val r = resumen(listOf(v3, v2, v1), emptyList())
        assertEquals(
            listOf(LineaResumen("emp-paco", 1, Cents(2000)), LineaResumen("emp-encargado", 2, Cents(350))),
            r.porCamarero,
        )
    }

    @Test fun `por camarero con el mismo importe sale en orden de id`() {
        val a = venta(1, "c1", 2000, listOf(linea("a", "cana", 250)))
        val b = venta(2, "c2", 3000, listOf(linea("b", "cana", 250)))
        val r = resumen(listOf(b, a), emptyList())
        assertEquals(listOf("emp-encargado", "emp-paco"), r.porCamarero.map { it.nombre })
    }

    @Test fun `sin ventas no hay líneas por camarero`() {
        assertEquals(emptyList<LineaResumen>(), resumen(emptyList(), emptyList()).porCamarero)
    }

    @Test fun `un resumen guardado sin porCamarero se lee con la lista vacía`() {
        val r = resumen(listOf(v1, v2), emptyList())
        val json = Json.encodeToString(ResumenCaja.serializer(), r)
        val sinBloque = JsonObject(Json.parseToJsonElement(json).jsonObject - "porCamarero").toString()
        assertFalse(sinBloque.contains("porCamarero"))
        assertEquals(r.copy(porCamarero = emptyList()), Json.decodeFromString(ResumenCaja.serializer(), sinBloque))
    }

    @Test fun `ida y vuelta por JSON con los nombres del cierre`() {
        val r = resumen(listOf(v1, v2), emptyList()).copy(nombres = mapOf("emp-paco" to "Paco", "emp-encargado" to "Encargado"))
        assertEquals(r, Json.decodeFromString(ResumenCaja.serializer(), Json.encodeToString(ResumenCaja.serializer(), r)))
    }

    @Test fun `un resumen guardado sin nombres los lee como null`() {
        val json = Json.encodeToString(ResumenCaja.serializer(), resumen(listOf(v1), emptyList()))
        assertFalse(json.contains("nombres"))
        assertNull(Json.decodeFromString(ResumenCaja.serializer(), json).nombres)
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

    private fun pagoFiado(id: String, cents: Long, forma: MetodoPago, justificante: Long) = MovimientoFiado(
        id = id, clienteId = "cli-1", tipo = TipoMovimientoFiado.PAGO, importe = Cents(cents), ventaId = null, ts = 5000,
        empleadoId = "emp-1", formaPago = forma, turnoId = "t1", justificante = justificante,
    )

    private val fiadoEfectivo1 = pagoFiado("p1", 1000, MetodoPago.EFECTIVO, 1)
    private val fiadoEfectivo2 = pagoFiado("p2", 500, MetodoPago.EFECTIVO, 2)
    private val fiadoTarjeta = pagoFiado("p3", 700, MetodoPago.TARJETA_MANUAL, 3)

    private fun conFiado(ventas: List<Venta>, pagos: List<MovimientoFiado>) =
        resumir(turno, ventas, emptyList(), emptyList(), familia, zona, camarero, 9000, anuladas, { carta }, pagosFiado = pagos)

    @Test fun `los cobros de fiado salen por forma de pago con su número e importe`() {
        val r = conFiado(listOf(v1), listOf(fiadoTarjeta, fiadoEfectivo1, fiadoEfectivo2))
        assertEquals(
            listOf(LineaResumen("Efectivo", 2, Cents(1500)), LineaResumen("Tarjeta (manual)", 1, Cents(700))),
            r.cobrosFiado,
        )
    }

    @Test fun `el esperado del cajón suma solo el efectivo de los cobros de fiado`() {
        val r = conFiado(listOf(v1), listOf(fiadoEfectivo1, fiadoTarjeta))
        assertEquals(Cents(1000), r.arqueo.efectivoFiado)
        assertEquals(Cents(1000), r.efectivoFiado)
        // Fondo 150 € + ventas en efectivo 20 € + fiado en efectivo 10 €; la tarjeta manual no entra.
        assertEquals(Cents(18000), r.arqueo.esperado)
        assertEquals(r.arqueo, arqueoDe(turno, listOf(v1), emptyList(), listOf(fiadoEfectivo1, fiadoTarjeta)))
    }

    @Test fun `los cobros de fiado no tocan ventas, tickets ni IVA, y la venta a cuenta sigue en por pago`() {
        val aCuenta = venta(7, "c1", 7000, listOf(linea("l10", "cana", 1000)))
            .let { it.copy(pago = Pago(MetodoPago.A_CUENTA, Cents(1000), null, null)) }
        val sin = resumen(listOf(v1, aCuenta), emptyList())
        val con = conFiado(listOf(v1, aCuenta), listOf(fiadoEfectivo1, fiadoTarjeta))
        assertEquals(sin.total, con.total)
        assertEquals(sin.numeroTickets, con.numeroTickets)
        assertEquals(sin.iva, con.iva)
        assertEquals(sin.porPago, con.porPago)
        assertEquals(sin.porFamilia, con.porFamilia)
        assertEquals(sin.porZona, con.porZona)
        assertEquals(sin.porCamarero, con.porCamarero)
        assertEquals(sin.arqueo.ventasEfectivo, con.arqueo.ventasEfectivo)
        assertEquals(LineaResumen("A cuenta", 1, Cents(1000)), con.porPago.single { it.nombre == "A cuenta" })
    }

    @Test fun `la tarjeta manual sale en por pago y no entra en el esperado`() {
        val manual = venta(8, "c1", 8000, listOf(linea("l11", "cana", 1200)))
            .let { it.copy(pago = Pago(MetodoPago.TARJETA_MANUAL, Cents(1200), null, null)) }
        val r = resumen(listOf(v1, manual), emptyList())
        assertEquals(
            listOf(LineaResumen("Efectivo", 1, Cents(2000)), LineaResumen("Tarjeta (manual)", 1, Cents(1200))),
            r.porPago,
        )
        assertEquals(Cents(2000), r.arqueo.ventasEfectivo)
        assertEquals(Cents(17000), r.arqueo.esperado)
        assertEquals(Cents(3200), r.total)
    }

    @Test fun `sin cobros de fiado el bloque está vacío y no suma nada`() {
        val r = resumen(listOf(v1), emptyList())
        assertEquals(emptyList<LineaResumen>(), r.cobrosFiado)
        assertEquals(Cents.ZERO, r.arqueo.efectivoFiado)
    }

    @Test fun `un Z guardado antes, sin cobros de fiado, se lee con el bloque vacío y el mismo esperado`() {
        val r = resumen(listOf(v1, v2), listOf(entrada, salida))
        val json = Json.encodeToString(ResumenCaja.serializer(), r)
        assertFalse(json.contains("cobrosFiado"))
        assertFalse(json.contains("efectivoFiado"))
        val leido = Json.decodeFromString(ResumenCaja.serializer(), json)
        assertEquals(r, leido)
        assertEquals(emptyList<LineaResumen>(), leido.cobrosFiado)
        assertEquals(r.arqueo.esperado, leido.arqueo.esperado)
    }

    @Test fun `ida y vuelta por JSON con cobros de fiado`() {
        val r = conFiado(listOf(v1), listOf(fiadoEfectivo1, fiadoTarjeta))
        assertEquals(r, Json.decodeFromString(ResumenCaja.serializer(), Json.encodeToString(ResumenCaja.serializer(), r)))
    }

    @Test fun `el cierre y el recuento van y vienen por JSON`() {
        val c = Cierre(9000, "emp-1", Recuento.dePiezas(mapOf(100L to 3)), Cents(400), Cents(-100), MotivoDescuadre.OTRO, "x", 1)
        assertEquals(c, Json.decodeFromString(Cierre.serializer(), Json.encodeToString(Cierre.serializer(), c)))
    }
}
