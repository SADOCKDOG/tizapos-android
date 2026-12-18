package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.data.inventario.leerFicheroGeneros
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La importación de géneros (spec fase 5 entrega 5, §5.2): vista previa e importación. */
class ImportarGenerosTest {

    private val e = Escenario()
    private val stock = e.stock

    /** La fuente con el texto que se le dé; `null` es «no hay fichero». */
    private class FuenteFalsa(var texto: String?) : FuenteGeneros {
        override suspend fun leer(): String? = texto
    }

    private fun fichero(vararg generos: Pair<String, String>) = buildString {
        append("""{"version":1,"generos":[""")
        append(generos.joinToString(",") { (n, u) -> """{"nombre":"$n","unidad":"$u"}""" })
        append("]}")
    }

    private val tresGeneros = fichero("Harina" to "KG", "Aceite" to "L", "Latas de atún" to "UD")
    private val fuente = FuenteFalsa(tresGeneros)
    private val alta = AltaProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
    private val previsualizar = PrevisualizarGeneros(fuente, stock, e.sesion, LectorGeneros(::leerFicheroGeneros))
    private val importar = ImportarGeneros(alta, e.sesion)

    private suspend fun vistaPrevia() = e.comoEncargado { previsualizar() }

    @Test
    fun `sin fichero la vista previa dice que no lo hay`() = runTest {
        fuente.texto = null
        assertEquals(ResultadoVistaPrevia.SinFichero, vistaPrevia())
    }

    @Test
    fun `un fichero roto da sus errores y no escribe nada`() = runTest {
        fuente.texto = fichero("Harina" to "KG", "Aceite" to "litros")
        val r = vistaPrevia() as ResultadoVistaPrevia.NoValido
        assertTrue(r.errores.isNotEmpty())
        assertTrue(stock.todos().isEmpty())
    }

    @Test
    fun `un fichero válido da los nuevos y los que ya existen`() = runTest {
        e.comoEncargado { alta("harina ", UnidadStock.KG, Cents.ZERO, Milesimas.CERO, null, "fam-stock-01") }
        val r = vistaPrevia() as ResultadoVistaPrevia.Lista
        assertEquals(listOf("Aceite", "Latas de atún"), r.vista.nuevos.map { it.nombre })
        assertEquals(listOf("Harina"), r.vista.yaExisten.map { it.nombre })
    }

    @Test
    fun `importar tres nuevos da de alta tres géneros a cero con su movimiento y su evento`() = runTest {
        val nuevos = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista.nuevos
        val r = e.comoEncargado { importar(nuevos) }
        assertEquals(ResumenImportacion(3, emptyList()), r)
        val todos = stock.todos()
        assertEquals(3, todos.size)
        for (p in todos) {
            assertEquals(Cents.ZERO, p.coste)
            assertEquals(null, p.minimo)
            assertTrue(p.activo)
            val m = stock.guardadosDe(p.id).single()
            assertEquals(TipoMovimientoStock.INICIAL, m.tipo)
            assertEquals(Milesimas.CERO, m.cantidad)
            assertEquals(Milesimas.CERO, stock.existencias(p.id))
        }
        assertEquals(3, e.auditoria.eventos.count { it.tipo == TipoEvento.STOCK_ALTA })
    }

    @Test
    fun `tras importar no hay avisos de stock para los géneros importados`() = runTest {
        val nuevos = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista.nuevos
        e.comoEncargado { importar(nuevos) }
        val productos = stock.observar().first()
        assertEquals(3, productos.size)
        assertTrue(avisosDeStock(productos, emptyMap(), Carta(emptyList(), emptyList(), emptyList()), emptySet()).isEmpty())
    }

    @Test
    fun `importar dos veces el mismo fichero no da de alta de más`() = runTest {
        val primera = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        e.comoEncargado { importar(primera.nuevos) }
        val segunda = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertTrue(segunda.nuevos.isEmpty())
        assertEquals(3, segunda.yaExisten.size)
        e.comoEncargado { importar(segunda.nuevos) }
        assertEquals(3, stock.todos().size)
        assertEquals(3, e.auditoria.eventos.count { it.tipo == TipoEvento.STOCK_ALTA })
    }

    @Test
    fun `un nombre creado entre la vista previa y la importación se apunta como fallido y sigue con los demás`() = runTest {
        val nuevos = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista.nuevos
        e.comoEncargado { alta("ACEITE", UnidadStock.L, Cents.ZERO, Milesimas.CERO, null, "fam-stock-01") }
        val r = e.comoEncargado { importar(nuevos) }
        assertEquals(2, r.importados)
        assertEquals(listOf("Aceite" to ErrorStock.NombreRepetido.mensaje), r.fallidos)
        assertEquals(3, stock.todos().size)
    }

    @Test
    fun `sin sesión de encargado la importación falla como el alta a mano y no da de alta ninguno`() = runTest {
        val nuevos = listOf(GeneroFichero("Harina", UnidadStock.KG), GeneroFichero("Aceite", UnidadStock.L))
        esperaError<ErrorCuenta.SinPermiso> { importar(nuevos) }
        assertTrue(stock.todos().isEmpty())
    }

    @Test
    fun `sin sesión de encargado la vista previa también lo exige`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { previsualizar() }
    }
}
