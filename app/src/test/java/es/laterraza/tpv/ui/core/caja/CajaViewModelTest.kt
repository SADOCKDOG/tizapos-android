package es.laterraza.tpv.ui.core.caja

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CajaViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { it.almacenPin.pin = "1234" }
    private val vm by lazy { CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX)) }

    private fun conFondoFijo() = runBlocking { e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000") }

    @Test
    fun `al principio la caja está cerrada y al abrirla el estado la enseña abierta`() = runTest {
        assertNull(vm.estado.value.turno)
        var abierta = false
        vm.abrir(Cents.of(150), null) { abierta = true }
        assertTrue(abierta)
        assertNotNull(vm.estado.value.turno)
        assertFalse(vm.estado.value.deOtraJornada)
    }

    @Test
    fun `con fondo fijo y otro importe sin motivo avisa y no abre`() = runTest {
        conFondoFijo()
        var abierta = false
        vm.abrir(Cents.of(140), null) { abierta = true }
        assertFalse(abierta)
        assertEquals("Elige un motivo", vm.mensaje.value)
        assertNull(vm.estado.value.turno)
    }

    @Test
    fun `con fondo fijo y otro importe con motivo lo apunta como fondo del turno`() = runTest {
        conFondoFijo()
        vm.abrir(Cents.of(140), "Faltan 10 euros") {}
        val turno = vm.estado.value.turno!!
        assertEquals(Cents.of(140), turno.fondo)
        assertEquals("Faltan 10 euros", turno.motivoFondo)
    }

    @Test
    fun `abrirla dos veces deja el aviso de que ya está abierta`() = runTest {
        vm.abrir(Cents.of(150), null) {}
        var terminado = false
        vm.abrir(Cents.of(150), null) { terminado = true }
        assertEquals("La caja ya está abierta", vm.mensaje.value)
        assertTrue(terminado)
    }

    @Test
    fun `una entrada no pide PIN y encola el cajón`() = runTest {
        runBlocking { e.abrirCaja(); e.configurarCaja() }
        var hecho = false
        vm.movimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null) { hecho = true }
        assertTrue(hecho)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CAJON })
        assertTrue(e.auditoria.eventos.any { it.tipo == TipoEvento.MOVIMIENTO_CAJA })
    }

    @Test
    fun `una salida con el PIN malo deja el error bajo el campo y no termina`() = runTest {
        runBlocking { e.abrirCaja(); e.configurarCaja() }
        var hecho = false
        vm.movimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(20), null, "9999") { hecho = true }
        assertFalse(hecho)
        assertNotNull(vm.errorPin.value)
        assertNull(vm.mensaje.value)
        vm.descartarErrorPin()
        assertNull(vm.errorPin.value)
        vm.movimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(20), null, "1234") { hecho = true }
        assertTrue(hecho)
        assertNull(vm.errorPin.value)
    }

    @Test
    fun `un movimiento sin caja abierta termina y avisa`() = runTest {
        var hecho = false
        vm.movimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null) { hecho = true }
        assertTrue(hecho)
        assertEquals("La caja está cerrada: ábrela para cobrar", vm.mensaje.value)
    }

    @Test
    fun `un motivo Otro sin nota avisa`() = runTest {
        runBlocking { e.abrirCaja() }
        vm.movimiento(MotivoMovimiento.OTRA_ENTRADA, Cents.of(5), " ", null) {}
        assertEquals("Escribe una nota", vm.mensaje.value)
    }

    @Test
    fun `el informe X con el PIN encola el trabajo y con uno malo se queda bajo el campo`() = runTest {
        runBlocking { e.abrirCaja(); e.configurarCaja() }
        var hecho = false
        vm.informeX("9999") { hecho = true }
        assertFalse(hecho)
        assertNotNull(vm.errorPin.value)
        vm.informeX("1234") { hecho = true }
        assertTrue(hecho)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.INFORME_X })
    }

    @Test
    fun `una caja abierta de otra jornada se ve como tal y el aviso lleva su texto`() = runTest {
        runBlocking { e.abrirCaja() }
        e.reloj.ts += 2 * 86_400_000L
        vm.movimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null) {}
        assertTrue(vm.mensaje.value!!.startsWith("Hay una caja sin cerrar del día"))
    }

    @Test
    fun `pedir el cierre lo marca y descartarlo lo quita sin cerrar nada`() = runTest {
        runBlocking { e.abrirCaja() }
        assertFalse(vm.cierrePedido.value)
        vm.pedirCierre()
        assertTrue(vm.cierrePedido.value)
        vm.descartarCierre()
        assertFalse(vm.cierrePedido.value)
        assertNotNull(vm.estado.value.turno)
    }
}
