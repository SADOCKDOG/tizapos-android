package es.laterraza.tpv.data

import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import android.app.Application
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomGestionSalaRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.sala.Mesa
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EmisorEnVentasTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `cada venta conserva el emisor que estaba vigente al cobrarla`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val cuentas = RoomOrderRepository(db, reloj)
        val ventas = RoomSaleRepository(db)
        val emisores = RoomEmisorRepository(db)
        val turnos = RoomTurnosRepository(db)
        val exigir = ExigirTurno(turnos, RoomAjustesRepository(db), reloj, RelojDelSistema.ZONA_BAR)
        turnos.abrir(
            Turno("turno-1", jornadaDe(reloj.ts, leerHora(null), RelojDelSistema.ZONA_BAR), reloj.ts, Ejemplos.ACTOR.empleadoId, Cents.ZERO, null, null, null),
        )
        val cobrar = CobrarEnEfectivo(RoomTransaccion(db), cuentas, ventas, emisores, RoomPrintJobRepository(db), RoomPrinterRepository(db), RoomAjustesRepository(db), exigir, reloj, FakeIds(), QuienOpera { Ejemplos.ACTOR },
            ExigirPermiso(AutorizarEncargado(FakeAlmacenPin(), SesionEncargado(reloj, Ejemplos.ACTOR), RoomAuditLog(db), reloj, FakeIds()), RoomAjustesRepository(db)),
            RoomAuditLog(db),
            DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), FakeIds()),
            ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db)),
        )
        val mesa = Mesa("m-e1", Ejemplos.INTERIOR.id, "E1", 4, 50)
        RoomGestionSalaRepository(db).insertarMesa(mesa)

        suspend fun cobrarCuenta(id: String) = Cuenta.deMesa(id, mesa, 2, reloj.ts, Ejemplos.ACTOR)
            .let { it.copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA).copy(estado = EstadoLinea.SERVIDA))) }
            .also { cuentas.insertar(it) }
            .let { cobrar(it.id, it.version, Cents.of(20)).venta }

        val a = Ejemplos.EMISOR
        emisores.insertar(a)
        val primera = cobrarCuenta("cuenta-e1")

        reloj.ts += 60_000
        val b = a.copy(id = "emisor-2", titular = "Luis Pérez Gómez", nif = "87654321X", ts = reloj.ts)
        emisores.insertar(b)
        val segunda = cobrarCuenta("cuenta-e2")

        assertEquals("emisor-1", ventas.venta(primera.id)!!.emisorId)
        assertEquals("emisor-2", ventas.venta(segunda.id)!!.emisorId)
        assertEquals(a, emisores.emisor(ventas.venta(primera.id)!!.emisorId!!))
        assertEquals(b, emisores.emisor(ventas.venta(segunda.id)!!.emisorId!!))
    }
}
