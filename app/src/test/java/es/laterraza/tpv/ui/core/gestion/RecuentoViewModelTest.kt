package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Gestión › Stock › Recuento: contar a ciegas, guardar al salir del campo, ver las diferencias, confirmar o descartar. */
class RecuentoViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private fun producto(nombre: String, unidad: UnidadStock = UnidadStock.KG, coste: Long = 300, inicial: Long = 1_000): String =
        runBlocking { e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(coste), Milesimas(inicial), null, "fam-stock-01") } }

    private fun abierto(): RecuentoViewModel {
        e.sesion.abrir()
        return RecuentoViewModel(casos).also { it.abrir() }
    }

    private fun lineas(vm: RecuentoViewModel) = runBlocking { e.recuentos.lineas(vm.estado.value.recuentoId!!) }

    @Test
    fun `crear el ViewModel no consulta nada y abrir empieza un recuento con los activos, a ciegas`() {
        producto("Harina")
        producto("Sal", UnidadStock.UD, inicial = 5_000)
        val baja = producto("Azúcar")
        runBlocking { e.comoEncargado { casos.bajaProductoStock(baja) } }
        e.sesion.abrir()
        val vm = RecuentoViewModel(casos)
        assertNull(runBlocking { e.recuentos.abierto() })
        assertTrue(vm.estado.value.filas.isEmpty())

        vm.abrir()
        val abierto = runBlocking { e.recuentos.abierto() }!!
        assertEquals(abierto.id, vm.estado.value.recuentoId)
        assertEquals(listOf("Harina", "Sal"), vm.estado.value.filas.map { it.nombre })
        assertEquals(listOf(UnidadStock.KG, UnidadStock.UD), vm.estado.value.filas.map { it.unidad })
        // Ciego: en el estado no hay ninguna cantidad del TPV, solo lo que se escribe.
        assertTrue(vm.estado.value.filas.all { it.texto.isEmpty() })
    }

    @Test
    fun `escribir y salir del campo apunta lo contado y borrarlo lo deja sin contar`() {
        val id = producto("Harina")
        val vm = abierto()
        vm.escribir(id, "0,75")
        assertTrue(lineas(vm).isEmpty())
        vm.salirDelCampo(id)
        assertEquals(Milesimas(750), lineas(vm).single().contado)

        vm.escribir(id, "")
        vm.salirDelCampo(id)
        assertNull(lineas(vm).single().contado)
    }

    @Test
    fun `una cantidad mal escrita lo dice en su fila y no se apunta`() {
        val id = producto("Sal", UnidadStock.UD)
        val vm = abierto()
        vm.escribir(id, "1,5")
        vm.salirDelCampo(id)
        assertEquals(MENSAJE_CANTIDAD, vm.estado.value.filas.single().error)
        assertTrue(lineas(vm).isEmpty())
        vm.escribir(id, "2")
        assertNull(vm.estado.value.filas.single().error)
    }

    @Test
    fun `lo escrito se conserva al volver a abrir y el buscador filtra`() {
        val harina = producto("Harina")
        producto("Ácido cítrico")
        val vm = abierto()
        vm.escribir(harina, "2")
        vm.salirDelCampo(harina)
        vm.cerrar()
        assertTrue(vm.estado.value.filas.isEmpty())

        vm.abrir()
        assertEquals("2", vm.estado.value.filas.single { it.productoId == harina }.texto)
        vm.buscar("acido")
        assertEquals(listOf("Ácido cítrico"), vm.estado.value.visibles.map { it.nombre })
    }

    @Test
    fun `salir de la pantalla guarda lo escrito en un campo que no llegó a perder el foco`() {
        val harina = producto("Harina")
        val vm = abierto()
        val recuentoId = vm.estado.value.recuentoId!!
        vm.escribir(harina, "3")
        vm.cerrar()
        assertEquals(Milesimas(3_000), runBlocking { e.recuentos.lineas(recuentoId) }.single().contado)
    }

    @Test
    fun `ver diferencias guarda lo pendiente y enseña contado, teórico, diferencia, valor, aviso y no contados`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        producto("Sal", UnidadStock.UD, inicial = 5_000)
        val vm = abierto()
        vm.escribir(harina, "0,8")
        // Una venta después de escribir la cantidad.
        e.reloj.ts += 60_000
        vm.salirDelCampo(harina)
        e.reloj.ts += 60_000
        runBlocking {
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "venta-1", harina, e.reloj.ts, LocalDate.of(2026, 11, 12), TipoMovimientoStock.VENTA, Milesimas(-100), null,
                    motivo = null, nota = null, porId = "emp-encargado", ventaId = "v-1",
                ),
            )
        }
        vm.verDiferencias()
        val d = vm.estado.value.diferencias!!
        val f = d.filas.single()
        assertEquals("Harina", f.nombre)
        assertEquals("0,8 kg", f.contado)
        assertEquals("0,9 kg", f.teorico)
        assertEquals("-0,1 kg", f.diferencia)
        assertTrue(f.negativa)
        assertEquals("-0,30 €", f.valor)
        assertTrue(f.cambio)
        assertEquals(listOf("Sal"), d.noContados)
        assertEquals(Cents(-30), d.total)
        assertEquals(1, d.ajustes)
        assertEquals("Se apuntarán 1 ajustes por -0,30 €.", d.textoConfirmar)

        vm.volverAContar()
        assertNull(vm.estado.value.diferencias)
        assertEquals("0,8", vm.estado.value.filas.single { it.productoId == harina }.texto)
    }

    @Test
    fun `ver diferencias guarda lo escrito aunque no se haya salido del campo`() {
        val harina = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.escribir(harina, "1,2")
        vm.verDiferencias()
        assertEquals(Milesimas(1_200), lineas(vm).single().contado)
        assertEquals("+0,2 kg", vm.estado.value.diferencias!!.filas.single().diferencia)
        assertFalse(vm.estado.value.diferencias!!.filas.single().negativa)
    }

    @Test
    fun `confirmar pregunta antes, apunta los ajustes y termina`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        val vm = abierto()
        val recuentoId = vm.estado.value.recuentoId!!
        vm.escribir(harina, "1,4")
        vm.verDiferencias()
        vm.confirmar()   // sin haber preguntado no hace nada
        assertTrue(runBlocking { e.stock.guardadosDe(harina) }.none { it.tipo == TipoMovimientoStock.RECUENTO })

        vm.pedirConfirmar()
        assertTrue(vm.estado.value.diferencias!!.confirmar)
        vm.confirmar()
        val m = runBlocking { e.stock.guardadosDe(harina) }.single { it.tipo == TipoMovimientoStock.RECUENTO }
        assertEquals(Milesimas(400), m.cantidad)
        assertEquals(EstadoRecuento.CONFIRMADO, runBlocking { e.recuentos.recuento(recuentoId) }!!.estado)
        assertTrue(vm.estado.value.terminado)
        assertEquals("Recuento confirmado", vm.mensaje.value)

        vm.cerrar()
        assertFalse(vm.estado.value.terminado)
    }

    @Test
    fun `descartar pregunta antes y deja el recuento descartado`() {
        val harina = producto("Harina")
        val vm = abierto()
        val recuentoId = vm.estado.value.recuentoId!!
        vm.escribir(harina, "1")
        vm.salirDelCampo(harina)
        vm.pedirDescarte()
        assertTrue(vm.estado.value.confirmarDescarte)
        vm.cancelarDescarte()
        assertFalse(vm.estado.value.confirmarDescarte)
        assertEquals(EstadoRecuento.ABIERTO, runBlocking { e.recuentos.recuento(recuentoId) }!!.estado)

        vm.pedirDescarte()
        vm.descartar()
        assertEquals(EstadoRecuento.DESCARTADO, runBlocking { e.recuentos.recuento(recuentoId) }!!.estado)
        assertTrue(vm.estado.value.terminado)
        assertEquals("Recuento descartado", vm.mensaje.value)
    }
}
