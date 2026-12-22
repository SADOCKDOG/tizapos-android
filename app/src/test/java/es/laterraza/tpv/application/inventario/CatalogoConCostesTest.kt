package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * El coste de cada formato de la carta: con escandallo, el calculado con el coste actual del stock; sin él, el
 * manual. Lo que se pide fotografía el coste de ese momento.
 */
class CatalogoConCostesTest {

    private val e = Escenario()

    private val lechuga = ProductoStock("st-lechuga", "Lechuga", UnidadStock.UD, Cents(60), null, true, Ejemplos.T0)
    private val aceite = ProductoStock("st-aceite", "Aceite", UnidadStock.L, Cents(450), null, true, Ejemplos.T0)

    /** La ensalada (coste manual 2,40 €) con 1 lechuga y 0,015 L de aceite: 60 + 6,75 = 66,75 → 0,67 €. */
    private suspend fun ensaladaConEscandallo() {
        e.stock.insertar(lechuga)
        e.stock.insertar(aceite)
        e.escandallos.guardar(
            "fmt-ensalada",
            listOf(LineaEscandallo(lechuga.id, Milesimas(1_000)), LineaEscandallo(aceite.id, Milesimas(15))),
        )
    }

    private fun Carta.costeDe(formatoId: String): Cents? =
        productos.flatMap { it.formatos }.single { it.id == formatoId }.coste

    @Test
    fun `un formato con escandallo trae el coste calculado y no el manual`() = runTest {
        ensaladaConEscandallo()

        assertEquals(Cents(67), e.catalogoConCostes.producto(Ejemplos.ENSALADA.id)!!.formatos.single().coste)
        assertEquals(Cents(67), e.catalogoConCostes.observarCarta().first().costeDe("fmt-ensalada"))
    }

    @Test
    fun `al cambiar el coste del producto de stock la siguiente lectura trae el nuevo`() = runTest {
        ensaladaConEscandallo()
        e.stock.actualizar(aceite.copy(coste = Cents(500)))

        // 60 + 0,015 × 500 = 67,5 → 0,68 €.
        assertEquals(Cents(68), e.catalogoConCostes.producto(Ejemplos.ENSALADA.id)!!.formatos.single().coste)
        assertEquals(Cents(68), e.catalogoConCostes.observarCarta().first().costeDe("fmt-ensalada"))
    }

    @Test
    fun `el coste de la carta cuenta lo que se pierde al limpiar`() = runTest {
        e.stock.insertar(aceite)
        e.escandallos.guardar("fmt-ensalada", listOf(LineaEscandallo(aceite.id, Milesimas(250), 800)))
        // 0,313 L × 4,50 € = 1,4085 €; con la limpia serían 1,13 €.
        assertEquals(Cents(141), e.catalogoConCostes.producto(Ejemplos.ENSALADA.id)!!.formatos.single().coste)
        assertEquals(Cents(141), e.catalogoConCostes.observarCarta().first().costeDe("fmt-ensalada"))
    }

    @Test
    fun `un formato sin escandallo conserva su coste manual`() = runTest {
        ensaladaConEscandallo()
        e.escandallos.guardar("fmt-ensalada", emptyList())

        assertEquals(Cents.of(2, 40), e.catalogoConCostes.producto(Ejemplos.ENSALADA.id)!!.formatos.single().coste)
        val carta = e.catalogoConCostes.observarCarta().first()
        assertEquals(Cents.of(2, 40), carta.costeDe("fmt-ensalada"))
        assertNull(carta.costeDe("fmt-secreto-plato"))
        assertNull(e.catalogoConCostes.producto(Ejemplos.CANA.id)!!.formatos.single().coste)
    }

