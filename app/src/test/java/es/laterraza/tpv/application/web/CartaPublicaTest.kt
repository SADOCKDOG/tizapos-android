package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartaPublicaTest {

    private val rabo = Ejemplos.SECRETO.copy(id = "prod-rabo", nombre = "Rabo de toro", orden = 5, fueraDeCarta = true)
    private val tarta = Ejemplos.ENSALADA.copy(id = "prod-tarta", familiaId = "fam-postres", nombre = "Tarta de queso", orden = 1, fueraDeCarta = true)
    private val e = Escenario()
    private val armar = ArmarCartaPublica(e.catalogo, e.calendario, e.agotados, e.ofertas, e.reloj, e.zona)

    private val familias = listOf(
        Familia("fam-carnes", "Carnes", 3), Familia("fam-bebidas", "Bebidas", 1),
        Familia("fam-varios", "Ensaladas", 2), Familia("fam-postres", "Postres", 4),
    )

    init {
        poner(Ejemplos.CANA, Ejemplos.ENSALADA, Ejemplos.SECRETO, rabo, tarta)
    }

    private fun poner(vararg productos: Producto, familias: List<Familia> = this.familias) {
        e.catalogo.carta.value = Carta(familias, productos.toList(), listOf(NotaRapida("nota-1", null, "NOTA INTERNA", 1)))
    }

    private fun franja(conCocina: Boolean, noDisponibles: Set<String> = emptySet()) {
        val todoElDia = Franja("franja-1", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina, noDisponibles = noDisponibles)
        e.calendario.flujo.value = Calendario(listOf(todoElDia, Franja.FUERA_DE_SERVICIO))
    }

    private suspend fun ofrecer(vararg ids: String) = ids.forEach {
        e.ofertas.marcar(OfertaDelDia("oferta-$it", it, e.reloj.ts, e.reloj.ts + 60_000, "emp-encargado"))
    }

    private suspend fun agotar(id: String) = e.agotados.marcar(Agotado("agotado-$id", id, e.reloj.ts, e.reloj.ts + 60_000, "emp-encargado"))

    private fun CartaPublica.nombres() = familias.map { f -> f.nombre to f.productos.map { it.nombre } }

    private fun CartaPublica.producto(nombre: String) = familias.flatMap { it.productos }.single { it.nombre == nombre }

    @Test
    fun `sale la carta en su orden, con formatos, precios y la hora`() = runTest {
        franja(conCocina = true)
        poner(Ejemplos.CANA, Ejemplos.SECRETO.copy(descripcion = "A la brasa", formatos = Ejemplos.SECRETO.formatos.reversed()))
        assertEquals(
            CartaPublica(
                version = 1, generada = e.reloj.ts, bar = EstadoBar.ABIERTO,
                familias = listOf(
                    FamiliaPublica("Bebidas", false, listOf(ProductoPublico("Caña", "", listOf(FormatoPublico("Caña", 150)), null, EstadoProducto.DISPONIBLE))),
                    FamiliaPublica(
                        "Carnes", false,
                        listOf(
                            ProductoPublico(
                                "Secreto ibérico", "A la brasa", listOf(FormatoPublico("Plato", 900), FormatoPublico("Ración", 1800)),
                                null, EstadoProducto.DISPONIBLE,
                            ),
                        ),
                    ),
                ),
            ),
            armar(),
        )
    }

    @Test
    fun `lo ofrecido hoy sale el primero y no en su familia, y sin ofrecer no sale`() = runTest {
        franja(conCocina = true)
        val normales = listOf("Bebidas" to listOf("Caña"), "Ensaladas" to listOf("Ensalada mixta"), "Carnes" to listOf("Secreto ibérico"))
        assertEquals(normales, armar().nombres())
        ofrecer(rabo.id, tarta.id)
        agotar(tarta.id)
        val c = armar()
        assertEquals(listOf("Fuera de carta" to listOf("Tarta de queso", "Rabo de toro")) + normales, c.nombres())
        assertEquals(listOf(true, false, false, false), c.familias.map { it.fueraDeCarta })
        assertEquals(EstadoProducto.AGOTADO, c.producto("Tarta de queso").estado)
        // A la hora en que caduca la oferta deja de salir sin que nadie toque nada.
        e.reloj.ts += 60_000
        assertEquals(normales, armar().nombres())
    }

    @Test
    fun `una familia que no se ve en la web no sale, ni sus platos fuera de carta`() = runTest {
        franja(conCocina = true)
        ofrecer(rabo.id, tarta.id)
        val sinCarnes = familias.map { if (it.id == "fam-carnes") it.copy(enWeb = false) else it }
        poner(Ejemplos.CANA, Ejemplos.SECRETO, rabo, tarta, familias = sinCarnes)
        assertEquals(listOf("Fuera de carta" to listOf("Tarta de queso"), "Bebidas" to listOf("Caña")), armar().nombres())
    }

    @Test
    fun `un producto de baja no sale`() = runTest {
        franja(conCocina = true)
        assertTrue("Carnes" in armar().familias.map { it.nombre })
        // El catálogo solo da lo activo.
        poner(Ejemplos.CANA, Ejemplos.ENSALADA)
        assertEquals(listOf("Bebidas", "Ensaladas"), armar().familias.map { it.nombre })
    }

    @Test
    fun `sin revisar los alérgenos son null y, revisados, sus nombres o una lista vacía`() = runTest {
        franja(conCocina = true)
        poner(
            Ejemplos.CANA.copy(alergenos = setOf(Alergeno.GLUTEN)),
            Ejemplos.ENSALADA.copy(alergenos = setOf(Alergeno.SULFITOS, Alergeno.LACTEOS), alergenosRevisados = true),
            Ejemplos.SECRETO.copy(alergenosRevisados = true),
        )
        val c = armar()
        assertNull(c.producto("Caña").alergenos)
        assertEquals(listOf("Lácteos", "Dióxido de azufre y sulfitos"), c.producto("Ensalada mixta").alergenos)
        assertEquals(emptyList<String>(), c.producto("Secreto ibérico").alergenos)
        assertTrue("\"alergenos\":null" in c.aJson())
        assertEquals(c, Json.decodeFromString(CartaPublica.serializer(), c.aJson()))
    }

    @Test
    fun `con la cocina cerrada sus platos salen SIN_COCINA`() = runTest {
        franja(conCocina = false)
        ofrecer(rabo.id)
        val c = armar()
        assertEquals(EstadoBar.SIN_COCINA, c.bar)
        assertEquals(EstadoProducto.DISPONIBLE, c.producto("Caña").estado)
        assertEquals(EstadoProducto.SIN_COCINA, c.producto("Secreto ibérico").estado)
        assertEquals(EstadoProducto.SIN_COCINA, c.producto("Rabo de toro").estado)
    }

    @Test
    fun `agotado y no disponible en la franja se distinguen`() = runTest {
        franja(conCocina = true, noDisponibles = setOf(Ejemplos.ENSALADA.id))
        agotar(Ejemplos.SECRETO.id)
        val c = armar()
        assertEquals(EstadoProducto.NO_AHORA, c.producto("Ensalada mixta").estado)
        assertEquals(EstadoProducto.AGOTADO, c.producto("Secreto ibérico").estado)
    }

    @Test
    fun `fuera de servicio el bar está cerrado`() = runTest {
        e.calendario.flujo.value = Calendario(listOf(Franja.FUERA_DE_SERVICIO))
        assertEquals(EstadoBar.CERRADO, armar().bar)
    }

    /** Todas las claves de [j], con su ruta. */
    private fun claves(j: JsonElement, ruta: String = ""): Set<String> = when (j) {
        is JsonObject -> j.flatMap { (k, v) -> setOf(ruta + k) + claves(v, "$ruta$k.") }.toSet()
        is JsonArray -> j.flatMap { claves(it, ruta) }.toSet()
        else -> emptySet()
    }

    @Test
    fun soloSalenLosCamposPermitidos() = runTest {
        franja(conCocina = true)
        val conCoste = Ejemplos.SECRETO.copy(
            formatos = Ejemplos.SECRETO.formatos.map { it.copy(coste = Cents(77_777)) },
            alergenos = setOf(Alergeno.SOJA), alergenosRevisados = true,
        )
        poner(Ejemplos.CANA, conCoste, rabo)
        ofrecer(rabo.id)
        agotar(conCoste.id)
        e.stock.insertar(ProductoStock("stock-1", "GÉNERO RESERVADO", UnidadStock.KG, Cents(66_666), Milesimas(55_555), true, e.reloj.ts))
        e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo("stock-1", Milesimas(44_444))))
        e.sesion.abrir()
        e.altaCliente("CLIENTE RESERVADO")
        e.personal.alta("EMPLEADO RESERVADO", "4827", "4827")
        val c = e.abrirBarra("CUENTA RESERVADA")
        e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 33)

        val texto = armar().aJson()
        assertEquals(
            setOf(
                "version", "generada", "bar", "familias",
                "familias.nombre", "familias.fueraDeCarta", "familias.productos",
                "familias.productos.nombre", "familias.productos.descripcion", "familias.productos.formatos",
                "familias.productos.alergenos", "familias.productos.estado",
                "familias.productos.formatos.nombre", "familias.productos.formatos.centimos",
            ),
            claves(Json.parseToJsonElement(texto)),
        )
        val prohibidos = listOf(
            "RESERVAD", "NOTA INTERNA", "77777", "66666", "55555", "44444", "emp-", "prod-", "fam-", "fmt-", "stock-", "oferta-", "agotado-", "puesto-", "pase-",
        )
        prohibidos.forEach { assertFalse("sale «$it» en $texto", it in texto) }
    }
}
