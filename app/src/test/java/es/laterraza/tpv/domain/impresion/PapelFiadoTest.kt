package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El papel con lo que debe un cliente, para revisarlo antes de pagar. */
class PapelFiadoTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val datos = DatosDetalleFiado(
        ts = Ejemplos.T0 + 86_400_000,
        cliente = "Pepe",
        deudas = listOf(
            DeudaImpresa(
                Ejemplos.T0, "T-000001", "Mesa I1 · Atendió Luis",
                listOf(LineaFiadoImpresa(1, "Caña", "Caña", false, Cents.of(1, 50))), Cents.of(1, 50), Cents.of(0, 50),
            ),
            DeudaImpresa(
                Ejemplos.T0 + 3_600_000, "T-000004", "Barra · Atendió Encargado",
                listOf(LineaFiadoImpresa(2, "Refresco", "Lata", false, Cents.of(4, 40))), Cents.of(4, 40), Cents.of(4, 40),
            ),
        ),
    )

    private fun papel(d: DatosDetalleFiado = datos, columnas: Int = 48) = maquetaDetalleFiado(d, Ejemplos.EMISOR, madrid, columnas)

    @Test
    fun `lleva cada ticket por fecha con sus productos, lo ya pagado y el total, y dice que no es factura`() {
        val t = papel().lineas(48)
        assertEquals(2, t.count { it.trim() == NO_ES_FACTURA })
        assertTrue(t.any { it.trim() == "Detalle de la deuda" })
        assertTrue(t.contains(fila("Cliente", "Pepe", 48)))
        val primera = t.indexOf(fila("09/10/2025 10:53", "T-000001", 48))
        assertEquals(
            listOf(
                "Mesa I1 · Atendió Luis", fila("1 x Caña", "1,50 €", 48), fila("Importe", "1,50 €", 48),
                fila("Ya pagado", "-1,00 €", 48), fila("Queda", "0,50 €", 48),
            ),
            t.subList(primera + 1, primera + 6),
        )
        val segunda = t.indexOf(fila("09/10/2025 11:53", "T-000004", 48))
        assertTrue(segunda > primera)
        assertTrue(t.contains(fila("2 x Refresco (Lata)", "4,40 €", 48)))
        assertTrue(t.contains(fila("TOTAL PENDIENTE", "4,90 €", 48)))
        assertFalse(t.any { it.contains("IVA") })
    }

    @Test
    fun `cabe en todos los anchos aunque los nombres sean largos`() {
        val largo = datos.copy(
            cliente = "Comunidad de Propietarios de la Calle Mayor",
            deudas = datos.deudas.map {
                it.copy(contexto = "Mesa Terraza 12 · Atendió Maximiliano de la Fuente", lineas = listOf(LineaFiadoImpresa(12, "Secreto ibérico a la brasa con patatas", "Media ración", true, Cents.of(120))))
            },
        )
        for (c in listOf(33, 42, 48)) papel(largo, c).lineas(c).forEach { assertTrue("«$it» en $c", it.length <= c) }
    }

    @Test
    fun `los datos van y vuelven del trabajo, y un texto ilegible da null`() {
        assertEquals(datos, DatosDetalleFiado.leer(datos.comoTexto()))
        assertNull(DatosDetalleFiado.leer("{"))
        assertNull(DatosDetalleFiado.leer(null))
    }
}
