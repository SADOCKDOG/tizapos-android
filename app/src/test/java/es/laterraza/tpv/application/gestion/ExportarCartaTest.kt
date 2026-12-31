package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime

/** Exportar la carta: el CSV con sus referencias a inventario, su nombre y el Registro. */
class ExportarCartaTest {

    private val e = Escenario().apply {
        reloj.ts = LocalDateTime.parse("2026-12-18T20:00").atZone(zona).toInstant().toEpochMilli()
        sesion.abrir()
        // Un orden entre familias que no es ni el de la lista ni el alfabético.
        val orden = mapOf("fam-varios" to 1, "fam-bebidas" to 2, "fam-carnes" to 3)
        val c = gestionCarta.flujo.value
        gestionCarta.flujo.value = c.copy(
            familias = c.familias.map { it.copy(familia = it.familia.copy(orden = orden.getValue(it.familia.id))) },
        )
    }

    private fun caso(
        gestion: GestionCartaRepository = e.gestionCarta,
        escandallos: EscandallosRepository = e.escandallos,
        stock: StockRepository = e.stock,
    ) = ExportarCarta(e.tx, gestion, escandallos, stock, e.jornada, e.descargas, e.sesion, e.auditoria, e.reloj, e.ids)

    private fun enStock(id: String, nombre: String, unidad: UnidadStock, coste: Long, activo: Boolean = true) = runBlocking {
        e.stock.insertar(ProductoStock(id, nombre, unidad, Cents(coste), null, activo = activo, creadoTs = Ejemplos.T0))
    }

    private fun referencia(formatoId: String, vararg lineas: Pair<String, Long>) = runBlocking {
        e.escandallos.guardar(formatoId, lineas.map { (id, milesimas) -> LineaEscandallo(id, Milesimas(milesimas)) })
    }

    private suspend fun exportado(): String {
        caso().guardarCsv()
        return String(e.descargas.ficheros.last().contenido, Charsets.UTF_8)
    }

    /** Las filas sin el BOM ni la cabecera. */
    private suspend fun filas(): List<String> = exportado().removeSuffix("\r\n").split("\r\n").drop(1)

    private fun exportaciones() = e.auditoria.eventos.filter { it.tipo == TipoEvento.CARTA_EXPORTADA }

    @Test
    fun `el CSV lleva BOM, cabecera, CRLF y una fila por producto de inventario de cada formato`() = runTest {
        enStock("stk-barril", "Cerveza barril", UnidadStock.L, 120)
        enStock("stk-carne", "Secreto", UnidadStock.KG, 1_250)
        enStock("stk-limon", "Limón", UnidadStock.UD, 0)
        referencia("fmt-cana", "stk-barril" to 200)
        referencia("fmt-secreto-racion", "stk-carne" to 250, "stk-limon" to 1_000)

        val texto = exportado()

        assertEquals(
            "\uFEFFFamilia;Producto;Formato;Precio;IVA;Puesto;Pase;Estado;Producto de inventario;Cantidad;Unidad;Coste por unidad;Rendimiento;Descripción;Fuera de carta;Alérgenos revisados;Se ve en la web\r\n" +
                "fam-varios;Ensalada mixta;Unidad;8,00;10;Cocina;Primeros;Sin referencia;;;;;;;;;\r\n" +
                "fam-bebidas;Caña;Caña;1,50;10;Barra;Bebidas;Con referencia;Cerveza barril;0,2;L;1,20;100;;;;\r\n" +
                "fam-carnes;Secreto ibérico;Plato;9,00;10;Cocina;Segundos;Sin referencia;;;;;;;;;\r\n" +
                "fam-carnes;Secreto ibérico;Ración;18,00;10;Cocina;Segundos;Con referencia;Secreto;0,25;kg;12,50;100;;;;\r\n" +
                "fam-carnes;Secreto ibérico;Ración;18,00;10;Cocina;Segundos;Con referencia;Limón;1;ud;0,00;100;;;;\r\n",
            texto,
        )
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertArrayEquals(bom, e.descargas.ficheros.single().contenido.copyOfRange(0, 3))
    }

