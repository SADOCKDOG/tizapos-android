package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El cálculo de los avisos de stock (spec fase 5 entrega 4, §3.1). */
class AvisosStockTest {

    private fun stock(id: String, nombre: String, minimo: Milesimas? = null, activo: Boolean = true) =
        ProductoStock(id, nombre, UnidadStock.L, Cents(100), minimo, activo, Ejemplos.T0)

    private fun plato(id: String, nombre: String, vararg formatos: String) = Producto(
        id = id,
        familiaId = "fam",
        nombre = nombre,
        iva = VatRate(10),
        puestoId = "barra",
        paseId = "pase",
        formatos = formatos.mapIndexed { i, f -> Formato("fmt-$id-$f", id, f, Cents(250), null, i) },
    )

    private fun carta(vararg platos: Producto) = Carta(emptyList(), platos.toList(), emptyList())

    private val barril = stock("st-barril", "Cerveza barril")
    private val vino = stock("st-vino", "Vino")
    private val aceite = stock("st-aceite", "Aceite", minimo = Milesimas(1_000))

    private val cana = plato("p-cana", "Caña", "Caña")
    private val vinoCasa = plato("p-vino", "Vino de la casa", "Copa", "Botella")
    private val agua = plato("p-agua", "Agua", "Botella")
    private val cartaPrueba = carta(cana, vinoCasa, agua)

    private val escandallos = mapOf(
        "fmt-p-cana-Caña" to listOf(LineaEscandallo(barril.id, Milesimas(200))),
        "fmt-p-vino-Copa" to listOf(LineaEscandallo(vino.id, Milesimas(150))),
    )

    private fun con(p: ProductoStock, milesimas: Long) = ProductoConExistencias(p, Milesimas(milesimas), p.coste)

    private fun avisos(
        vararg productos: ProductoConExistencias,
        carta: Carta = cartaPrueba,
        escandallos: Map<String, List<LineaEscandallo>> = this.escandallos,
        agotados: Set<String> = emptySet(),
    ) = avisosDeStock(productos.toList(), escandallos, carta, agotados)

    private fun AvisoStock.nombres() = platos.map { it.nombre }

