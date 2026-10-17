package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.emisor.SIN_DATOS_FISCALES
import es.laterraza.tpv.domain.impresion.fila
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class MaquetaTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val e = Escenario()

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

    private fun assertCabe(lineas: List<String>) {
        lineas.forEach { assertTrue("«$it» pasa de $ANCHO_PAPEL columnas", it.length <= ANCHO_PAPEL) }
    }

    @Test
    fun `el ticket lleva número, fecha del bar, líneas, total, desglose y cambio`() = runTest {
        val t = maquetaTicket(venta(), Ejemplos.EMISOR, madrid)

        assertTrue(t.contains(fila("Factura simplificada", "T-000001", ANCHO_PAPEL)))
        // T0 es 2025-10-09T08:53:20Z: en Madrid, en horario de verano, las 10:53.
        assertTrue(t.contains("09/10/2025 10:53"))
        assertEquals(2, t.count { it == fila("1 x Caña", "1,50 €", ANCHO_PAPEL) })
        assertTrue(t.contains(fila("1 x Secreto ibérico (Ración)", "18,00 €", ANCHO_PAPEL)))
        assertTrue(t.contains(fila("TOTAL", "21,00 €", ANCHO_PAPEL)))
        assertTrue(t.any { it.startsWith("10 %") && it.contains("19,09 €") && it.endsWith("1,91 €") })
        assertTrue(t.contains(fila("Entregado", "50,00 €", ANCHO_PAPEL)))
        assertTrue(t.contains(fila("Cambio", "29,00 €", ANCHO_PAPEL)))
        assertTrue(t.any { it.trim() == "NIF: 12345678Z" })
        assertCabe(t)
    }

    @Test
    fun `el ticket lleva arriba los datos del bar y debajo la raya`() = runTest {
        val t = maquetaTicket(venta(), Ejemplos.EMISOR, madrid)
        assertEquals(Ejemplos.EMISOR.lineasCabecera(ANCHO_PAPEL), t.take(6))
        assertEquals("-".repeat(ANCHO_PAPEL), t[6])
    }

    @Test
    fun `sin datos del bar el ticket y la precuenta dicen que faltan`() = runTest {
        val t = maquetaTicket(venta(), null, madrid)
        assertEquals(SIN_DATOS_FISCALES, t.first().trim())
        assertEquals("-".repeat(ANCHO_PAPEL), t[1])
        assertCabe(t)

        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = maquetaPrecuenta(c, "Mesa I1", c.abiertaTs, null, madrid)
        assertEquals(SIN_DATOS_FISCALES, p.first().trim())
    }

    @Test
    fun `el aviso de los 3000 euros para el papel cabe en las 42 columnas`() {
        assertCabe(listOf(AVISO_LIMITE_PAPEL))
    }

    @Test
    fun `la precuenta dice que no es factura, no tiene número y no enseña lo anulado`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        val ensalada = c.lineas.last().id
        c = e.anularLinea(c.id, c.version, ensalada, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        c = e.precuenta(c.id, c.version).cuenta

        val p = maquetaPrecuenta(c, "Mesa I1", c.precuentaTs!!, Ejemplos.EMISOR, madrid)

        assertEquals(2, p.count { it.trim() == "*** NO ES FACTURA ***" })
        assertTrue(p.contains(fila("Precuenta", "Mesa I1", ANCHO_PAPEL)))
        assertTrue(p.contains(fila("1 x Caña", "1,50 €", ANCHO_PAPEL)))
        assertFalse(p.any { it.contains("Ensalada") })
        assertFalse(p.any { it.contains("T-0") || it.contains("Factura simplificada") })
        assertTrue(p.contains(fila("TOTAL", "1,50 €", ANCHO_PAPEL)))
        assertCabe(p)
    }

    @Test
    fun `una invitación sale a cero y marcada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.almacenPin.pin = "1234"
        c = e.invitar(c.id, c.version, c.lineas.single().id, "Cliente habitual", pin = "1234")
        c = e.enviar(c.id, c.version)
        val t = maquetaTicket(e.cobrar(c.id, c.version, Cents.ZERO).venta, Ejemplos.EMISOR, madrid)
        assertTrue(t.contains(fila("1 x Caña (invitación)", "0,00 €", ANCHO_PAPEL)))
    }

    @Test
    fun `un nombre largo se corta para que quepa el importe`() {
        val f = fila("x".repeat(60), "1.234,00 €", ANCHO_PAPEL)
        assertEquals(ANCHO_PAPEL, f.length)
        assertTrue(f.endsWith(" 1.234,00 €"))
        assertTrue(f.contains("…"))
    }
}
