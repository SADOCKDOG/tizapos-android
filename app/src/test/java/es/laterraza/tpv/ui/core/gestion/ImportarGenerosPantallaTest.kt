package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.inventario.FuenteGeneros
import es.laterraza.tpv.application.inventario.ResumenImportacion
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Importar géneros» en Gestión › Stock (spec fase 5 entrega 5, §5.2): vista previa, importación y resumen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class ImportarGenerosPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val fuente = FuenteGenerosDePrueba()
    private val casos = casosGestion(e, fuenteGeneros = fuente)
    private lateinit var vm: StockViewModel

    private fun fichero(vararg generos: Pair<String, String>) = buildString {
        append("""{"version":1,"generos":[""")
        append(generos.joinToString(",") { (n, u) -> """{"nombre":"$n","unidad":"$u"}""" })
        append("]}")
    }

    private fun producto(nombre: String, unidad: UnidadStock): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(100), Milesimas(1_000), null, "fam-stock-01") }
    }

    private fun pantalla(c: CasosGestion = casos) {
        e.sesion.abrir()
        vm = StockViewModel(c)
        compose.setContent { StockPantalla(vm, RecuentoViewModel(c), MermasViewModel(c)) }
        compose.waitForIdle()
    }

    private fun abrirImportacion() {
        compose.onNodeWithText("Más ▾").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importar géneros").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `la lista de Stock ofrece Importar géneros`() {
        pantalla()
        compose.onNodeWithText("Más ▾").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importar géneros").assertExists()
    }

    @Test
    fun `sin fichero lo dice y solo deja Cancelar`() {
        fuente.texto = null
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("No hay fichero de géneros en la tablet").assertExists()
        compose.onNodeWithText("Importar").assertDoesNotExist()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No hay fichero de géneros en la tablet").assertDoesNotExist()
        assertNull(vm.estado.value.importacion)
    }

    @Test
    fun `con errores enseña la lista y no deja importar`() {
        fuente.texto = fichero("Harina" to "KG", "Aceite" to "litros")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Aceite: unidad no válida «litros» (usa UD, KG o L)").assertExists()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").assertExists()
    }

    @Test
    fun `la vista previa cuenta los nuevos y los que ya existen, en plural y en singular`() {
        producto("Harina", UnidadStock.KG)
        fuente.texto = fichero("harina" to "KG", "Aceite" to "L", "Latas de atún" to "UD")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Se darán de alta 2 géneros").assertExists()
        compose.onNodeWithText("1 ya existe y se salta").assertExists()
        compose.onNodeWithText("Importar").assertIsEnabled()
    }

    @Test
    fun `la vista previa marca el de baja y el de otra unidad`() {
        producto("Aceite", UnidadStock.KG)
        val sal = producto("Sal", UnidadStock.UD)
        runBlocking { e.comoEncargado { casos.bajaProductoStock(sal) } }
        fuente.texto = fichero("Harina" to "KG", "Aceite" to "L", "Sal" to "UD")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Se dará de alta 1 género").assertExists()
        compose.onNodeWithText("2 ya existen y se saltan").assertExists()
        compose.onNodeWithText("Sal · de baja").assertExists()
        compose.onNodeWithText("Aceite · en la tablet kg, en el fichero L").assertExists()
    }

    @Test
    fun `sin nuevos lo dice y no deja importar`() {
        producto("Harina", UnidadStock.KG)
        fuente.texto = fichero("Harina" to "KG")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("No hay géneros que importar").assertExists()
        compose.onNodeWithText("1 ya existe y se salta").assertExists()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
    }

    @Test
    fun `al importar da el resumen y la lista enseña los nuevos`() {
        fuente.texto = fichero("Harina" to "KG", "Aceite" to "L")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importados 2 géneros").assertExists()
        assertEquals(2, runBlocking { e.stock.todos() }.size)
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importados 2 géneros").assertDoesNotExist()
        compose.onNodeWithText("Harina").assertExists()
        compose.onNodeWithText("Aceite").assertExists()
    }

    @Test
    fun `importar uno solo lo dice en singular`() {
        fuente.texto = fichero("Harina" to "KG")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Se dará de alta 1 género").assertExists()
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importado 1 género").assertExists()
    }

    @Test
    fun `un alta que falla al confirmar sale en el resumen con su nombre y su motivo`() {
        fuente.texto = fichero("Harina" to "KG", "Aceite" to "L")
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Se darán de alta 2 géneros").assertExists()
        // Alguien crea «Aceite» entre la vista previa y la confirmación.
        producto("ACEITE", UnidadStock.L)
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importado 1 género; no se pudo importar 1").assertExists()
        compose.onNodeWithText("Aceite: ${ErrorStock.NombreRepetido.mensaje}").assertExists()
        assertEquals(2, runBlocking { e.stock.todos() }.size)
    }

    @Test
    fun `un fallo al leer el fichero se dice en el diálogo sin cerrar la app`() {
        val rota = object : FuenteGeneros {
            override suspend fun leer(): String? = throw IOException("disco")
        }
        pantalla(casosGestion(e, fuenteGeneros = rota))
        abrirImportacion()
        compose.onNodeWithText(MENSAJE_LEER_GENEROS).assertExists()
        compose.onNodeWithText("Importar").assertDoesNotExist()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        assertNull(vm.estado.value.importacion)
        assertTrue(runBlocking { e.stock.todos() }.isEmpty())
    }

    // --- versión 2 ---

    private fun fichero2(vararg generos: String) = """{"version":2,"generos":[${generos.joinToString(",")}]}"""

    private fun g2(nombre: String, unidad: String, familia: String, tipo: String, ubicacion: String? = null) =
        """{"nombre":"$nombre","unidad":"$unidad","familia":"$familia","tipo":"$tipo"""" +
            (ubicacion?.let { ""","ubicacion":"$it"""" } ?: "") + "}"

    @Test
    fun `los nuevos de la versión 2 enseñan su familia, su tipo y su ubicación`() {
        fuente.texto = fichero2(g2("Cerveza", "UD", "Cervezas", "MERCANCIA", "Barra"))
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Cerveza · ud · Cervezas · Mercancía · Barra").assertExists()
        compose.onNodeWithText("Importar").assertIsEnabled()
    }

    @Test
    fun `la vista previa dice de qué a qué se reclasifica cada género`() {
        producto("Harina", UnidadStock.KG)
        producto("Sal", UnidadStock.KG)
        fuente.texto = fichero2(
            g2("Harina", "KG", "Despensa y salsas", "MERCANCIA", "Almacén"),
            g2("Sal", "KG", "Cervezas", "MATERIA_PRIMA"),
        )
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Se reclasificará 1 género").assertExists()
        compose.onNodeWithText("1 ya existe y se salta").assertExists()
        compose.onNodeWithText(
            "Harina · Familia: Cervezas → Despensa y salsas · Tipo: Materia prima → Mercancía · Ubicación: sin ubicación → Almacén",
        ).assertExists()
        compose.onNodeWithText("No hay géneros que importar").assertDoesNotExist()
        compose.onNodeWithText("Importar").assertIsEnabled()
    }

    @Test
    fun `importar reclasifica y el resumen lo cuenta`() {
        val id = producto("Harina", UnidadStock.KG)
        fuente.texto = fichero2(g2("Harina", "KG", "Despensa y salsas", "MERCANCIA"), g2("Aceite", "L", "Despensa y salsas", "MATERIA_PRIMA"))
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importado 1 género; reclasificado 1").assertExists()
        assertEquals("Despensa y salsas", runBlocking { e.maestrosStock.maestro(es.laterraza.tpv.domain.inventario.TipoMaestroStock.FAMILIA, e.stock.producto(id)!!.familiaId!!)!!.nombre })
    }

    @Test
    fun `una familia desconocida lo dice y no deja importar nada`() {
        fuente.texto = fichero2(g2("Hielo", "KG", "Barra", "MERCANCIA"), g2("Cerveza", "UD", "Cervezas", "MERCANCIA", "Sótano"))
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("No se importará nada hasta corregir el fichero o crear o recuperar en Gestión lo que falta:").assertExists()
        compose.onNodeWithText("Familia que no existe o está de baja: Barra").assertExists()
        compose.onNodeWithText("Ubicación que no existe o está de baja: Sótano").assertExists()
        compose.onNodeWithText("Importar").assertIsNotEnabled()
        assertTrue(runBlocking { e.stock.todos() }.isEmpty())
    }

    @Test
    fun `los textos del resumen y de las desconocidas`() {
        assertEquals("Importados 2 géneros", textoResumenImportacion(ResumenImportacion(2, emptyList())))
        assertEquals("Importados 2 géneros; reclasificados 3", textoResumenImportacion(ResumenImportacion(2, emptyList(), 3)))
        assertEquals("Reclasificado 1 género", textoResumenImportacion(ResumenImportacion(0, emptyList(), 1)))
        assertEquals("Reclasificados 4 géneros", textoResumenImportacion(ResumenImportacion(0, emptyList(), 4)))
        assertEquals(
            "Importado 1 género; reclasificados 2; no se pudo importar 1",
            textoResumenImportacion(ResumenImportacion(1, listOf("A" to "x"), 2)),
        )
        assertEquals(
            "Importados 2 géneros; no se pudieron importar 2",
            textoResumenImportacion(ResumenImportacion(2, listOf("A" to "x", "B" to "y"))),
        )
        assertEquals("Familias que no existen o están de baja: Barra, Postres", textoFamiliasDesconocidas(listOf("Barra", "Postres")))
        assertEquals("Ubicaciones que no existen o están de baja: A, B", textoUbicacionesDesconocidas(listOf("A", "B")))
    }

    @Test
    fun `una familia dada de baja entre la vista previa y Importar lo dice en el diálogo y no escribe nada`() {
        fuente.texto = fichero2(g2("Cerveza", "UD", "Cervezas", "MERCANCIA"))
        pantalla()
        abrirImportacion()
        compose.onNodeWithText("Importar").assertIsEnabled()
        runBlocking {
            val f = e.maestrosStock.todos(es.laterraza.tpv.domain.inventario.TipoMaestroStock.FAMILIA).first { it.nombre == "Cervezas" }
            e.maestrosStock.actualizar(f.copy(activo = false))
        }
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No se ha importado nada. Familia que no existe o está de baja: Cervezas").assertExists()
        assertTrue(runBlocking { e.stock.todos() }.isEmpty())
    }
}
