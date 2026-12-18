package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.FALTA_REFERENCIA
import es.laterraza.tpv.application.gestion.REFERENCIA_NO_SE_QUITA
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Gestión › Carta: la referencia a inventario de cada formato dentro de la ficha, su coste calculado y su margen. */
class CartaGestionEscandalloTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(LIMON, "Limón", UnidadStock.UD, Cents(10), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(PAN, "Pan", UnidadStock.KG, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(JAMON, "Jamón", UnidadStock.KG, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(VIEJO, "Barril viejo", UnidadStock.L, Cents(200), null, activo = false, creadoTs = Ejemplos.T0))
        }
    }

    private fun vm(escandallos: EscandallosRepository = e.escandallos) = CartaGestionViewModel(casosGestion(e, escandallos = escandallos))

    @Before
    fun dentro() = e.sesion.abrir()

    private fun CartaGestionViewModel.edicion() = estado.value.edicionEscandallo!!

    private fun CartaGestionViewModel.formatos() = estado.value.borrador!!.formatos

    /** La ensalada: 8 € con el 10 % de IVA y 2,40 € de coste manual. */
    private fun CartaGestionViewModel.escandalloDeLaEnsalada() {
        editar(Ejemplos.ENSALADA.id)
        abrirEscandallo(0)
    }

    /** Pone en el formato [indice] una referencia de un solo producto y acepta la ventana. */
    private fun CartaGestionViewModel.poner(indice: Int, id: String, cantidad: String) {
        abrirEscandallo(indice)
        anadirIngrediente(id)
        cambiarCantidadIngrediente(id, cantidad)
        aceptarEscandallo()
    }

    private fun guardada(formatoId: String, vararg lineas: LineaEscandallo) = runBlocking { e.escandallos.guardar(formatoId, lineas.toList()) }

    private fun linea(id: String, milesimas: Long) = LineaEscandallo(id, Milesimas(milesimas))

    private fun todos() = runBlocking { e.escandallos.todos() }

    @Test
    fun `el selector ofrece solo los productos activos, sin repetir los ya puestos, y cada fila se puede quitar`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        assertEquals("Ensalada mixta · Unidad", vm.edicion().titulo)
        assertTrue(vm.edicion().filas.isEmpty())
        assertEquals(listOf("Cerveza barril", "Jamón", "Limón", "Pan"), vm.estado.value.opcionesIngrediente.map { it.nombre })

        vm.anadirIngrediente(BARRIL)
        assertEquals(listOf(FilaEscandallo(BARRIL, "")), vm.edicion().filas)
        assertEquals(listOf("Jamón", "Limón", "Pan"), vm.estado.value.opcionesIngrediente.map { it.nombre })
        vm.anadirIngrediente(BARRIL)
        vm.anadirIngrediente(VIEJO)
        assertEquals(1, vm.edicion().filas.size)

        vm.quitarIngrediente(BARRIL)
        assertTrue(vm.edicion().filas.isEmpty())
        assertEquals(listOf("Cerveza barril", "Jamón", "Limón", "Pan"), vm.estado.value.opcionesIngrediente.map { it.nombre })
    }

    @Test
    fun `el coste calculado y el margen se ven al editar, antes de aceptar`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        assertNull(vm.estado.value.costeEdicion)
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        assertEquals(Cents(50), vm.estado.value.costeEdicion)
        assertEquals("Coste: 0,50 € (calculado)", textoCosteCalculado(vm.estado.value.costeEdicion!!))
        // 8 € con el 10 %: 7,27 € sin IVA; 7,27 − 0,50 = 6,77 €, el 93 %.
        assertEquals("Margen: 6,77 € · 93 %", textoMargen(vm.estado.value.margenEdicion!!))
        // Una cantidad que no se lee no cuenta.
        vm.anadirIngrediente(LIMON)
        vm.cambiarCantidadIngrediente(LIMON, "0,5")
        assertEquals(Cents(50), vm.estado.value.costeEdicion)
        assertTrue(todos().isEmpty())
    }

    @Test
    fun `al abrir la ficha cada formato trae su referencia guardada y cerrarla sin tocar no pregunta`() {
        guardada(PLATO, linea(BARRIL, 200))
        val vm = vm()
        vm.editar(Ejemplos.SECRETO.id)
        assertEquals(listOf(linea(BARRIL, 200)), vm.formatos()[0].referencia)
        assertTrue(vm.formatos()[1].referencia.isNullOrEmpty())

        // Abrir la ventana y aceptarla tal cual, con referencia o sin ella, tampoco es un cambio.
        vm.abrirEscandallo(0)
        assertEquals(listOf(FilaEscandallo(BARRIL, "0,2")), vm.edicion().filas)
        vm.aceptarEscandallo()
        vm.abrirEscandallo(1)
        vm.aceptarEscandallo()
        assertNull(vm.estado.value.edicionEscandallo)
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.dialogo)
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `aceptar deja la referencia en la ficha y guardar el producto la guarda sin tocar el coste manual`() = runBlocking {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.anadirIngrediente(LIMON)
        vm.cambiarCantidadIngrediente(LIMON, "1")
        vm.aceptarEscandallo()
        val lineas = listOf(linea(BARRIL, 200), linea(LIMON, 1_000))
        assertNull(vm.estado.value.edicionEscandallo)
        assertTrue(todos().isEmpty())
        val formato = vm.formatos().single()
        assertEquals(lineas, formato.referencia)
        assertEquals("2,40", formato.coste)
        assertEquals(Cents(60), vm.estado.value.costeCalculado(formato))
        assertEquals("Margen: 6,67 € · 92 %", textoMargen(vm.estado.value.margenDe(formato)!!))
        assertEquals("Cerveza barril 0,2 L · Limón 1 ud", vm.estado.value.resumenReferencia(formato))

        vm.guardar()
        assertNull(vm.estado.value.borrador)
        assertEquals(lineas, e.escandallos.escandallo(ENSALADA))
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.ENSALADA.id }.producto
        assertEquals(Cents(240), guardado.formatos.single().coste)
    }

    @Test
    fun `cancelar la ficha con una referencia cambiada pregunta y al descartar no escribe nada`() {
        val vm = vm()
        vm.editar(Ejemplos.ENSALADA.id)
        vm.poner(0, BARRIL, "0,2")
        vm.pedirCerrarFicha()
        assertEquals(DialogoCarta.Descartar("Ensalada mixta"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.borrador)
        assertTrue(todos().isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `una cantidad mal escrita dice Cantidad no válida en su fila y no cierra`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.anadirIngrediente(LIMON)
        // Decimales en «ud», letras, cero y en blanco: ninguna es una cantidad.
        for (mala in listOf("0,5", "abc", "0", "")) {
            vm.cambiarCantidadIngrediente(LIMON, mala)
            assertTrue(vm.edicion().errores.isEmpty())
            vm.aceptarEscandallo()
            assertEquals(mala, listOf(ErrorCampo(LIMON, "Cantidad no válida")), vm.edicion().errores)
            assertTrue(vm.formatos().single().referencia.isNullOrEmpty())
        }
    }

    @Test
    fun `una referencia guardada no se puede vaciar en la ventana`() {
        guardada(ENSALADA, linea(BARRIL, 200))
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.quitarIngrediente(BARRIL)
        vm.aceptarEscandallo()
        assertEquals(listOf(ErrorCampo(CAMPO_GENERAL, REFERENCIA_NO_SE_QUITA)), vm.edicion().errores)
        assertEquals(listOf(linea(BARRIL, 200)), vm.formatos().single().referencia)

        // Cambiarla por otra sí.
        vm.anadirIngrediente(LIMON)
        vm.cambiarCantidadIngrediente(LIMON, "1")
        vm.aceptarEscandallo()
        vm.guardar()
        assertEquals(mapOf(ENSALADA to listOf(linea(LIMON, 1_000))), todos())
    }

    @Test
    fun `una referencia que aún no se ha guardado sí se quita y la ficha queda como estaba`() {
        val vm = vm()
        vm.editar(Ejemplos.ENSALADA.id)
        vm.poner(0, BARRIL, "0,2")
        vm.abrirEscandallo(0)
        vm.quitarIngrediente(BARRIL)
        vm.aceptarEscandallo()
        assertNull(vm.estado.value.edicionEscandallo)
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `un producto nuevo se da de alta con la referencia de cada formato, también del recién añadido`() = runBlocking {
        val vm = vm()
        vm.elegirFamilia(Ejemplos.SECRETO.familiaId)
        vm.editar(null)
        vm.abrirEscandallo(0)
        assertEquals("Nuevo producto · Plato", vm.edicion().titulo)
        vm.cerrarEscandallo()
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(
            b.copy(nombre = "Presa", formatos = listOf(b.formatos.single().copy(precio = "9"), BorradorFormato(null, "fn-racion", "15"))),
        )
        vm.poner(0, LIMON, "1")
        vm.guardar()
        // Falta la del segundo: el error va con su formato, con su texto, y la ficha sigue abierta.
        assertEquals(listOf(ErrorCampo("formato.1.referencia", FALTA_REFERENCIA)), vm.estado.value.errores)
        assertTrue(todos().isEmpty())

        vm.poner(1, LIMON, "2")
        assertTrue("al ponerla, el aviso de que falta se va", vm.estado.value.errores.isEmpty())
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val presa = e.gestionCarta.carta().platos.single { it.producto.nombre == "Presa" }.producto
        assertEquals(listOf(linea(LIMON, 1_000)), e.escandallos.escandallo(presa.formatos[0].id))
        assertEquals(listOf(linea(LIMON, 2_000)), e.escandallos.escandallo(presa.formatos[1].id))
    }

    @Test
    fun `reordenar y quitar formatos lleva cada referencia con el suyo`() {
        guardada(PLATO, linea(BARRIL, 200))
        guardada(RACION, linea(LIMON, 1_000))
        val vm = vm()
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.let { it.copy(formatos = it.formatos.reversed()) })
        vm.abrirEscandallo(0)
        assertEquals("Secreto ibérico · Ración", vm.edicion().titulo)
        assertEquals(listOf(FilaEscandallo(LIMON, "1")), vm.edicion().filas)
        vm.cambiarCantidadIngrediente(LIMON, "3")
        vm.aceptarEscandallo()
        vm.guardar()
        assertEquals(mapOf(PLATO to listOf(linea(BARRIL, 200)), RACION to listOf(linea(LIMON, 3_000))), todos())

        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.let { it.copy(formatos = it.formatos.drop(1)) })
        assertEquals(listOf(linea(BARRIL, 200)), vm.formatos().single().referencia)
        vm.abrirEscandallo(0)
        assertEquals("Secreto ibérico · Plato", vm.edicion().titulo)
    }

    @Test
    fun `con algún componente sin coste dice cuál falta y no hay ni coste ni margen`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        assertEquals(emptyList<String>(), vm.estado.value.sinCosteEdicion)
        vm.anadirIngrediente(PAN)
        vm.cambiarCantidadIngrediente(PAN, "0,1")
        assertEquals(listOf("Pan"), vm.estado.value.sinCosteEdicion)
        assertNull(vm.estado.value.costeEdicion)
        assertNull(vm.estado.value.margenEdicion)
        vm.anadirIngrediente(JAMON)
        vm.cambiarCantidadIngrediente(JAMON, "0,05")
        vm.aceptarEscandallo()

        val v = vm.estado.value
        val f = vm.formatos().single()
        assertEquals(listOf("Pan", "Jamón"), v.sinCosteDe(f))
        assertEquals("Coste sin completar: falta el de Pan, Jamón", textoCosteSinCompletar(v.sinCosteDe(f)))
        assertNull(v.costeCalculado(f))
        // El formato conserva sus 2,40 € manuales, pero con referencia no dan un margen.
        assertEquals("2,40", f.coste)
        assertNull(v.margenDe(f))
    }

    @Test
    fun `el coste manual solo se ofrece en los formatos guardados que siguen sin referencia`() {
        guardada(PLATO, linea(BARRIL, 200))
        val vm = vm()
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos + BorradorFormato(null, "fn-unidad", "5")))
        assertEquals(listOf(false, true, false), vm.formatos().map { it.conCosteManual })
        vm.poner(1, PAN, "0,1")
        assertEquals(listOf(false, false, false), vm.formatos().map { it.conCosteManual })
    }

    /** Un puerto que espera al guardar hasta que se abre [puerta]. */
    private class EscandallosQueEsperan(private val base: EscandallosRepository) : EscandallosRepository by base {
        val puerta = CompletableDeferred<Unit>()
        var guardados = 0

        override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) {
            puerta.await()
            guardados++
            base.guardar(formatoId, lineas)
        }
    }

    @Test
    fun `guardar la ficha se desactiva mientras trabaja y dos toques guardan una sola vez`() {
        val espera = EscandallosQueEsperan(e.escandallos)
        val vm = vm(espera)
        vm.editar(Ejemplos.ENSALADA.id)
        vm.poner(0, BARRIL, "0,2")
        vm.guardar()
        assertTrue(vm.estado.value.guardando)
        vm.guardar()
        espera.puerta.complete(Unit)
        assertNull(vm.estado.value.borrador)
        assertFalse(vm.estado.value.guardando)
        assertEquals(1, espera.guardados)
    }

    @Test
    fun `sin la sesión del encargado no se guarda, lo dice y se puede reintentar`() {
        val vm = vm()
        vm.editar(Ejemplos.ENSALADA.id)
        vm.poner(0, BARRIL, "0,2")
        e.sesion.cerrar()
        vm.guardar()
        assertEquals("No tienes permiso para cambiar la carta", vm.mensaje.value)
        assertEquals(listOf(linea(BARRIL, 200)), vm.formatos().single().referencia)
        assertFalse(vm.estado.value.guardando)
        assertTrue(todos().isEmpty())

        e.sesion.abrir()
        vm.guardar()
        assertEquals(listOf(linea(BARRIL, 200)), todos()[ENSALADA])
    }

    @Test
    fun `un producto de inventario dado de baja entretanto sale como error de su formato`() {
        val vm = vm()
        vm.editar(Ejemplos.ENSALADA.id)
        vm.poner(0, BARRIL, "0,2")
        runBlocking { e.stock.actualizar(e.stock.producto(BARRIL)!!.copy(activo = false)) }
        vm.guardar()
        assertEquals(listOf(ErrorCampo("formato.0.referencia", "«Cerveza barril» está de baja.")), vm.estado.value.errores)
        assertTrue(todos().isEmpty())
    }

    @Test
    fun `la referencia se ve y se cambia en un producto de baja y en los formatos que se reactivan`() {
        val c = e.gestionCarta.flujo.value
        fun conEnsalada(cambio: (PlatoGestion) -> PlatoGestion) {
            e.gestionCarta.flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == Ejemplos.ENSALADA.id) cambio(it) else it })
        }
        guardada(ENSALADA, linea(BARRIL, 200))
        val vm = vm()
        conEnsalada { it.copy(activo = false) }
        vm.escandalloDeLaEnsalada()
        assertEquals(listOf(FilaEscandallo(BARRIL, "0,2")), vm.edicion().filas)
        vm.cambiarCantidadIngrediente(BARRIL, "0,3")
        vm.aceptarEscandallo()
        vm.guardar()
        assertEquals(listOf(linea(BARRIL, 300)), todos()[ENSALADA])

        conEnsalada { it.copy(formatosDeBaja = true) }
        vm.escandalloDeLaEnsalada()
        assertEquals(listOf(FilaEscandallo(BARRIL, "0,3")), vm.edicion().filas)
        vm.cambiarCantidadIngrediente(BARRIL, "0,4")
        vm.aceptarEscandallo()
        vm.guardar()
        assertEquals(listOf(linea(BARRIL, 400)), todos()[ENSALADA])
        assertEquals(2, e.auditoria.eventos.count { it.tipo == TipoEvento.ESCANDALLO_CAMBIADO })
    }

    @Test
    fun `cerrar la ficha del plato cierra también el escandallo`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.cerrarEscandallo()
        assertNull(vm.estado.value.edicionEscandallo)
        vm.abrirEscandallo(0)
        vm.cerrarFicha()
        assertNull(vm.estado.value.edicionEscandallo)
    }

    private companion object {
        const val ENSALADA = "fmt-ensalada"
        const val PLATO = "fmt-secreto-plato"
        const val RACION = "fmt-secreto-racion"
        const val BARRIL = "stk-barril"
        const val LIMON = "stk-limon"
        const val PAN = "stk-pan"
        const val JAMON = "stk-jamon"
        const val VIEJO = "stk-viejo"
    }
}
