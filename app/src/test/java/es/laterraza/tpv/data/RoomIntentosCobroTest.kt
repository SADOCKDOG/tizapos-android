package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.database.sqlite.SQLiteConstraintException
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.tarjeta.pasarA
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los intentos de cobro con tarjeta contra Room: se insertan, se actualiza su estado y no se borran. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomIntentosCobroTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomIntentosCobroRepository

    private fun intento(
        id: String,
        cuenta: String = "cuenta-1",
        estado: EstadoIntento = EstadoIntento.IN_PROGRESS,
        ts: Long = 1_000,
        ref: String = "ref-$id",
        ventaId: String? = null,
    ) = IntentoCobroTarjeta(
        id = id, cuentaId = cuenta, versionCuenta = 2, importe = Cents(1800),
        proveedor = ProveedorTarjeta.FAKE, referenciaCliente = ref, referenciaProveedor = null,
        estado = estado, codigoTransaccion = null, motivoDenegacion = null, resolucion = null, ventaId = ventaId,
        creadoTs = ts, actualizadoTs = ts, empleadoId = "emp-paco", resueltoPor = null,
    )

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomIntentosCobroRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `inserta y lee con todos sus campos, y actualiza el estado`() = runBlocking<Unit> {
        val i = intento("i-1")
        repo.insertar(i)
        assertEquals(i, repo.intento("i-1"))
        assertNull(repo.intento("no-existe"))

        val aprobado = i.pasarA(
            EstadoIntento.APPROVED, 2_000, referenciaProveedor = "prov-1", codigoTransaccion = "TX1",
            resolucion = ResolucionIntento.MANUAL, ventaId = "venta-1", resueltoPor = "emp-enc",
        )
        repo.actualizar(aprobado)
        assertEquals(aprobado, repo.intento("i-1"))
        assertEquals(ProveedorTarjeta.FAKE, repo.intento("i-1")!!.proveedor)
    }

    @Test
    fun `pendienteDeCuenta solo devuelve IN_PROGRESS o UNKNOWN de esa cuenta`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", estado = EstadoIntento.DECLINED))
        repo.insertar(intento("i-2", estado = EstadoIntento.APPROVED))
        assertNull(repo.pendienteDeCuenta("cuenta-1"))

        repo.insertar(intento("i-3", estado = EstadoIntento.UNKNOWN))
        assertEquals("i-3", repo.pendienteDeCuenta("cuenta-1")!!.id)
        assertNull(repo.pendienteDeCuenta("cuenta-2"))

        repo.actualizar(repo.intento("i-3")!!.pasarA(EstadoIntento.CANCELLED, 3_000))
        assertNull(repo.pendienteDeCuenta("cuenta-1"))
        repo.insertar(intento("i-4", ts = 4_000))
        assertEquals("i-4", repo.pendienteDeCuenta("cuenta-1")!!.id)
    }

    @Test
    fun `una referencia de cliente repetida falla`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", ref = "igual"))
        try {
            repo.insertar(intento("i-2", ref = "igual"))
            fail("client_ref repetido debería fallar")
        } catch (_: SQLiteConstraintException) {
        }
    }

    @Test
    fun `pendientes junta los de varias cuentas y deja los resueltos`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", cuenta = "cuenta-1", ts = 1_000))
        repo.insertar(intento("i-2", cuenta = "cuenta-2", estado = EstadoIntento.UNKNOWN, ts = 2_000))
        repo.insertar(intento("i-3", cuenta = "cuenta-3", estado = EstadoIntento.APPROVED, ts = 3_000))
        repo.insertar(intento("i-4", cuenta = "cuenta-4", estado = EstadoIntento.FAILED, ts = 4_000))
        assertEquals(listOf("i-1", "i-2"), repo.pendientes().map { it.id })
    }

    @Test
    fun `observarDeCuenta emite el más reciente`() = runBlocking<Unit> {
        assertNull(repo.observarDeCuenta("cuenta-1").first())
        repo.insertar(intento("i-1", estado = EstadoIntento.DECLINED, ts = 1_000))
        repo.insertar(intento("i-2", cuenta = "cuenta-2", ts = 5_000))
        repo.insertar(intento("i-3", ts = 3_000))
        assertEquals("i-3", repo.observarDeCuenta("cuenta-1").first()!!.id)
    }

    @Test
    fun `deVentas busca por la venta y omite lo que no tiene`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", estado = EstadoIntento.APPROVED, ventaId = "venta-1"))
        repo.insertar(intento("i-2", estado = EstadoIntento.APPROVED, ventaId = "venta-2"))
        repo.insertar(intento("i-3", estado = EstadoIntento.APPROVED, ventaId = null))
        val r = repo.deVentas(listOf("venta-1", "venta-3"))
        assertEquals(setOf("venta-1"), r.keys)
        assertEquals("i-1", r.getValue("venta-1").id)
        assertEquals(emptyMap<String, IntentoCobroTarjeta>(), repo.deVentas(emptyList()))
    }

    @Test
    fun `datos de factura del intento sobreviven a cerrar y reabrir la base`() = runBlocking<Unit> {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val nombre = "intentos-fiscales-${System.nanoTime()}.db"
        val factura = DatosFactura(
            TipoDocumentoFactura.COMPLETA_ART_6,
            DestinatarioFiscal(
                nombreRazon = "Cliente de prueba",
                domicilio = "Calle de prueba 1",
                identificacion = IdentificacionDestinatario(nif = "12345678Z"),
            ),
        )
        try {
            db.close()
            db = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).build()
            RoomIntentosCobroRepository(db).insertar(intento("reinicio").copy(datosFactura = factura))
            db.close()

            db = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).build()
            repo = RoomIntentosCobroRepository(db)
            assertEquals(factura, repo.intento("reinicio")!!.datosFactura)
        } finally {
            db.close()
            contexto.deleteDatabase(nombre)
        }
    }

    @Test
    fun `aprobadosSinVenta devuelve APPROVED con venta nula desde la hora dada`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", estado = EstadoIntento.APPROVED, ts = 1_000))
        repo.insertar(intento("i-2", estado = EstadoIntento.APPROVED, ts = 5_000))
        repo.insertar(intento("i-3", estado = EstadoIntento.APPROVED, ts = 6_000, ventaId = "venta-1"))
        repo.insertar(intento("i-4", estado = EstadoIntento.DECLINED, ts = 7_000))
        assertEquals(listOf("i-2"), repo.aprobadosSinVenta(2_000).map { it.id })
        assertEquals(listOf("i-1", "i-2"), repo.aprobadosSinVenta(0).map { it.id })
    }

    @Test
    fun `noCobradosAMano devuelve los FAILED resueltos a mano desde la hora dada`() = runBlocking<Unit> {
        repo.insertar(intento("i-1", estado = EstadoIntento.FAILED, ts = 1_000).copy(resolucion = ResolucionIntento.MANUAL))
        repo.insertar(intento("i-2", estado = EstadoIntento.FAILED, ts = 5_000).copy(resolucion = ResolucionIntento.MANUAL))
        repo.insertar(intento("i-3", estado = EstadoIntento.FAILED, ts = 6_000).copy(resolucion = ResolucionIntento.AUTO))
        repo.insertar(intento("i-4", estado = EstadoIntento.DECLINED, ts = 7_000).copy(resolucion = ResolucionIntento.MANUAL))
        assertEquals(listOf("i-2"), repo.noCobradosAMano(2_000).map { it.id })
        assertEquals(listOf("i-1", "i-2"), repo.noCobradosAMano(0).map { it.id })
    }
}
