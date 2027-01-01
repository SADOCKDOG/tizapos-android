package es.laterraza.tpv.ui.core.avisos

import android.app.Application
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.gestion.ETIQUETA_NEGATIVAS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Un [PuertoCuenta] que solo sabe marcar y quitar agotados: apunta lo que le piden y, con [falla], lanza. El resto
 * no lo usan los avisos de stock.
 */
internal class PuertoAgotadosFalso : PuertoCuenta {
    val marcados = mutableListOf<Producto>()
    val quitados = mutableListOf<Producto>()
    var falla: Exception? = null

    override suspend fun marcarAgotado(p: Producto) {
        falla?.let { throw it }
        marcados += p
    }

    override suspend fun quitarAgotado(p: Producto) {
        falla?.let { throw it }
        quitados += p
    }

    override fun observarCuenta(id: String): Flow<Cuenta?> = emptyFlow()
    override fun observarSala(): Flow<PlanoSala> = emptyFlow()
    override fun observarCarta(): Flow<CartaVigente> = flowOf(CartaVigente.VACIA)
    override fun observarRechazos(): Flow<Map<String, String>> = flowOf(emptyMap())
    override val conexion: StateFlow<EstadoConexion> = MutableStateFlow(EstadoConexion.CONECTADO)
    override val avisos: Flow<String> = emptyFlow()
    override fun autorizaSinPin() = false
    override suspend fun referencia(): Referencia = error("no se usa")
    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta = error("no se usa")
    override suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta = error("no se usa")
    override suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta = error("no se usa")
    override suspend fun quitar(c: Cuenta, lineaId: String): Cuenta = error("no se usa")
    override suspend fun enviar(c: Cuenta): Cuenta = error("no se usa")
    override suspend fun marchar(c: Cuenta, paseId: String): Cuenta = error("no se usa")
    override suspend fun servir(c: Cuenta, lineaId: String): Cuenta = error("no se usa")
    override suspend fun precuenta(c: Cuenta): Cuenta = error("no se usa")
    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta = error("no se usa")
    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta = error("no se usa")
    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta = error("no se usa")
}

/** Unos avisos de stock sin nada que avisar, para las pantallas que solo necesitan la insignia. */
internal fun avisosStockVacios() =
    AvisosStockViewModel(flowOf(emptyList()), flowOf(emptyMap()), flowOf(CartaVigente.VACIA), PuertoAgotadosFalso())

