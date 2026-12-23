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
        val conNumero = tarjeta.copy(numeroOperacion = "482913")
        assertEquals(conNumero, DatosJustificante.leer(conNumero.comoTexto()))
    }

    @Test
    fun `con número de operación lo lleva en la línea de la forma de pago`() {
        val t = lineas(tarjeta.copy(numeroOperacion = "482913"))
        assertTrue(t.contains(fila("Forma de pago", "Tarjeta (manual) · Op. 482913", 48)))
        assertFalse(lineas(tarjeta).any { it.contains("Op.") })
    }

    @Test
    fun `con un número largo en papel estrecho el número va debajo sin pasarse del ancho`() {
        val numero = "1".repeat(20)
        for (columnas in listOf(32, 48)) {
            val t = lineas(tarjeta.copy(numeroOperacion = numero), columnas = columnas)
            t.forEach { assertTrue("«$it» pasa de $columnas columnas", it.length <= columnas) }
            assertTrue(t.contains(fila("Forma de pago", "Tarjeta (manual)", columnas)))
            assertTrue(t.any { it.trim() == "Op. $numero" })
        }
    }

    @Test
    fun `los datos guardados antes del número se leen sin él`() {
        val antiguo = """{"numero":2,"ts":${Ejemplos.T0},"cliente":"Paco","importe":2000,"forma":"TARJETA_MANUAL",""" +
            """"entregado":null,"saldoPendiente":0,"cobradoPor":"Encargado","emisorId":null}"""
        val d = DatosJustificante.leer(antiguo)!!
        assertEquals(tarjeta, d)
        assertNull(d.numeroOperacion)
    }

    @Test
    fun `dice de qué tickets es lo que se paga, y uno guardado antes sale como entonces`() {
        val t = lineas(efectivo.copy(cubre = listOf(DeudaCubierta("T-000001", Cents.of(5)), DeudaCubierta("T-000003", Cents.of(15)))))
        val i = t.indexOf("Paga de")
        assertEquals(listOf(fila("  T-000001", "5,00 €", 48), fila("  T-000003", "15,00 €", 48)), t.subList(i + 1, i + 3))
        val viejo = efectivo.comoTexto().replace(",\"cubre\":[]", "")
        assertFalse(viejo.contains("cubre"))
        assertEquals(lineas(efectivo), lineas(DatosJustificante.leer(viejo)!!))
        assertFalse(lineas(efectivo).contains("Paga de"))
    }
}
