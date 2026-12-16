package es.laterraza.tpv.domain.impresion

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.emisor.SIN_DATOS_FISCALES
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.ZoneId

class TicketTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

    private fun qrDe(venta: Venta): String {
        val emisor = Ejemplos.EMISOR
        val snapshot = InstantaneaFiscal(
            venta = venta,
            emisor = emisor,
            sistema = IdentidadSif("Productor sintético", "X0000000T", "TPV", "01", "1.0", "test-1", true, false, false),
            cabeceraRemision = CabeceraRemision(DatosObligadoAeat(emisor.titular, emisor.nif), TipoRemision.VOLUNTARIA),
            encadenamiento = EncadenamientoFiscal(null),
            registroAlta = registroAltaDe(venta, emisor.nif, "", venta.ts),
            generadoTs = venta.ts,
        )
        return construirUrlVerificacion(
            QrFiscal.desde(snapshot),
            URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"),
        ).toASCIIString()
    }

    private fun parametros(url: String): Map<String, String> =
        URI(url).rawQuery.split("&").associate { parte ->
            val (clave, valor) = parte.split("=", limit = 2)
            clave to URLDecoder.decode(valor, StandardCharsets.UTF_8)
        }

    /** Dos cañas y un secreto en ración: 21,00 €, todo al 10 %. */
    private suspend fun cuentaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        return e.enviar(c.id, c.version)
    }

    private suspend fun venta(): Venta {
        val c = cuentaEnviada()
        return e.cobrar(c.id, c.version, Cents.of(50)).venta
    }

    @Test
    fun `la leyenda del QR lleva la frase oficial con su tilde`() {
        org.junit.Assert.assertEquals("Factura verificable en la sede electrónica de la AEAT · VERI*FACTU", LEYENDA_QR_FISCAL)
    }

    @Test
    fun `F2 fiscal imprime QR tributario y leyenda sin cambiar la presentacion simplificada`() = runTest {
        val venta = venta().let { it.copy(qrPayload = qrDe(it)) }
        val documento = maquetaTicket(
            venta,
            Ejemplos.EMISOR,
            madrid,
            48,
            datosFactura = venta.datosFactura,
            qrPayload = venta.qrPayload,
        )

        val urlQr = venta.qrPayload!!
        assertTrue(documento.bloques.any { it is Bloque.CodigoQr && it.url == urlQr })
        assertEquals(
            mapOf(
                "nif" to Ejemplos.EMISOR.nif,
                "numserie" to venta.ticket,
                "fecha" to registroAltaDe(venta, Ejemplos.EMISOR.nif, "", venta.ts).fechaExpedicion,
                "importe" to java.math.BigDecimal(venta.total.value).movePointLeft(2).toPlainString(),
            ),
            parametros(urlQr),
        )
        val lineas = documento.lineas(48)
        assertTrue(lineas.any { it.contains("Factura simplificada") })
        assertTrue(lineas.any { it.contains("QR tributario:") })
        assertTrue(lineas.any { it.contains("VERI*FACTU") })
        assertCabe(lineas)
    }

    @Test
    fun `F1 fiscal muestra tipo y destinatario y no conserva el aviso del limite`() = runTest {
        val destinatario = DestinatarioFiscal(
            nombreRazon = "Cliente Fiscal",
            domicilio = "Calle Sintetica 1",
            identificacion = IdentificacionDestinatario(nif = "X1234567L"),
        )
        val ventaBase = venta()
        val ventaSinQr = ventaBase.copy(
            serieId = "F",
            datosFactura = DatosFactura(TipoDocumentoFactura.COMPLETA_ART_6, destinatario),
        )
        val venta = ventaSinQr.copy(qrPayload = qrDe(ventaSinQr))
        val documento = maquetaTicket(
            venta,
            Ejemplos.EMISOR,
            madrid,
            48,
            datosFactura = venta.datosFactura,
            qrPayload = venta.qrPayload,
        )
        val lineas = documento.lineas(48)

        assertTrue(documento.bloques.any { it is Bloque.CodigoQr && it.url == venta.qrPayload })
        assertTrue(lineas.any { it.contains("Factura completa") })
        assertTrue(lineas.any { it.contains("Cliente Fiscal") })
        assertTrue(lineas.any { it.contains("Calle Sintetica 1") })
        assertTrue(lineas.any { it.contains("X1234567L") })
        assertFalse(lineas.any { it.contains("3.000") || it.contains("factura completa.") })
        assertEquals(
            mapOf(
                "nif" to Ejemplos.EMISOR.nif,
                "numserie" to venta.ticket,
                "fecha" to registroAltaDe(venta, Ejemplos.EMISOR.nif, "", venta.ts).fechaExpedicion,
                "importe" to java.math.BigDecimal(venta.total.value).movePointLeft(2).toPlainString(),
            ),
            parametros(venta.qrPayload!!),
        )
    }

    private fun assertCabe(lineas: List<String>, columnas: Int = 48) {
        lineas.forEach { assertTrue("«$it» pasa de $columnas columnas", it.length <= columnas) }
    }

    @Test
    fun `el ticket lleva número, fecha del bar, líneas, total, desglose y cambio`() = runTest {
        val t = maquetaTicket(venta(), Ejemplos.EMISOR, madrid, 48).lineas(48)

        assertTrue(t.contains(fila("Factura simplificada", "T-000001", 48)))
        // T0 es 2025-10-09T08:53:20Z: en Madrid, en horario de verano, las 10:53.
        assertTrue(t.contains("09/10/2025 10:53"))
        assertEquals(2, t.count { it == fila("1 x Caña", "1,50 €", 48) })
        assertTrue(t.contains(fila("1 x Secreto ibérico (Ración)", "18,00 €", 48)))
        assertTrue(t.contains(fila("TOTAL", "21,00 €", 48)))
        assertTrue(t.any { it.startsWith("10 %") && it.contains("19,09 €") && it.endsWith("1,91 €") })
        assertTrue(t.contains(fila("Entregado", "50,00 €", 48)))
        assertTrue(t.contains(fila("Cambio", "29,00 €", 48)))
        assertTrue(t.any { it.trim() == "NIF: 12345678Z" })
        assertCabe(t)
    }

    @Test
    fun `el ticket lleva arriba los datos del bar y debajo la raya`() = runTest {
        val t = maquetaTicket(venta(), Ejemplos.EMISOR, madrid, 48).lineas(48)
        assertEquals(Ejemplos.EMISOR.lineasCabecera(48), t.take(6))
        assertEquals("-".repeat(48), t[6])
    }

    @Test
    fun `sin datos del bar el ticket y la precuenta dicen que faltan`() = runTest {
        val t = maquetaTicket(venta(), null, madrid, 48).lineas(48)
        assertEquals(SIN_DATOS_FISCALES, t.first().trim())
        assertEquals("-".repeat(48), t[1])
        assertCabe(t)

        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = maquetaPrecuenta(c, "Mesa I1", c.abiertaTs, null, madrid, 48).lineas(48)
        assertEquals(SIN_DATOS_FISCALES, p.first().trim())
    }

    @Test
    fun `el aviso de los 3000 euros para el papel cabe en las 48 columnas`() {
        assertCabe(listOf(AVISO_LIMITE_PAPEL))
    }

    @Test
    fun `la precuenta dice que no es factura, no tiene número y no enseña lo anulado`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        val ensalada = c.lineas.last().id
        c = e.anularLinea(c.id, c.version, ensalada, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        e.configurarCaja()
        c = e.precuenta(c.id, c.version).cuenta

        val p = maquetaPrecuenta(c, "Mesa I1", c.precuentaTs!!, Ejemplos.EMISOR, madrid, 48).lineas(48)

        assertEquals(2, p.count { it.trim() == "*** NO ES FACTURA ***" })
        assertTrue(p.contains(fila("Precuenta", "Mesa I1", 48)))
        assertTrue(p.contains(fila("1 x Caña", "1,50 €", 48)))
        assertFalse(p.any { it.contains("Ensalada") })
        assertFalse(p.any { it.contains("T-0") || it.contains("Factura simplificada") })
        assertTrue(p.contains(fila("TOTAL", "1,50 €", 48)))
        assertCabe(p)
    }

    @Test
    fun `una invitación sale a cero y marcada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.almacenPin.pin = "1234"
        c = e.invitar(c.id, c.version, c.lineas.single().id, "Cliente habitual", pin = "1234")
        c = e.enviar(c.id, c.version)
        val t = maquetaTicket(e.cobrar(c.id, c.version, Cents.ZERO).venta, Ejemplos.EMISOR, madrid, 48).lineas(48)
        assertTrue(t.contains(fila("1 x Caña (invitación)", "0,00 €", 48)))
    }

    @Test
    fun `un cobro con tarjeta manual dice Pagado con tarjeta y no lleva entregado ni cambio`() = runTest {
        val c = cuentaEnviada()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null)
        val t = maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48).lineas(48)
        assertTrue(t.any { it.trim() == "Pagado con tarjeta" })
        assertFalse(t.any { it.contains("Entregado") || it.contains("Cambio") })
        assertFalse(t.any { it.contains("Op.") })
        assertCabe(t)
    }

    @Test
    fun `un cobro con tarjeta manual y número lleva el número de operación`() = runTest {
        val c = cuentaEnviada()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, "482913")
        val t = maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, numeroOperacion = "482913").lineas(48)
        assertTrue(t.any { it.trim() == "Pagado con tarjeta · Op. 482913" })
        assertCabe(t)
        // En papel estrecho, con el número más largo, se parte sin pasarse del ancho.
        val estrecho = maquetaTicket(venta, Ejemplos.EMISOR, madrid, 32, numeroOperacion = "1".repeat(20)).lineas(32)
        assertTrue(estrecho.all { it.length <= 32 })
        assertTrue(estrecho.any { it.contains("Op. " + "1".repeat(20)) })
    }

    @Test
    fun `un cobro con tarjeta integrada lleva el código de la operación, o solo Pagado con tarjeta`() = runTest {
        val venta = venta().let { it.copy(pago = Pago(MetodoPago.TARJETA, it.total, null, null)) }
        val conCodigo = maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, numeroOperacion = "TX123").lineas(48)
        assertTrue(conCodigo.any { it.trim() == "Pagado con tarjeta · Op. TX123" })
        assertFalse(conCodigo.any { it.contains("Entregado") || it.contains("Cambio") })
        assertCabe(conCodigo)
        val sinCodigo = maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48).lineas(48)
        assertTrue(sinCodigo.any { it.trim() == "Pagado con tarjeta" })
        assertFalse(sinCodigo.any { it.contains("Op.") })
    }

    @Test
    fun `un nombre largo se corta para que quepa el importe`() {
        val f = fila("x".repeat(60), "1.234,00 €", 48)
        assertEquals(48, f.length)
        assertTrue(f.endsWith(" 1.234,00 €"))
        assertTrue(f.contains("…"))
    }

    private val emisor = Ejemplos.EMISOR
    private val zona = madrid

    private suspend fun cobrarUnaCana(): Venta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `la copia lleva COPIA arriba y el mismo número`() = runTest {
        val venta = cobrarUnaCana()
        val l = maquetaTicket(venta, emisor, zona, 48, copia = true).lineas(48)
        assertTrue(l.any { it.trim() == "COPIA" })
        assertEquals(1, l.count { "T-000001" in it })
    }

    @Test
    fun `el ticket cabe en 42, 40 y 33 columnas`() = runTest {
        val venta = cobrarUnaCana()
        for (c in listOf(42, 40, 33)) {
            val l = maquetaTicket(venta, emisor, zona, c).lineas(c)
            assertTrue("$c: ${l.filter { it.length > c }}", l.all { it.length <= c })
        }
    }

    @Test
    fun `lineas centra el doble ancho por el ancho que ocupa y la raya llena la fila`() {
        val d = Documento(listOf(Bloque.Texto("AB", Estilo(dobleAncho = true, centrado = true)), Bloque.Raya, Bloque.Salto, Bloque.Corte, Bloque.Cajon))
        assertEquals(listOf("   AB", "-".repeat(10), ""), d.lineas(10))
    }

    @Test
    fun `el ticket termina cortando`() = runTest {
        assertEquals(Bloque.Corte, maquetaTicket(cobrarUnaCana(), emisor, zona, 48).bloques.last())
    }

    @Test
    fun `el ticket a cuenta lleva A cuenta y el nombre del cliente, sin entregado ni cambio`() = runTest {
        val venta = cobrarUnaCana().copy(
            pago = Pago(MetodoPago.A_CUENTA, Cents(150), Cents(500), Cents(350)),
            clienteNombre = "Pepe",
        )
        val t = maquetaTicket(venta, emisor, zona, 48).lineas(48)
        assertTrue(t.contains("A cuenta: Pepe"))
        assertFalse(t.any { it.contains("Entregado") })
        assertFalse(t.any { it.contains("Cambio") })
        assertCabe(t)
    }

    @Test
    fun `un nombre largo en el ticket a cuenta se parte sin salirse del papel`() = runTest {
        val venta = cobrarUnaCana().copy(
            pago = Pago(MetodoPago.A_CUENTA, Cents(150), null, null),
            clienteNombre = "Francisco Javier de la Santísima Trinidad",
        )
        val t = maquetaTicket(venta, emisor, zona, 32).lineas(32)
        val i = t.indexOfFirst { it.startsWith("A cuenta: ") }
        assertTrue(i >= 0)
        assertEquals("A cuenta: Francisco Javier de la Santísima Trinidad", (t[i] + " " + t[i + 1]).trim())
        assertCabe(t, 32)
    }

    @Test
    fun `un ticket a cuenta sin nombre guardado dice solo A cuenta`() = runTest {
        val venta = cobrarUnaCana().copy(pago = Pago(MetodoPago.A_CUENTA, Cents(150), null, null), clienteNombre = null)
        assertTrue(maquetaTicket(venta, emisor, zona, 48).lineas(48).contains("A cuenta"))
    }
}
