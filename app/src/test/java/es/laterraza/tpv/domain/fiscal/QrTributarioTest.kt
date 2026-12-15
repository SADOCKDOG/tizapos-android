package es.laterraza.tpv.domain.fiscal

import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class QrTributarioTest {
    private val base = URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR")

    @Test
    fun `url contiene los cuatro valores decodificados exactamente`() {
        val url = construirUrlVerificacion(
            QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(1234)),
            base,
        )
        val parametros = url.rawQuery.split("&").associate { parte ->
            val (k, v) = parte.split("=", limit = 2)
            k to URLDecoder.decode(v, StandardCharsets.UTF_8)
        }
        assertEquals(
            mapOf("nif" to "B12345678", "numserie" to "T-000001", "fecha" to "09-12-2026", "importe" to "12.34"),
            parametros,
        )
    }

    @Test
    fun `codifica una sola vez acentos espacios y caracteres reservados`() {
        val url = construirUrlVerificacion(
            QrFiscal("B12345678", "T/á?&", "09-12-2026", Cents.ZERO),
            base,
        )
        assertEquals(
            "nif=B12345678&numserie=T/á?&",
            URLDecoder.decode(url.rawQuery.substringBefore("&fecha="), StandardCharsets.UTF_8),
        )
        assertEquals("importe=0.00", url.rawQuery.substringAfterLast("&"))
    }

    @Test
    fun `valores QR salen de la instantanea y no de la ficha vigente`() {
        val venta = Venta(
            id = "v-1",
            serieId = "T",
            numero = 1,
            cuentaId = "c-1",
            ts = 1_798_800_000_000,
            empleadoId = "e-1",
            dispositivoId = "d-1",
            lineas = listOf(
                LineaVenta("l-1", "p-1", "f-1", "Producto", "Unidad", 1, Cents(1234), null, VatRate(10), false),
            ),
            pago = Pago.efectivo(Cents(1234), Cents(1234)),
        )
        val registro = RegistroAlta("B12345678", "T-000001", "09-12-2026", "F2", "1.12", "12.34", "", "2026-12-09T12:00:00+01:00")
        val instantanea = InstantaneaFiscal(
            venta = venta,
            emisor = Emisor("old", null, "Titular", "ANTERIOR", null, null, null, 0, "e-1"),
            sistema = IdentidadSif("Productor", "X0000000T", "Sistema", "1", "1.0", "inst-1", true, false, false),
            cabeceraRemision = CabeceraRemision(DatosObligadoAeat("Titular", "B12345678"), TipoRemision.VOLUNTARIA),
            encadenamiento = EncadenamientoFiscal(null),
            registroAlta = registro,
            generadoTs = 1,
        )

        assertEquals(QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(1234)), QrFiscal.desde(instantanea))
    }

    @Test
    fun `rechaza base no segura`() {
        assertThrows(IllegalArgumentException::class.java) {
            construirUrlVerificacion(QrFiscal("B12345678", "T-1", "09-12-2026", Cents.ZERO), URI("http://example.test/"))
        }
    }

    @Test
    fun `rechaza base HTTPS que no sea el servicio AEAT permitido`() {
        assertThrows(IllegalArgumentException::class.java) {
            construirUrlVerificacion(
                QrFiscal("B12345678", "T-1", "09-12-2026", Cents.ZERO),
                URI("https://example.test/wlpl/TIKE-CONT/ValidarQR"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            construirUrlVerificacion(
                QrFiscal("B12345678", "T-1", "09-12-2026", Cents.ZERO),
                URI("https://www2.agenciatributaria.gob.es/wlpl/TIKE-CONT/ValidarQR"),
            )
        }
    }

    @Test
    fun `la URL solo corresponde con los cuatro parámetros exactos de la instantanea`() {
        val qr = QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(1234))
        val url = construirUrlVerificacion(qr, base).toASCIIString()

        assertTrue(urlVerificacionCorresponde(url, qr))
        assertFalse(urlVerificacionCorresponde(url.replace("12.34", "99.99"), qr))
        assertFalse(urlVerificacionCorresponde("$url&importe=12.34", qr))
        assertFalse(urlVerificacionCorresponde(url.substringBefore("&fecha="), qr))
        assertFalse(urlVerificacionCorresponde(url.replace("prewww2.aeat.es", "example.test"), qr))
    }

    @Test
    fun `rechaza datos QR con forma incompatible con el contrato`() {
        val urlValida = construirUrlVerificacion(
            QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(1234)),
            base,
        ).toASCIIString()

        assertFalse(urlVerificacionCorresponde(urlValida, QrFiscal("B123", "T-000001", "09-12-2026", Cents(1234))))
        assertFalse(urlVerificacionCorresponde(urlValida, QrFiscal("B12345678", "T-000001", "31-02-2026", Cents(1234))))
        assertFalse(urlVerificacionCorresponde(urlValida, QrFiscal("B12345678", "", "09-12-2026", Cents(1234))))
        assertFalse(urlVerificacionCorresponde(urlValida, QrFiscal("B12345678", "T".repeat(61), "09-12-2026", Cents(1234))))
        assertFalse(urlVerificacionCorresponde(urlValida.replace("12.34", "-12.34"), QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(-1234))))
        assertThrows(IllegalArgumentException::class.java) {
            construirUrlVerificacion(
                QrFiscal("B12345678", "T-000001", "09-12-2026", Cents(-1234)),
                base,
            )
        }
    }
}
