package es.laterraza.tpv.ui.core.caja

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.copias.AlmacenCopias
import es.laterraza.tpv.application.copias.AvisoCopiaTrasCierre
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El aviso de la copia de seguridad en el paso «Caja cerrada», contra los casos de uso reales en memoria. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AvisoCopiaCierreTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val dia = 86_400_000L
    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { it.almacenPin.pin = "1234" }
    private var exportadas = 0

    private fun vmCon(aviso: AvisoCopiaTrasCierre?) = CajaViewModel(
        CasosDeCaja(
            e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta,
            e.anadirNumeroOperacion, e.pendientesTarjeta, e.resolverCobroTarjeta, aviso,
        ),
    )

    /** Fondo de 150 € y una entrada de 37,50 €: esperado 187,50 €. */
    private fun cajaConEsperado() = runBlocking {
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        e.abrirCaja(Cents.of(150))
        e.configurarCaja()
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(37, 50), null, null)
    }

    private fun pantalla(vm: CajaViewModel) {
        compose.setContent {
            val paso = vm.pasoCierre.collectAsState().value
            if (paso != PasoCierre.Ninguno) {
                CierreCaja(
                    paso = paso,
                    errorPin = null,
                    ocupado = false,
                    alCerrarIgualmente = vm::cerrarIgualmente,
                    alSeguirAlRecuento = vm::seguirAlRecuento,
                    errorNumero = null,
                    alAnadirNumero = vm::anadirNumero,
                    alDescartarErrorNumero = vm::descartarErrorNumero,
                    alContar = vm::contar,
                    alCerrarCaja = vm::cerrar,
                    alVolver = vm::volver,
                    alTerminar = vm::terminarCierre,
                    pidePin = false,
                    alExportarCopia = { exportadas++ },
                    zona = ZoneOffset.UTC,
                )
            }
        }
        vm.prepararCierre(true)
        compose.waitForIdle()
        compose.onNodeWithText("Escribir el total").performScrollTo().performClick()
        compose.onNodeWithTag(ETIQUETA_TOTAL_ESCRITO).performTextInput("187,50")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
    }

    private fun cerrarComoEncargado() {
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `con la ultima copia de hace 8 dias el encargado ve el aviso con Exportar ahora y Mas tarde`() {
        cajaConEsperado()
        e.almacenCopias.ultimaCopia = UltimaCopia(e.reloj.ts - 8 * dia, "a.ltcopia")
        val vm = vmCon(e.avisoCopiaTrasCierre)
        pantalla(vm)
        cerrarComoEncargado()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("Hace 8 días que no hay copia").assertExists()
        compose.onNodeWithText("El encargado la hace en Gestión › Copias.").assertDoesNotExist()
        compose.onNodeWithText("Listo").assertDoesNotExist()

        compose.onNodeWithText("Exportar ahora").performClick()
        compose.waitForIdle()
        assertEquals(1, exportadas)
    }

    @Test
    fun `Mas tarde termina como hoy sin apuntar nada`() {
        cajaConEsperado()
        val ultima = UltimaCopia(e.reloj.ts - 8 * dia, "a.ltcopia")
        e.almacenCopias.ultimaCopia = ultima
        val vm = vmCon(e.avisoCopiaTrasCierre)
        pantalla(vm)
        cerrarComoEncargado()
        compose.onNodeWithText("Más tarde").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertEquals(0, exportadas)
        assertEquals(ultima, e.almacenCopias.ultimaCopia)
    }

    @Test
    fun `sin ninguna copia quien no es encargado ve el aviso sin Exportar ahora`() {
        cajaConEsperado()
        // Por la tabla de permisos un camarero no puede cerrar la caja: cierra el encargado y el aviso se consulta
        // con la identidad de un camarero, para comprobar lo que se enseña a quien no puede exportar.
        val vm = vmCon(AvisoCopiaTrasCierre(e.almacenCopias, e.reloj, QuienCambiable(Ejemplos.CAMARERO_TABLET), e.ajustes))
        pantalla(vm)
        cerrarComoEncargado()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("Aún no hay ninguna copia de seguridad").assertExists()
        compose.onNodeWithText("El encargado la hace en Gestión › Copias.").assertExists()
        compose.onNodeWithText("Exportar ahora").assertDoesNotExist()
        compose.onNodeWithText("Más tarde").assertDoesNotExist()

        compose.onNodeWithText("Entendido").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertEquals(0, exportadas)
        assertNull(e.almacenCopias.ultimaCopia)
    }

    @Test
    fun `con la ultima copia de hace 7 dias el paso hecho es el de siempre`() {
        cajaConEsperado()
        e.almacenCopias.ultimaCopia = UltimaCopia(e.reloj.ts - 7 * dia, "a.ltcopia")
        val vm = vmCon(e.avisoCopiaTrasCierre)
        pantalla(vm)
        cerrarComoEncargado()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("días que no hay copia", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Exportar ahora").assertDoesNotExist()
        compose.onNodeWithText("Entendido").assertDoesNotExist()
        assertEquals(PasoCierre.Hecho(1, null), vm.pasoCierre.value)
        compose.onNodeWithText("Listo").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
    }

    @Test
    fun `si consultar el aviso lanza el cierre termina igual y sin aviso`() {
        cajaConEsperado()
        val roto = object : AlmacenCopias by e.almacenCopias {
            override suspend fun ultima(): UltimaCopia? = throw IllegalStateException("preferencias rotas")
        }
        val vm = vmCon(AvisoCopiaTrasCierre(roto, e.reloj, quien, e.ajustes))
        pantalla(vm)
        cerrarComoEncargado()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("Listo").assertExists()
        assertEquals(PasoCierre.Hecho(1, null), vm.pasoCierre.value)
        assertTrue(runBlocking { e.turnos.abierto() } == null)
    }
}
