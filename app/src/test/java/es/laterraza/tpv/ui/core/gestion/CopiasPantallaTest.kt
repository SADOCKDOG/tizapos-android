package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import android.net.Uri
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.lan.AceptarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.DireccionServidor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.RechazarEmparejamiento
import es.laterraza.tpv.application.personal.CambiarEmpleadoDispositivo
import es.laterraza.tpv.application.personal.ConsultarDispositivos
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.RenombrarDispositivo
import es.laterraza.tpv.application.personal.RevocarDispositivo
import es.laterraza.tpv.data.lan.Reparto
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Copias: la contraseña, la exportación y la «Última copia»; solo para el encargado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CopiasPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also {
        // 25/11/2026 13:30 en Madrid; antes de abrir la sesión, que caduca con el reloj.
        it.reloj.ts = ZonedDateTime.of(2026, 11, 25, 13, 30, 0, 0, ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        it.sesion.abrir()
    }

    private val sinContrasena = "Fija la contraseña de las copias para poder exportar."
    private val apuntarla = "Apúntala fuera de la tablet: si la tablet se rompe, sin ella la copia no sirve."
    private val fallo = "No se pudo guardar la copia. Prueba otra vez o elige otra carpeta."

    /** El «Guardar como» de las pruebas: apunta lo que se le pide y contesta [uri] (null = el encargado cancela). */
    private class RegistroFalso(var uri: Uri?, var contesta: Boolean = true) : ActivityResultRegistry() {
        val nombres = mutableListOf<String>()
        private var pendiente: Int? = null
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            nombres += input as String
            if (!contesta) {
                pendiente = requestCode
                return
            }
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, uri as O)
        }

        /** Contesta ahora a un selector que se dejó abierto (con [contesta] en falso). */
        fun contestar(resultado: Uri?) {
            val codigo = pendiente ?: return
            pendiente = null
            dispatchResult(codigo, resultado)
        }
    }

    private var gastadas = 0

    private fun pantalla(exportarAlAbrir: Boolean = false, registro: RegistroFalso = RegistroFalso(null)): CopiasViewModel {
        val vm = CopiasViewModel(casosGestion(e))
        val dueno = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registro
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) { CopiasPantalla(vm, exportarAlAbrir, alLanzarExportacion = { gastadas++ }) }
        }
        compose.waitForIdle()
        return vm
    }

    private fun escribir(una: String, otra: String) {
        compose.onNodeWithText("Contraseña de las copias").performTextInput(una)
        compose.onNodeWithText("Repítela").performTextInput(otra)
    }

    private fun pulsar(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `sin nada lo dice y no deja exportar`() {
        pantalla()
        compose.onNodeWithText("Aún no hay ninguna copia").assertExists()
        compose.onNodeWithText(sinContrasena).assertExists()
        compose.onNodeWithText(apuntarla).assertExists()
        compose.onNodeWithText("Guardar contraseña").assertExists()
        compose.onNodeWithText("Exportar copia").assertIsNotEnabled()
    }

    @Test
    fun `una contraseña corta dice el mínimo y no se guarda`() {
        pantalla()
        escribir("corta", "corta")
        pulsar("Guardar contraseña")
        compose.onNodeWithText("Mínimo 8 caracteres").assertExists()
        compose.onNodeWithText("Contraseña guardada").assertDoesNotExist()
        assertNull(e.almacenCopias.clave)
    }

    @Test
    fun `dos contraseñas distintas lo dicen y no se guarda`() {
        pantalla()
        escribir("claveLarga1", "claveLarga2")
        pulsar("Guardar contraseña")
        compose.onNodeWithText("Las dos contraseñas no coinciden").assertExists()
        assertNull(e.almacenCopias.clave)
    }

    @Test
    fun `una buena se guarda tal cual, deja exportar y cambiarla lo avisa`() {
        pantalla()
        escribir("Contraseña Ñandú 1", "Contraseña Ñandú 1")
        pulsar("Guardar contraseña")
        compose.onNodeWithText("Contraseña guardada").assertExists()
        compose.onNodeWithText("Cambiar contraseña").assertExists()
        compose.onNodeWithText("Exportar copia").assertIsEnabled()
        compose.onNodeWithText(sinContrasena).assertDoesNotExist()
        assertEquals("Contraseña Ñandú 1", e.almacenCopias.clave)

        escribir("otraClave123", "otraClave123")
        pulsar("Cambiar contraseña")
        compose.onNodeWithText("Contraseña cambiada. Las copias anteriores siguen con la contraseña antigua.").assertExists()
        compose.onNodeWithText("Contraseña guardada").assertDoesNotExist()
        assertEquals("otraClave123", e.almacenCopias.clave)
    }

    @Test
    fun `la contraseña no aparece en ningún texto tras guardarla`() {
        pantalla()
        escribir("claveSecreta1", "claveSecreta1")
        pulsar("Guardar contraseña")
        compose.onNodeWithText("Contraseña guardada").assertExists()
        compose.onAllNodes(hasText("claveSecreta1", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText("claveSecreta1", substring = true, ignoreCase = true)).assertCountEquals(0)
    }

    @Test
    fun `exportar bien enseña el fichero y la última copia`() {
        e.almacenCopias.clave = "claveLarga1"
        e.destinoCopia.nombreReal = "banco.ltcopia"
        val vm = pantalla()
        vm.exportar("file:///carpeta/banco.ltcopia")
        compose.waitForIdle()
        compose.onNodeWithText("Copia guardada: banco.ltcopia").assertExists()
        compose.onNodeWithText("Última copia: 25/11/2026 13:30 · banco.ltcopia").assertExists()
        compose.onNodeWithText("Aún no hay ninguna copia").assertDoesNotExist()
        assertEquals("banco.ltcopia", e.almacenCopias.ultimaCopia?.fichero)
    }

    @Test
    fun `si el destino no dice el nombre real, vale el propuesto`() {
        e.almacenCopias.clave = "claveLarga1"
        val vm = pantalla()
        assertEquals("tizapos-copia-2026-11-25-1330.ltcopia", vm.nombrePropuesto())
        vm.exportar("file:///carpeta/x")
        compose.waitForIdle()
        compose.onNodeWithText("Copia guardada: tizapos-copia-2026-11-25-1330.ltcopia").assertExists()
    }

    @Test
    fun `si el destino falla lo dice y la última copia no cambia`() {
        e.almacenCopias.clave = "claveLarga1"
        e.almacenCopias.ultimaCopia = UltimaCopia(e.reloj.ts - 86_400_000L, "vieja.ltcopia")
        e.destinoCopia.falloAlEscribir = RuntimeException("disco lleno")
        val vm = pantalla()
        vm.exportar("file:///carpeta/nueva.ltcopia")
        compose.waitForIdle()
        compose.onNodeWithText(fallo).assertExists()
        compose.onNodeWithText("Última copia: 24/11/2026 13:30 · vieja.ltcopia").assertExists()
        assertEquals("vieja.ltcopia", e.almacenCopias.ultimaCopia?.fichero)
        assertEquals(0, e.auditoria.eventos.count { it.tipo == TipoEvento.COPIA_EXPORTADA })
    }

    @Test
    fun `mientras exporta el botón dice Exportando y está desactivado`() {
        e.almacenCopias.clave = "claveLarga1"
        val puerta = CompletableDeferred<Unit>()
        e.destinoCopia.alEscribir = { puerta.await() }
        val vm = pantalla()
        vm.exportar("file:///carpeta/x.ltcopia")
        compose.waitForIdle()
        compose.onNodeWithText("Exportando…").assertIsNotEnabled()
        compose.onNodeWithText("Exportar copia").assertDoesNotExist()
        puerta.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("Exportar copia").assertIsEnabled()
        compose.onNodeWithText("Exportando…").assertDoesNotExist()
    }

    @Test
    fun `el botón pide el Guardar como con el nombre propuesto y exporta lo que elige`() {
        e.almacenCopias.clave = "claveLarga1"
        e.destinoCopia.nombreReal = "elegido.ltcopia"
        val registro = RegistroFalso(Uri.parse("file:///carpeta/elegido.ltcopia"))
        pantalla(registro = registro)
        pulsar("Exportar copia")
        assertEquals(listOf("tizapos-copia-2026-11-25-1330.ltcopia"), registro.nombres)
        compose.onNodeWithText("Copia guardada: elegido.ltcopia").assertExists()
    }

    @Test
    fun `un segundo toque con el Guardar como abierto no abre otro, y tras cancelar se puede volver a abrir`() {
        e.almacenCopias.clave = "claveLarga1"
        val registro = RegistroFalso(null, contesta = false)
        pantalla(registro = registro)
        pulsar("Exportar copia")
        pulsar("Exportar copia")
        assertEquals(1, registro.nombres.size)
        registro.contestar(null)
        compose.waitForIdle()
        pulsar("Exportar copia")
        assertEquals(2, registro.nombres.size)
    }

    @Test
    fun `el nombre de reserva es el propuesto al lanzar el selector aunque el reloj avance`() {
        e.almacenCopias.clave = "claveLarga1"
        val registro = RegistroFalso(null, contesta = false)
        pantalla(registro = registro)
        pulsar("Exportar copia")
        assertEquals(listOf("tizapos-copia-2026-11-25-1330.ltcopia"), registro.nombres)
        // Un minuto: la sesión del encargado caduca con el reloj y no debe cortar la prueba.
        e.reloj.ts += 60_000L
        registro.contestar(Uri.parse("file:///carpeta/x"))
        compose.waitForIdle()
        compose.onNodeWithText("Copia guardada: tizapos-copia-2026-11-25-1330.ltcopia").assertExists()
        assertEquals("tizapos-copia-2026-11-25-1330.ltcopia", e.almacenCopias.ultimaCopia?.fichero)
    }

    @Test
    fun `al volver a abrir la pestaña se borran el aviso y los errores de la visita anterior`() {
        val vm = pantalla()
        escribir("corta", "corta")
        pulsar("Guardar contraseña")
        compose.onNodeWithText("Mínimo 8 caracteres").assertExists()
        assertEquals("Mínimo 8 caracteres", vm.estado.value.errorUna)
        vm.abrir()
        compose.waitForIdle()
        assertNull(vm.estado.value.errorUna)
        assertNull(vm.estado.value.errorOtra)
        compose.onNodeWithText("Mínimo 8 caracteres").assertDoesNotExist()

        e.almacenCopias.clave = "claveLarga1"
        vm.exportar("file:///carpeta/x.ltcopia")
        compose.waitForIdle()
        compose.onAllNodes(hasText("Copia guardada", substring = true)).assertCountEquals(1)
        vm.abrir()
        compose.waitForIdle()
        assertNull(vm.estado.value.aviso)
        assertEquals(false, vm.estado.value.avisoEsError)
        compose.onAllNodes(hasText("Copia guardada", substring = true)).assertCountEquals(0)
    }

    @Test
    fun `cancelar el Guardar como no enseña ni apunta nada`() {
        e.almacenCopias.clave = "claveLarga1"
        val registro = RegistroFalso(null)
        pantalla(registro = registro)
        pulsar("Exportar copia")
        assertEquals(1, registro.nombres.size)
        compose.onNodeWithText(fallo).assertDoesNotExist()
        compose.onAllNodes(hasText("Copia guardada", substring = true)).assertCountEquals(0)
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(e.destinoCopia.escritos.isEmpty())
        assertEquals(0, e.auditoria.eventos.count { it.tipo == TipoEvento.COPIA_EXPORTADA })
    }

    @Test
    fun `al abrir con exportar y contraseña lanza el Guardar como una sola vez`() {
        e.almacenCopias.clave = "claveLarga1"
        val registro = RegistroFalso(null)
        pantalla(exportarAlAbrir = true, registro = registro)
        assertEquals(1, registro.nombres.size)
        assertEquals(1, gastadas)
        // Una recomposición (al aparecer un mensaje) no lo repite.
        compose.onNodeWithText("Exportar copia").performClick()
        compose.waitForIdle()
        assertEquals(1, gastadas)
    }

    @Test
    fun `al abrir con exportar y sin contraseña solo enseña el formulario`() {
        val registro = RegistroFalso(Uri.parse("file:///carpeta/x.ltcopia"))
        pantalla(exportarAlAbrir = true, registro = registro)
        assertTrue(registro.nombres.isEmpty())
        // La petición se gasta aunque no se lance: guardar la contraseña después no abre el selector.
        assertEquals(1, gastadas)
        compose.onNodeWithText(sinContrasena).assertExists()
        compose.onNodeWithText("Guardar contraseña").assertExists()
    }

    @Test
    fun `sin exportar al abrir no lanza nada`() {
        e.almacenCopias.clave = "claveLarga1"
        val registro = RegistroFalso(null)
        pantalla(registro = registro)
        assertTrue(registro.nombres.isEmpty())
    }

    @Test
    fun `el Registro enseña Copia exportada con el fichero después`() {
        assertEquals("Copia exportada", queEs(TipoEvento.COPIA_EXPORTADA))
        e.almacenCopias.clave = "claveLarga1"
        e.destinoCopia.nombreReal = "mi-copia.ltcopia"
        val vm = pantalla()
        vm.exportar("file:///carpeta/mi-copia.ltcopia")
        compose.waitForIdle()
        val registro = RegistroViewModel(casosGestion(e))
        registro.recargar()
        compose.waitForIdle()
        val linea = registro.lineas.value.single { it.que == "Copia exportada" }
        assertEquals("Encargado", linea.quien)
        assertEquals("mi-copia.ltcopia", linea.despues)
    }

    @Test
    fun `Copias es la última pestaña`() {
        assertEquals(Pestana.COPIAS, Pestana.entries.last())
        assertEquals("Copias", Pestana.COPIAS.titulo)
    }

    // --- La pestaña en Gestión ---

    private class Servidor : InfoServidor {
        override val estado: StateFlow<EstadoServidor> = MutableStateFlow(EstadoServidor.Parado)
        override fun direccion(): DireccionServidor? = null
    }

    private class SinReparto : Reparto {
        override fun abrir() = Unit
        override fun cerrar() = Unit
    }

    private fun gestion(
        pestana: Pestana = Pestana.CARTA,
        exportarCopia: Boolean = false,
        registro: RegistroFalso = RegistroFalso(null),
        restauracion: StateRestorationTester? = null,
    ) {
        val casos = casosGestion(e)
        val dispositivos = CasosDispositivos(
            ConsultarDispositivos(e.dispositivos),
            ConsultarEmpleados(e.empleados, e.jornada),
            RenombrarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
            CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
            RevocarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
            CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj),
            AceptarEmparejamiento(e.tx, e.emparejamientos, e.dispositivos, e.secretos, e.sesion, e.auditoria, e.reloj, e.ids),
            RechazarEmparejamiento(e.emparejamientos, e.sesion, e.auditoria, e.reloj, e.ids),
            e.emparejamientos,
            Servidor(),
            e.reloj,
            CasosReparto(SinReparto(), { null }, Dispatchers.Unconfined),
        )
        val dueno = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registro
        }
        val gestionVm = GestionViewModel(casos, e.sesionTablet::abrirGestion)
        val copiasVm = CopiasViewModel(casos)
        val contenido: @Composable () -> Unit = {
          CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) {
            GestionPantalla(
                gestionVm, cartaGestion(casos), SalaGestionViewModel(casos),
                CalendarioViewModel(casos), RegistroViewModel(casos), EmisorGestionViewModel(casos), ImpresorasGestionViewModel(casos),
                PersonalGestionViewModel(e.personal), DispositivosGestionViewModel(dispositivos), CajaGestionViewModel(casos),
                VentasCamareroViewModel(casos), FichajesViewModel(casos), ClientesViewModel(casos), StockViewModel(casos),
                es.laterraza.tpv.ui.core.cuenta.SaldarViewModel(e.clientes, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona),
                es.laterraza.tpv.ui.core.caja.CajaViewModel(es.laterraza.tpv.ui.core.caja.CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion)),
                recuentoStock = RecuentoViewModel(casos), mermasStock = MermasViewModel(casos), fiscal = FiscalViewModel(casos),
                copias = copiasVm, tarjeta = TarjetaGestionViewModel(casosTarjeta(e)), web = WebGestionViewModel(casosWeb(e)),
                pestanaInicial = pestana,
                exportarCopia = exportarCopia,
                alVolver = {},
            )
          }
        }
        if (restauracion != null) restauracion.setContent(contenido) else compose.setContent(contenido)
        compose.waitForIdle()
    }

    @Test
    fun `como camarero Gestión no se abre y la pestaña no aparece`() {
        e.sesion.cerrar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), e.codificadorPin.codificar("1111"))
            e.sesionTablet.entrar("emp-paco", "1111")
        }
        gestion()
        compose.onNodeWithText("Copias").assertDoesNotExist()
    }

    @Test
    fun `como encargado la pestaña aparece y enseña la contraseña pendiente`() {
        e.sesion.cerrar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        }
        gestion()
        compose.onNodeWithText("Copias").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(sinContrasena).assertExists()
        compose.onNodeWithText("Aún no hay ninguna copia").assertExists()
    }

    // --- El guard de «una sola vez» en Gestión ---

    private fun comoEncargado() {
        e.sesion.cerrar()
        e.almacenCopias.clave = "claveLarga1"
        runBlocking {
            e.almacenPin.pin = "4321"
            e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        }
    }

    @Test
    fun `en Gestión llegar a Copias con exportar lanza el Guardar como una vez y un giro no lo repite`() {
        comoEncargado()
        val registro = RegistroFalso(null)
        val restauracion = StateRestorationTester(compose)
        gestion(Pestana.COPIAS, exportarCopia = true, registro = registro, restauracion = restauracion)
        assertEquals(1, registro.nombres.size)

        restauracion.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar copia").assertExists()
        assertEquals(1, registro.nombres.size)
    }

    @Test
    fun `en Gestión cambiar de pestaña y volver a Copias no relanza el Guardar como`() {
        comoEncargado()
        val registro = RegistroFalso(null)
        gestion(Pestana.COPIAS, exportarCopia = true, registro = registro)
        assertEquals(1, registro.nombres.size)
        compose.onNodeWithText("Fiscal").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Copias").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar copia").assertExists()
        assertEquals(1, registro.nombres.size)
    }

    @Test
    fun `en Gestión exportar solo vale si se llega con la pestaña Copias`() {
        comoEncargado()
        val registro = RegistroFalso(null)
        gestion(Pestana.CARTA, exportarCopia = true, registro = registro)
        compose.onNodeWithText("Copias").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar copia").assertExists()
        assertTrue(registro.nombres.isEmpty())
    }

    @Test
    fun `la barra de Gestión dice la versión instalada`() {
        comoEncargado()
        gestion()
        compose.onNodeWithText("Versión ${es.laterraza.tpv.BuildConfig.VERSION_NAME}").assertExists()
    }
}
