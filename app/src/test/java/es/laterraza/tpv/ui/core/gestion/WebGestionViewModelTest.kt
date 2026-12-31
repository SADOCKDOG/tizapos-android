package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.application.web.FakeCartero
import es.laterraza.tpv.application.web.MotivoFalloWeb
import es.laterraza.tpv.application.web.OTRA_CLAVE_WEB
import es.laterraza.tpv.application.web.ResultadoEnvio
import es.laterraza.tpv.application.web.SituacionWeb
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WEB = "https://www.ejemplo.es/carta/"
private const val OTRA = "https://otro.ejemplo.es/carta/"
private const val MIN = 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class WebGestionViewModelTest {

    private val tiempo = TestCoroutineScheduler()

    @get:Rule
    val main = ReglaMain(UnconfinedTestDispatcher(tiempo))

    private val e = Escenario().also { it.sesion.abrir() }
    private val almacen = FakeAlmacenConfigWeb()
    private val cartero = FakeCartero { e.reloj.ts }
    private val alcance = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(tiempo))
    private val tic = MutableStateFlow(0L)

    private val WebGestionViewModel.v get() = estado.value

    @After
    fun parar() = alcance.cancel()

    /** Con [servicio], el publicador corre, como en `ServicioCore`. */
    private fun vm(servicio: Boolean = true, app: Boolean = false): WebGestionViewModel {
        val casos = casosWeb(e, almacen, cartero, app)
        if (servicio) alcance.launch { casos.publicador.mantener { throw it } }
        return WebGestionViewModel(casos, tic).also { it.abrir() }
    }

    private fun pasan(ms: Long) {
        e.reloj.ts += ms
        tic.value++
        tiempo.runCurrent()
    }

    private fun activada(hace: Long? = 0) {
        almacen.claveGuardada = CLAVE_WEB
        almacen.flujo.value = ConfigWeb(true, WEB)
        almacen.ultimo = hace?.let { e.reloj.ts - it }
    }

    @Test
    fun `activar guarda, envía la primera carta y no enseña la clave`() {
        val vm = vm()
        assertTrue(vm.v.cargado)
        assertEquals(SituacionWeb.APAGADA, vm.v.situacion)
        assertFalse(vm.v.hayClave)
        vm.activar("www.ejemplo.es/carta", CLAVE_WEB.chunked(4).joinToString("-").lowercase())
        assertEquals(ConfigWeb(true, WEB), almacen.flujo.value)
        assertEquals(SituacionWeb.ENVIANDO, vm.v.situacion)
        assertEquals(1, cartero.envios.size)
        assertNotNull(vm.v.ultima)
        assertFalse(vm.v.sinNoticias)
        assertEquals("Carta en la web activada", vm.mensaje.value)
        assertEquals(1, vm.v.guardadas)
        assertTrue(vm.v.hayClave)
        assertFalse(CLAVE_WEB in vm.v.toString())
    }

    @Test
    fun `lo mal escrito se dice en su campo y no guarda nada`() {
        val vm = vm()
        vm.activar("carta", CLAVE_WEB.dropLast(1) + "8")
        assertNotNull(vm.v.errorDireccion)
        assertTrue(vm.v.errorClave!!, "alguna letra" in vm.v.errorClave!!)
        assertNull(vm.mensaje.value)
        assertEquals(ConfigWeb(), almacen.flujo.value)
        vm.activar(WEB, " ")
        assertNull(vm.v.errorDireccion)
        assertEquals("Escribe la clave de la carta en la web", vm.v.errorClave)
        assertFalse(vm.v.ocupado)
    }

    @Test
    fun `la última carta lleva la hora, y el día si no es de hoy`() {
        activada()
        val vm = vm(servicio = false)
        val hora = java.time.Instant.ofEpochMilli(e.reloj.ts).atZone(e.zona)
        val hhmm = "%02d:%02d".format(hora.hour, hora.minute)
        assertEquals("Última carta enviada a las $hhmm", vm.v.ultima)
        pasan(24 * 60 * MIN)
        assertEquals("Última carta enviada el %02d/%02d a las $hhmm".format(hora.dayOfMonth, hora.monthValue), vm.v.ultima)
    }

    @Test
    fun `avisa a los 10 minutos sin un envío bueno aunque nadie diga que falla`() {
        activada()
        val vm = vm(servicio = false)
        pasan(10 * MIN)
        assertFalse(vm.v.sinNoticias)
        pasan(1)
        assertTrue(vm.v.sinNoticias)
        assertNull(vm.v.fallo)
        // El reloj se atrasa: una hora del futuro tampoco es un envío reciente.
        almacen.ultimo = e.reloj.ts + 60 * MIN
        pasan(0)
        assertTrue(vm.v.sinNoticias)
    }

    @Test
    fun `recién activada con el servicio parado espera 10 minutos antes de avisar, también al volver a entrar`() {
        almacen.ultimo = e.reloj.ts - 24 * 60 * MIN
        almacen.flujo.value = ConfigWeb(false, WEB)
        val vm = vm(servicio = false)
        vm.activar(WEB, CLAVE_WEB)
        assertFalse(vm.v.sinNoticias)
        pasan(11 * MIN)
        assertTrue(vm.v.sinNoticias)
        vm.salir()
        vm.abrir()
        assertTrue(vm.v.sinNoticias)
    }

    @Test
    fun `apagada no avisa por falta de envíos`() {
        almacen.flujo.value = ConfigWeb(false, WEB)
        almacen.ultimo = e.reloj.ts - 24 * 60 * MIN
        assertFalse(vm().v.sinNoticias)
    }

    @Test
    fun `cada motivo tiene su texto`() {
        val textos = MotivoFalloWeb.entries.map(::textoFalloWeb)
        assertEquals(MotivoFalloWeb.entries.size, textos.map { it.que }.toSet().size)
        assertTrue(textos.all { it.queHacer.isNotBlank() })
        cartero.siempre = ResultadoEnvio.NoEsLaWeb
        activada()
        assertEquals(MotivoFalloWeb.NO_ES_LA_WEB, vm().v.fallo)
    }

    @Test
    fun `enviar ahora dice bien o mal con su motivo`() {
        activada()
        val vm = vm()
        vm.enviarAhora()
        assertTrue(vm.v.resultado!!.bien)
        cartero.siempre = ResultadoEnvio.SinConexion
        vm.enviarAhora()
        assertFalse(vm.v.resultado!!.bien)
        assertTrue(vm.v.resultado!!.texto, "no hay conexión con la web" in vm.v.resultado!!.texto)
        assertFalse(vm.v.enviando)
    }

    @Test
    fun `enviar ahora sin respuesta a tiempo no da por bueno lo de antes, y dos pulsaciones son un envío`() {
        activada()
        val vm = vm()
        val antes = cartero.envios.size
        cartero.colgado = CompletableDeferred()
        vm.enviarAhora()
        vm.enviarAhora()
        assertTrue(vm.v.enviando)
        assertNull(vm.v.resultado)
        tiempo.advanceTimeBy(46_000)
        tiempo.runCurrent()
        assertFalse(vm.v.enviando)
        assertFalse(vm.v.resultado!!.bien)
        assertTrue(vm.v.resultado!!.texto, "a tiempo" in vm.v.resultado!!.texto)
        cartero.colgado!!.complete(Unit)
        tiempo.runCurrent()
        assertEquals(antes + 1, cartero.envios.size)
    }

    @Test
    fun `el resultado de enviar ahora no se queda cuando ya no es verdad`() {
        activada()
        val vm = vm()
        vm.enviarAhora()
        assertTrue(vm.v.resultado!!.bien)
        cartero.siempre = ResultadoEnvio.SinConexion
        pasan(5 * MIN)
        tiempo.advanceTimeBy(5 * MIN)
        tiempo.runCurrent()
        assertEquals(MotivoFalloWeb.SIN_CONEXION, vm.v.fallo)
        assertNull("ya no está al día", vm.v.resultado)
        // Sin tocar nada la sesión del encargado ha caducado.
        e.sesion.abrir()
        vm.enviarAhora()
        assertFalse(vm.v.resultado!!.bien)
        cartero.siempre = ResultadoEnvio.Ok
        pasan(MIN)
        tiempo.advanceTimeBy(5 * MIN)
        tiempo.runCurrent()
        assertNull("ya ha llegado", vm.v.resultado)
    }

    @Test
    fun `dejar de enviar sin conexión queda a la espera y enviar ahora la apaga`() {
        activada()
        val vm = vm()
        cartero.siempre = ResultadoEnvio.SinConexion
        vm.dejarDeEnviar()
        assertEquals(SituacionWeb.APAGANDO, vm.v.situacion)
        assertEquals(MotivoFalloWeb.SIN_CONEXION, vm.v.fallo)
        cartero.siempre = ResultadoEnvio.Ok
        vm.enviarAhora()
        assertEquals(SituacionWeb.APAGADA, vm.v.situacion)
        assertEquals(ResultadoWeb("La web ya sabe que has dejado de enviar.", true), vm.v.resultado)
        assertNull(vm.v.fallo)
    }

    @Test
    fun `con una apagada pendiente, otra dirección pide confirmar`() {
        almacen.claveGuardada = CLAVE_WEB
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        almacen.ultimo = e.reloj.ts
        cartero.siempre = ResultadoEnvio.SinConexion
        val vm = vm()
        vm.activar(OTRA, OTRA_CLAVE_WEB)
        assertEquals(WEB, vm.v.webSinAvisar)
        assertEquals(WEB, almacen.flujo.value.direccion)
        assertEquals(CLAVE_WEB, almacen.claveGuardada)
        vm.descartarConfirmacion()
        assertNull(vm.v.webSinAvisar)
        vm.activarSinAvisar()
        assertEquals("cancelado, no queda nada por confirmar", WEB, almacen.flujo.value.direccion)
        vm.activar(OTRA, OTRA_CLAVE_WEB)
        vm.activarSinAvisar()
        assertNull(vm.v.webSinAvisar)
        assertEquals(ConfigWeb(true, OTRA), almacen.flujo.value)
        assertEquals(OTRA_CLAVE_WEB, almacen.claveGuardada)
    }

    @Test
    fun `con el servicio parado no culpa a la web`() {
        activada()
        val vm = vm(servicio = false)
        vm.enviarAhora()
        assertFalse(vm.v.enviando)
        assertFalse(vm.v.resultado!!.bien)
        assertTrue(vm.v.resultado!!.texto, "parado" in vm.v.resultado!!.texto && "web no ha" !in vm.v.resultado!!.texto)
    }

    @Test
    fun `si el resumen falla, la pantalla sale igual y se puede dejar de enviar`() {
        activada()
        val roto = object : CatalogRepository by e.catalogo {
            override fun observarCarta() = flow<Carta> { throw IllegalStateException("no se lee") }
        }
        val vm = WebGestionViewModel(casosWeb(e, almacen, cartero, catalogoDelResumen = roto), tic).also { it.abrir() }
        assertTrue(vm.v.cargado)
        assertTrue(vm.v.resumenFallido)
        assertEquals(SituacionWeb.ENVIANDO, vm.v.situacion)
        assertNull("no es un fallo de algo que se haya tocado", vm.mensaje.value)
        vm.dejarDeEnviar()
        assertEquals(SituacionWeb.APAGANDO, vm.v.situacion)
    }

    @Test
    fun `dejar de enviar no espera a enviar ahora`() {
        activada()
        val vm = vm()
        cartero.colgado = CompletableDeferred()
        vm.enviarAhora()
        vm.dejarDeEnviar()
        assertFalse(almacen.flujo.value.activa)
        assertEquals(SituacionWeb.APAGANDO, vm.v.situacion)
        assertFalse(vm.v.enviando)
        assertFalse(vm.v.ocupado)
        cartero.colgado!!.complete(Unit)
        tiempo.advanceTimeBy(46_000)
        tiempo.runCurrent()
        assertEquals(SituacionWeb.APAGADA, vm.v.situacion)
        assertNull("lo que se esperaba ya no es de nadie", vm.v.resultado)
    }

    @Test
    fun `los textos dicen qué mirar`() {
        val sin = textoFalloWeb(MotivoFalloWeb.SIN_CONEXION).queHacer
        assertTrue(sin, "dirección" in sin && "internet" in sin)
        val noEs = textoFalloWeb(MotivoFalloWeb.NO_ES_LA_WEB).queHacer
        assertTrue(noEs, "intentando" in noEs && "Wi-Fi" in noEs && "obras" in noEs && "dirección" in noEs)
    }

    @Test
    fun `una clave que la web no acepta se corrige sin dejar de enviar`() {
        activada()
        cartero.siempre = ResultadoEnvio.ClaveMala
        val vm = vm()
        assertEquals(MotivoFalloWeb.CLAVE_MALA, vm.v.fallo)
        vm.cambiarClave("")
        assertNotNull("en blanco no vale la guardada, que es la mala", vm.v.errorClave)
        cartero.siempre = ResultadoEnvio.Ok
        vm.cambiarClave(OTRA_CLAVE_WEB)
        assertEquals(OTRA_CLAVE_WEB, almacen.claveGuardada)
        assertEquals(ConfigWeb(true, WEB), almacen.flujo.value)
        assertNull(vm.v.fallo)
        assertNull(vm.v.errorClave)
        assertEquals(1, vm.v.guardadas)
    }

    @Test
    fun `en el ejemplo y en la app de pruebas lo dice y no acepta una web de internet`() {
        val app = vm(app = true)
        assertTrue(app.v.pruebas)
        app.activar(WEB, CLAVE_WEB)
        assertNotNull(app.v.errorDireccion)
        assertFalse(vm().v.pruebas)
        runBlocking { e.ajustes.guardar(Ajuste.DEMO, "1") }
        assertTrue(vm().v.pruebas)
    }

    @Test
    fun `girar no pierde el envío a medias y salir no deja restos`() {
        activada()
        val vm = vm()
        cartero.colgado = CompletableDeferred()
        vm.enviarAhora()
        vm.abrir()
        assertTrue(vm.v.enviando)
        vm.salir()
        vm.abrir()
        assertFalse(vm.v.enviando)
        cartero.colgado!!.complete(Unit)
        tiempo.runCurrent()
        assertNull(vm.v.resultado)
        assertEquals(SituacionWeb.ENVIANDO, vm.v.situacion)
    }
}
