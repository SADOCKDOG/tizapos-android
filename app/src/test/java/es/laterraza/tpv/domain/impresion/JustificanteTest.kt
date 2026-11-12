package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class JustificanteTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    // T0 es 2025-10-09T08:53:20Z: en Madrid, las 10:53.
    private val efectivo = DatosJustificante(
        numero = 1,
        ts = Ejemplos.T0,
        cliente = "Paco",
        importe = Cents.of(20),
        forma = MetodoPago.EFECTIVO,
        entregado = Cents.of(50),
        saldoPendiente = Cents.of(5, 50),
        cobradoPor = "Encargado",
        emisorId = null,
    )

    private val tarjeta = efectivo.copy(numero = 2, forma = MetodoPago.TARJETA_MANUAL, entregado = null, saldoPendiente = Cents.ZERO)

    private fun lineas(d: DatosJustificante, columnas: Int = 48, copia: Boolean = false) =
        maquetaJustificante(d, Ejemplos.EMISOR, madrid, columnas, copia).lineas(columnas)

    @Test
    fun `el número sale como P-000001`() {
        assertEquals("P-000001", numeroJustificante(1))
        assertEquals("P-000123", numeroJustificante(123))
        assertEquals("P-1234567", numeroJustificante(1_234_567))
    }

    @Test
    fun `lleva los datos del bar, el título, el número, la fecha, el cliente, el importe, la forma, el saldo y quién cobró`() {
        val t = lineas(efectivo)
        assertTrue(t.any { it.trim() == "NIF: 12345678Z" })
        assertTrue(t.any { it.trim() == "Justificante de pago (no es factura)" })
        assertTrue(t.contains(fila("Número", "P-000001", 48)))
        assertTrue(t.contains("09/10/2025 10:53"))
        assertTrue(t.contains(fila("Cliente", "Paco", 48)))
        assertTrue(t.contains(fila("Importe", "20,00 €", 48)))
        assertTrue(t.contains(fila("Forma de pago", "Efectivo", 48)))
        assertTrue(t.contains(fila("Entregado", "50,00 €", 48)))
        assertTrue(t.contains(fila("Cambio", "30,00 €", 48)))
        assertTrue(t.contains(fila("Saldo pendiente", "5,50 €", 48)))
        assertTrue(t.contains(fila("Cobrado por", "Encargado", 48)))
        assertFalse(t.any { it.contains("Factura simplificada") })
        assertFalse(t.any { it.contains("IVA") })
    }

    @Test
    fun `con tarjeta manual no lleva entregado ni cambio`() {
        val t = lineas(tarjeta)
        assertTrue(t.contains(fila("Número", "P-000002", 48)))
        assertTrue(t.contains(fila("Forma de pago", "Tarjeta (manual)", 48)))
        assertTrue(t.contains(fila("Saldo pendiente", "0,00 €", 48)))
        assertFalse(t.any { it.startsWith("Entregado") || it.startsWith("Cambio") })
    }

    @Test
    fun `la copia sale igual que el original con COPIA arriba`() {
        val original = lineas(efectivo)
        val copia = lineas(efectivo, copia = true)
        assertFalse(original.any { it.trim() == "COPIA" })
        assertEquals("COPIA", copia.first().trim())
        assertEquals(original, copia.drop(2))
    }

    @Test
    fun `a 32 columnas todo cabe y el título se parte sin perder palabras`() {
        val t = lineas(efectivo.copy(cliente = "Francisco Javier de la Santísima Trinidad"), columnas = 32)
        t.forEach { assertTrue("«$it» pasa de 32 columnas", it.length <= 32) }
        val titulo = t.map { it.trim() }.filter { it.startsWith("Justificante") || it.endsWith("factura)") }
        assertEquals("Justificante de pago (no es factura)", titulo.joinToString(" "))
    }

    @Test
    fun `termina con corte y no abre el cajón`() {
        val d = maquetaJustificante(efectivo, Ejemplos.EMISOR, madrid, 48)
        assertEquals(Bloque.Corte, d.bloques.last())
        assertFalse(d.bloques.contains(Bloque.Cajon))
    }

    @Test
    fun `los datos van y vienen por el texto del trabajo`() {
        assertEquals(efectivo, DatosJustificante.leer(efectivo.comoTexto()))
        assertEquals(tarjeta, DatosJustificante.leer(tarjeta.comoTexto()))
        assertNull(DatosJustificante.leer("no es JSON"))
        assertNull(DatosJustificante.leer(null))
    }
}
