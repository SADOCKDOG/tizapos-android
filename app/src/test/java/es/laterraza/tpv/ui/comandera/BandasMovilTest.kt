package es.laterraza.tpv.ui.comandera

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.impresion.Tono
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.data.lan.ImpresoraLanDto
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BandasMovilTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val buscando = "Buscando la caja…"
    private val sinConexion = "Sin conexión con la caja. Lo que añadas se guarda en el móvil"

    private fun impresora(nombre: String, texto: String, tono: Tono, pendientes: Int = 0, fallidos: Int = 0) =
        ImpresoraLanDto(nombre, texto, tono.name, pendientes, fallidos)

    @Test
    fun `conectado no pinta nada`() {
        compose.setContent { BandaConexion(EstadoConexion.CONECTADO) }
        compose.onNodeWithText(buscando).assertDoesNotExist()
        compose.onNodeWithText(sinConexion).assertDoesNotExist()
    }

    @Test
    fun `buscando pinta su banda`() {
        compose.setContent { BandaConexion(EstadoConexion.BUSCANDO) }
        compose.onNodeWithText(buscando).assertExists()
        compose.onNodeWithText(sinConexion).assertDoesNotExist()
    }

    @Test
    fun `sin conexión pinta su banda`() {
        compose.setContent { BandaConexion(EstadoConexion.SIN_CONEXION) }
        compose.onNodeWithText(sinConexion).assertExists()
        compose.onNodeWithText(buscando).assertDoesNotExist()
    }

    @Test
    fun `con todo bien las impresoras no pintan nada`() {
        compose.setContent { BandaImpresoras(listOf(impresora("Cocina", "Lista", Tono.BIEN), impresora("Barra", "Lista", Tono.BIEN))) }
        compose.onAllNodesWithText("Cocina", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Barra", substring = true).assertCountEquals(0)
    }

    @Test
    fun `una fila por impresora con problema, y solo esas`() {
        compose.setContent {
            BandaImpresoras(
                listOf(
                    impresora("Cocina", "Sin papel", Tono.AVISO, fallidos = 2),
                    impresora("Barra", "Sin respuesta", Tono.MAL),
                    impresora("Caja", "Lista", Tono.BIEN),
                ),
            )
        }
        compose.onNodeWithText("Cocina: sin papel · 2 sin imprimir").assertExists()
        compose.onNodeWithText("Barra: sin respuesta").assertExists()
        compose.onAllNodesWithText("Caja", substring = true).assertCountEquals(0)
    }

    @Test
    fun `si el texto ya dice lo que no se ha impreso no se repite`() {
        compose.setContent { BandaImpresoras(listOf(impresora("Barra", "2 sin imprimir", Tono.MAL, fallidos = 2))) }
        compose.onNodeWithText("Barra: 2 sin imprimir").assertExists()
    }

    @Test
    fun `al tocarla sale el detalle, solo con Cerrar y sin reimprimir`() {
        compose.setContent { BandaImpresoras(listOf(impresora("Cocina", "Sin papel", Tono.AVISO, pendientes = 3, fallidos = 2))) }
        compose.onNodeWithText("Avisa en la caja para reimprimir").assertDoesNotExist()

        compose.onNodeWithText("Cocina: sin papel · 2 sin imprimir").performClick()

        compose.onNodeWithText("Avisa en la caja para reimprimir").assertExists()
        compose.onNodeWithText("Pendientes: 3").assertExists()
        compose.onAllNodesWithText("Cocina: sin papel · 2 sin imprimir").assertCountEquals(2)
        compose.onAllNodesWithText("Reimprimir").assertCountEquals(0)
        compose.onAllNodesWithText("Reintentar", substring = true).assertCountEquals(0)

        compose.onNodeWithText("Cerrar").performClick()
        compose.onNodeWithText("Avisa en la caja para reimprimir").assertDoesNotExist()
    }
}
