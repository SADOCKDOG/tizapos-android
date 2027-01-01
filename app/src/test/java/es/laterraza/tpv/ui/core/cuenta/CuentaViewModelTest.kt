package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.cuenta.AltaClienteAlFiar
import es.laterraza.tpv.application.comoEncargado
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.cuenta.AltaCliente
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.FakeCuentasCliente
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.cobro.CobroPantalla
import es.laterraza.tpv.ui.core.cobro.CobroViewModel
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuentaLocal
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CuentaViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { runBlocking { it.abrirCaja() } }
    private val tic = MutableStateFlow(e.reloj.ts)
    /** Quien está identificado en la tablet: el encargado, como [quien]. */
    private val operador = MutableStateFlow<Operador?>(Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO))
    private val puertoLocal by lazy {
        PuertoCuentaLocal(
            e.catalogo, e.cuentas,
            CasosCuenta(
                e.anadir, e.anotar, e.enviar, e.marchar, e.servir,
                e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad,
            ),
            GestionCuenta(e.calendario, e.agotados, e.ofertas, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
            tic,
            quien = quien,
            operador = operador,
        )
    }
    private val vm by lazy {
        CuentaViewModel(puertoLocal).also { v -> pantalla.launch { v.estado.collect {} } }
    }

    /** El estado solo se calcula con alguien mirando (como la pantalla): este recolector hace de pantalla. */
    private val pantalla = CoroutineScope(Dispatchers.Unconfined)

    @After
    fun cerrarPantalla() = pantalla.cancel()

    private suspend fun abrirI1(): String = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id.also { vm.abrir(it) }

    private fun lineas(): List<LineaCuenta> = vm.estado.value.cuenta!!.lineas

    @Test
    fun `al abrir carga la cuenta con su título, la carta y los motivos`() = runTest {
        val id = abrirI1()
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertEquals(id, v.cuentaId)
        assertEquals("Mesa I1", v.titulo)
        assertEquals(3, v.carta.familias.size)
        assertEquals(Ejemplos.MOTIVOS, v.motivos)
    }

    @Test
    fun `el título usa el nombre que la cuenta tenía aunque la mesa se haya renombrado`() = runTest {
        val cuenta = Ejemplos.mesaI1().copy(mesaNombre = "T4")
        e.cuentas.cuentas.value = mapOf(cuenta.id to cuenta)
        vm.abrir(cuenta.id)
        assertEquals("Mesa T4", vm.estado.value.titulo)
    }

    @Test
    fun `añadir y enviar deja las bebidas marchadas y los segundos en espera`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.anadir(Ejemplos.SECRETO.id, "fmt-secreto-racion")
        assertEquals(2, vm.estado.value.pendientes)
        assertEquals(Cents.of(19, 50), vm.estado.value.cuenta!!.total())

        vm.enviar()
        assertEquals(listOf(EstadoLinea.MARCHADA, EstadoLinea.EN_ESPERA), lineas().map { it.estado })
        assertEquals(listOf(Ejemplos.SEGUNDOS), vm.estado.value.pasesEnEspera)

        vm.marchar(Ejemplos.SEGUNDOS.id)
        assertEquals(listOf(EstadoLinea.MARCHADA, EstadoLinea.MARCHADA), lineas().map { it.estado })
        assertTrue(vm.estado.value.pasesEnEspera.isEmpty())
    }

    @Test
    fun `no deja ir al cobro con líneas sin enviar`() = runTest {
        val id = abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var cobro: String? = null
        vm.irACobro { cobro = it }
        assertNull(cobro)
        assertEquals("Quedan 2 líneas sin enviar: envíalas o anúlalas antes de cobrar", vm.mensaje.value)

        vm.descartarMensaje()
        vm.enviar()
        vm.irACobro { cobro = it }
        assertEquals(id, cobro)
    }

    @Test
    fun `sin nada que cobrar no deja ir al cobro`() = runTest {
        abrirI1()
        assertFalse(vm.estado.value.hayQueCobrar)
        var cobro: String? = null
        vm.irACobro { cobro = it }
        assertNull(cobro)
        assertEquals("La cuenta no tiene nada que cobrar", vm.mensaje.value)

        vm.descartarMensaje()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        assertTrue(vm.estado.value.hayQueCobrar)
        vm.anularLinea(lineas().single().id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = null) {}
        assertFalse(vm.estado.value.hayQueCobrar)
    }

    @Test
    fun `anular una línea con un motivo que exige nota pide la nota`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        val linea = lineas().single().id

        var cerrado = false
        vm.anularLinea(linea, Ejemplos.OTRO.id, nota = null, pin = null) { cerrado = true }
        assertEquals("El motivo «Otro» exige una nota", vm.mensaje.value)
        assertTrue("un error que no es del PIN cierra el diálogo", cerrado)
        assertNull(vm.errorPin.value)
        assertEquals(EstadoLinea.PENDIENTE, lineas().single().estado)

        vm.anularLinea(linea, Ejemplos.OTRO.id, nota = "Se derramó", pin = null) {}
        assertEquals(EstadoLinea.ANULADA, lineas().single().estado)
        assertEquals(Cents.ZERO, vm.estado.value.cuenta!!.total())
    }

    @Test
    fun `invitar deja la línea a cero`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        e.almacenPin.pin = "1234"
        var cerrado = false
        vm.invitar(lineas().single().id, "Cliente habitual", pin = "1234") { cerrado = true }
        assertTrue(cerrado)
        assertTrue(lineas().single().esInvitacion)
        assertEquals(Cents.ZERO, vm.estado.value.cuenta!!.total())
    }

    @Test
    fun `con el PIN incorrecto el diálogo sigue abierto y el error sale en el campo`() = runTest {
        quien.actor = Ejemplos.CAMARERO_TABLET
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        e.almacenPin.pin = "1234"
        var cerrado = false
        vm.invitar(lineas().single().id, "Cliente habitual", pin = "0000") { cerrado = true }
        assertFalse(cerrado)
        assertNotNull(vm.errorPin.value)
        assertNull(vm.mensaje.value)
        assertFalse(lineas().single().esInvitacion)

        vm.descartarErrorPin()
        assertNull(vm.errorPin.value)
    }

    @Test
    fun `sin PIN creado el diálogo sigue abierto y pide crearlo`() = runTest {
        quien.actor = Ejemplos.CAMARERO_TABLET
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var cerrado = false
        vm.invitar(lineas().single().id, "Cliente habitual", pin = "1234") { cerrado = true }
        assertFalse(cerrado)
        assertEquals("Crea antes el PIN del encargado en Gestión", vm.errorPin.value)
    }

    @Test
    fun `la nota se pone antes de enviar y se sirve lo marchado`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        val linea = lineas().single().id
        vm.anotar(linea, "sin espuma")
        assertEquals("sin espuma", lineas().single().nota)

        vm.enviar()
        vm.servir(linea)
        assertEquals(EstadoLinea.SERVIDA, lineas().single().estado)
    }

    @Test
    fun `pedir la precuenta la imprime y avisa`() = runTest {
        e.configurarCaja()
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.pedirPrecuenta()
        assertEquals(EstadoCuenta.PRECUENTA, vm.estado.value.cuenta!!.estado)
        assertEquals("Precuenta enviada a la impresora", vm.mensaje.value)
    }

    @Test
    fun `anular la cuenta la cierra y vuelve a la sala`() = runTest {
        val id = abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        var volvio = false
        vm.anularCuenta(Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = null, alCerrar = {}) { volvio = true }
        assertTrue(volvio)
        assertEquals(EstadoCuenta.ANULADA, e.cuenta(id).estado)
    }

    @Test
    fun `al cambiar de cuenta se ve la nueva`() = runTest {
        abrirI1()
        val paco = e.abrirBarra("Paco")
        vm.abrir(paco.id)
        assertEquals(paco.id, vm.estado.value.cuentaId)
        assertEquals("Paco", vm.estado.value.titulo)
        assertTrue(vm.estado.value.cuenta!!.lineas.isEmpty())
    }

    @Test
    fun `se añade con cantidad y se corrige antes de enviar`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana", cantidad = 5)
        val linea = lineas().single()
        assertEquals(5, linea.cantidad)

        vm.cambiarCantidad(linea.id, 3)
        assertEquals(3, lineas().single().cantidad)
        assertEquals(Cents.of(4, 50), vm.estado.value.cuenta!!.total())
    }

    @Test
    fun `lo pendiente se cuenta por producto y la ventana corrige la línea sin nota`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        vm.anotar(lineas().single().id, "sin espuma")
        vm.anadir(Ejemplos.CANA.id, "fmt-cana", cantidad = 3)
        vm.anadir(Ejemplos.SECRETO.id, "fmt-secreto-racion")
        val v = vm.estado.value

        assertEquals(mapOf(Ejemplos.CANA.id to 5, Ejemplos.SECRETO.id to 1), v.pendientePorProducto)
        assertEquals(3, v.lineaPendiente(Ejemplos.CANA.id, "fmt-cana")!!.cantidad)
        assertNull(v.lineaPendiente(Ejemplos.SECRETO.id, "fmt-secreto-plato"))

        vm.enviar()
        assertTrue(vm.estado.value.pendientePorProducto.isEmpty())
        assertNull(vm.estado.value.lineaPendiente(Ejemplos.CANA.id, "fmt-cana"))
    }

    @Test
    fun `un plato no disponible en la franja no aparece`() = runTest {
        val franja = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(franja, Franja.FUERA_DE_SERVICIO))
        abrirI1()
        val v = vm.estado.value
        assertTrue(v.carta.productos.none { it.id == Ejemplos.SECRETO.id })
        assertEquals("Comidas", v.cabeceraFranja)
    }

    @Test
    fun `un plato agotado sale tachado y tocarlo avisa sin añadir`() = runTest {
        abrirI1()
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        assertTrue(Ejemplos.SECRETO.id in vm.estado.value.agotados)
        assertTrue(vm.estado.value.carta.productos.any { it.id == Ejemplos.SECRETO.id })

        vm.anadir(Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)

        assertEquals("Agotado hoy: ${Ejemplos.SECRETO.nombre}", vm.mensaje.value)
        assertTrue(vm.estado.value.cuenta!!.lineas.isEmpty())
    }

    @Test
    fun `la pulsación larga marca y desmarca, si hay permiso`() = runTest {
        abrirI1()
        assertTrue(vm.estado.value.puedeMarcarAgotado)
        vm.marcarAgotado(Ejemplos.SECRETO)
        assertTrue(Ejemplos.SECRETO.id in vm.estado.value.agotados)
        vm.quitarAgotado(Ejemplos.SECRETO)
        assertTrue(Ejemplos.SECRETO.id !in vm.estado.value.agotados)
    }

    @Test
    fun `sin permiso no se ofrece el menú`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        operador.value = Operador("emp-paco", "Paco", RolEmpleado.CAMARERO)
        abrirI1()
        assertFalse(vm.estado.value.puedeMarcarAgotado)
    }

    @Test
    fun `el permiso sigue a quien está en la tablet al instante, sin esperar al tic`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        operador.value = Operador("emp-paco", "Paco", RolEmpleado.CAMARERO)
        abrirI1()
        assertFalse(vm.estado.value.puedeMarcarAgotado)
        // La sesión de Gestión no cuenta: decide quien está identificado.
        e.sesion.abrir()
        assertFalse(vm.estado.value.puedeMarcarAgotado)
        operador.value = Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)
        assertTrue(vm.estado.value.puedeMarcarAgotado)
        e.sesion.cerrar()
        assertTrue(vm.estado.value.puedeMarcarAgotado)
        operador.value = null
        assertFalse(vm.estado.value.puedeMarcarAgotado)
    }

    @Test
    fun `al cambiar de franja la carta se recalcula`() = runTest {
        val comidas = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 10 * 60, 11 * 60, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(comidas, Franja.FUERA_DE_SERVICIO))
        abrirI1()
        val antes = vm.estado.value.cabeceraFranja
        e.reloj.ts += 12 * 60 * 60_000L
        tic.value = e.reloj.ts
        assertTrue(antes != vm.estado.value.cabeceraFranja)
    }

    @Test
    fun `una línea ya pedida conserva alérgenos y formato aunque la franja oculte el plato`() = runTest {
        abrirI1()
        vm.anadir(Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        val linea = lineas().single()
        val alergenosAntes = vm.estado.value.alergenosDe(linea)
        val formatoAntes = vm.estado.value.producto(linea)?.formatos?.map { it.id }

        val franja = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(franja, Franja.FUERA_DE_SERVICIO))

        val v = vm.estado.value
        assertTrue(v.carta.productos.none { it.id == Ejemplos.SECRETO.id })
        assertEquals(alergenosAntes, v.alergenosDe(linea))
        assertEquals(formatoAntes, v.producto(linea)?.formatos?.map { it.id })
        assertTrue(v.producto(linea) != null)
    }

    @Test
    fun `si la referencia falla la cuenta carga igualmente y no se cae`() = runTest {
        val id = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        val sinReferencia = object : PuertoCuenta by puertoLocal {
            override suspend fun referencia(): Referencia = throw ErrorCuenta.TransicionInvalida("Sin conexión con la caja")
        }
        val otro = CuentaViewModel(sinReferencia)
        pantalla.launch { otro.estado.collect {} }
        otro.abrir(id)
        val v = otro.estado.value
        assertTrue(v.cargada)
        assertEquals(id, v.cuentaId)
        assertEquals("Mesa I1", v.titulo)
        assertTrue(v.pases.isEmpty())
        assertTrue(v.motivos.isEmpty())
    }

    @Test
    fun `sin red lo añadido se ve al momento aunque la referencia ya no vuelva`() = runTest {
        val id = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        var llamadas = 0
        val sinRed = object : PuertoCuenta by puertoLocal {
            override suspend fun referencia(): Referencia {
                if (++llamadas >= 2) CompletableDeferred<Unit>().await()
                return puertoLocal.referencia()
            }
        }
        val v = CuentaViewModel(sinRed)
        val primera = pantalla.launch { v.estado.collect {} }
        v.abrir(id)
        assertTrue(v.estado.value.cargada)
        primera.cancel()
        advanceTimeBy(6_000)
        runCurrent()
        pantalla.launch { v.estado.collect {} }

        v.anadir(Ejemplos.CANA.id, "fmt-cana")

        assertEquals(1, v.estado.value.cuenta!!.lineas.size)
        assertEquals(1, llamadas)
    }

    @Test
    fun `una referencia que no llega no deja la cuenta en Cargando`() = runTest {
        val id = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        val colgada = object : PuertoCuenta by puertoLocal {
            override suspend fun referencia(): Referencia = CompletableDeferred<Referencia>().await()
        }
        val v = CuentaViewModel(colgada)
        pantalla.launch { v.estado.collect {} }
        v.abrir(id)
        assertTrue(v.estado.value.cargada)
        assertEquals("Mesa I1", v.estado.value.titulo)
    }

    @Test
    fun `al abrir otra cuenta se ven los pases editados en Gestión`() = runTest {
        val id = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        val antes = puertoLocal.referencia()
        val nuevo = Ejemplos.SEGUNDOS.copy(id = "pase-nuevo", nombre = "Postres")
        var editada = false
        val cambiante = object : PuertoCuenta by puertoLocal {
            override suspend fun referencia(): Referencia =
                if (editada) antes.copy(pases = antes.pases + (nuevo.id to nuevo)) else antes
        }
        val v = CuentaViewModel(cambiante)
        pantalla.launch { v.estado.collect {} }
        v.abrir(id)
        assertFalse(nuevo.id in v.estado.value.pases)

        editada = true
        v.abrir(id)
        assertEquals(nuevo, v.estado.value.pases[nuevo.id])
    }

    // El estado del envío desde el móvil (ventana «Enviando…»).

    private fun vmCon(puerto: PuertoCuenta) =
        CuentaViewModel(puerto).also { v -> pantalla.launch { v.estado.collect {} } }

    @Test
    fun `enviarConEstado pasa de Nada a Enviando y a Enviada`() = runTest {
        val puerta = CompletableDeferred<Unit>()
        val lento = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta {
                puerta.await()
                return puertoLocal.enviar(c)
            }
        }
        val v = vmCon(lento)
        val id = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        v.abrir(id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana")
        assertEquals(EstadoEnvio.Nada, v.envio.value)

        v.enviarConEstado()
        assertEquals(EstadoEnvio.Enviando, v.envio.value)
        puerta.complete(Unit)
        assertEquals(EstadoEnvio.Enviada, v.envio.value)
        assertEquals(EstadoLinea.MARCHADA, v.estado.value.cuenta!!.lineas.single().estado)
        assertNull(v.mensaje.value)
    }

    @Test
    fun `si el envío falla queda Fallo con el mensaje y sin aviso duplicado`() = runTest {
        val falla = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida("Sin conexión con la caja")
        }
        val v = vmCon(falla)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana")

        v.enviarConEstado()
        assertEquals(EstadoEnvio.Fallo("Sin conexión con la caja"), v.envio.value)
        assertNull(v.mensaje.value)
    }

    @Test
    fun `un fallo inesperado del envío usa el mensaje genérico`() = runTest {
        val falla = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta = throw IllegalStateException("boom")
        }
        val v = vmCon(falla)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana")

        v.enviarConEstado()
        assertEquals(EstadoEnvio.Fallo(MENSAJE_FALLO_INESPERADO), v.envio.value)
        assertNull(v.mensaje.value)
    }

    @Test
    fun `una segunda llamada durante Enviando se ignora`() = runTest {
        val puerta = CompletableDeferred<Unit>()
        var llamadas = 0
        val lento = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta {
                llamadas++
                puerta.await()
                return puertoLocal.enviar(c)
            }
        }
        val v = vmCon(lento)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana")

        v.enviarConEstado()
        v.enviarConEstado()
        puerta.complete(Unit)
        assertEquals(1, llamadas)
        assertEquals(EstadoEnvio.Enviada, v.envio.value)
    }

    @Test
    fun `cerrarEnvio vuelve a Nada`() = runTest {
        val falla = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida("x")
        }
        val v = vmCon(falla)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana")
        v.enviarConEstado()
        v.cerrarEnvio()
        assertEquals(EstadoEnvio.Nada, v.envio.value)
    }

    @Test
    fun `una orden marca ocupado mientras corre`() = runTest {
        val puerta = CompletableDeferred<Unit>()
        val lento = object : PuertoCuenta by puertoLocal {
            override suspend fun precuenta(c: Cuenta): Cuenta { puerta.await(); return puertoLocal.precuenta(c) }
        }
        e.configurarCaja()
        val v = vmCon(lento)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviar()
        v.pedirPrecuenta()
        assertTrue(v.ocupado.value)
        puerta.complete(Unit)
        assertFalse(v.ocupado.value)
    }

    @Test
    fun `con dos órdenes solapadas ocupado sigue hasta acabar la última`() = runTest {
        val puerta = CompletableDeferred<Unit>()
        val lento = object : PuertoCuenta by puertoLocal {
            override suspend fun precuenta(c: Cuenta): Cuenta { puerta.await(); return puertoLocal.precuenta(c) }
        }
        e.configurarCaja()
        val v = vmCon(lento)
        v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
        v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviar()
        v.pedirPrecuenta(); v.pedirPrecuenta()
        assertTrue(v.ocupado.value)
        puerta.complete(Unit)
        assertFalse(v.ocupado.value)
    }

    @Test
    fun `un aviso del puerto llega a mensaje`() = runTest {
        val avisos = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1)
        val conAvisos = object : PuertoCuenta by puertoLocal {
            override val avisos: kotlinx.coroutines.flow.Flow<String> = avisos
        }
        val v = vmCon(conAvisos)
        runCurrent()
        avisos.tryEmit("Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado")
        runCurrent()
        assertEquals("Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado", v.mensaje.value)
    }

    @Test
    fun `enviar sin cuenta no dice Enviada`() = runTest {
        val v = vmCon(puertoLocal)
        v.abrir("no-existe")
        v.enviarConEstado()
        assertTrue(v.envio.value is EstadoEnvio.Fallo)
    }

    @Test
    fun `al cambiar de cuenta se olvida el Fallo de la anterior`() = runTest {
        val falla = object : PuertoCuenta by puertoLocal {
            override suspend fun enviar(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida("Sin conexión con la caja")
        }
        val v = vmCon(falla)
        val a = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
        v.abrir(a); v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviarConEstado()
        assertTrue(v.envio.value is EstadoEnvio.Fallo)
        v.abrir("otra-cuenta")
        assertEquals(EstadoEnvio.Nada, v.envio.value)
    }

    @Test
    fun `la conexión y autorizaSinPin vienen del puerto`() = runTest {
        val con = MutableStateFlow(EstadoConexion.BUSCANDO)
        val remoto = object : PuertoCuenta by puertoLocal {
            override val conexion = con
            override fun autorizaSinPin() = true
        }
        val v = vmCon(remoto)
        assertEquals(EstadoConexion.BUSCANDO, v.conexion.value)
        assertTrue(v.autorizaSinPin())
    }

    @Test
    fun `en la tablet la conexión es siempre conectado`() {
        assertEquals(EstadoConexion.CONECTADO, puertoLocal.conexion.value)
    }
}