    @Test
    fun `barril a 0 propone la Caña`() {
        val a = avisos(con(barril, 0)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertEquals(listOf("Caña"), a.nombres())
    }

    @Test
    fun `barril negativo es sin existencias`() {
        val a = avisos(con(barril, -400)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertEquals(Milesimas(-400), a.existencias)
    }

    @Test
    fun `plato ya agotado no se propone`() {
        val a = avisos(con(barril, 0), agotados = setOf(cana.id)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `producto a 0 sin platos ni minimo no avisa`() {
        assertTrue(avisos(con(stock("st-harina", "Harina"), 0)).isEmpty())
    }

    @Test
    fun `producto a 0 con minimo y sin platos avisa sin botones`() {
        val a = avisos(con(aceite, 0)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `bajo minimo`() {
        val a = avisos(con(aceite, 330)).single()

        assertEquals(TipoAvisoStock.BAJO_MINIMO, a.tipo)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `a 0 con minimo no sale dos veces`() {
        val conPlato = mapOf("fmt-p-cana-Caña" to listOf(LineaEscandallo(aceite.id, Milesimas(10))))

        val a = avisos(con(aceite, 0), escandallos = conPlato).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertEquals(listOf("Caña"), a.nombres())
    }

    @Test
    fun `hay otra vez`() {
        val a = avisos(con(barril, 30_000), agotados = setOf(cana.id)).single()

        assertEquals(TipoAvisoStock.HAY_OTRA_VEZ, a.tipo)
        assertEquals(listOf("Caña"), a.nombres())
    }

    @Test
    fun `hay otra vez gana a bajo minimo`() {
        val conMinimo = barril.copy(minimo = Milesimas(1_000))

        val a = avisos(con(conMinimo, 500), agotados = setOf(cana.id)).single()

        assertEquals(TipoAvisoStock.HAY_OTRA_VEZ, a.tipo)
    }

    /** La Caña gasta barril y gas; el gas está a 0. */
    private val gas = stock("st-gas", "Gas CO2")
    private val canaConGas = escandallos + mapOf(
        "fmt-p-cana-Caña" to listOf(LineaEscandallo(barril.id, Milesimas(200)), LineaEscandallo(gas.id, Milesimas(5))),
    )

    @Test
    fun `hay otra vez no propone un plato que sigue sin otro producto`() {
        val resultado = avisos(con(barril, 30_000), con(gas, 0), escandallos = canaConGas, agotados = setOf(cana.id))

        val a = resultado.single()
        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertEquals("Gas CO2", a.producto.nombre)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `sin platos que quitar cae a bajo minimo`() {
        val conMinimo = barril.copy(minimo = Milesimas(1_000))

        val a = avisos(con(conMinimo, 500), con(gas, 0), escandallos = canaConGas, agotados = setOf(cana.id))
            .single { it.producto.id == barril.id }

        assertEquals(TipoAvisoStock.BAJO_MINIMO, a.tipo)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `hay otra vez solo con los platos que se pueden hacer`() {
        // La Caña sigue sin gas; la Clara (solo barril) ya se puede servir.
        val clara = plato("p-clara", "Clara", "Clara")
        val conClara = canaConGas + mapOf("fmt-p-clara-Clara" to listOf(LineaEscandallo(barril.id, Milesimas(150))))

        val a = avisos(
            con(barril, 30_000),
            con(gas, 0),
            carta = carta(cana, clara),
            escandallos = conClara,
            agotados = setOf(cana.id, clara.id),
        ).single { it.producto.id == barril.id }

        assertEquals(TipoAvisoStock.HAY_OTRA_VEZ, a.tipo)
        assertEquals(listOf("Clara"), a.nombres())
    }

    @Test
    fun `otro producto de baja a 0 no frena hay otra vez`() {
        val a = avisos(
            con(barril, 30_000),
            con(gas.copy(activo = false), 0),
            escandallos = canaConGas,
            agotados = setOf(cana.id),
        ).single()

        assertEquals(TipoAvisoStock.HAY_OTRA_VEZ, a.tipo)
        assertEquals(listOf("Caña"), a.nombres())
    }

    @Test
    fun `todo en orden no avisa`() {
        val conMinimo = barril.copy(minimo = Milesimas(1_000))

        assertTrue(avisos(con(conMinimo, 30_000)).isEmpty())
    }

    @Test
    fun `producto de baja no avisa`() {
        assertTrue(avisos(con(barril.copy(activo = false), 0)).isEmpty())
    }

    @Test
    fun `plato con un solo formato que lo gasta se propone entero`() {
        val a = avisos(con(vino, 0)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertEquals(listOf("Vino de la casa"), a.nombres())
    }

    @Test
    fun `plato fuera de la carta no se propone si no hay minimo`() {
        assertTrue(avisos(con(barril, 0), carta = carta(vinoCasa, agua)).isEmpty())
    }

    @Test
    fun `plato fuera de la carta no se propone y lo vigila el minimo`() {
        val conMinimo = barril.copy(minimo = Milesimas(1_000))

        val a = avisos(con(conMinimo, 0), carta = carta(vinoCasa, agua)).single()

        assertEquals(TipoAvisoStock.SIN_EXISTENCIAS, a.tipo)
        assertTrue(a.platos.isEmpty())
    }

    @Test
    fun `orden por tipo y por nombre`() {
        val zumo = stock("st-zumo", "Zumo", minimo = Milesimas(1_000))
        val mantequilla = stock("st-mant", "Mantequilla", minimo = Milesimas(1_000))
        val sal = stock("st-sal", "Sal", minimo = Milesimas(1_000))
        val azucar = stock("st-azucar", "Azúcar", minimo = Milesimas(1_000))

        val resultado = avisos(
            con(zumo, 500),
            con(sal, 0),
            con(barril, 30_000),
            con(mantequilla, 200),
            con(azucar, 0),
            agotados = setOf(cana.id),
        )

        assertEquals(
            listOf(
                TipoAvisoStock.SIN_EXISTENCIAS to "Azúcar",
                TipoAvisoStock.SIN_EXISTENCIAS to "Sal",
                TipoAvisoStock.BAJO_MINIMO to "Mantequilla",
                TipoAvisoStock.BAJO_MINIMO to "Zumo",
                TipoAvisoStock.HAY_OTRA_VEZ to "Cerveza barril",
            ),
            resultado.map { it.tipo to it.producto.nombre },
        )
    }
}
