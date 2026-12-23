package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.data.inventario.leerFicheroGeneros
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val cambiar = CambiarProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
    private val previsualizar = PrevisualizarGeneros(fuente, stock, e.maestrosStock, e.sesion, LectorGeneros(::leerFicheroGeneros))
    private val importar = ImportarGeneros(alta, cambiar, stock, e.maestrosStock, e.sesion)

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
        assertEquals(listOf("harina"), r.vista.yaExisten.map { it.nombre })
    }

    @Test
    fun `importar tres nuevos da de alta tres géneros a cero con su movimiento y su evento`() = runTest {
        val nuevos = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista.nuevos
        val r = e.comoEncargado { importar(nuevos) }
        assertEquals(ResumenImportacion(3, emptyList(), 0), r)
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

    // --- versión 2: familia, tipo, ubicación y reclasificación ---

    private fun fichero2(vararg generos: String) = """{"version":2,"generos":[${generos.joinToString(",")}]}"""

    private fun g2(nombre: String, unidad: String, familia: String, tipo: String, ubicacion: String? = null) =
        """{"nombre":"$nombre","unidad":"$unidad","familia":"$familia","tipo":"$tipo"""" +
            (ubicacion?.let { ""","ubicacion":"$it"""" } ?: "") + "}"

    private suspend fun familiaDe(nombre: String) = stock.todos().single { it.nombre == nombre }.familiaId
    private fun idFamilia(nombre: String) = runBlocking { e.maestrosStock.todos(TipoMaestroStock.FAMILIA).single { it.nombre == nombre }.id }
    private fun idUbicacion(nombre: String) = runBlocking { e.maestrosStock.todos(TipoMaestroStock.UBICACION).single { it.nombre == nombre }.id }

    private suspend fun importarTodo(): ResumenImportacion {
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        return e.comoEncargado { importar(vista.nuevos, vista.aReclasificar.mapNotNull { it.fichero }) }
    }

    @Test
    fun `un género nuevo de la versión 2 entra con su familia, su tipo y su ubicación`() = runTest {
        fuente.texto = fichero2(g2("Cerveza", "UD", "cervezas", "MERCANCIA", "BARRA"), g2("Harina", "KG", "Despensa y Salsas", "MATERIA_PRIMA"))
        assertEquals(ResumenImportacion(2, emptyList(), 0), importarTodo())
        val cerveza = stock.todos().single { it.nombre == "Cerveza" }
        assertEquals(idFamilia("Cervezas"), cerveza.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, cerveza.tipo)
        assertEquals(idUbicacion("Barra"), cerveza.ubicacionId)
        val harina = stock.todos().single { it.nombre == "Harina" }
        assertEquals(idFamilia("Despensa y salsas"), harina.familiaId)
        assertEquals(TipoArticulo.MATERIA_PRIMA, harina.tipo)
        assertEquals(null, harina.ubicacionId)
    }

    @Test
    fun `un existente con la misma unidad se reclasifica sin tocar coste, existencias ni nombre`() = runTest {
        val id = e.comoEncargado {
            alta("Harina", UnidadStock.KG, Cents(123), Milesimas(5_000), Milesimas(1_000), idFamilia("Cervezas"))
        }
        fuente.texto = fichero2(g2("harina", "KG", "Despensa y salsas", "MERCANCIA", "Almacén"))
        val r = importarTodo()
        assertEquals(ResumenImportacion(0, emptyList(), 1), r)
        val p = stock.producto(id)!!
        assertEquals("Harina", p.nombre)
        assertEquals(Cents(123), p.coste)
        assertEquals(Milesimas(1_000), p.minimo)
        assertEquals(Milesimas(5_000), stock.existencias(id))
        assertEquals(idFamilia("Despensa y salsas"), p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals(idUbicacion("Almacén"), p.ubicacionId)
        assertEquals(1, stock.guardadosDe(id).size)
        val ev = e.auditoria.eventos.last { it.tipo == TipoEvento.STOCK_CAMBIADO }
        assertEquals(id, ev.entidadId)
    }

    @Test
    fun `reclasificar un producto con media y última compra distintas no toca el coste ni apunta nada en el libro`() = runTest {
        stock.conDosCompras("stk-refresco")
        fuente.texto = fichero2(g2("Refresco", "UD", "Cervezas", "MERCANCIA", "Almacén"))
        val libro = stock.guardados
        assertEquals(1, importarTodo().reclasificados)
        assertEquals(TipoArticulo.MERCANCIA, stock.producto("stk-refresco")!!.tipo)
        assertEquals(Cents.of(2), stock.producto("stk-refresco")!!.coste)
        assertEquals(Cents.of(1, 50), stock.costeActual("stk-refresco"))
        assertEquals(libro, stock.guardados)
        val datos = e.auditoria.eventos.last { it.tipo == TipoEvento.STOCK_CAMBIADO }.datos
        assertFalse("Coste" in datos.getValue("antes") + datos.getValue("despues"))
    }

    @Test
    fun `la ubicación del fichero no pisa la que ya tiene el producto`() = runTest {
        val id = e.comoEncargado {
            alta("Harina", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas"), ubicacionId = idUbicacion("Cámara"))
        }
        fuente.texto = fichero2(g2("Harina", "KG", "Cervezas", "MERCANCIA", "Almacén"))
        assertEquals(1, importarTodo().reclasificados)
        assertEquals(idUbicacion("Cámara"), stock.producto(id)!!.ubicacionId)
    }

    @Test
    fun `repetir la importación no cambia nada más`() = runTest {
        e.comoEncargado { alta("Harina", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        fuente.texto = fichero2(g2("Harina", "KG", "Despensa y salsas", "MERCANCIA", "Almacén"), g2("Sal", "KG", "Huerta", "MATERIA_PRIMA"))
        assertEquals(ResumenImportacion(1, emptyList(), 1), importarTodo())
        val eventos = e.auditoria.eventos.size
        val movimientos = stock.todos().sumOf { stock.guardadosDe(it.id).size }
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertTrue(vista.nuevos.isEmpty())
        assertTrue(vista.aReclasificar.isEmpty())
        assertEquals(ResumenImportacion(0, emptyList(), 0), importarTodo())
        assertEquals(eventos, e.auditoria.eventos.size)
        assertEquals(movimientos, stock.todos().sumOf { stock.guardadosDe(it.id).size })
    }

    @Test
    fun `una familia desconocida sale en la vista previa y el caso de uso no importa nada`() = runTest {
        fuente.texto = fichero2(g2("Hielo", "KG", "Barra", "MERCANCIA"), g2("Cerveza", "UD", "Cervezas", "MERCANCIA"))
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertEquals(listOf("Barra"), vista.familiasDesconocidas)
        // El caso de uso tampoco importa nada con una familia desconocida: ni siquiera la Cerveza que sí vale.
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { importar(vista.nuevos) } }
        assertTrue(error.message, error.message!!.contains("Barra"))
        assertTrue(stock.todos().isEmpty())
    }

    @Test
    fun `una ubicación desconocida sale en la vista previa`() = runTest {
        fuente.texto = fichero2(g2("Cerveza", "UD", "Cervezas", "MERCANCIA", "Sótano"))
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertEquals(listOf("Sótano"), vista.ubicacionesDesconocidas)
    }

    @Test
    fun `una familia de baja es desconocida`() = runTest {
        val f = e.maestrosStock.todos(TipoMaestroStock.FAMILIA).first { it.nombre == "Vinos" }
        e.maestrosStock.actualizar(f.copy(activo = false))
        fuente.texto = fichero2(g2("Tinto", "L", "Vinos", "MERCANCIA"))
        assertEquals(listOf("Vinos"), (vistaPrevia() as ResultadoVistaPrevia.Lista).vista.familiasDesconocidas)
    }

    @Test
    fun `otra unidad sale marcada y no se toca, y un producto de baja tampoco se reclasifica`() = runTest {
        val leche = e.comoEncargado { alta("Leche", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        val sal = e.comoEncargado { alta("Sal", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        stock.actualizar(stock.producto(sal)!!.copy(activo = false))
        fuente.texto = fichero2(g2("Leche", "L", "Huerta", "MERCANCIA"), g2("Sal", "KG", "Huerta", "MERCANCIA"))
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertTrue(vista.aReclasificar.isEmpty())
        assertEquals(listOf(true, false), vista.yaExisten.map { it.otraUnidad })
        assertTrue(vista.yaExisten[1].deBaja)
        assertEquals(ResumenImportacion(0, emptyList(), 0), importarTodo())
        assertEquals(idFamilia("Cervezas"), stock.producto(leche)!!.familiaId)
        assertEquals(idFamilia("Cervezas"), stock.producto(sal)!!.familiaId)
    }

    @Test
    fun `un producto que cambia entre la vista previa y la importación va a fallidos y sigue con los demás`() = runTest {
        val a = e.comoEncargado { alta("Harina", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        e.comoEncargado { alta("Sal", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        fuente.texto = fichero2(g2("Harina", "KG", "Huerta", "MERCANCIA"), g2("Sal", "KG", "Huerta", "MERCANCIA"))
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertEquals(2, vista.aReclasificar.size)
        stock.actualizar(stock.producto(a)!!.copy(activo = false))
        val r = e.comoEncargado { importar(emptyList(), vista.aReclasificar.mapNotNull { it.fichero }) }
        assertEquals(1, r.reclasificados)
        assertEquals(listOf("Harina"), r.fallidos.map { it.first })
        assertEquals(idFamilia("Huerta"), familiaDe("Sal"))
    }

    @Test
    fun `sin sesión de encargado reclasificar tampoco escribe nada`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> {
            importar(emptyList(), listOf(GeneroFichero("Harina", UnidadStock.KG, "Huerta", TipoArticulo.MERCANCIA)))
        }
    }

    @Test
    fun `una familia o ubicación que deja de valer tras la vista previa no escribe nada`() = runTest {
        val harina = e.comoEncargado { alta("Harina", UnidadStock.KG, Cents(0), Milesimas.CERO, null, idFamilia("Cervezas")) }
        fuente.texto = fichero2(
            g2("Cerveza", "UD", "Cervezas", "MERCANCIA", "Barra"),
            g2("Sal", "KG", "Huerta", "MATERIA_PRIMA"),
            g2("Harina", "KG", "Huerta", "MERCANCIA"),
        )
        val vista = (vistaPrevia() as ResultadoVistaPrevia.Lista).vista
        assertEquals(2, vista.nuevos.size)
        assertEquals(1, vista.aReclasificar.size)
        val antes = stock.producto(harina)
        val eventos = e.auditoria.eventos.size
        val movimientos = stock.guardadosDe(harina).size
        for (tipo in listOf(TipoMaestroStock.FAMILIA to "Huerta", TipoMaestroStock.UBICACION to "Barra")) {
            val m = e.maestrosStock.todos(tipo.first).first { it.nombre == tipo.second }
            e.maestrosStock.actualizar(m.copy(activo = false))
        }
        val error = esperaError<ErrorCuenta.TransicionInvalida> {
            e.comoEncargado { importar(vista.nuevos, vista.aReclasificar.mapNotNull { it.fichero }) }
        }
        assertTrue(error.message, error.message!!.contains("Familia que no existe o está de baja: Huerta") && error.message!!.contains("Ubicación que no existe o está de baja: Barra"))
        assertEquals(1, stock.todos().size)
        assertEquals(antes, stock.producto(harina))
        assertEquals(movimientos, stock.guardadosDe(harina).size)
        assertEquals(eventos, e.auditoria.eventos.size)
    }
}
