package es.laterraza.tpv.data

import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.CerrarTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.caja.RegistrarMovimiento
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.cuenta.Anulacion
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Con la base de verdad: el Z que guarda `CerrarTurno` y la foto de totales del turno que calcula
 * `TurnosRepository.cerrar` salen de los mismos datos y dicen lo mismo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CierreConRoomTest {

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
    fun `el Z guardado y los totales del turno coinciden, con anulaciones, invitaciones y movimientos`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val zona = RelojDelSistema.ZONA_BAR
        val ids = FakeIds("t")
        val actor = Ejemplos.ACTOR
        val quien = QuienOpera { actor }
        val tx = RoomTransaccion(db)
        val turnos = RoomTurnosRepository(db)
        val ajustes = RoomAjustesRepository(db)
        val cuentas = RoomOrderRepository(db, reloj)
        val ventas = RoomSaleRepository(db)
        val auditoria = RoomAuditLog(db)
        val impresoras = RoomPrinterRepository(db)
        val trabajos = RoomPrintJobRepository(db)
        val almacen = FakeAlmacenPin().apply { pin = "1234" }
        val autorizar = AutorizarEncargado(almacen, SesionEncargado(reloj, actor), auditoria, reloj, ids)
        val exigir = ExigirTurno(turnos, ajustes, reloj, zona)
        val permiso = ExigirPermiso(autorizar, ajustes)
        val abrirTurno = AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)
        val movimiento = RegistrarMovimiento(tx, turnos, exigir, permiso, trabajos, impresoras, ajustes, auditoria, reloj, ids, quien)
        val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, RoomEmisorRepository(db), trabajos, impresoras, ajustes, exigir, reloj, ids, quien, permiso, auditoria, DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids), ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db)))
        val cerrarTurno = CerrarTurno(tx, turnos, ventas, permiso, trabajos, impresoras, ajustes, auditoria, RoomCatalogRepository(db), cuentas, RoomEmisorRepository(db), es.laterraza.tpv.data.repo.RoomEmpleadosRepository(db), es.laterraza.tpv.data.repo.RoomCuentasClienteRepository(db), es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository(db), RoomIntentosCobroRepository(db), reloj, zona, ids, quien)

        var n = 0
        suspend fun cobrarMesa(vararg extra: es.laterraza.tpv.domain.cuenta.LineaCuenta) {
            val c = Cuenta.deMesa("cuenta-${++n}", Ejemplos.I1, 2, reloj.ts, actor)
                .copy(lineas = (listOf(Ejemplos.linea(Ejemplos.CANA, cantidad = 2)) + extra).map { if (it.estado == EstadoLinea.ANULADA) it else it.copy(estado = EstadoLinea.SERVIDA) })
            cuentas.insertar(c)
            cobrar(c.id, c.version, Cents.of(50))
        }

        suspend fun comprobar(turnoId: String, zEsperado: Int) {
            val fila = db.cashShifts().byId(turnoId)!!
            val z = Json.decodeFromString(ResumenCaja.serializer(), turnos.resumenGuardado(turnoId)!!)
            val delTurno = db.sales().salesOfShift(turnoId, es.laterraza.tpv.data.db.SaleStatus.COMPLETED.value)
            assertEquals(zEsperado, fila.zNumber)
            assertEquals(delTurno.size, z.numeroTickets)
            assertEquals(fila.cashSalesCents, z.arqueo.ventasEfectivo.value)
            assertEquals(fila.cashInCents, z.arqueo.entradas.value)
            assertEquals(fila.cashOutCents, z.arqueo.salidas.value)
            assertEquals(fila.expectedCents, z.arqueo.esperado.value)
            assertEquals(fila.initialCents, z.arqueo.fondo.value)
        }

        // Primer turno: dos cañas cobradas, una entrada y una salida.
        val a = abrirTurno(Cents.of(100), null)
        cobrarMesa()
        reloj.ts += 60_000
        movimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null)
        movimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(5), null, "1234")
        // 100 + 3 + 20 - 5
        cerrarTurno("1234", Recuento.deTotal(Cents.of(118)), null, null)
        comprobar(a.id, 1)

        // Segundo turno: una invitación y una línea anulada en la cuenta cobrada.
        reloj.ts += 60_000
        val b = abrirTurno(Cents.of(100), null)
        val invitada = Ejemplos.linea(Ejemplos.ENSALADA).copy(esInvitacion = true, precioUnitario = Cents.ZERO)
        val anulada = Ejemplos.linea(Ejemplos.SECRETO).copy(
            estado = EstadoLinea.ANULADA,
            anulacion = Anulacion(reloj.ts, "vr-rotura", null, actor.empleadoId),
        )
        cobrarMesa(invitada, anulada)
        reloj.ts += 60_000
        cerrarTurno("1234", Recuento.deTotal(Cents.of(103)), null, null)
        comprobar(b.id, 2)

        val z = Json.decodeFromString(ResumenCaja.serializer(), turnos.resumenGuardado(b.id)!!)
        assertEquals(1 to Ejemplos.ENSALADA.formatos.first().precio, z.invitaciones)
        assertEquals(1 to Ejemplos.SECRETO.formatos.first().precio, z.anulaciones)
        assertEquals(listOf("Interior"), z.porZona.map { it.nombre })
        // El primer turno no cuenta las ventas del segundo.
        assertEquals(1, Json.decodeFromString(ResumenCaja.serializer(), turnos.resumenGuardado(a.id)!!).numeroTickets)
    }
}
