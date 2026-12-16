package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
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
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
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

/** Gestión › Fiscal (spec §5.3): el resumen de la cadena de ensayo y su comprobación; solo para el encargado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FiscalPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }

    private val explicacion = "Es un ensayo: no se envía a la AEAT ni sale en el ticket."

    private fun pantalla(): FiscalViewModel {
        val vm = FiscalViewModel(casosGestion(e))
        compose.setContent { FiscalPantalla(vm) }
        compose.waitForIdle()
        return vm
    }

    private fun comprobar() {
        compose.onNodeWithText("Comprobar la cadena").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `sin registros lo dice y deja comprobar`() {
        pantalla()
        compose.onNodeWithText("Cadena fiscal (ensayo)").assertExists()
        compose.onNodeWithText(explicacion).assertExists()
        compose.onNodeWithText("Aún no hay registros").assertExists()
        compose.onNodeWithText("Comprobar la cadena").assertExists()
        compose.onNodeWithText("Registros: 0").assertDoesNotExist()
    }

    @Test
    fun `comprobar sin registros contesta debajo del botón`() {
        val aviso = "Comprobado: todavía no hay ningún ticket que revisar"
        pantalla()
        compose.onNodeWithText(aviso).assertDoesNotExist()
        comprobar()
        compose.onNodeWithText(aviso).assertExists()
        compose.onNodeWithText("Aún no hay registros").assertExists()
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.CADENA_FISCAL_COMPROBADA })
    }

    @Test
    fun `con registros enseña cuántos, el primero y el último con su fecha`() {
        // Ejemplos.T0 es el 9 de octubre de 2025 a las 10:53 en Madrid.
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        pantalla()
        compose.onNodeWithText("Registros: 3").assertExists()
        compose.onNodeWithText("Primero: T-000001 · Último: T-000003 (09/10/2025 10:53)").assertExists()
        compose.onNodeWithText("Aún no hay registros").assertDoesNotExist()
        compose.onNodeWithText(explicacion).assertExists()
    }

    private object Emitiendo : SeccionEnvios {
        override val emite: StateFlow<Boolean> = MutableStateFlow(true)

        @androidx.compose.runtime.Composable
        override fun Contenido() = Unit
    }

    private fun pantallaEmitiendo() {
        val vm = FiscalViewModel(casosGestion(e, seccionEnvios = Emitiendo))
        compose.setContent { FiscalPantalla(vm) }
        compose.waitForIdle()
    }

    @Test
    fun `al empezar a facturar los registros de ensayo no pasan por facturas`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        pantallaEmitiendo()
        compose.onNodeWithText("Aún no hay facturas. Hay 3 registros de ensayo anteriores.").assertExists()
        compose.onNodeWithText("Registros: 3").assertDoesNotExist()
        compose.onNodeWithText("Primero: T-000001", substring = true).assertDoesNotExist()
    }

    @Test
    fun `con la primera factura se ve la cadena de facturas`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        e.cadenaFiscal.conFacturas = true
        pantallaEmitiendo()
        compose.onNodeWithText("Registros: 3").assertExists()
        compose.onNodeWithText("Aún no hay facturas", substring = true).assertDoesNotExist()
    }

    @Test
    fun `comprobar una cadena bien lo dice con el número de registros`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        pantalla()
        comprobar()
        compose.onNodeWithText("La cadena está bien: 3 registros").assertExists()
        compose.onNodeWithText("Ventas sin registro: 0").assertDoesNotExist()
        compose.onNodeWithText(explicacion).assertExists()
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.CADENA_FISCAL_COMPROBADA })
    }

    @Test
    fun `con un solo registro va en singular`() {
        e.cadenaFiscal.encadenar(1, ts = Ejemplos.T0)
        pantalla()
        compose.onNodeWithText("Registros: 1").assertExists()
        comprobar()
        compose.onNodeWithText("La cadena está bien: 1 registro").assertExists()
    }

    @Test
    fun `una huella que no cuadra dice el ticket y el motivo`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        e.cadenaFiscal.lista = e.cadenaFiscal.lista.toMutableList().also { it[1] = it[1].copy(huellaGuardada = "0".repeat(64)) }
        pantalla()
        comprobar()
        compose.onNodeWithText("La cadena se rompe en el ticket T-000002: la huella no cuadra").assertExists()
    }

    @Test
    fun `un registro que no enlaza dice el ticket y el motivo`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        val l = e.cadenaFiscal.lista.toMutableList()
        val malo = l[1].registro.copy(huellaAnterior = "1".repeat(64))
        l[1] = l[1].copy(registro = malo, huellaGuardada = malo.huella())
        e.cadenaFiscal.lista = l
        pantalla()
        comprobar()
        compose.onNodeWithText("La cadena se rompe en el ticket T-000002: no enlaza con el anterior").assertExists()
    }

    @Test
    fun `sin NIF del emisor dice el ticket y el motivo`() {
        e.cadenaFiscal.encadenar(2, nif = "", ts = Ejemplos.T0)
        pantalla()
        comprobar()
        compose.onNodeWithText("La cadena se rompe en el ticket T-000001: falta el NIF del emisor").assertExists()
    }

    @Test
    fun `las ventas sin registro se enseñan con la cadena bien y con la cadena rota`() {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        e.cadenaFiscal.sinRegistro = 1
        pantalla()
        comprobar()
        compose.onNodeWithText("La cadena está bien: 3 registros").assertExists()
        compose.onNodeWithText("Ventas sin registro: 1").assertExists()

        e.cadenaFiscal.encadenar(2, nif = "", ts = Ejemplos.T0)
        comprobar()
        compose.onNodeWithText("La cadena se rompe en el ticket T-000001: falta el NIF del emisor").assertExists()
        compose.onNodeWithText("Ventas sin registro: 1").assertExists()
    }

    @Test
    fun `el Registro llama al evento por su nombre y enseña el resultado`() {
        assertEquals("Cadena fiscal comprobada", queEs(TipoEvento.CADENA_FISCAL_COMPROBADA))
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        val vm = pantalla()
        comprobar()
        val registro = RegistroViewModel(casosGestion(e))
        registro.recargar()
        compose.waitForIdle()
        val linea = registro.lineas.value.single { it.que == "Cadena fiscal comprobada" }
        assertEquals("Encargado", linea.quien)
        assertEquals("La cadena está bien: 3 registros", linea.despues)
        assertEquals(null, vm.mensaje.value)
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
                GestionViewModel(casos, e.sesionTablet::abrirGestion), CartaGestionViewModel(casos), SalaGestionViewModel(casos),
                CalendarioViewModel(casos), RegistroViewModel(casos), EmisorGestionViewModel(casos), ImpresorasGestionViewModel(casos),
                PersonalGestionViewModel(e.personal), DispositivosGestionViewModel(dispositivos), CajaGestionViewModel(casos),
                VentasCamareroViewModel(casos), FichajesViewModel(casos), ClientesViewModel(casos), StockViewModel(casos),
                es.laterraza.tpv.ui.core.cuenta.SaldarViewModel(e.clientes, e.saldarCliente),
                es.laterraza.tpv.ui.core.caja.CajaViewModel(es.laterraza.tpv.ui.core.caja.CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion)),
                recuentoStock = RecuentoViewModel(casos), mermasStock = MermasViewModel(casos), fiscal = FiscalViewModel(casos), copias = CopiasViewModel(casos),
                alVolver = {},
            )
        }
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
        compose.onNodeWithText("Fiscal").assertDoesNotExist()
    }

    @Test
    fun `como encargado la pestaña aparece y enseña la cadena`() {
        e.sesion.cerrar()
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        runBlocking {
            e.almacenPin.pin = "4321"
            e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        }
        gestion()
        // La fila de pestañas se desplaza: la nueva puede quedar fuera de la pantalla.
        compose.onNodeWithText("Fiscal").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cadena fiscal (ensayo)").assertExists()
        compose.onNodeWithText("Registros: 3").assertExists()
    }
}
