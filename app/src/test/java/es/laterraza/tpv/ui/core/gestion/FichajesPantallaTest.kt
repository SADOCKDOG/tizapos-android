package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import es.laterraza.tpv.application.Escenario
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
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/** Gestión › Fichajes: la lista con sus marcas, el historial, el diálogo de corregir y la pestaña solo para el encargado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h1600dp")
class FichajesPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val dia7 = LocalDate.of(2026, 11, 7)
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private fun tramo(id: String, empleadoId: String, jornada: LocalDate, entrada: String, salida: String?) = Tramo(
        id = id, empleadoId = empleadoId, jornada = jornada, entrada = ts(entrada), salida = salida?.let(::ts),
        origen = OrigenTramo.FICHADO, relojSospechoso = false, sustituyeA = null, sustituido = false,
        estado = EstadoTramo.VIGENTE, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
    )

    /** Domingo 8 a las 20:00. Paco: 12:00–16:00 y 17:00–19:30 el 8. Ana: entró el 7 a las 20:00 y no fichó la salida. */
    private fun preparar() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        e.empleados.flujo.value = e.empleados.flujo.value +
            Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO) + Empleado("emp-ana", "Ana", RolEmpleado.CAMARERO)
        e.tramos.insertar(tramo("t3", "emp-ana", dia7, "2026-11-07T20:00", null))
        e.tramos.insertar(tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.tramos.insertar(tramo("t2", "emp-paco", dia8, "2026-11-08T17:00", "2026-11-08T19:30"))
    }

    private fun campo(etiqueta: String) = compose.onNode(hasSetTextAction() and hasText(etiqueta))

    private fun pantalla(): FichajesViewModel {
        val vm = FichajesViewModel(casosGestion(e))
        compose.setContent { FichajesPantalla(vm) }
        compose.waitForIdle()
        return vm
    }

    @Test
    fun `la lista enseña las horas, el total del día, Sin salida y las marcas`() {
        preparar()
        e.sesion.abrir()
        runBlocking {
            e.corregirTramo("t1", ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
            e.anularTramo("t2", MotivoCorreccion.ERROR, null)
            e.anadirTramo("emp-paco", ts("2026-11-08T09:00"), ts("2026-11-08T11:00"), MotivoCorreccion.OLVIDO, null)
        }
        val vm = pantalla()
        vm.elegirRango(dia7, dia8)
        compose.waitForIdle()
        compose.onNodeWithText("Del 07/11/2026 al 08/11/2026").assertExists()
        compose.onNodeWithText("Sábado 07/11/2026").assertExists()
        compose.onNodeWithText("Domingo 08/11/2026").assertExists()
        compose.onNodeWithText("Sin salida").assertExists()
        compose.onNodeWithText("corregido").assertExists()
        compose.onNodeWithText("añadido").assertExists()
        compose.onNodeWithText("anulado").assertExists()
        // 2 h (añadido) + 3 h 30 min (corregido); el anulado no suma.
        compose.onNodeWithText("Total del día: 5 h 30 min").assertExists()
    }

    @Test
    fun `al tocar un tramo corregido se abre su historial`() {
        preparar()
        e.sesion.abrir()
        runBlocking { e.corregirTramo("t1", ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null) }
        pantalla()
        compose.onNodeWithText("corregido").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Historial del fichaje").assertExists()
        compose.onNodeWithText("Fichado").assertExists()
        compose.onNodeWithText("12:00–16:00").assertExists()
        compose.onNodeWithText("Encargado · 08/11/2026 20:00 · Fichó a otra hora").assertExists()
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Historial del fichaje").assertDoesNotExist()
    }

    @Test
    fun `corregir desde el diálogo guarda con el motivo elegido`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onAllNodesWithText("Corregir")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Corregir el fichaje").assertExists()
        campo("Entrada").performTextReplacement("12:30")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Elige un motivo").assertExists()
        compose.onNodeWithText("Fichó a otra hora").performClick()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Corregir el fichaje").assertDoesNotExist()
        compose.onNodeWithText("corregido").assertExists()
        assertEquals(1, e.tramos.flujo.value.count { it.sustituido })
    }

    @Test
    fun `al corregir se puede marcar la salida al día siguiente`() {
        preparar()
        e.sesion.abrir()
        val vm = pantalla()
        vm.elegirDia(dia7)
        compose.waitForIdle()
        compose.onNodeWithText("Corregir").performClick()
        compose.waitForIdle()
        campo("Salida").performTextReplacement("02:00")
        compose.onNodeWithText("Salida al día siguiente").performClick()
        compose.onNodeWithText("Olvidó fichar").performClick()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("02:00 del 08/11").assertExists()
        compose.onNodeWithText("Total del día: 6 h 00 min").assertExists()
    }

    @Test
    fun `anular pide el motivo y con Otro la nota`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onAllNodesWithText("Anular")[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Anular el fichaje").assertExists()
        compose.onNodeWithText("Paco · 17:00–19:30").assertExists()
        compose.onNodeWithText("Otro").performClick()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Con «Otro» hay que escribir una nota").assertExists()
        campo("Nota").performTextReplacement("Fichó dos veces")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("anulado").assertExists()
        compose.onNodeWithText("Total del día: 4 h 00 min").assertExists()
    }

    @Test
    fun `añadir un tramo eligiendo a quién`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onNodeWithText("Añadir tramo").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir un fichaje").assertExists()
        // En el diálogo, Paco sale como opción (además de en el filtro y en la lista).
        compose.onAllNodes(hasText("Paco") and hasAnyAncestor(isDialog())).assertCountEquals(1)
        compose.onNode(hasText("Paco") and hasAnyAncestor(isDialog())).performClick()
        campo("Entrada").performTextReplacement("09:00")
        campo("Salida").performTextReplacement("11:00")
        compose.onNodeWithText("Olvidó fichar").performClick()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("añadido").assertExists()
        compose.onNodeWithText("Total del día: 8 h 30 min").assertExists()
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

    private fun gestion() {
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
        compose.setContent {
            GestionPantalla(
                GestionViewModel(casos, e.sesionTablet::abrirGestion), cartaGestion(casos), SalaGestionViewModel(casos),
                CalendarioViewModel(casos), RegistroViewModel(casos), EmisorGestionViewModel(casos), ImpresorasGestionViewModel(casos),
                PersonalGestionViewModel(e.personal), DispositivosGestionViewModel(dispositivos), CajaGestionViewModel(casos),
                VentasCamareroViewModel(casos), FichajesViewModel(casos), ClientesViewModel(casos), StockViewModel(casos),
                es.laterraza.tpv.ui.core.cuenta.SaldarViewModel(e.clientes, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona),
                es.laterraza.tpv.ui.core.caja.CajaViewModel(es.laterraza.tpv.ui.core.caja.CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion)),
                recuentoStock = RecuentoViewModel(casos), mermasStock = MermasViewModel(casos), fiscal = FiscalViewModel(casos), copias = CopiasViewModel(casos), tarjeta = TarjetaGestionViewModel(casosTarjeta(e)), web = WebGestionViewModel(casosWeb(e)),
                alVolver = {},
            )
        }
        compose.waitForIdle()
    }

    @Test
    fun `como camarero Gestión no se abre y la pestaña no aparece`() {
        preparar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.empleados.insertar(Empleado("emp-luis", "Luis", RolEmpleado.CAMARERO), e.codificadorPin.codificar("1111"))
            e.sesionTablet.entrar("emp-luis", "1111")
        }
        gestion()
        compose.onNodeWithText("Fichajes").assertDoesNotExist()
    }

    @Test
    fun `como encargado la pestaña aparece y enseña los fichajes`() {
        preparar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        }
        gestion()
        compose.onNodeWithText("Fichajes").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Jornada del 08/11/2026").assertExists()
        compose.onNodeWithText("Total del día: 6 h 30 min").assertExists()
    }

    @Test
    fun `exportar deja elegir y al guardar avisa con el nombre del fichero`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onNodeWithText("Exportar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar fichajes").assertExists()
        compose.onNodeWithText("Del 08/11/2026 al 08/11/2026").assertExists()
        compose.onNodeWithText("Este mes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Del 01/11/2026 al 30/11/2026").assertExists()
        compose.onNodeWithText("Guardar CSV").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardado en Descargas: fichajes_2026-11.csv").assertExists()
    }

    @Test
    @Config(sdk = [28], application = Application::class, qualifiers = "w1280dp-h1600dp")
    fun `en un Android antiguo el diálogo avisa que el CSV necesita Android 10`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onNodeWithText("Exportar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar CSV necesita Android 10 o superior").assertExists()
    }

    @Test
    fun `en Android 10 el diálogo no avisa del antiguo`() {
        preparar()
        e.sesion.abrir()
        pantalla()
        compose.onNodeWithText("Exportar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar CSV necesita Android 10 o superior").assertDoesNotExist()
    }
}
