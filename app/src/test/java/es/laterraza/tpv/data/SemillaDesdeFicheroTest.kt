package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaDesdeFichero
import es.laterraza.tpv.data.seed.leerFicheroCarta
import es.laterraza.tpv.domain.carta.CartaNoValida
import es.laterraza.tpv.esperaError
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
        assertEquals(
            esperada.productos.sortedBy { it.id },
            carta.productos.map { p -> p.copy(formatos = p.formatos.sortedBy { it.orden }) }.sortedBy { it.id },
        )
        assertEquals(esperada.notas, carta.notas.sortedBy { it.orden })
        assertEquals(esperada.zonas, sala.zonas.sortedBy { it.orden })
        assertEquals(esperada.mesas, sala.mesas.sortedBy { it.orden })
        assertEquals(esperada.pases.associateBy { it.id }, repo.pases())
        assertEquals(esperada.puestos.associateBy { it.id }, repo.puestos())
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
}
