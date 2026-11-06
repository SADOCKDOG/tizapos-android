package es.laterraza.tpv.ui.core.caja

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.caja.EstadoCaja
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CajaDialogosTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val madrid = ZoneId.of("Europe/Madrid")
    private val apertura = ZonedDateTime.of(2026, 11, 5, 9, 12, 0, 0, madrid).toInstant().toEpochMilli()
    private fun turno(jornada: LocalDate = LocalDate.of(2026, 11, 5)) =
        Turno("t-1", jornada, apertura, "emp-encargado", Cents.of(150), null, null, null)

    private fun dialogoCaja(estado: EstadoCaja, acciones: MutableList<String> = mutableListOf()) {
        compose.setContent {
            DialogoCaja(
                estado,
                alAbrirCaja = { acciones += "abrir" },
                alMovimiento = { acciones += "movimiento" },
                alInformeX = { acciones += "informeX" },
                alCerrarCaja = { acciones += "cerrar" },
                alCerrar = {},
            )
        }
    }

    @Test
    fun `el estado se escribe como caja cerrada o abierta desde una hora y jornada`() {
        assertEquals("Caja cerrada", textoEstadoCaja(null))
        assertEquals("Abierta desde las 09:12 · Jornada del 05/11", textoEstadoCaja(turno(), madrid))
    }

    @Test
    fun `con la caja cerrada solo se puede abrirla`() {
        val acciones = mutableListOf<String>()
        dialogoCaja(EstadoCaja(null, false, null), acciones)
        compose.onNodeWithText("Caja cerrada").assertExists()
        compose.onNodeWithText("Movimiento de caja").assertDoesNotExist()
        compose.onNodeWithText("Informe X").assertDoesNotExist()
        compose.onNodeWithText("Cerrar caja").assertDoesNotExist()
        compose.onNodeWithText("Abrir caja").performClick()
        assertEquals(listOf("abrir"), acciones)
    }

    @Test
    fun `con la caja abierta ofrece movimiento, informe X y cerrar`() {
        val acciones = mutableListOf<String>()
        dialogoCaja(EstadoCaja(turno(), false, null), acciones)
        compose.onNodeWithText("Abierta desde las 09:12 · Jornada del 05/11").assertExists()
        compose.onNodeWithText("Abrir caja").assertDoesNotExist()
        compose.onNodeWithText("Movimiento de caja").performClick()
        compose.onNodeWithText("Informe X").performClick()
        compose.onNodeWithText("Cerrar caja").performClick()
        assertEquals(listOf("movimiento", "informeX", "cerrar"), acciones)
    }

    @Test
    fun `con la caja de otra jornada solo se puede cerrarla, con el aviso`() {
        val acciones = mutableListOf<String>()
        dialogoCaja(EstadoCaja(turno(LocalDate.of(2026, 11, 4)), true, null), acciones)
        compose.onNodeWithText("Hay una caja sin cerrar del día 4: ciérrala antes").assertExists()
        compose.onNodeWithText("Movimiento de caja").assertDoesNotExist()
        compose.onNodeWithText("Informe X").assertDoesNotExist()
        compose.onNodeWithText("Cerrar caja").performClick()
        assertEquals(listOf("cerrar"), acciones)
    }

    @Test
    fun `abrir con fondo fijo pide comprobarlo y Es correcto lo abre con ese fondo`() {
        var recibido: Pair<Cents, String?>? = null
        compose.setContent { DialogoAbrirCaja(Cents.of(150), ocupado = false, alAbrir = { c, m -> recibido = c to m }, alCancelar = {}) }
        compose.onNodeWithText("Comprueba que hay ${Cents.of(150).format()} de cambio").assertExists()
        compose.onNodeWithText("Es correcto").performClick()
        assertEquals(Cents.of(150) to null, recibido)
    }

    @Test
    fun `No coincide pide lo que hay y un motivo obligatorio`() {
        var recibido: Pair<Cents, String?>? = null
        compose.setContent { DialogoAbrirCaja(Cents.of(150), ocupado = false, alAbrir = { c, m -> recibido = c to m }, alCancelar = {}) }
        compose.onNodeWithText("No coincide").performClick()
        compose.onNodeWithText("Es correcto").assertDoesNotExist()
        compose.onNodeWithText("Importe en caja (€)").performTextInput("140,50")
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Motivo").performTextInput("Faltan monedas")
        compose.onNodeWithText("Abrir").assertIsEnabled().performClick()
        assertEquals(Cents.of(140, 50) to "Faltan monedas", recibido)
    }

    @Test
    fun `sin fondo fijo solo hay el campo del importe`() {
        var recibido: Pair<Cents, String?>? = null
        compose.setContent { DialogoAbrirCaja(null, ocupado = false, alAbrir = { c, m -> recibido = c to m }, alCancelar = {}) }
        compose.onNodeWithText("Es correcto").assertDoesNotExist()
        compose.onNodeWithText("Motivo").assertDoesNotExist()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Importe en caja (€)").performTextInput("100")
        compose.onNodeWithText("Abrir").performClick()
        assertEquals(Cents.of(100) to null, recibido)
    }

    @Test
    fun `una entrada no pide PIN y Otro pide nota`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoMovimiento(null, ocupado = false, alRegistrar = { m, i, n, p -> recibido = listOf(m, i, n, p) }, alCancelar = {})
        }
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Apuntar").assertIsNotEnabled()
        compose.onNodeWithText("Importe (€)").performTextInput("20")
        compose.onNodeWithText("Otro").performClick()
        compose.onNodeWithText("Apuntar").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performTextInput("Billetes pequeños")
        compose.onNodeWithText("Apuntar").assertIsEnabled().performClick()
        assertEquals(listOf(MotivoMovimiento.OTRA_ENTRADA, Cents.of(20), "Billetes pequeños", null), recibido)
    }

    @Test
    fun `una salida enseña los motivos de salida y pide el PIN`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoMovimiento(null, ocupado = false, alRegistrar = { m, i, n, p -> recibido = listOf(m, i, n, p) }, alCancelar = {})
        }
        compose.onNodeWithText("Cambio").assertExists()
        compose.onNodeWithText("Salida").performClick()
        compose.onNodeWithText("Cambio").assertDoesNotExist()
        compose.onNodeWithText("Pago a proveedor").assertExists()
        compose.onNodeWithText("Retirada a caja fuerte").assertExists()
        compose.onNodeWithText("Importe (€)").performTextInput("35,5")
        compose.onNodeWithText("Pago a proveedor").performClick()
        compose.onNodeWithText("Apuntar").assertIsNotEnabled()
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        compose.onNodeWithText("Apuntar").assertIsEnabled().performClick()
        assertEquals(listOf(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(35, 50), null, "1234"), recibido)
    }

    @Test
    fun `el informe X sin PIN solo confirma y entrega null`() {
        var pedido = false
        var pin: String? = "sin tocar"
        compose.setContent { DialogoInformeX(null, ocupado = false, alPedir = { pedido = true; pin = it }, alCancelar = {}, pidePin = false) }
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Imprimir").performClick()
        assertTrue(pedido)
        assertNull(pin)
    }

    @Test
    fun `una salida del encargado no pide el PIN`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoMovimiento(null, ocupado = false, alRegistrar = { m, i, n, p -> recibido = listOf(m, i, n, p) }, alCancelar = {}, pinEnSalida = false)
        }
        compose.onNodeWithText("Salida").performClick()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Importe (€)").performTextInput("10")
        compose.onNodeWithText("Pago a proveedor").performClick()
        compose.onNodeWithText("Apuntar").assertIsEnabled().performClick()
        assertEquals(listOf(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(10), null, null), recibido)
    }

    @Test
    fun `sin permiso no se ofrecen el informe X ni cerrar la caja`() {
        compose.setContent {
            DialogoCaja(
                EstadoCaja(turno(), false, null), alAbrirCaja = {}, alMovimiento = {}, alInformeX = {}, alCerrarCaja = {}, alCerrar = {},
                ofreceInformeX = false, ofreceCerrar = false,
            )
        }
        compose.onNodeWithText("Movimiento de caja").assertExists()
        compose.onNodeWithText("Informe X").assertDoesNotExist()
        compose.onNodeWithText("Cerrar caja").assertDoesNotExist()
    }

    @Test
    fun `el informe X pide el PIN y lo entrega`() {
        var pin: String? = null
        compose.setContent { DialogoInformeX(null, ocupado = false, alPedir = { pin = it }, alCancelar = {}) }
        compose.onNodeWithText("Imprimir").assertIsNotEnabled()
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        compose.onNodeWithText("Imprimir").performClick()
        assertEquals("1234", pin)
    }

    @Test
    fun `el cajón enseña los tres motivos y sin PIN abre con uno de ellos`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoAbrirCajon(
                cajaCerrada = false, pidePin = false, errorPin = null, abriendo = false,
                alAbrirCaja = {}, alAbrir = { m, n, p -> recibido = listOf(m, n, p) }, alCancelar = {},
            )
        }
        compose.onNodeWithText("Dar cambio").assertExists()
        compose.onNodeWithText("Error en un cobro").assertExists()
        compose.onNodeWithText("Otro").assertExists()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Error en un cobro").performClick()
        compose.onNodeWithText("Nota").assertDoesNotExist()
        compose.onNodeWithText("Abrir").assertIsEnabled().performClick()
        assertEquals(listOf(MotivoCajon.ERROR_COBRO, null, null), recibido)
    }

    @Test
    fun `con Otro el cajón pide una nota`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoAbrirCajon(
                cajaCerrada = false, pidePin = false, errorPin = null, abriendo = false,
                alAbrirCaja = {}, alAbrir = { m, n, p -> recibido = listOf(m, n, p) }, alCancelar = {},
            )
        }
        compose.onNodeWithText("Otro").performClick()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performTextInput("   ")
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performTextInput("Cambiar el rollo")
        compose.onNodeWithText("Abrir").assertIsEnabled().performClick()
        assertEquals(MotivoCajon.OTRO, recibido!![0])
        assertEquals("Cambiar el rollo", recibido!![1])
    }

    @Test
    fun `con PIN el cajón no abre hasta escribirlo y lo entrega`() {
        var recibido: List<Any?>? = null
        compose.setContent {
            DialogoAbrirCajon(
                cajaCerrada = false, pidePin = true, errorPin = null, abriendo = false,
                alAbrirCaja = {}, alAbrir = { m, n, p -> recibido = listOf(m, n, p) }, alCancelar = {},
            )
        }
        compose.onNodeWithText("Dar cambio").performClick()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        compose.onNodeWithText("Abrir").assertIsEnabled().performClick()
        assertEquals(listOf(MotivoCajon.DAR_CAMBIO, null, "1234"), recibido)
    }

    @Test
    fun `con la caja cerrada el cajón ofrece abrirla y no pide PIN`() {
        var abrirCaja = false
        compose.setContent {
            DialogoAbrirCajon(
                cajaCerrada = true, pidePin = true, errorPin = null, abriendo = false,
                alAbrirCaja = { abrirCaja = true }, alAbrir = { _, _, _ -> }, alCancelar = {},
            )
        }
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Abrir caja").performClick()
        assertTrue(abrirCaja)
    }
}