    @Test
    fun `solo cambia el formato que tiene escandallo`() = runTest {
        e.stock.insertar(aceite)
        e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(aceite.id, Milesimas(20))))

        val secreto = e.catalogoConCostes.producto(Ejemplos.SECRETO.id)!!
        assertEquals(listOf(null, Cents(9)), secreto.formatos.map { it.coste })
        // Lo demás del plato y de sus formatos, como estaba.
        assertEquals(Ejemplos.SECRETO.formatos.map { it.copy(coste = null) }, secreto.formatos.map { it.copy(coste = null) })
        assertEquals(Ejemplos.SECRETO.copy(formatos = secreto.formatos), secreto)
    }

    @Test
    fun `lo ya pedido conserva su coste y lo nuevo fotografía el actual`() = runTest {
        ensaladaConEscandallo()
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val v1 = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")

        e.stock.actualizar(aceite.copy(coste = Cents(500)))
        val v2 = e.anadir(c.id, v1.version, Ejemplos.ENSALADA.id, "fmt-ensalada")

        assertEquals(listOf(Cents(67), Cents(68)), v2.lineas.map { it.costeUnitario })
    }

    @Test
    fun `la comandera fotografía el coste calculado de cada envío`() = runTest {
        ensaladaConEscandallo()
        val paco = Actor("emp-paco", "dev-movil")
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val ensalada = { id: String -> LineaBorrador(id, Ejemplos.ENSALADA.id, "fmt-ensalada", 1, null) }

        val primera = e.enviarDesdeComandera(c.id, listOf(ensalada("l-1")), paco)
        assertEquals(listOf(Cents(67)), primera.lineas.map { it.costeUnitario })

        e.stock.actualizar(aceite.copy(coste = Cents(500)))
        val segunda = e.enviarDesdeComandera(c.id, listOf(ensalada("l-2")), paco)

        assertEquals(listOf("l-1", "l-2"), segunda.lineas.map { it.id })
        assertEquals(listOf(Cents(67), Cents(68)), segunda.lineas.map { it.costeUnitario })
    }

    /** La ensalada con 1 ud de un refresco comprado a 1,00 y a 2,00 €: 1,50 € de media. */
    private suspend fun ensaladaConRefresco() {
        e.stock.conDosCompras(REFRESCO)
        e.escandallos.guardar("fmt-ensalada", listOf(LineaEscandallo(REFRESCO, Milesimas(1_000))))
    }

    private suspend fun entrada(cantidad: Long, coste: Cents) = e.comoEncargado {
        EntradaDeMercancia(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(REFRESCO, Milesimas(cantidad), coste, null)
    }

    @Test
    fun `la carta y la línea que se pide llevan el coste medio, no el de la última compra`() = runTest {
        ensaladaConRefresco()
        assertEquals(Cents.of(1, 50), e.catalogoConCostes.producto(Ejemplos.ENSALADA.id)!!.formatos.single().coste)
        assertEquals(Cents.of(1, 50), e.catalogoConCostes.observarCarta().first().costeDe("fmt-ensalada"))

        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val pedida = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        assertEquals(Cents.of(1, 50), pedida.lineas.single().costeUnitario)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `una venta no reemite la carta, y una entrada solo si cambia el coste medio`() = runTest {
        e.abrirCaja()
        ensaladaConRefresco()
        val costes = mutableListOf<Cents?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            e.catalogoConCostes.observarCarta().collect { costes += it.costeDe("fmt-ensalada") }
        }
        assertEquals(listOf(Cents.of(1, 50)), costes)

        e.reloj.ts += 1_000
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, entregado = Cents.of(10))
        assertEquals(Milesimas(19_000), e.stock.existencias(REFRESCO))
        assertEquals(listOf(Cents.of(1, 50)), costes)

        // 19 a 1,50 € y 19 a 2,00 €, que ya era lo que costó la última compra: 1,75 €.
        e.reloj.ts += 1_000
        entrada(19_000, Cents.of(2))
        assertEquals(listOf(Cents.of(1, 50), Cents.of(1, 75)), costes)

        // Otra que deja la media donde estaba no la reemite, aunque cambie el coste de la última compra.
        e.reloj.ts += 1_000
        entrada(1_000, Cents.of(1, 75))
        assertEquals(listOf(Cents.of(1, 50), Cents.of(1, 75)), costes)
    }

    private companion object {
        const val REFRESCO = "stk-refresco"
    }
}
