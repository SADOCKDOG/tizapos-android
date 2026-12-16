package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.copias.CopiaLeida
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Copias › Importar: elegir el fichero, la contraseña, el resumen con los números y la confirmación. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImportarPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also {
        it.reloj.ts = ZonedDateTime.of(2026, 11, 25, 13, 30, 0, 0, ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        it.sesion.abrir()
    }

    private val ayuda = "Si después de esta copia se imprimieron más, escribe los últimos números impresos (salen en el último Z o en el último ticket)."
    private val menor = "No puede ser menor que el de la copia."
    private val confirmacion = "Se sustituye todo lo de esta tablet por la copia. No se puede deshacer."
    private val fallida = "No se pudo importar la copia. La caja sigue como estaba."
    private val campoTicket = hasText("Último ticket impreso") and hasSetTextAction()
    private val campoCompleta = hasText("Última factura completa impresa") and hasSetTextAction()
    private val campoZ = hasText("Último Z impreso") and hasSetTextAction()
    private val campoJustificante = hasText("Último justificante impreso") and hasSetTextAction()

    /** El «Abrir documento»: apunta lo que se le pide y contesta [uri] (null = el encargado cancela). */
    private class RegistroFalso(var uri: Uri?) : ActivityResultRegistry() {
        val tipos = mutableListOf<List<String>>()
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            @Suppress("UNCHECKED_CAST")
            tipos += (input as Array<String>).toList()
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, uri as O)
        }
    }

    private val registro = RegistroFalso(Uri.parse("content://carpeta/mi-copia.ltcopia"))

    private fun pantalla(vm: CopiasViewModel = CopiasViewModel(casosGestion(e))): CopiasViewModel {
        val dueno = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registro
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) { CopiasPantalla(vm, exportarAlAbrir = false) }
        }
        compose.waitForIdle()
        return vm
    }

    private fun pulsar(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    /** El botón de la pestaña queda bajo el pliegue de la pantalla de pruebas: se baja hasta él. */
    private fun pulsarImportarCopia() {
        compose.onNodeWithText("Importar copia").performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Elige el fichero y escribe la contraseña; deja la copia leída y el resumen a la vista. */
    private fun leer(contrasena: String = "claveDeLaCopia1") {
        pulsarImportarCopia()
        compose.onNodeWithText("Contraseña de la copia").performTextInput(contrasena)
        pulsar("Continuar")
    }

    @Test
    fun `con ventas el botón está desactivado y se ve el texto`() {
        e.restauracion.vacia = false
        pantalla()
        compose.onNodeWithText("Importar copia").assertIsNotEnabled()
        compose.onNodeWithText("Solo se puede importar en una caja sin ventas.").assertExists()
    }

    @Test
    fun `en una caja vacía el botón está activo y no sale el texto de ventas`() {
        pantalla()
        compose.onNodeWithText("Importar copia").assertIsEnabled()
        compose.onNodeWithText("Solo se puede importar en una caja sin ventas.").assertDoesNotExist()
    }

    @Test
    fun `antes de cargar no sale el texto de ventas`() {
        e.restauracion.vacia = false
        val puerta = kotlinx.coroutines.CompletableDeferred<Unit>()
        e.restauracion.puertaCajaVacia = puerta
        pantalla()
        compose.onNodeWithText("Solo se puede importar en una caja sin ventas.").assertDoesNotExist()
        puerta.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("Solo se puede importar en una caja sin ventas.").assertExists()
    }

    @Test
    fun `el selector pide cualquier tipo de fichero`() {
        pantalla()
        pulsarImportarCopia()
        assertEquals(listOf(listOf("*/*")), registro.tipos)
        compose.onNodeWithText("Contraseña de la copia").assertExists()
    }

    @Test
    fun `cancelar el selector no abre nada`() {
        registro.uri = null
        pantalla()
        pulsarImportarCopia()
        compose.onNodeWithText("Contraseña de la copia").assertDoesNotExist()
        assertTrue(e.restauracion.llamadas.isEmpty())
    }

    @Test
    fun `leer con una contraseña mala lo dice y deja corregirla`() {
        e.restauracion.fallo = ErrorImportar.ContrasenaMala()
        pantalla()
        leer("mala")
        compose.onNodeWithText("La contraseña no abre la copia.").assertExists()
        compose.onNodeWithText("Contraseña de la copia").assertExists()
        assertEquals(listOf("content://carpeta/mi-copia.ltcopia" to "mala"), e.restauracion.leidas)
        // Se corrige y se lee.
        e.restauracion.fallo = null
        compose.onNodeWithText("Contraseña de la copia").performTextInput("buena")
        pulsar("Continuar")
        compose.onNodeWithText("Último ticket: T-000100").assertExists()
    }

    @Test
    fun `otros errores de la copia se dicen con su texto`() {
        e.restauracion.fallo = ErrorImportar.NoEsCopia()
        pantalla()
        leer()
        compose.onNodeWithText("Este fichero no es una copia de La Terraza.").assertExists()
    }

    @Test
    fun `leída enseña el resumen, los campos rellenos y la ayuda`() {
        pantalla()
        leer()
        compose.onNodeWithText("Datos hasta: 01/01/1970 01:00").assertExists()
        compose.onNodeWithText("Último ticket: T-000100").assertExists()
        compose.onNodeWithText("Último Z: Z-0010").assertExists()
        compose.onNodeWithText("Último justificante: P-000003").assertExists()
        compose.onNode(campoTicket).assertTextContains("100")
        compose.onNode(campoZ).assertTextContains("10")
        compose.onNode(campoJustificante).assertTextContains("3")
        compose.onNodeWithText(ayuda).assertExists()
        compose.onNodeWithText("Importar").assertIsEnabled()
    }

    @Test
    fun `escribir un ticket menor que el de la copia lo dice y no prepara`() {
        pantalla()
        leer()
        compose.onNode(campoTicket).performTextReplacement("99")
        compose.waitForIdle()
        compose.onNodeWithText(menor).assertExists()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        assertTrue(e.restauracion.preparadas.isEmpty())
    }

    @Test
    fun `con letras, vacío o demasiado grande Importar queda desactivado`() {
        pantalla()
        leer()
        for (malo in listOf("12a", "", "-1", "+5", "1 2", "99999999999999999999")) {
            compose.onNode(campoTicket).performTextReplacement(malo)
            compose.waitForIdle()
            compose.onNodeWithText("Importar").assertIsNotEnabled()
        }
        compose.onNode(campoTicket).performTextReplacement("150")
        compose.onNode(campoZ).performTextReplacement("10000")
        compose.waitForIdle()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        compose.onNode(campoZ).performTextReplacement("9999")
        compose.waitForIdle()
        compose.onNodeWithText("Importar").assertIsEnabled()
        assertTrue(e.restauracion.preparadas.isEmpty())
    }

    @Test
    fun `confirmar prepara con lo escrito y reinicia una vez`() {
        pantalla()
        leer()
        compose.onNode(campoTicket).performTextReplacement("180")
        compose.onNode(campoZ).performTextReplacement("14")
        compose.waitForIdle()
        pulsar("Importar")
        // Antes de confirmar no se ha preparado nada.
        compose.onNodeWithText(confirmacion).assertExists()
        assertTrue(e.restauracion.preparadas.isEmpty())
        pulsar("Importar")
        assertEquals(listOf("leer", "preparar", "reiniciar"), e.restauracion.llamadas)
        assertEquals(Numeracion(180, 14, 3), e.restauracion.preparadas.single().second)
        assertEquals(1, e.restauracion.reinicios)
        // La contraseña usada pasa a ser la de las copias.
        assertEquals("claveDeLaCopia1", e.almacenCopias.clave)
    }

    @Test
    fun `cancelar la confirmación descarta la copia y no prepara`() {
        pantalla()
        leer()
        pulsar("Importar")
        pulsar("Cancelar")
        assertEquals(listOf("leer", "descartar"), e.restauracion.llamadas)
        assertTrue(e.restauracion.preparadas.isEmpty())
        compose.onNodeWithText("Importar copia").assertIsEnabled()
    }

    @Test
    fun `cancelar tras leer descarta la copia`() {
        pantalla()
        leer()
        pulsar("Cancelar")
        assertEquals(listOf(e.restauracion.copiaLeida), e.restauracion.descartadas)
        compose.onNodeWithText("Último ticket: T-000100").assertDoesNotExist()
        compose.onNodeWithText("Importar copia").assertIsEnabled()
    }

    @Test
    fun `cancelar antes de leer no descarta nada`() {
        pantalla()
        pulsarImportarCopia()
        pulsar("Cancelar")
        assertTrue(e.restauracion.llamadas.isEmpty())
        compose.onNodeWithText("Contraseña de la copia").assertDoesNotExist()
    }

    @Test
    fun `una copia sin números enseña ninguno, trae ceros y se importa sin hueco`() {
        e.restauracion.copiaLeida = CopiaLeida("copia-2", null, null, Numeracion(0, 0, 0))
        pantalla()
        leer()
        compose.onNodeWithText("Último ticket: ninguno").assertExists()
        compose.onNodeWithText("Último Z: ninguno").assertExists()
        compose.onNodeWithText("Último justificante: ninguno").assertExists()
        compose.onNodeWithText("Datos hasta", substring = true).assertDoesNotExist()
        compose.onNode(campoTicket).assertTextContains("0")
        pulsar("Importar")
        pulsar("Importar")
        assertEquals(Numeracion(0, 0, 0), e.restauracion.preparadas.single().second)
        val perdidos = e.restauracion.preparadas.single().third[1]
        assertEquals("", perdidos.datos["rangos"])
    }

    @Test
    fun `una copia con facturas completas enseña la última, no deja bajarla y se importa con la escrita`() {
        e.restauracion.copiaLeida = CopiaLeida("copia-3", null, null, Numeracion(100, 10, 3, ultimoF = 7))
        pantalla()
        leer()
        compose.onNodeWithText("Última factura completa: F-000007").assertExists()
        compose.onNode(campoCompleta).assertTextContains("7")
        compose.onNodeWithText("Importar").assertIsEnabled()
        compose.onNode(campoCompleta).performTextReplacement("6")
        compose.waitForIdle()
        compose.onNodeWithText(menor).assertExists()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        compose.onNode(campoCompleta).performTextReplacement("")
        compose.waitForIdle()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        compose.onNode(campoCompleta).performTextReplacement("9")
        compose.waitForIdle()
        pulsar("Importar")
        pulsar("Importar")
        assertEquals(Numeracion(100, 10, 3, ultimoF = 9), e.restauracion.preparadas.single().second)
        assertEquals("F-000008 a F-000009", e.restauracion.preparadas.single().third[1].datos["rangos"])
    }

    @Test
    fun `la contraseña no aparece en ningún texto`() {
        pantalla()
        leer("claveSecreta77")
        compose.onAllNodes(hasText("claveSecreta77", substring = true, ignoreCase = true)).assertCountEquals(0)
        pulsar("Importar")
        pulsar("Importar")
        compose.onAllNodes(hasText("claveSecreta77", substring = true, ignoreCase = true)).assertCountEquals(0)
        assertTrue(e.restauracion.preparadas.single().third.none { ev -> ev.datos.values.any { "claveSecreta77" in it } })
    }

    @Test
    fun `si preparar falla se dice y la copia ya no está leída`() {
        e.restauracion.falloAlPreparar = RuntimeException("disco lleno")
        pantalla()
        leer()
        pulsar("Importar")
        pulsar("Importar")
        compose.onNodeWithText(fallida).assertExists()
        compose.onNodeWithText("Importar copia").assertIsEnabled()
        assertEquals(0, e.restauracion.reinicios)
    }

    @Test
    fun `si la caja ya tiene ventas al confirmar se dice y se descarta`() {
        pantalla()
        leer()
        e.restauracion.vacia = false
        pulsar("Importar")
        pulsar("Importar")
        compose.onNodeWithText("Solo se puede importar en una caja sin ventas.").assertExists()
        assertTrue(e.restauracion.preparadas.isEmpty())
        assertEquals(listOf(e.restauracion.copiaLeida), e.restauracion.descartadas)
    }

    @Test
    fun `salir de la pestaña con la copia leída la descarta`() {
        val vm = CopiasViewModel(casosGestion(e))
        var visible by mutableStateOf(true)
        val dueno = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registro
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) {
                if (visible) CopiasPantalla(vm, exportarAlAbrir = false)
            }
        }
        compose.waitForIdle()
        leer()
        compose.onNodeWithText("Último ticket: T-000100").assertExists()
        visible = false
        compose.waitForIdle()
        assertEquals(listOf(e.restauracion.copiaLeida), e.restauracion.descartadas)
        assertTrue(e.restauracion.preparadas.isEmpty())
    }

    @Test
    fun `cancelar una importación ya preparada no la descarta`() {
        val vm = pantalla()
        leer()
        pulsar("Importar")
        pulsar("Importar")
        assertEquals(1, e.restauracion.reinicios)
        // Al reiniciar la app se cierra la pantalla: eso no puede borrar el cambio que ya quedó listo.
        vm.cancelarImportacion()
        compose.waitForIdle()
        assertTrue(e.restauracion.descartadas.isEmpty())
    }

    @Test
    fun `el Registro enseña la copia importada y los números perdidos`() {
        pantalla()
        leer()
        compose.onNode(campoTicket).performTextReplacement("180")
        compose.onNode(campoZ).performTextReplacement("14")
        compose.waitForIdle()
        pulsar("Importar")
        pulsar("Importar")
        // El fake no escribe en la base: los eventos que habría escrito el arranque se apuntan a mano.
        e.restauracion.preparadas.single().third.forEach { ev -> e.auditoria.eventos += ev }
        val registro = RegistroViewModel(casosGestion(e))
        registro.recargar()
        compose.waitForIdle()
        val importada = registro.lineas.value.single { it.que == "Copia importada" }
        assertEquals("mi-copia.ltcopia · Datos hasta 01/01/1970 01:00", importada.despues)
        val perdidos = registro.lineas.value.single { it.que == "Tickets perdidos con la tablet anterior" }
        assertEquals("T-000101 a T-000180 · Z-0011 a Z-0014", perdidos.despues)
    }

    @Test
    fun `sin hueco el Registro dice sin números perdidos`() {
        pantalla()
        leer()
        pulsar("Importar")
        pulsar("Importar")
        e.restauracion.preparadas.single().third.forEach { ev -> e.auditoria.eventos += ev }
        val registro = RegistroViewModel(casosGestion(e))
        registro.recargar()
        compose.waitForIdle()
        assertEquals("Sin números perdidos", registro.lineas.value.single { it.que == "Tickets perdidos con la tablet anterior" }.despues)
    }

    @Test
    fun `con el resultado fallido guardado lo dice una sola vez`() {
        e.almacenCopias.resultadoImportar = ResultadoImportar.FALLIDO
        val vm = pantalla()
        compose.onNodeWithText(fallida).assertExists()
        assertEquals(null, e.almacenCopias.resultadoImportar)
        // Otra visita a la pestaña ya no lo repite.
        vm.abrir()
        compose.waitForIdle()
        compose.onNodeWithText(fallida).assertDoesNotExist()
    }

    @Test
    fun `con el resultado aplicado no dice nada y lo olvida`() {
        e.almacenCopias.resultadoImportar = ResultadoImportar.APLICADO
        pantalla()
        compose.onNodeWithText(fallida).assertDoesNotExist()
        assertEquals(null, e.almacenCopias.resultadoImportar)
        compose.onNodeWithText("Importar copia").assertIsEnabled()
    }
}
