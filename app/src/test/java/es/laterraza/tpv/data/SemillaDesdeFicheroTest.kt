package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.ResolverNombresFormato
import es.laterraza.tpv.data.seed.SemillaDesdeFichero
import es.laterraza.tpv.data.seed.SemillaVacia
import es.laterraza.tpv.data.seed.leerFicheroCarta
import es.laterraza.tpv.domain.carta.CartaNoValida
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.esperaError
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SemillaDesdeFicheroTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
    }

    @After
    fun cerrar() = db.close()

    private fun fichero(texto: String?): File =
        File(carpeta.root, "carta-sala.json").also { f -> if (texto != null) f.writeText(texto) }

    @Test
    fun `carga la carta y la sala del fichero tal cual`() = runBlocking<Unit> {
        Inicializador(db, SemillaDesdeFichero(fichero(FicheroCartaTest.EJEMPLO))).asegurarDatos()

        val esperada = leerFicheroCarta(FicheroCartaTest.EJEMPLO)
        val repo = RoomCatalogRepository(db)
        val carta = repo.observarCarta().first()
        val sala = repo.observarSala().first()
        assertEquals(esperada.familias, carta.familias.sortedBy { it.orden })
        // El fichero no trae maestros: la semilla enlaza cada formato por nombre.
        val idPorNombre = db.gestion().formatNames().associate { normalizar(it.name) to it.id }
        assertEquals(
            esperada.productos.map { p -> p.copy(formatos = p.formatos.map { it.copy(nombreId = idPorNombre.getValue(normalizar(it.nombre))) }) }.sortedBy { it.id },
            carta.productos.map { p -> p.copy(formatos = p.formatos.sortedBy { it.orden }) }.sortedBy { it.id },
        )
        assertEquals(esperada.notas, carta.notas.sortedBy { it.orden })
        assertEquals(esperada.zonas, sala.zonas.sortedBy { it.orden })
        assertEquals(esperada.mesas, sala.mesas.sortedBy { it.orden })
        assertEquals(esperada.pases.associateBy { it.id }, repo.pases())
        assertEquals(esperada.puestos.associateBy { it.id }, repo.puestos())
    }

    @Test
    fun `la semilla apunta cada formato a su maestro y crea los que faltan`() = runBlocking<Unit> {
        Inicializador(db, SemillaDesdeFichero(fichero(FicheroCartaTest.EJEMPLO))).asegurarDatos()

        // EJEMPLO trae «Caña», «Tapa», «Plato» y «Ración»: Tapa y Plato son fijos; Caña y Ración, nuevos.
        val formatos = db.catalog().allFormats()
        val maestros = db.gestion().formatNames()
        assertTrue(formatos.none { it.formatNameId.isEmpty() })
        assertEquals(setOf("fn-tapa"), formatos.filter { it.name == "Tapa" }.map { it.formatNameId }.toSet())
        assertEquals(setOf("fn-plato"), formatos.filter { it.name == "Plato" }.map { it.formatNameId }.toSet())
        assertEquals(1, maestros.count { normalizar(it.name) == "tapa" })
        assertEquals(2, maestros.count { it.name in setOf("Caña", "Ración") })
        assertTrue(maestros.filter { it.name in setOf("Caña", "Ración") }.all { it.sortOrder > 3 })
    }

    @Test
    fun `ResolverNombresFormato reutiliza el maestro aunque cambien tildes o mayúsculas`() {
        val r = ResolverNombresFormato(DatosDeReferencia.NOMBRES_FORMATO_FIJOS)
        assertEquals("fn-media-racion", r.id("media racion"))
        val nuevo = r.id("Botella")
        assertEquals(nuevo, r.id(" BOTELLA "))
        assertEquals(listOf("Botella"), r.nuevos.map { it.name })
        assertEquals(listOf(4), r.nuevos.map { it.sortOrder })
    }

    @Test
    fun `sin fichero la carta queda vacía, como antes`() = runBlocking<Unit> {
        Inicializador(db, SemillaDesdeFichero(fichero(null))).asegurarDatos()

        assertEquals(0, db.catalog().countProducts())
    }

    @Test
    fun `con un fichero no válido no entra nada y el arranque lo dice`() = runBlocking<Unit> {
        val malo = FicheroCartaTest.EJEMPLO.replace("\"precio\": \"9\"", "\"precio\": \"0\"")

        val e = esperaError<CartaNoValida> {
            Inicializador(db, SemillaDesdeFichero(fichero(malo))).asegurarDatos()
        }

        assertEquals(listOf("Secreto (prod-secreto), Plato: el precio tiene que ser mayor que 0"), e.errores)
        assertEquals(0, db.catalog().countProducts())
        assertEquals(0, db.catalog().voidReasons().size)
    }

    @Test
    fun `una vez cargada, el fichero ya no se vuelve a leer`() = runBlocking<Unit> {
        val f = fichero(FicheroCartaTest.EJEMPLO)
        val inicializador = Inicializador(db, SemillaDesdeFichero(f))
        inicializador.asegurarDatos()
        f.writeText("esto ya no es una carta")

        inicializador.asegurarDatos()

        assertEquals(3, db.catalog().countProducts())
    }

    @Test
    fun `si ya hay barra, la del fichero no se añade`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        SemillaDesdeFichero(fichero(FicheroCartaTest.EJEMPLO)).cargar(db)
        assertEquals(1, db.catalog().allAreas().count { !it.hasTables })
    }

    @Test
    fun `la semilla guarda la descripción, las marcas y si la familia se ve en la web`() = runBlocking<Unit> {
        SemillaDesdeFichero(fichero(FicheroCartaTest.CON_CAMPOS_NUEVOS)).cargar(db)

        val carta = RoomCatalogRepository(db).observarCarta().first()
        val lomo = carta.productos.single { it.id == "prod-cana-lomo" }
        assertEquals("Lomo adobado", lomo.descripcion)
        assertTrue(lomo.fueraDeCarta && lomo.alergenosRevisados)
        assertEquals(listOf("fam-bebidas"), carta.familias.filter { !it.enWeb }.map { it.id })
    }
}
