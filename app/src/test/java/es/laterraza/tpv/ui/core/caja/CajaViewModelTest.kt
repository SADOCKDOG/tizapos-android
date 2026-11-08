package es.laterraza.tpv.ui.core.caja

import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.first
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

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { it.almacenPin.pin = "1234" }
    private val vm by lazy { CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno)) }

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
        quien.actor = Ejemplos.CAMARERO_TABLET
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
    fun `el informe X del encargado se encola sin PIN y a un camarero se le avisa`() = runTest {
        runBlocking { e.abrirCaja(); e.configurarCaja() }
        var hecho = false
        vm.informeX("") { hecho = true }
        assertTrue(hecho)
        assertNull(vm.errorPin.value)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.INFORME_X })

        quien.actor = Ejemplos.CAMARERO_TABLET
        hecho = false
        vm.informeX("1234") { hecho = true }
        assertTrue(hecho)
        assertNull(vm.errorPin.value)
        assertEquals("No tienes permiso para sacar el informe X", vm.mensaje.value)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.INFORME_X })
    }

    @Test
    fun `una caja abierta de otra jornada se ve como tal y el aviso lleva su texto`() = runTest {
        runBlocking { e.abrirCaja() }
        e.reloj.ts += 2 * 86_400_000L
        vm.movimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null) {}
        assertTrue(vm.mensaje.value!!.startsWith("Hay una caja sin cerrar del día"))
    }

    // --- Cierre de caja ---

    private fun abrirConFondo(fondo: Cents = Cents.of(150)) = runBlocking { e.abrirCaja(fondo); e.configurarCaja() }

    private fun entrada(importe: Cents) = runBlocking { e.registrarMovimiento(MotivoMovimiento.CAMBIO, importe, null, null) }

    @Test
    fun `sin cuentas abiertas el cierre empieza en el recuento y sin el esperado`() = runTest {
        abrirConFondo()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        vm.prepararCierre()
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
        assertFalse(vm.pasoCierre.value.toString().contains("150"))
    }

    @Test
    fun `con cuentas abiertas las enumera y Cerrar igualmente pasa al recuento`() = runTest {
        abrirConFondo()
        runBlocking { e.abrirMesa(Ejemplos.I1.id, comensales = 2) }
        vm.prepararCierre()
        assertEquals(PasoCierre.CuentasAbiertas(listOf("Mesa I1")), vm.pasoCierre.value)
        vm.cerrarIgualmente()
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
        vm.volver()
        assertEquals(PasoCierre.CuentasAbiertas(listOf("Mesa I1")), vm.pasoCierre.value)
        vm.volver()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
    }

    @Test
    fun `sin caja abierta el cierre avisa y no arranca`() = runTest {
        vm.prepararCierre()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertEquals("La caja está cerrada: ábrela para cobrar", vm.mensaje.value)
    }

    @Test
    fun `contar enseña el esperado, el descuadre y la retirada con el fondo fijo`() = runTest {
        conFondoFijo()
        abrirConFondo()
        entrada(Cents.of(37, 50))
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(444)))
        val r = vm.pasoCierre.value as PasoCierre.Resultado
        assertEquals(Cents.of(187, 50), r.arqueo.esperado)
        assertEquals(Cents.of(444), r.contado)
        assertEquals(Cents.of(256, 50), r.descuadre)
        assertEquals(Cents.of(294), r.retirada)
        assertEquals(Cents.of(150), r.fondoFijo)
    }

    @Test
    fun `sin fondo fijo la retirada es todo lo contado`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(120)))
        val r = vm.pasoCierre.value as PasoCierre.Resultado
        assertNull(r.fondoFijo)
        assertEquals(Cents.of(120), r.retirada)
    }

    @Test
    fun `si lo contado no llega al fondo no se retira nada`() = runTest {
        conFondoFijo()
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(100)))
        assertEquals(Cents.ZERO, (vm.pasoCierre.value as PasoCierre.Resultado).retirada)
    }

    @Test
    fun `volver desde el resultado no guarda nada y obliga a contar otra vez`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(150)))
        vm.volver()
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
        vm.cerrar("1234", null, null)
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `un camarero no cierra la caja y el encargado la cierra sin PIN`() = runTest {
        abrirConFondo()
        quien.actor = Ejemplos.CAMARERO_TABLET
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(150)))
        vm.cerrar("1234", null, null)
        assertNull(vm.errorPin.value)
        assertEquals("No tienes permiso para cerrar la caja", vm.mensaje.value)
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)

        quien.actor = Ejemplos.ACTOR
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(150)))
        vm.cerrar("", null, null)
        assertNull(vm.errorPin.value)
        assertEquals(PasoCierre.Hecho(1), vm.pasoCierre.value)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CIERRE })
        assertNull(runBlocking { e.turnos.abierto() })
    }

    @Test
    fun `con descuadre y sin motivo no cierra y avisa`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(140)))
        vm.cerrar("1234", null, null)
        assertEquals("Elige un motivo", vm.mensaje.value)
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertNotNull(runBlocking { e.turnos.abierto() })
    }

    @Test
    fun `con descuadre y motivo lo guarda en el cierre`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.dePiezas(mapOf(10000L to 1, 2000L to 2)))
        vm.cerrar("1234", MotivoDescuadre.OTRO, "Propina en la caja")
        assertTrue(vm.pasoCierre.value is PasoCierre.Hecho)
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertEquals(MotivoDescuadre.OTRO, cierre.motivo)
        assertEquals("Propina en la caja", cierre.nota)
        assertEquals(Cents.of(140), cierre.recuento.total)
    }

    @Test
    fun `si la caja ya está cerrada desde otra tablet avisa y vuelve al estado de la caja`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(150)))
        runBlocking { e.cerrarTurno("1234", Recuento.deTotal(Cents.of(150)), null, null) }
        vm.cerrar("1234", null, null)
        assertEquals("La caja está cerrada: ábrela para cobrar", vm.mensaje.value)
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertFalse(vm.ocupado.value)
    }

    @Test
    fun `terminar el cierre tras el Z deja el paso en Ninguno`() = runTest {
        abrirConFondo()
        vm.prepararCierre()
        vm.contar(Recuento.deTotal(Cents.of(150)))
        vm.cerrar("1234", null, null)
        vm.terminarCierre()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
    }
}
