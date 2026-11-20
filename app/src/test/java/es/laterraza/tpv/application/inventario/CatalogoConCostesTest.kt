package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.flow.first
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
}