/** La insignia «Avisos (N)» de la Sala y su diálogo (spec fase 5 entrega 4, §3.2 a §3.4). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class AvisosStockPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val barril = ProductoStock("st-barril", "Cerveza barril", UnidadStock.L, Cents(250), null, true, Ejemplos.T0)
    private val aceite = ProductoStock("st-aceite", "Aceite de oliva", UnidadStock.L, Cents(500), Milesimas(1_000), true, Ejemplos.T0)

    private val cana = Producto(
        id = "p-cana", familiaId = "fam", nombre = "Caña", iva = VatRate(10), puestoId = "barra", paseId = "pase",
        formatos = listOf(Formato("fmt-cana", "p-cana", "Caña", Cents(250), null, 0)),
    )
    private val cartaPrueba = Carta(emptyList(), listOf(cana), emptyList())
    private val escandallos = mapOf("fmt-cana" to listOf(LineaEscandallo(barril.id, Milesimas(200))))

    private val stock = MutableStateFlow<List<ProductoConExistencias>>(emptyList())
    private val carta = MutableStateFlow(vigente())
    private val puerto = PuertoAgotadosFalso()
    private lateinit var vm: AvisosStockViewModel

    private fun vigente(agotados: Set<String> = emptySet(), puedeMarcar: Boolean = true) =
        CartaVigente(cartaPrueba, cartaPrueba, agotados, "", puedeMarcar)

    private fun con(p: ProductoStock, milesimas: Long) = ProductoConExistencias(p, Milesimas(milesimas), p.coste)

    private fun pantalla(vararg productos: ProductoConExistencias) {
        stock.value = productos.toList()
        vm = AvisosStockViewModel(stock, flowOf(escandallos), carta, puerto)
        compose.setContent { InsigniaAvisosStock(vm) }
        compose.waitForIdle()
    }

    private fun abrir(n: Int) {
        compose.onNodeWithText("Avisos ($n)").performClick()
        compose.waitForIdle()
    }

    private val empiezaPorAvisos = SemanticsMatcher("texto que empieza por «Avisos»") { nodo ->
        nodo.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().any { it.text.startsWith("Avisos") }
    }

    @Test
    fun `sin avisos no sale la insignia`() {
        pantalla(con(barril, 30_000), con(aceite, 5_000))
        compose.onAllNodes(empiezaPorAvisos).assertCountEquals(0)
        assertEquals(0, vm.estado.value.numero)
    }

    @Test
    fun `insignia con el numero`() {
        pantalla(con(barril, 0), con(aceite, 330))
        compose.onNodeWithText("Avisos (2)").assertExists()
        assertTrue(vm.estado.value.destacada)
    }

    @Test
    fun `insignia destacada sobre fondo rojo`() {
        pantalla(con(barril, 0))
        compose.onNodeWithText("Avisos (1)").assertExists()
        compose.onNode(hasTestTag(ETIQUETA_AVISOS_DESTACADA) and hasAnyDescendant(hasText("Avisos (1)")), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `solo bajo minimo no destaca`() {
        pantalla(con(barril, 30_000), con(aceite, 330))
        compose.onNodeWithText("Avisos (1)").assertExists()
        compose.onNodeWithTag(ETIQUETA_AVISOS_DESTACADA, useUnmergedTree = true).assertDoesNotExist()
        assertFalse(vm.estado.value.destacada)
    }

    @Test
    fun `dialogo con secciones y boton`() {
        pantalla(con(barril, 0))
        abrir(1)
        compose.onNodeWithText("Sin existencias").assertExists()
        compose.onNodeWithText("Cerveza barril · 0 L").assertExists()
        compose.onNodeWithText("Marcar agotado: Caña").assertExists()
        compose.onNodeWithText("Bajo mínimo").assertDoesNotExist()
        compose.onNodeWithText("Hay otra vez").assertDoesNotExist()
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sin existencias").assertDoesNotExist()
    }

    @Test
    fun `negativo en rojo`() {
        pantalla(con(barril, -400))
        abrir(1)
        compose.onNodeWithText("Cerveza barril · -0,4 L").assertExists()
        compose.onNodeWithTag(ETIQUETA_NEGATIVAS, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `minimo en el texto`() {
        pantalla(con(aceite, 330))
        abrir(1)
        compose.onNodeWithText("Bajo mínimo").assertExists()
        compose.onNodeWithText("Aceite de oliva · 0,33 L (mínimo 1 L)").assertExists()
        compose.onNodeWithTag(ETIQUETA_NEGATIVAS, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun elaboracion(p: ProductoStock) = p.copy(tipo = TipoArticulo.ELABORACION_PROPIA)

    @Test
    fun `una elaboración propia sin existencias dice que hay que elaborarlo`() {
        pantalla(con(elaboracion(barril), 0))
        abrir(1)
        compose.onNodeWithText("Cerveza barril · 0 L").assertExists()
        compose.onNodeWithText("Hay que elaborarlo").assertExists()
    }

    @Test
    fun `una elaboración propia bajo mínimo dice que hay que elaborarlo y lo demás no`() {
        pantalla(con(barril, 0), con(elaboracion(aceite), 330))
        abrir(2)
        compose.onNodeWithText("Aceite de oliva · 0,33 L (mínimo 1 L)").assertExists()
        // Solo el de la elaboración: el barril, sin existencias, es materia comprada.
        compose.onAllNodesWithText("Hay que elaborarlo").assertCountEquals(1)
    }

    @Test
    fun `hay otra vez no dice que haya que elaborarlo`() {
        carta.value = vigente(agotados = setOf(cana.id))
        pantalla(con(elaboracion(barril), 30_000))
        abrir(1)
        compose.onNodeWithText("Hay otra vez").assertExists()
        compose.onNodeWithText("Hay que elaborarlo").assertDoesNotExist()
    }

    @Test
    fun `marcar llama al puerto`() {
        pantalla(con(barril, 0))
        abrir(1)
        compose.onNodeWithText("Marcar agotado: Caña").performClick()
        compose.waitForIdle()
        assertEquals(listOf(cana), puerto.marcados)

        carta.value = vigente(agotados = setOf(cana.id))
        compose.waitForIdle()
        compose.onNodeWithText("Marcar agotado: Caña").assertDoesNotExist()
        compose.onNodeWithText("Cerveza barril · 0 L").assertExists()
    }

    @Test
    fun `quitar llama al puerto`() {
        carta.value = vigente(agotados = setOf(cana.id))
        pantalla(con(barril, 30_000))
        abrir(1)
        compose.onNodeWithText("Hay otra vez").assertExists()
        compose.onNodeWithText("Quitar el agotado: Caña").performClick()
        compose.waitForIdle()
        assertEquals(listOf(cana), puerto.quitados)

        // La carta llega sin el agotado: el botón se va y, sin avisos, la insignia y el diálogo también.
        carta.value = vigente()
        compose.waitForIdle()
        compose.onNodeWithText("Quitar el agotado: Caña").assertDoesNotExist()
        compose.onNodeWithText("Hay otra vez").assertDoesNotExist()
        compose.onAllNodes(empiezaPorAvisos).assertCountEquals(0)
    }

    @Test
    fun `la insignia cambia al cambiar las existencias`() {
        pantalla(con(barril, 0))
        compose.onNodeWithText("Avisos (1)").assertExists()

        stock.value = listOf(con(barril, 0), con(aceite, 330))
        compose.waitForIdle()
        compose.onNodeWithText("Avisos (2)").assertExists()
        compose.onNodeWithText("Avisos (1)").assertDoesNotExist()

        stock.value = listOf(con(barril, 30_000), con(aceite, 5_000))
        compose.waitForIdle()
        compose.onAllNodes(empiezaPorAvisos).assertCountEquals(0)
    }

    @Test
    fun `el dialogo se cierra al quedarse sin avisos`() {
        pantalla(con(barril, 0))
        abrir(1)
        compose.onNodeWithText("Sin existencias").assertExists()

        // Entra mercancía con el diálogo abierto: N llega a 0 y el diálogo se cierra.
        stock.value = listOf(con(barril, 30_000))
        compose.waitForIdle()
        compose.onNodeWithText("Sin existencias").assertDoesNotExist()
        compose.onNodeWithText("Cerrar").assertDoesNotExist()
        compose.onAllNodes(empiezaPorAvisos).assertCountEquals(0)

        // Si vuelve un aviso, sale la insignia pero el diálogo no se abre solo.
        stock.value = listOf(con(barril, 0))
        compose.waitForIdle()
        compose.onNodeWithText("Avisos (1)").assertExists()
        compose.onNodeWithText("Sin existencias").assertDoesNotExist()
    }

    @Test
    fun `de un plato fuera de carta solo se avisa los días que se ofrece, también con la cocina cerrada`() {
        val delDia = cartaPrueba.copy(productos = listOf(cana.copy(fueraDeCarta = true)))
        val barra = mapOf("barra" to Puesto("barra", "Cocina", avisaPedidosBarra = false, esCocina = true))
        fun vigente(ofrecidos: Set<String>) =
            cartaVigente(delDia, Franja.FUERA_DE_SERVICIO, barra, agotados = emptySet(), ofrecidos, puedeMarcar = true)
        carta.value = vigente(emptySet())
        // El barril solo lo gasta ese plato; el aceite tiene mínimo y sigue avisando.
        pantalla(con(barril, 0), con(aceite, 330))
        abrir(1)
        compose.onNodeWithText("Marcar agotado: Caña").assertDoesNotExist()
        compose.onNodeWithText("Aceite de oliva · 0,33 L (mínimo 1 L)").assertExists()

        carta.value = vigente(setOf(cana.id))
        compose.waitForIdle()
        compose.onNodeWithText("Marcar agotado: Caña").assertExists()
    }

    @Test
    fun `sin permiso no hay botones`() {
        carta.value = vigente(puedeMarcar = false)
        pantalla(con(barril, 0))
        abrir(1)
        compose.onNodeWithText("Cerveza barril · 0 L").assertExists()
        compose.onAllNodesWithText("Marcar agotado", substring = true).assertCountEquals(0)
        assertFalse(vm.estado.value.puedeMarcar)
    }

    @Test
    fun `error del puerto sale como mensaje`() {
        puerto.falla = ErrorCuenta.SinPermiso("marcar agotados")
        pantalla(con(barril, 0))
        abrir(1)
        compose.onNodeWithText("Marcar agotado: Caña").performClick()
        compose.waitForIdle()
        assertEquals("No tienes permiso para marcar agotados", vm.mensaje.value)
        assertTrue(puerto.marcados.isEmpty())
    }
}
