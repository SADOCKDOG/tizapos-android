package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TarjetaGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { it.sesion.abrir() }
    private val almacen = FakeConfigDatafono()
    private val con = FakeConexion()
    private val huella = "ab".repeat(32)
    private val guardada = ConfigDatafono(FormaTarjeta.COMERCIA, "192.168.1.60", huella, "DX4000")

    private fun vm(app: Boolean = false) = TarjetaGestionViewModel(casosTarjeta(e, almacen, con, app)).also { it.abrir() }
    private val TarjetaGestionViewModel.v get() = estado.value

    private fun hastaLaPrueba(vm: TarjetaGestionViewModel) {
        vm.elegirConectado()
        vm.buscar(" 192.168.1.60 ")
        vm.confirmarCertificado()
        vm.probarClave("mi-clave")
    }

    private fun yaConfigurado() {
        almacen.flujo.value = guardada
        almacen.claveGuardada = "mi-clave"
    }

    @Test
    fun `el camino entero deja el datáfono activado`() {
        val vm = vm()
        assertTrue(vm.v.cargado)
        assertEquals(FormaTarjeta.APARTE, vm.v.actual.forma)
        vm.elegirConectado()
        assertEquals(PasoTarjeta.DIRECCION, vm.v.paso)
        vm.buscar(" 192.168.1.60 ")
        assertEquals(PasoTarjeta.CERTIFICADO, vm.v.paso)
        assertEquals(huella, vm.v.nueva.huella)
        assertTrue("antes de confirmar no sale la clave", con.preguntas.isEmpty())
        vm.confirmarCertificado()
        assertEquals(PasoTarjeta.CLAVE, vm.v.paso)
        vm.probarClave(" mi-clave ")
        assertEquals(PasoTarjeta.PRUEBA, vm.v.paso)
        assertEquals("mi-clave", con.preguntas.single().clave)
        assertEquals("https://192.168.1.60:3000", con.preguntas.single().base)
        assertEquals("DX4000", vm.v.nueva.modelo)
        assertEquals("1.9.4", vm.v.version)
        assertEquals("nada guardado hasta activar", ConfigDatafono(), almacen.flujo.value)
        vm.activar()
        assertEquals(guardada, almacen.flujo.value)
        assertEquals("mi-clave", almacen.claveGuardada)
        assertEquals(PasoTarjeta.ELEGIR, vm.v.paso)
        assertEquals(guardada, vm.v.actual)
        assertFalse("mi-clave" in vm.v.toString())
    }

    @Test
    fun `una dirección de fuera del bar no se pregunta`() {
        val vm = vm()
        vm.elegirConectado()
        vm.buscar("8.8.8.8")
        assertEquals(PasoTarjeta.DIRECCION, vm.v.paso)
        assertNotNull(vm.v.error)
        assertTrue(con.huellas.isEmpty())
    }

    @Test
    fun `si nadie contesta lo dice y deja corregir la dirección`() {
        con.huella = null
        val vm = vm()
        vm.elegirConectado()
        vm.buscar("192.168.1.60")
        assertEquals(PasoTarjeta.DIRECCION, vm.v.paso)
        assertTrue(vm.v.error!!, "no contesta" in vm.v.error!!)
        con.huella = huella
        vm.buscar("192.168.1.61")
        assertNull(vm.v.error)
        assertEquals(PasoTarjeta.CERTIFICADO, vm.v.paso)
    }

    @Test
    fun `cada fallo tiene su texto y la clave mala no se confunde con falta de conexión`() {
        val vm = vm()
        con.version = PruebaConexion.ClaveMala
        hastaLaPrueba(vm)
        assertEquals(PasoTarjeta.CLAVE, vm.v.paso)
        assertTrue("clave" in vm.v.error!!)
        for (p in listOf(PruebaConexion.SinRespuesta, PruebaConexion.NoEsUnDatafono)) {
            con.version = p
            vm.probarClave("mi-clave")
            assertEquals(PasoTarjeta.CLAVE, vm.v.paso)
            assertEquals(textoPrueba(p), vm.v.error)
        }
        con.version = PruebaConexion.CertificadoDistinto
        vm.probarClave("mi-clave")
        assertEquals("hay que volver a confirmarlo", PasoTarjeta.DIRECCION, vm.v.paso)
        assertEquals(textoPrueba(PruebaConexion.CertificadoDistinto), vm.v.error)
        val textos = listOf(PruebaConexion.ClaveMala, PruebaConexion.SinRespuesta, PruebaConexion.NoEsUnDatafono, PruebaConexion.CertificadoDistinto).map(::textoPrueba)
        assertEquals(4, textos.toSet().size)
    }

    @Test
    fun `sin clave no pregunta`() {
        val vm = vm()
        vm.elegirConectado()
        vm.buscar("192.168.1.60")
        vm.confirmarCertificado()
        vm.probarClave("  ")
        assertNotNull(vm.v.error)
        assertTrue(con.preguntas.isEmpty())
    }

    @Test
    fun `cambiar solo la dirección sigue con la clave guardada`() {
        yaConfigurado()
        val vm = vm()
        assertTrue(vm.v.hayClave)
        vm.elegirConectado()
        vm.buscar("192.168.1.77")
        vm.confirmarCertificado()
        vm.probarClave("")
        assertEquals("mi-clave", con.preguntas.single().clave)
        vm.activar()
        assertEquals("192.168.1.77", almacen.flujo.value.direccion)
        assertEquals("mi-clave", almacen.claveGuardada)
    }

    @Test
    fun `salir o volver atrás no cambia lo que ya funcionaba`() {
        yaConfigurado()
        val vm = vm()
        hastaLaPrueba(vm)
        vm.atras()
        assertEquals(PasoTarjeta.CLAVE, vm.v.paso)
        vm.atras()
        assertEquals(PasoTarjeta.DIRECCION, vm.v.paso)
        vm.atras()
        assertEquals(PasoTarjeta.ELEGIR, vm.v.paso)
        hastaLaPrueba(vm)
        vm.salir()
        vm.abrir()
        assertEquals(PasoTarjeta.ELEGIR, vm.v.paso)
        assertEquals(guardada, almacen.flujo.value)
    }

    @Test
    fun `el cobro de prueba dice cómo acabó y no crea ninguna venta`() {
        val vm = vm()
        hastaLaPrueba(vm)
        vm.cobroDePrueba()
        assertTrue(vm.v.resultado!!, "0042" in vm.v.resultado!!)
        assertTrue(e.ventas.ventas.isEmpty() && e.intentos.todos.isEmpty())
    }

    @Test
    fun `mientras espera la prueba no se manda otra y se puede cancelar`() {
        con.puerta = CompletableDeferred()
        val vm = vm()
        hastaLaPrueba(vm)
        vm.cobroDePrueba()
        vm.cobroDePrueba()
        assertTrue(vm.v.probando)
        assertEquals(1, con.cobros)
        vm.cancelarPrueba()
        assertEquals(1, con.canceladas)
        con.puerta!!.complete(Unit)
        assertFalse(vm.v.probando)
    }

    @Test
    fun `salir con una prueba a medias la cancela en el datáfono`() {
        con.puerta = CompletableDeferred()
        val vm = vm()
        hastaLaPrueba(vm)
        vm.cobroDePrueba()
        vm.salir()
        assertEquals(1, con.canceladas)
        con.puerta!!.complete(Unit)
        vm.abrir()
        assertNull(vm.v.resultado)
    }

    @Test
    fun `el simulado solo se ofrece y se activa en el ejemplo`() {
        val real = vm()
        assertFalse(real.v.pruebas)
        real.elegirConectado()
        real.usarSimulado()
        assertEquals(PasoTarjeta.DIRECCION, real.v.paso)
        runBlocking { e.ajustes.guardar(Ajuste.DEMO, "1") }
        val vm = vm()
        assertTrue(vm.v.pruebas)
        vm.elegirConectado()
        vm.usarSimulado()
        assertEquals(PasoTarjeta.PRUEBA, vm.v.paso)
        assertEquals("clave-simulada", con.preguntas.single().clave)
        vm.activar()
        assertEquals(FormaTarjeta.SIMULADO, almacen.flujo.value.forma)
        assertNull("la clave del simulado no se guarda", almacen.claveGuardada)
    }

    @Test
    fun `probar lo que hay dice si el router le cambió la dirección`() {
        yaConfigurado()
        con.version = PruebaConexion.SinRespuesta
        val vm = vm()
        vm.probarActual()
        assertTrue(vm.v.error!!, "router" in vm.v.error!!)
        con.version = PruebaConexion.Ok("1.9.4")
        vm.probarActual()
        assertNull(vm.v.error)
        assertTrue(vm.v.resultado!!, "contesta" in vm.v.resultado!!)
        assertEquals(guardada, almacen.flujo.value)
    }

    @Test
    fun `girar la tablet no reinicia el asistente`() {
        val vm = vm()
        hastaLaPrueba(vm)
        vm.abrir()
        assertEquals(PasoTarjeta.PRUEBA, vm.v.paso)
    }

    @Test
    fun `un simulado guardado en un bar de verdad no se enseña como activo`() {
        almacen.flujo.value = ConfigDatafono(FormaTarjeta.SIMULADO)
        assertEquals(FormaTarjeta.APARTE, vm().v.actual.forma)
    }

    @Test
    fun `volver a cobrar aparte quita el datáfono`() {
        yaConfigurado()
        val vm = vm()
        vm.elegirAparte()
        assertEquals(PasoTarjeta.APARTE, vm.v.paso)
        assertEquals(guardada, almacen.flujo.value)
        vm.usarAparte()
        assertEquals(ConfigDatafono(), almacen.flujo.value)
        assertEquals(PasoTarjeta.ELEGIR, vm.v.paso)
        assertFalse(vm.v.hayClave)
    }

    @Test
    fun `con un cobro sin resolver no se cambia y se dice por qué`() {
        yaConfigurado()
        runBlocking {
            e.intentos.insertar(
                IntentoCobroTarjeta("i", "c", 1, Cents(100), ProveedorTarjeta.COMERCIA, "r", "p", EstadoIntento.UNKNOWN, null, null, null, null, 0, 0, "x", null),
            )
        }
        val vm = vm()
        assertTrue(vm.v.cobroPendiente)
        vm.elegirAparte()
        vm.usarAparte()
        assertEquals(guardada, almacen.flujo.value)
        assertTrue(vm.mensaje.value!!, "sin resolver" in vm.mensaje.value!!)
        assertEquals(PasoTarjeta.APARTE, vm.v.paso)
        assertFalse(vm.v.ocupado)
    }

    @Test
    fun `cobrar en el móvil enseña lo que cumple y no activa nada`() {
        val vm = vm()
        vm.elegirMovil()
        assertEquals(PasoTarjeta.MOVIL, vm.v.paso)
        assertEquals(APTITUD, vm.v.movil)
        assertEquals(ConfigDatafono(), almacen.flujo.value)
    }
}
