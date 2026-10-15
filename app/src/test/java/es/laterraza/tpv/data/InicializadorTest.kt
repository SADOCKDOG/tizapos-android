package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.cuenta.SERIE_TICKETS
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaInicial
import es.laterraza.tpv.data.seed.SemillaVacia
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InicializadorTest {

    /** Semilla que cuenta las veces que se carga y mete la carta del fixture. */
    private class SemillaContada : SemillaInicial {
        var veces = 0
        override suspend fun cargar(db: PosDatabase) {
            veces++
            cargarFixture(db)
        }
    }

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
    }

    @After
    fun cerrar() = db.close()

    private fun filas(tabla: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $tabla").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun `en una base vacía crea la serie, los motivos, el encargado y la carta`() = runBlocking<Unit> {
        val semilla = SemillaContada()

        Inicializador(db, semilla).asegurarDatos()

        assertEquals(1L, db.sales().nextNumber(SERIE_TICKETS))
        assertEquals(7, db.catalog().voidReasons().size)
        assertEquals(2, filas("employees"))
        assertEquals(1, semilla.veces)
        assertEquals(3, db.catalog().countProducts())
    }

    @Test
    fun `arrancar otra vez no repite la semilla ni reinicia la serie`() = runBlocking<Unit> {
        val semilla = SemillaContada()
        val inicializador = Inicializador(db, semilla)
        inicializador.asegurarDatos()
        db.sales().advanceSeries(SERIE_TICKETS)

        inicializador.asegurarDatos()

        assertEquals(1, semilla.veces)
        assertEquals(2L, db.sales().nextNumber(SERIE_TICKETS))
        assertEquals(7, db.catalog().voidReasons().size)
        assertEquals(2, filas("employees"))
    }

    @Test
    fun `un motivo cambiado por el encargado no se pisa al arrancar`() = runBlocking<Unit> {
        val inicializador = Inicializador(db, SemillaVacia())
        inicializador.asegurarDatos()
        val cambiado = DatosDeReferencia.MOTIVOS.first().copy(text = "Se ha caído")
        db.openHelper.writableDatabase.execSQL("UPDATE void_reasons SET text = 'Se ha caído' WHERE id = '${cambiado.id}'")

        inicializador.asegurarDatos()

        assertEquals(cambiado, db.catalog().voidReason(cambiado.id))
    }

    @Test
    fun `en release la carta queda vacía pero se puede cobrar`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()

        assertEquals(0, db.catalog().countProducts())
        assertEquals(1L, db.sales().nextNumber(SERIE_TICKETS))
    }

    @Test
    fun `los motivos de referencia son los de los ejemplos y la especificación`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val catalogo = RoomCatalogRepository(db)

        val motivos = catalogo.motivosAnulacion()

        assertEquals(
            listOf("vr-rotura", "vr-devuelto", "vr-error-cocina", "vr-error-pedir", "vr-cambio-idea", "vr-agotado", "vr-otro"),
            motivos.map { it.id },
        )
        assertTrue(motivos.containsAll(Ejemplos.MOTIVOS))
        assertEquals(listOf("vr-otro"), motivos.filter { it.exigeNota }.map { it.id })
    }

    @Test
    fun `sin semilla crea la Barra, y arrancar otra vez no crea otra`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val sinMesas = db.catalog().allAreas().filter { !it.hasTables }
        assertEquals(listOf(DatosDeReferencia.ID_BARRA), sinMesas.map { it.id })
        assertEquals("Barra", sinMesas.single().name)
        assertTrue(sinMesas.single().isActive)
    }

    @Test
    fun `si ya hay barra no se crea otra`() = runBlocking<Unit> {
        cargarFixture(db)
        Inicializador(db, SemillaVacia()).asegurarDatos()
        assertEquals(listOf("zona-barra"), db.catalog().allAreas().filter { !it.hasTables }.map { it.id })
    }

    @Test
    fun `una barra dada de baja se recupera en lugar de duplicarse`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        db.catalog().setAreaActive(DatosDeReferencia.ID_BARRA, false)
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val sinMesas = db.catalog().allAreas().filter { !it.hasTables }
        assertEquals(1, sinMesas.size)
        assertTrue(sinMesas.single().isActive)
    }

    @Test
    fun `una sala montada a mano antes de la carta no recarga la semilla`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        db.catalog().insertAreas(
            listOf(es.laterraza.tpv.data.db.DiningAreaEntity("zona-a-mano", "Patio", hasTables = true, sortOrder = 5)),
        )
        val semilla = SemillaContada()

        Inicializador(db, semilla).asegurarDatos()

        assertEquals(0, semilla.veces)
        assertEquals(0, db.catalog().countProducts())
    }
}
