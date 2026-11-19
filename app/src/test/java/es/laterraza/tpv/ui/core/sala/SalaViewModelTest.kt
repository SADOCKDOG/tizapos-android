package es.laterraza.tpv.ui.core.sala

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.impresion.AbrirCajon
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import es.laterraza.tpv.application.impresion.CAJON_NO_ABIERTO
import es.laterraza.tpv.application.impresion.CAJON_SIN_IMPRESORA
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SalaViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { runBlocking { it.abrirCaja() } }
    /** El estado solo se calcula con alguien mirando (como la pantalla): este recolector hace de pantalla. */
    private val pantalla = CoroutineScope(Dispatchers.Unconfined)
    private val vm by lazy {
        SalaViewModel(PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra), ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos))
            .also { v -> pantalla.launch { v.estado.collect {} } }
    }

    @After
    fun cerrarPantalla() = pantalla.cancel()

    private fun mesaI1(): MesaEnSala =
        vm.estado.value.zonas.first { it.zona.id == Ejemplos.INTERIOR.id }.mesas.single()

    @Test
    fun `una mesa sin cuenta está libre`() {
        assertTrue(vm.estado.value.cargada)
        assertEquals(listOf("Interior", "Barra"), vm.estado.value.zonas.map { it.zona.nombre })
        assertEquals(EstadoMesa.LIBRE, mesaI1().estado)
    }

    @Test
    fun `la sala lleva los pases para avisar de lo que espera`() {
        assertEquals(Ejemplos.SEGUNDOS, vm.estado.value.pases[Ejemplos.SEGUNDOS.id])
    }

    @Test
    fun `al abrir una mesa pasa a abierta y se navega a su cuenta`() {
        var abierta: String? = null
        vm.abrirMesa(Ejemplos.I1.id, comensales = 2) { abierta = it }
        val mesa = mesaI1()
        assertEquals(EstadoMesa.ABIERTA, mesa.estado)
        assertEquals(abierta, mesa.cuenta?.id)
        assertEquals(2, mesa.cuenta?.comensales)
    }

    @Test
    fun `con la precuenta pedida la mesa pasa a precuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val conCana = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.configurarCaja()
        e.precuenta(conCana.id, conCana.version)
        assertEquals(EstadoMesa.PRECUENTA, mesaI1().estado)
    }

    @Test
    fun `abrir una mesa ocupada deja el aviso y no navega`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, comensales = null)
        var navego = false
        vm.abrirMesa(Ejemplos.I1.id, comensales = 2) { navego = true }
        assertFalse(navego)
        assertEquals("La mesa I1 ya tiene una cuenta abierta", vm.mensaje.value)
        vm.descartarMensaje()
        assertNull(vm.mensaje.value)
    }

    @Test
    fun `una excepción que no es de dominio deja el aviso genérico y no revienta`() = runTest {
        val roto = SalaViewModel(PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra), ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos))
        val fallo = SalaViewModel(
            PuertoSalaLocal(
                e.catalogo, e.cuentas,
                AbrirCuentaMesa(e.tx, e.catalogo, object : OrderRepository by e.cuentas {
                    override suspend fun insertar(cuenta: Cuenta) = throw IllegalStateException("disco lleno")
                }, e.reloj, e.ids, e.quien),
                e.abrirBarra,
            ),
            ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos),
        )
        var navego = false
        fallo.abrirMesa(Ejemplos.I1.id, comensales = 2) { navego = true }
        assertFalse(navego)
        assertEquals(MENSAJE_FALLO_INESPERADO, fallo.mensaje.value)
        assertNull(roto.mensaje.value)
    }

    @Test
    fun `las cuentas de barra salen en la zona sin mesas`() {
        vm.abrirBarra("Paco") {}
        val barra = vm.estado.value.zonas.first { it.zona.id == Ejemplos.BARRA.id }
        assertEquals(listOf("Paco"), barra.cuentas.map { it.nombre })
        assertTrue(barra.mesas.isEmpty())
    }

    @Test
    fun `una cuenta de barra sin nombre no se abre`() {
        var navego = false
        vm.abrirBarra("   ") { navego = true }
        assertFalse(navego)
        assertEquals("La cuenta de barra necesita un nombre o un apodo", vm.mensaje.value)
    }

    @Test
    fun `sin datos del bar la sala lo sabe en cuanto carga`() = runTest {
        assertTrue(vm.emisor.value.cargado)
        assertNull(vm.emisor.value.emisor)
    }

    @Test
    fun `al guardar los datos del bar desaparece el aviso`() = runTest {
        assertNull(vm.emisor.value.emisor) // crea el ViewModel antes de guardar
        e.emisores.insertar(Ejemplos.EMISOR)
        assertEquals(Ejemplos.EMISOR, vm.emisor.value.emisor)
    }

    @Test
    fun `abrir el cajón cierra el diálogo y avisa si no se abre`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        var cerrado = false
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") { cerrado = true }
        assertTrue(cerrado)
        assertNull(vm.mensaje.value)
        val trabajo = e.trabajos.flujo.value.single()
        e.trabajos.actualizar(trabajo.copy(estado = EstadoTrabajo.FALLIDO))
        assertEquals(CAJON_NO_ABIERTO, vm.mensaje.value)
    }

    @Test
    fun `un PIN malo deja el diálogo abierto con el error`() = runTest {
        // Un camarero, con «Los camareros pueden abrir el cajón sin cobrar» apagado.
        quien.actor = Ejemplos.CAMARERO_TABLET
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        var cerrado = false
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "9999") { cerrado = true }
        assertNotNull(vm.errorPin.value)
        assertFalse(cerrado)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `dos toques seguidos abren el cajón una sola vez`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        // La transacción espera: la primera apertura sigue en curso cuando llega el segundo toque.
        val puerta = CompletableDeferred<Unit>()
        val lenta = object : Transaccion {
            override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
                puerta.await()
                return bloque()
            }
        }
        val abrir = AbrirCajon(lenta, e.impresoras, e.ajustes, e.trabajos, e.salud, e.auditoria, e.exigirPermiso, e.exigirTurno, e.reloj, e.ids, e.quien)
        val lento = SalaViewModel(PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra), ExtrasCaja(ConsultarEmisor(e.emisores), abrir, e.trabajos))
        lento.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") {}
        assertTrue(lento.abriendo.value)
        lento.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") {}
        puerta.complete(Unit)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.CAJON_ABIERTO })
        assertEquals(1, e.trabajos.flujo.value.size)
    }

    @Test
    fun `abriendo se libera en cuanto existe el trabajo aunque siga pendiente`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") {}
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.flujo.value.single().estado)
        assertFalse(vm.abriendo.value)
    }

    @Test
    fun `sin impresora de caja se cierra el diálogo y el aviso sale por mensaje`() = runTest {
        e.almacenPin.pin = "1234"
        var cerrado = false
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") { cerrado = true }
        assertTrue(cerrado)
        assertEquals(CAJON_SIN_IMPRESORA, vm.mensaje.value)
        assertNull(vm.errorPin.value)
        assertFalse(vm.abriendo.value)
    }

    @Test
    fun `con la caja sin cajón se cierra el diálogo y el aviso sale por mensaje`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja(conCajon = false)
        var cerrado = false
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") { cerrado = true }
        assertTrue(cerrado)
        assertEquals("La impresora de caja no tiene cajón", vm.mensaje.value)
        assertNull(vm.errorPin.value)
        assertFalse(vm.abriendo.value)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `la zona elegida vive en el ViewModel`() {
        assertNull(vm.zonaElegida.value)
        vm.elegirZona("zona-terraza")
        assertEquals("zona-terraza", vm.zonaElegida.value)
    }

    @Test
    fun `sin pantalla que lo recoja la sala no consulta el puerto`() = runTest {
        var suscripciones = 0
        val puerto = object : PuertoSala {
            private fun <T> contar(valor: T) = flow { suscripciones++; emit(valor); awaitCancellation() }
            override fun observarSala() = contar(PlanoSala(emptyList(), emptyList()))
            override fun observarAbiertas() = contar(emptyList<Cuenta>())
            override fun observarPases() = contar(emptyMap<String, Pase>())
            override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = error("no se usa")
            override suspend fun abrirBarra(nombre: String): Cuenta = error("no se usa")
        }
        val v = SalaViewModel(puerto, extras = null)
        assertEquals(0, suscripciones)
        val lector = CoroutineScope(Dispatchers.Unconfined).launch { v.estado.collect {} }
        assertEquals(3, suscripciones)
        assertTrue(v.estado.value.cargada)
        lector.cancel()
    }

    @Test
    fun `el motivo elegido y la nota de «Otro» llegan al Registro`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        vm.abrirCajon(MotivoCajon.OTRO, "  Dar cambio a un cliente ", null) {}
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals("Otro", ev.motivo)
        assertEquals(MotivoCajon.OTRO.name, ev.datos["motivoCajon"])
        assertEquals("Dar cambio a un cliente", ev.datos["nota"])
    }

    @Test
    fun `con «Otro» y sin nota el cajón no se abre, se cierra el diálogo y se avisa`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        var cerrado = false
        vm.abrirCajon(MotivoCajon.OTRO, "  ", null) { cerrado = true }
        assertTrue(cerrado)
        assertEquals("Escribe una nota", vm.mensaje.value)
        assertNull(vm.errorPin.value)
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertFalse(vm.abriendo.value)
    }

    @Test
    fun `con la caja cerrada el cajón cierra su diálogo y ofrece abrirla`() = runTest {
        val sinCaja = Escenario().also { it.almacenPin.pin = "1234"; runBlocking { it.configurarCaja() } }
        val v = SalaViewModel(
            PuertoSalaLocal(sinCaja.catalogo, sinCaja.cuentas, sinCaja.abrirMesa, sinCaja.abrirBarra),
            ExtrasCaja(ConsultarEmisor(sinCaja.emisores), sinCaja.abrirCajon, sinCaja.trabajos),
        )
        var cerrado = false
        v.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") { cerrado = true }
        assertTrue(cerrado)
        assertTrue(v.pideAbrirCaja.value)
        assertNull(v.mensaje.value)
        assertFalse(v.abriendo.value)
        assertTrue(sinCaja.trabajos.flujo.value.isEmpty())
        v.descartarPeticionCaja()
        assertFalse(v.pideAbrirCaja.value)
        v.pedirAbrirCaja()
        assertTrue(v.pideAbrirCaja.value)
    }

    @Test
    fun `con una caja de otra jornada el cajón cierra su diálogo y deja el aviso para otro`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        e.reloj.ts += 2 * 86_400_000L
        var cerrado = false
        vm.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") { cerrado = true }
        assertTrue(cerrado)
        assertFalse(vm.pideAbrirCaja.value)
        // En un diálogo que se queda, no en el aviso breve.
        assertTrue(vm.cajaDeOtraJornada.value!!.startsWith("Hay una caja sin cerrar del día"))
        assertNull(vm.mensaje.value)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }
}
