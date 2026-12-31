package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.caja.VentasPorCamarero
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
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Gestión › Ventas por camarero: un día o un rango, una fila por camarero y el total; solo para el encargado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VentasCamareroPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }

    // Ejemplos.T0 es el 9 de octubre de 2025 a las 10:53 en Madrid: la jornada de hoy.
    private val hoy = LocalDate.of(2025, 10, 9)
    private val dia = 86_400_000L
    private var numero = 0L

    private fun venta(empleadoId: String, ts: Long, euros: Long) {
        val n = ++numero
        val cuenta = Cuenta.deMesa("c$n", Ejemplos.I1, comensales = 2, ts = ts, actor = Actor(empleadoId, "movil-1"))
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (cuenta.id to cuenta)
        val linea = LineaVenta(
            id = "l$n", productoId = "cana", formatoId = "f", nombre = "Caña", nombreFormato = "", cantidad = 1,
            precioUnitario = Cents.of(euros), costeUnitario = null, iva = VatRate(10), esInvitacion = false,
        )
        e.ventas.ventas["v$n"] = Venta(
            "v$n", "T", n, cuenta.id, ts, SesionEncargado.ENCARGADO_ID, "core", listOf(linea), Pago.efectivo(linea.importe, linea.importe),
        )
    }

    private fun preparar() {
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        venta("emp-paco", Ejemplos.T0, 10)
        venta("emp-paco", Ejemplos.T0 + 60_000, 5)
        venta(SesionEncargado.ENCARGADO_ID, Ejemplos.T0, 3)
        venta("emp-paco", Ejemplos.T0 - dia, 40) // ayer
    }

    private fun casos() = casosGestion(e)

    private fun pantalla(): VentasCamareroViewModel {
        preparar()
        val vm = VentasCamareroViewModel(casos())
        compose.setContent { VentasCamareroPantalla(vm) }
        compose.waitForIdle()
        return vm
    }

    @Test
    fun `al entrar enseña la jornada de hoy con una fila por camarero, sus tickets, su importe y el total`() {
        val vm = pantalla()
        assertEquals(hoy, vm.estado.value.desde)
        assertEquals(hoy, vm.estado.value.hasta)
        assertEquals(listOf(LineaResumen("Paco", 2, Cents.of(15)), LineaResumen("Encargado", 1, Cents.of(3))), vm.estado.value.filas)
        compose.onNodeWithText("Jornada del 09/10/2025").assertExists()
        compose.onNodeWithText("Paco").assertExists()
        compose.onNodeWithText("15,00 €").assertExists()
        compose.onNodeWithText("Encargado").assertExists()
        compose.onNodeWithText("3,00 €").assertExists()
        compose.onNodeWithText("Total").assertExists()
        compose.onNodeWithText("18,00 €").assertExists()
    }

    @Test
    fun `el día anterior y un rango cambian las filas y el total`() {
        val vm = pantalla()
        compose.onNodeWithText("Día anterior").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Jornada del 08/10/2025").assertExists()
        assertEquals(listOf(LineaResumen("Paco", 1, Cents.of(40))), vm.estado.value.filas)

        vm.elegirRango(hoy, hoy.minusDays(1)) // al revés también vale
        compose.waitForIdle()
        compose.onNodeWithText("Del 08/10/2025 al 09/10/2025").assertExists()
        assertEquals(listOf(LineaResumen("Paco", 3, Cents.of(55)), LineaResumen("Encargado", 1, Cents.of(3))), vm.estado.value.filas)
        compose.onNodeWithText("58,00 €").assertExists()

        compose.onNodeWithText("Hoy").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Jornada del 09/10/2025").assertExists()
    }

    @Test
    fun `crear el ViewModel no consulta la base y abrir la pestaña sí`() {
        preparar()
        var consultas = 0
        val vigiladas = object : SaleRepository by e.ventas {
            override suspend fun completadasEntre(desde: Long, hasta: Long): List<Venta> {
                consultas++
                return e.ventas.completadasEntre(desde, hasta)
            }
        }
        val vm = VentasCamareroViewModel(
            casosGestion(e, ventasPorCamarero = VentasPorCamarero(vigiladas, e.cuentas, e.empleados, e.ajustes, e.reloj, e.zona, e.exigirPermiso, e.quien)),
        )
        compose.waitForIdle()
        assertEquals(0, consultas)
        assertNull(vm.estado.value.desde)

        compose.setContent { VentasCamareroPantalla(vm) }
        compose.waitForIdle()
        assertEquals(1, consultas)
        compose.onNodeWithText("Jornada del 09/10/2025").assertExists()
        compose.onNodeWithText("18,00 €").assertExists()
    }

    @Test
    fun `sin ventas lo dice`() {
        val vm = pantalla()
        vm.elegirDia(hoy.minusDays(30))
        compose.waitForIdle()
        compose.onNodeWithText("No hay ventas en esas fechas").assertExists()
        compose.onNodeWithText("0,00 €").assertExists()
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
        val casos = casos()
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
        e.sesion.cerrar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), e.codificadorPin.codificar("1111"))
            e.sesionTablet.entrar("emp-paco", "1111")
        }
        gestion()
        compose.onNodeWithText("Ventas por camarero").assertDoesNotExist()
    }

    @Test
    fun `como encargado la pestaña aparece y enseña las ventas`() {
        e.sesion.cerrar()
        preparar()
        runBlocking {
            e.almacenPin.pin = "4321"
            e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        }
        gestion()
        // La fila de pestañas se desplaza: la nueva puede quedar fuera de la pantalla.
        compose.onNodeWithText("Ventas por camarero").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Jornada del 09/10/2025").assertExists()
        compose.onNodeWithText("18,00 €").assertExists()
    }
}
