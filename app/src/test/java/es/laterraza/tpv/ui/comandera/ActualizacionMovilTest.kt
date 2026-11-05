package es.laterraza.tpv.ui.comandera

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.domain.lan.ResultadoVersion
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ActualizacionMovilTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val conservado = "Lo que no has enviado se conserva"
    private val volver = "Cuando termine, vuelve a abrir la app"

    private fun pantalla(
        resultado: ResultadoVersion,
        paso: PasoActualizacion = PasoActualizacion.Nada,
        ocupado: Boolean = false,
        alActualizar: () -> Unit = {},
        alReintentar: () -> Unit = {},
        alCancelar: () -> Unit = {},
    ) = compose.setContent { PantallaActualizar(resultado, paso, ocupado, alActualizar, alReintentar, alCancelar) }

    @Test
    fun `la banda dice que hay versión nueva y responde al toque`() {
        var toques = 0
        compose.setContent { BandaActualizacion({ toques++ }) }
        compose.onNodeWithText("Hay una versión nueva: toca para actualizar").performClick()
        assertEquals(1, toques)
    }

    @Test
    fun `la banda con un envío en camino no responde y pide esperar`() {
        var toques = 0
        compose.setContent { BandaActualizacion({ toques++ }, activa = false) }
        compose.onNodeWithText("Hay una versión nueva: espera a que acabe el envío").performClick()
        compose.onAllNodesWithText("Hay una versión nueva: toca para actualizar").assertCountEquals(0)
        assertEquals(0, toques)
    }

    @Test
    fun `con un envío en camino Reintentar de la pantalla está desactivado`() {
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, PasoActualizacion.Error("No se ha podido descargar"), ocupado = true)
        compose.onNodeWithText("Reintentar").assertIsNotEnabled()
    }

    @Test
    fun `con un envío en camino Reintentar del diálogo está desactivado`() {
        compose.setContent {
            DialogoActualizacion(PasoActualizacion.Error("No se ha podido descargar"), alCerrar = {}, alReintentar = {}, alCancelar = {}, ocupado = true)
        }
        compose.onNodeWithText("Reintentar").assertIsNotEnabled()
    }

    @Test
    fun `ACTUALIZAR_MOVIL enseña el botón`() {
        var pulsado = 0
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, alActualizar = { pulsado++ })
        compose.onNodeWithText("Hay que actualizar").assertExists()
        compose.onNodeWithText(volver).assertExists()
        compose.onNodeWithText("Actualizar").assertIsEnabled().performClick()
        assertEquals(1, pulsado)
    }

    @Test
    fun `ACTUALIZAR_CAJA no enseña botón`() {
        pantalla(ResultadoVersion.ACTUALIZAR_CAJA)
        compose.onNodeWithText("Hay que actualizar la caja").assertExists()
        compose.onNodeWithText("Esta app es más nueva que la de la caja. Avisa al encargado").assertExists()
        compose.onAllNodesWithText("Actualizar").assertCountEquals(0)
        compose.onAllNodesWithText(volver).assertCountEquals(0)
    }

    @Test
    fun `recuerda que lo no enviado se conserva`() {
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL)
        compose.onNodeWithText(conservado).assertExists()
    }

    @Test
    fun `recuerda que lo no enviado se conserva también con la caja`() {
        pantalla(ResultadoVersion.ACTUALIZAR_CAJA)
        compose.onNodeWithText(conservado).assertExists()
    }

    @Test
    fun `con un envío en camino el botón está desactivado`() {
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, ocupado = true)
        compose.onNodeWithText("Actualizar").assertIsNotEnabled()
    }

    @Test
    fun `descargando enseña el progreso`() {
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, PasoActualizacion.Descargando(0.5f))
        compose.onNodeWithText("Descargando…").assertExists()
        compose.onAllNodesWithText("Actualizar").assertCountEquals(0)
    }

    @Test
    fun `el error ofrece reintentar`() {
        var reintentos = 0
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, PasoActualizacion.Error("No se ha podido descargar"), alReintentar = { reintentos++ })
        compose.onNodeWithText("No se ha podido descargar").assertExists()
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(1, reintentos)
    }

    @Test
    fun `el diálogo no enseña nada sin paso`() {
        compose.setContent { DialogoActualizacion(PasoActualizacion.Nada, alCerrar = {}, alReintentar = {}, alCancelar = {}) }
        compose.onAllNodesWithText(volver).assertCountEquals(0)
    }

    @Test
    fun `el diálogo descargando enseña el progreso y que se conserva lo no enviado`() {
        compose.setContent { DialogoActualizacion(PasoActualizacion.Descargando(0.25f), alCerrar = {}, alReintentar = {}, alCancelar = {}) }
        compose.onNodeWithText("Descargando…").assertExists()
        compose.onNodeWithText(conservado).assertExists()
        compose.onNodeWithText(volver).assertExists()
    }

    @Test
    fun `el diálogo pidiendo permiso explica qué activar`() {
        compose.setContent { DialogoActualizacion(PasoActualizacion.PidiendoPermiso, alCerrar = {}, alReintentar = {}, alCancelar = {}) }
        compose.onNodeWithText("Activa “Permitir de esta fuente” y vuelve").assertExists()
    }

    @Test
    fun `el diálogo instalando manda seguir los pasos de Android`() {
        compose.setContent { DialogoActualizacion(PasoActualizacion.Instalando, alCerrar = {}, alReintentar = {}, alCancelar = {}) }
        compose.onNodeWithText("Sigue los pasos de Android. Cuando termine, vuelve a abrir la app").assertExists()
    }

    @Test
    fun `el diálogo con error ofrece reintentar y cerrar`() {
        var reintentos = 0
        var cierres = 0
        compose.setContent {
            DialogoActualizacion(PasoActualizacion.Error("La descarga no es correcta"), alCerrar = { cierres++ }, alReintentar = { reintentos++ }, alCancelar = {})
        }
        compose.onNodeWithText("La descarga no es correcta").assertExists()
        compose.onNodeWithText("Reintentar").performClick()
        compose.onNodeWithText("Cerrar").performClick()
        assertEquals(1, reintentos)
        assertEquals(1, cierres)
    }

    @Test
    fun `instalando en la pantalla completa ofrece cancelar`() {
        var cancelados = 0
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, PasoActualizacion.Instalando, alCancelar = { cancelados++ })
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, cancelados)
    }

    @Test
    fun `instalando en el diálogo ofrece cancelar`() {
        var cancelados = 0
        compose.setContent { DialogoActualizacion(PasoActualizacion.Instalando, alCerrar = {}, alReintentar = {}, alCancelar = { cancelados++ }) }
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, cancelados)
    }

    @Test
    fun `fuera de instalando no hay cancelar`() {
        pantalla(ResultadoVersion.ACTUALIZAR_MOVIL, PasoActualizacion.Descargando(0.1f))
        compose.onAllNodesWithText("Cancelar").assertCountEquals(0)
    }
}
