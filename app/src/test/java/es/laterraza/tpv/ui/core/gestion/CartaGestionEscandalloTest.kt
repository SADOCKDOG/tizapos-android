package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.domain.Ejemplos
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

/** Gestión › Carta: el escandallo de un formato, su coste calculado y su margen. */
class CartaGestionEscandalloTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(LIMON, "Limón", UnidadStock.UD, Cents(10), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(VIEJO, "Barril viejo", UnidadStock.L, Cents(200), null, activo = false, creadoTs = Ejemplos.T0))
        }
    }

    private fun vm(escandallos: EscandallosRepository = e.escandallos) = CartaGestionViewModel(casosGestion(e, escandallos = escandallos))

    @Before
    fun dentro() = e.sesion.abrir()

    private fun CartaGestionViewModel.edicion() = estado.value.edicionEscandallo!!

    /** La ensalada: 8 € con el 10 % de IVA y 2,40 € de coste manual. */
    private fun CartaGestionViewModel.escandalloDeLaEnsalada() {
        editar(Ejemplos.ENSALADA.id)
        abrirEscandallo(ENSALADA)
    }

    @Test
    fun `el selector ofrece solo los productos activos, sin repetir los ya puestos, y cada fila se puede quitar`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        assertEquals("Ensalada mixta · Unidad", vm.edicion().titulo)
        assertTrue(vm.edicion().filas.isEmpty())
        assertEquals(listOf("Cerveza barril", "Limón"), vm.estado.value.opcionesIngrediente.map { it.nombre })

        vm.anadirIngrediente(BARRIL)
        assertEquals(listOf(FilaEscandallo(BARRIL, "")), vm.edicion().filas)
        assertEquals(listOf("Limón"), vm.estado.value.opcionesIngrediente.map { it.nombre })
        vm.anadirIngrediente(BARRIL)
        vm.anadirIngrediente(VIEJO)
        assertEquals(1, vm.edicion().filas.size)

        vm.quitarIngrediente(BARRIL)
        assertTrue(vm.edicion().filas.isEmpty())
        assertEquals(listOf("Cerveza barril", "Limón"), vm.estado.value.opcionesIngrediente.map { it.nombre })
    }

    @Test
    fun `el coste calculado y el margen se ven al editar, antes de guardar`() {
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
        assertTrue(runBlocking { e.escandallos.todos() }.isEmpty())
    }

    @Test
    fun `guardar el escandallo oculta el coste manual sin tocarlo y vaciarlo lo devuelve`() = runBlocking {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.anadirIngrediente(LIMON)
        vm.cambiarCantidadIngrediente(LIMON, "1")
        vm.guardarEscandallo()
        assertNull(vm.estado.value.edicionEscandallo)
        assertEquals("Referencia a inventario guardada", vm.mensaje.value)
        assertEquals(
            listOf(LineaEscandallo(BARRIL, Milesimas(200)), LineaEscandallo(LIMON, Milesimas(1_000))),
            e.escandallos.escandallo(ENSALADA),
        )
        val v = vm.estado.value
        assertEquals(Cents(60), v.costeCalculado(ENSALADA))
        val formato = v.borrador!!.formatos.single()
        assertEquals("2,40", formato.coste)
        assertEquals("Margen: 6,67 € · 92 %", textoMargen(v.margenDe(formato)!!))

        // Guardar el plato no pisa el coste manual.
        vm.guardar()
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.ENSALADA.id }.producto
        assertEquals(Cents(240), guardado.formatos.single().coste)

        // Al vaciar el escandallo vuelve el coste manual.
        vm.escandalloDeLaEnsalada()
        assertEquals(listOf(FilaEscandallo(BARRIL, "0,2"), FilaEscandallo(LIMON, "1")), vm.edicion().filas)
        vm.quitarIngrediente(BARRIL)
        vm.quitarIngrediente(LIMON)
        vm.guardarEscandallo()
        assertTrue(e.escandallos.todos().isEmpty())
        assertNull(vm.estado.value.costeCalculado(ENSALADA))
        val manual = vm.estado.value.borrador!!.formatos.single()
        assertEquals("2,40", manual.coste)
        assertEquals("Margen: 4,87 € · 67 %", textoMargen(vm.estado.value.margenDe(manual)!!))
    }

    @Test
    fun `una cantidad mal escrita dice Cantidad no válida en su fila y no guarda`() = runBlocking {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.anadirIngrediente(LIMON)
        vm.cambiarCantidadIngrediente(LIMON, "0,5")
        vm.guardarEscandallo()
        assertEquals(listOf(ErrorCampoDe(LIMON, "Cantidad no válida")), vm.edicion().errores.map { ErrorCampoDe(it.campo, it.texto) })
        assertTrue(e.escandallos.todos().isEmpty())

        vm.cambiarCantidadIngrediente(LIMON, "abc")
        assertTrue(vm.edicion().errores.isEmpty())
        vm.guardarEscandallo()
        assertEquals(LIMON, vm.edicion().errores.single().campo)
        assertTrue(e.escandallos.todos().isEmpty())
    }

    @Test
    fun `los errores del caso de uso salen en su fila y no se guarda nada`() = runBlocking {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0")
        vm.guardarEscandallo()
        val d = vm.edicion()
        assertEquals(BARRIL, d.errores.single().campo)
        assertEquals("La cantidad de «Cerveza barril» no es válida.", d.errores.single().texto)
        assertFalse(d.guardando)
        assertTrue(e.escandallos.todos().isEmpty())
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
    fun `guardar se desactiva mientras trabaja y dos toques guardan una sola vez`() = runBlocking {
        val espera = EscandallosQueEsperan(e.escandallos)
        val vm = vm(espera)
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.guardarEscandallo()
        assertTrue(vm.edicion().guardando)
        vm.guardarEscandallo()
        espera.puerta.complete(Unit)
        assertNull(vm.estado.value.edicionEscandallo)
        assertEquals(1, espera.guardados)
    }

    @Test
    fun `sin la sesión del encargado no se guarda y lo dice en el escandallo`() = runBlocking {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.anadirIngrediente(BARRIL)
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        e.sesion.cerrar()
        vm.guardarEscandallo()
        val d = vm.edicion()
        assertEquals("No tienes permiso para cambiar las referencias a inventario", d.errores.single { it.campo == CAMPO_GENERAL }.texto)
        assertFalse(d.guardando)
        assertTrue(e.escandallos.todos().isEmpty())
    }

    @Test
    fun `solo se ofrece en platos activos y formatos guardados y activos`() {
        val vm = vm()
        vm.editar(Ejemplos.ENSALADA.id)
        assertTrue(vm.estado.value.admiteEscandallo(ENSALADA))
        assertFalse(vm.estado.value.admiteEscandallo(null))
        vm.cerrarFicha()

        // Plato de baja.
        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == Ejemplos.ENSALADA.id) it.copy(activo = false) else it })
        vm.editar(Ejemplos.ENSALADA.id)
        assertFalse(vm.estado.value.admiteEscandallo(ENSALADA))
        vm.abrirEscandallo(ENSALADA)
        assertNull(vm.estado.value.edicionEscandallo)
        vm.cerrarFicha()

        // Todos los formatos de baja.
        e.gestionCarta.flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == Ejemplos.ENSALADA.id) it.copy(formatosDeBaja = true) else it })
        vm.editar(Ejemplos.ENSALADA.id)
        assertFalse(vm.estado.value.admiteEscandallo(ENSALADA))
    }

    @Test
    fun `cerrar la ficha del plato cierra también el escandallo`() {
        val vm = vm()
        vm.escandalloDeLaEnsalada()
        vm.cerrarEscandallo()
        assertNull(vm.estado.value.edicionEscandallo)
        vm.abrirEscandallo(ENSALADA)
        vm.cerrarFicha()
        assertNull(vm.estado.value.edicionEscandallo)
    }

    private data class ErrorCampoDe(val campo: String, val texto: String)

    private companion object {
        const val ENSALADA = "fmt-ensalada"
        const val BARRIL = "stk-barril"
        const val LIMON = "stk-limon"
        const val VIEJO = "stk-viejo"
    }
}