    @Test
    fun `el coste por unidad es el coste medio, no el de la última compra`() = runTest {
        e.stock.conDosCompras("stk-refresco")
        referencia("fmt-cana", "stk-refresco" to 1_000)
        assertEquals(
            "fam-bebidas;Caña;Caña;1,50;10;Barra;Bebidas;Con referencia;Refresco;1;ud;1,50;100;;;;",
            filas().single { it.startsWith("fam-bebidas") },
        )
    }

    @Test
    fun `la cantidad sale limpia y el rendimiento, en tanto por ciento, en la última columna`() = runTest {
        enStock("stk-patata", "Patata", UnidadStock.KG, 120)
        e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo("stk-patata", Milesimas(250), 800)))
        assertEquals(
            "fam-bebidas;Caña;Caña;1,50;10;Barra;Bebidas;Con referencia;Patata;0,25;kg;1,20;80;;;;",
            filas().single { it.startsWith("fam-bebidas") },
        )
    }

    @Test
    fun `los productos y los formatos salen por su orden, no por el de la lista`() = runTest {
        val primero = Ejemplos.SECRETO.copy(
            id = "prod-otro", nombre = "Zorza", orden = 0,
            formatos = Ejemplos.SECRETO.formatos.map { it.copy(id = "otro-${it.id}", productoId = "prod-otro") }.reversed(),
        )
        e.gestionCarta.guardarPlato(primero)
        assertEquals(
            listOf("Zorza;Plato", "Zorza;Ración", "Secreto ibérico;Plato", "Secreto ibérico;Ración"),
            filas().filter { it.startsWith("fam-carnes") }.map { it.split(";").subList(1, 3).joinToString(";") },
        )
    }

    @Test
    fun `lo dado de baja en la carta no sale, y un producto de inventario de baja sale con su nombre`() = runTest {
        enStock("stk-viejo", "Barril viejo", UnidadStock.L, 200, activo = false)
        referencia("fmt-cana", "stk-viejo" to 200)
        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map {
                when (it.producto.id) {
                    Ejemplos.ENSALADA.id -> it.copy(activo = false)
                    Ejemplos.SECRETO.id -> it.copy(formatosDeBaja = true)
                    else -> it
                }
            },
        )
        assertEquals(
            listOf("fam-bebidas;Caña;Caña;1,50;10;Barra;Bebidas;Con referencia;Barril viejo;0,2;L;2,00;100;;;;"),
            filas(),
        )
    }

    @Test
    fun `un nombre con punto y coma o comillas va entrecomillado, y un importe grande sin separador de millares`() = runTest {
        enStock("stk-raro", "Pan \"de pueblo\"", UnidadStock.KG, 123_456)
        referencia("fmt-cana", "stk-raro" to 1_234_500)
        e.gestionCarta.guardarPlato(Ejemplos.CANA.copy(nombre = "Caña; doble"))
        assertEquals(
            "fam-bebidas;\"Caña; doble\";Caña;1,50;10;Barra;Bebidas;Con referencia;\"Pan \"\"de pueblo\"\"\";1234,5;kg;1234,56;100;;;;",
            filas().single { it.startsWith("fam-bebidas") },
        )
    }

    @Test
    fun `va a Descargas con la jornada de hoy y el Registro guarda el nombre final`() = runTest {
        // Las dos de la madrugada del 19 siguen siendo la jornada del 18.
        e.reloj.ts += 6 * 3_600_000L
        e.sesion.abrir()
        var pedido: String? = null
        e.descargas.renombrar = { pedido = it; it.replace(".csv", " (1).csv") }

        assertEquals("carta_2026-12-18 (1).csv", caso().guardarCsv())

        assertEquals("carta_2026-12-18.csv", pedido)
        assertEquals("text/csv", e.descargas.ficheros.single().mime)
        val ev = exportaciones().single()
        assertEquals(TipoEntidad.PRODUCTO, ev.tipoEntidad)
        assertEquals("*", ev.entidadId)
        assertEquals(mapOf("fichero" to "carta_2026-12-18 (1).csv"), ev.datos)
        assertEquals(e.sesion.actor().empleadoId, ev.empleadoId)
        assertEquals(e.reloj.ts, ev.ts)
    }

    @Test
    fun `se lee en una transacción, el fichero se escribe fuera y el evento va después`() = runTest {
        val dentro = mutableListOf<Boolean>()
        val gestion = object : GestionCartaRepository by e.gestionCarta {
            override suspend fun carta() = e.gestionCarta.carta().also { dentro += e.tx.estaDentro() }
        }
        val escandallos = object : EscandallosRepository by e.escandallos {
            override suspend fun todos() = e.escandallos.todos().also { dentro += e.tx.estaDentro() }
        }
        val stock = object : StockRepository by e.stock {
            override suspend fun todos() = e.stock.todos().also { dentro += e.tx.estaDentro() }
        }
        var transacciones = 0
        e.tx.antesDeEntrar = { transacciones++ }
        var alGuardar: Triple<Boolean, Int, Int>? = null
        e.descargas.alGuardar = { alGuardar = Triple(e.tx.estaDentro(), transacciones, exportaciones().size) }

        caso(gestion, escandallos, stock).guardarCsv()

        assertEquals(listOf(true, true, true), dentro)
        assertEquals(Triple(false, 1, 0), alGuardar)
        assertEquals(1, exportaciones().size)
    }

    @Test
    fun `si la sesión se cierra mientras se guarda, el Registro sigue diciendo quién la exportó`() = runTest {
        val encargado = e.sesion.actor().empleadoId
        e.descargas.alGuardar = { e.sesion.cerrar() }
        caso().guardarCsv()
        assertEquals(encargado, exportaciones().single().empleadoId)
    }

    @Test
    fun `si no se puede guardar dice por qué y no queda en el Registro`() = runTest {
        e.descargas.fallo = IOException("Disco lleno")
        val error = runCatching { caso().guardarCsv() }.exceptionOrNull()
        assertTrue("$error", error is ErrorCuenta.TransicionInvalida)
        assertEquals("No se pudo guardar el CSV: Disco lleno", error?.message)
        assertTrue(exportaciones().isEmpty())
    }

    @Test
    fun `solo el encargado exporta la carta`() = runTest {
        e.sesion.cerrar()
        val error = runCatching { caso().guardarCsv() }.exceptionOrNull()
        assertTrue("$error", error is ErrorCuenta.SinPermiso)
        assertTrue(e.descargas.ficheros.isEmpty())
        assertTrue(exportaciones().isEmpty())
    }

    @Test
    fun `la descripción, las marcas y la familia que no se ve en la web salen al final, solo si no son las de fábrica`() = runTest {
        e.gestionCarta.guardarPlato(Ejemplos.CANA.copy(descripcion = "Fría; \"de barril\"", fueraDeCarta = true, alergenosRevisados = true))
        val f = e.gestionCarta.carta().familias.first { it.familia.id == Ejemplos.CANA.familiaId }.familia
        e.gestionCarta.guardarFamilia(f.copy(enWeb = false))
        assertEquals(
            "fam-bebidas;Caña;Caña;1,50;10;Barra;Bebidas;Sin referencia;;;;;;\"Fría; \"\"de barril\"\"\";Sí;Sí;No",
            filas().single { it.startsWith("fam-bebidas") },
        )
        assertTrue(filas().single { it.startsWith("fam-varios") }.endsWith("Sin referencia;;;;;;;;;"))
    }
}
