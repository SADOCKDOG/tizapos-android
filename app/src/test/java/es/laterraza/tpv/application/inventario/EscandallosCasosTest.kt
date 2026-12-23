package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.LineaVendida
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guardar la referencia a inventario es cosa de `GuardarPlato`: sus reglas están en `EdicionCartaCasosTest`. */
class EscandallosCasosTest {

    private val e = Escenario()
    private val consultar = ConsultarEscandallos(e.escandallos)

    @Test
    fun `consultar observa los escandallos de todos los formatos`() = runTest {
        val lineas = listOf(LineaEscandallo("stk-barril", Milesimas(200)))
        e.escandallos.guardar("fmt-cana", lineas)
        assertEquals(mapOf("fmt-cana" to lineas), consultar.observar().first())
    }

    @Test
    fun `el Registro guarda el rendimiento solo si no es el 100, y lo ya guardado se sigue leyendo`() {
        val lineas = listOf(LineaEscandallo("stk-patata", Milesimas(250), 800), LineaEscandallo("stk-sal", Milesimas(5)))
        assertEquals("stk-patata=250@800,stk-sal=5", datosEscandallo(lineas))
        assertEquals(lineas, leerDatosEscandallo("stk-patata=250@800,stk-sal=5"))
        assertEquals(listOf(LineaEscandallo("a@b", Milesimas(200))), leerDatosEscandallo("a@b=200"))
        assertEquals(listOf(LineaEscandallo("a=b@c", Milesimas(250), 800)), leerDatosEscandallo("a=b@c=250@800"))
        // Lo que no se entiende se salta.
        assertEquals(listOf(LineaEscandallo("stk-sal", Milesimas(5))), leerDatosEscandallo("stk-patata=250@x,stk-ajo=@800,stk-sal=5"))
    }

    // --- El coste de cada venta ---

    /** Vende [cantidad] cañas, que gastan 1 ud del refresco cada una, en dos líneas si se puede. */
    private suspend fun vender(cantidad: Int, stock: StockRepository = e.stock): MovimientoStock {
        e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(REFRESCO, Milesimas(1_000))))
        e.reloj.ts += 1_000
        val id = "venta-${e.reloj.ts}"
        val venta = Venta(
            id, "T", 1, "cuenta-x", e.reloj.ts, "emp-1", "disp-1", emptyList(), Pago(MetodoPago.EFECTIVO, Cents.ZERO, null, null),
        )
        val lineas = listOf(1, cantidad - 1).filter { it > 0 }.map { LineaVendida("fmt-cana", it, anulada = false) }
        DescontarVenta(stock, e.escandallos, e.ids)(venta, lineas, e.reloj.ts, e.jornada.de(e.reloj.ts), "emp-1")
        return e.stock.guardados.single { it.ventaId == id }
    }

    @Test
    fun `la venta guarda el coste medio de antes de descontar, también si se lleva lo último`() = runTest {
        e.stock.conDosCompras(REFRESCO)
        val m = vender(20)
        assertEquals(Milesimas(-20_000), m.cantidad)
        assertEquals(Cents.of(1, 50), m.costeUnitario)
    }

    @Test
    fun `lo que se vende a 0 o en negativo guarda el coste de la última compra`() = runTest {
        e.stock.conDosCompras(REFRESCO)
        vender(20)
        assertEquals(Cents.of(2), vender(1).costeUnitario)
        assertEquals(Milesimas(-1_000), e.stock.existencias(REFRESCO))
        assertEquals(Cents.of(2), vender(1).costeUnitario)
    }

    @Test
    fun `un producto sin coste, o del que no se puede saber, se descuenta con coste 0`() = runTest {
        e.stock.insertar(ProductoStock(REFRESCO, "Refresco", UnidadStock.UD, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
        assertEquals(Cents.ZERO, vender(1).costeUnitario)

        val sinDato = object : StockRepository by e.stock {
            override suspend fun costeActual(productoId: String): Cents? = null
        }
        assertEquals(Cents.ZERO, vender(1, sinDato).costeUnitario)
    }

    @Test
    fun `el coste de cada producto se lee una sola vez por venta`() = runTest {
        e.stock.conDosCompras(REFRESCO)
        val leidos = mutableListOf<String>()
        val contado = object : StockRepository by e.stock {
            override suspend fun costeActual(productoId: String) = e.stock.costeActual(productoId).also { leidos += productoId }
        }
        vender(3, contado)
        assertEquals(listOf(REFRESCO), leidos)
    }

    private companion object {
        const val REFRESCO = "stk-refresco"
    }
}