/** El diálogo de «A cuenta» de la pantalla de cobro (spec §4 de fiado), con Robolectric y Compose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class CobroACuentaPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    /** Los casos de fiado cableados con fakes en memoria, como en [es.laterraza.tpv.application.cuenta.ClientesTest]. */
    private inner class Mundo(conCaja: Boolean = true) {
        val quien = QuienCambiable()
        val e = Escenario(quien = quien).also { if (conCaja) runBlocking { it.abrirCaja() } }
        val fichas = FakeCuentasCliente()
        private val altaCaso = AltaCliente(e.tx, fichas, e.sesion, e.auditoria, e.reloj, e.ids)

        /** El alta es de Gestión: como el encargado. */
        suspend fun alta(nombre: String) = e.comoEncargado { altaCaso(nombre) }
        val vm = CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual)
        val aCuenta = CobroACuentaViewModel(
            ConsultarClientes(fichas),
            CobrarACuenta(e.tx, e.cuentas, fichas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, quien, e.exigirPermiso, e.auditoria, e.descontarVenta, e.sinCobroTarjeta), AltaClienteAlFiar(e.tx, fichas, quien, e.exigirPermiso, e.auditoria, e.reloj, e.ids))
        var cobrada: String? = null

        /** Una mesa con una caña enviada, lista para cobrar (I1, con la caja como diga [conCaja]). */
        fun pantalla() {
            val cuentaId = runBlocking {
                var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
                c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
                e.enviar(c.id, c.version).id
            }
            val caja = CajaViewModel(
                CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion),
            )
            compose.setContent { CobroPantalla(vm, caja, aCuenta, cuentaId, alVolver = {}, alCobrado = { cobrada = it }) }
            compose.waitForIdle()
        }
    }

    @Test
    fun `sin clientes activos ofrece crearlo ahí y no cobra hasta elegirlo`() {
        val m = Mundo()
        m.pantalla()
        compose.onNodeWithText("A cuenta").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Aún no hay clientes de fiado: créalo aquí.").assertIsDisplayed()
        compose.onNodeWithText("Cobrar a cuenta").assertIsNotEnabled()
        assertNull(m.cobrada)
        assertTrue(m.e.ventas.ventas.isEmpty())
        assertTrue(m.fichas.guardados.isEmpty())

        // Lo crea el encargado (quien opera en este mundo) y queda elegido: ya se puede cobrar.
        compose.onNodeWithText("Crear cliente").performClick()
        compose.onNodeWithText("Nombre del cliente nuevo").performTextInput("Luis")
        compose.onNodeWithText("Crear y elegir").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Luis"), runBlocking { m.fichas.todos() }.map { it.nombre })
        compose.onNodeWithText("Cobrar a cuenta").assertIsEnabled()
        assertTrue(m.e.ventas.ventas.isEmpty())
    }

    @Test
    fun `con cliente activo confirma, cobra a cuenta y cierra`() {
        val m = Mundo()
        runBlocking { m.alta("Paco") }
        m.pantalla()
        compose.onNodeWithText("A cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paco").assertIsDisplayed()
        compose.onNodeWithText("Paco").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cobrar a cuenta").performClick()
        compose.waitForIdle()

        assert(m.cobrada != null) { "debió cobrar" }
        val venta = m.e.ventas.ventas.getValue(m.cobrada!!)
        assertEquals(MetodoPago.A_CUENTA, venta.pago.metodo)
        assertEquals(Cents.of(1, 50), venta.total)
        assertEquals(EstadoCuenta.COBRADA, runBlocking { m.e.cuenta(venta.cuentaId) }.estado)
        assertEquals(Cents.of(1, 50), m.fichas.guardados.single().importe)
        // El diálogo se cierra con el cobro.
        compose.onNodeWithText("Paco").assertDoesNotExist()
    }

    @Test
    fun `sin turno el error del dominio queda en el diálogo y no cobra`() {
        val m = Mundo(conCaja = false)
        runBlocking { m.alta("Paco") }
        m.pantalla()
        compose.onNodeWithText("A cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paco").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cobrar a cuenta").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("La caja está cerrada: ábrela para cobrar").assertIsDisplayed()
        assertNull(m.cobrada)
        assertTrue(m.e.ventas.ventas.isEmpty())
    }
}
