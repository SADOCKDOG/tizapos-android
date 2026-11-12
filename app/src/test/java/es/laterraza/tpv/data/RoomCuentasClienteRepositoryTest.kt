package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El libro de clientes contra Room: los pagos con todos sus campos y el número de justificante. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomCuentasClienteRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomCuentasClienteRepository

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomCuentasClienteRepository(db)
        repo.insertar(CuentaCliente("cli-paco", "Paco"), Ejemplos.T0, "emp-encargado")
    }

    @After
    fun cerrar() = db.close()

    private fun alta(id: String, importe: Cents, ts: Long) = MovimientoFiado(
        id = id, clienteId = "cli-paco", tipo = TipoMovimientoFiado.ALTA, importe = importe, ventaId = null,
        ts = ts, empleadoId = "emp-encargado", dispositivoId = "tablet",
    )

    private fun pago(id: String, importe: Cents, ts: Long, justificante: Long) = MovimientoFiado(
        id = id, clienteId = "cli-paco", tipo = TipoMovimientoFiado.PAGO, importe = importe, ventaId = null,
        ts = ts, empleadoId = "emp-encargado", dispositivoId = "tablet",
        formaPago = MetodoPago.TARJETA_MANUAL, turnoId = "turno-1", justificante = justificante,
    )

    @Test
    fun `guarda y lee un pago con todos sus campos`() = runBlocking<Unit> {
        val a = alta("m-alta", Cents.of(10), Ejemplos.T0)
        val p = pago("m-pago", Cents.of(4), Ejemplos.T0 + 1_000, justificante = 1)

        repo.insertarMovimiento(a)
        repo.insertarMovimiento(p)

        assertEquals(listOf(a, p), repo.movimientos("cli-paco"))
        assertEquals(listOf(a, p), repo.observarMovimientos("cli-paco").first())
        val fila = db.cuentasCliente().accountMovement("m-pago")!!
        assertEquals("PAGO", fila.type)
        assertEquals("TARJETA_MANUAL", fila.paymentMethod)
        assertEquals("turno-1", fila.shiftId)
        assertEquals(1L, fila.receiptNumber)
    }

    @Test
    fun `los pagos de un turno salen todos, de cualquier cliente, sin altas ni pagos de otros turnos`() = runBlocking<Unit> {
        repo.insertar(CuentaCliente("cli-ana", "Ana"), Ejemplos.T0, "emp-encargado")
        repo.insertarMovimiento(alta("m-alta", Cents.of(10), Ejemplos.T0))
        val p1 = pago("m-p1", Cents.of(2), Ejemplos.T0 + 1_000, justificante = 1)
        val p2 = pago("m-p2", Cents.of(3), Ejemplos.T0 + 2_000, justificante = 2).copy(clienteId = "cli-ana", formaPago = MetodoPago.EFECTIVO)
        val otroTurno = pago("m-p3", Cents.of(1), Ejemplos.T0 + 3_000, justificante = 3).copy(turnoId = "turno-2")
        // Un pago anterior al esquema 12: sin forma, turno ni justificante.
        val antiguo = MovimientoFiado("m-viejo", "cli-paco", TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "emp-encargado")
        listOf(p1, p2, otroTurno, antiguo).forEach { repo.insertarMovimiento(it) }

        assertEquals(listOf(p1, p2), repo.pagosDelTurno("turno-1"))
        assertEquals(listOf(otroTurno), repo.pagosDelTurno("turno-2"))
    }

    @Test
    fun `el libro entero se observa, de todos los clientes, en el orden en que se dieron`() = runBlocking<Unit> {
        repo.insertar(CuentaCliente("cli-ana", "Ana"), Ejemplos.T0, "emp-encargado")
        val a = alta("m-alta", Cents.of(10), Ejemplos.T0)
        val p = pago("m-pago", Cents.of(3), Ejemplos.T0 + 2_000, justificante = 1).copy(clienteId = "cli-ana")
        val b = alta("m-alta-2", Cents.of(1), Ejemplos.T0 + 1_000)
        listOf(a, p, b).forEach { repo.insertarMovimiento(it) }

        assertEquals(listOf(a, b, p), repo.observarTodosLosMovimientos().first())
    }

    @Test
    fun `un pago con la hora anterior a su alta no rompe el saldo`() = runBlocking<Unit> {
        // El reloj retrocedió entre el alta y el pago.
        repo.insertarMovimiento(alta("m-alta", Cents.of(10), Ejemplos.T0))
        repo.insertarMovimiento(pago("m-pago", Cents.of(4), Ejemplos.T0 - 60_000, justificante = 1))

        assertEquals(EstadoSaldo.Correcto(Cents.of(6)), estadoSaldo(repo.movimientos("cli-paco")))
    }

    @Test
    fun `los movimientos con la misma hora salen en el orden en que se guardaron`() = runBlocking<Unit> {
        val z = alta("z-primero", Cents.of(1), Ejemplos.T0)
        val a = alta("a-segundo", Cents.of(2), Ejemplos.T0)
        repo.insertarMovimiento(z)
        repo.insertarMovimiento(a)

        assertEquals(listOf("z-primero", "a-segundo"), repo.movimientos("cli-paco").map { it.id })
    }

    @Test
    fun `el justificante es correlativo, también dentro de una transacción que falla`() = runBlocking<Unit> {
        val tx = RoomTransaccion(db)
        assertEquals(1L, tx.ejecutar { repo.siguienteJustificante() })
        assertEquals(2L, tx.ejecutar { repo.siguienteJustificante() })

        val fallo = runCatching {
            tx.ejecutar {
                val n = repo.siguienteJustificante()
                repo.insertarMovimiento(alta("m-alta", Cents.of(5), Ejemplos.T0))
                repo.insertarMovimiento(pago("m-pago", Cents.of(5), Ejemplos.T0, justificante = n))
                error("Se ha caído la luz")
            }
        }

        assertTrue(fallo.isFailure)
        assertTrue(repo.movimientos("cli-paco").isEmpty())
        assertEquals(3L, tx.ejecutar { repo.siguienteJustificante() })
    }

    @Test
    fun `el justificante no repite un número que ya esté en el libro`() = runBlocking<Unit> {
        repo.insertarMovimiento(alta("m-alta", Cents.of(10), Ejemplos.T0))
        repo.insertarMovimiento(pago("m-pago", Cents.of(1), Ejemplos.T0, justificante = 7))

        assertEquals(8L, repo.siguienteJustificante())
    }

    @Test
    fun `la venta a cuenta guarda el id del cliente y el trabajo su texto`() = runBlocking<Unit> {
        val ventas = RoomSaleRepository(db)
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        val venta = Venta.deCuenta(
            cuenta, "venta-1", "T", 1, Ejemplos.T0, Ejemplos.ACTOR,
            Pago(MetodoPago.A_CUENTA, cuenta.total(), null, null), Ejemplos.ids(),
        ).copy(clienteId = "cli-paco")
        ventas.registrar(venta)
        assertEquals("cli-paco", ventas.venta("venta-1")!!.clienteId)
        assertEquals("cli-paco", db.sales().findById("venta-1")!!.clientId)

        val trabajos = RoomPrintJobRepository(db)
        val t = TrabajoImpresion.deCaja("pj-1", TipoTrabajo.TICKET, "venta-1", Ejemplos.T0, "emp-encargado", textoExtra = "Paco")
        trabajos.insertar(listOf(t))
        assertEquals(t, trabajos.trabajoPorId("pj-1"))
    }
}

/** El contador de justificantes vive en la base: sobrevive a cerrar y volver a abrir la app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class JustificanteTrasReiniciarTest {

    private val nombre = "justificantes-test.db"
    private val contexto: Context get() = ApplicationProvider.getApplicationContext()

    private fun abrir(): PosDatabase = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).build()

    @After
    fun borrar() {
        contexto.deleteDatabase(nombre)
    }

    @Test
    fun `el número sigue tras cerrar y abrir la base`() = runBlocking<Unit> {
        val primera = abrir()
        assertEquals(1L, RoomCuentasClienteRepository(primera).siguienteJustificante())
        assertEquals(2L, RoomCuentasClienteRepository(primera).siguienteJustificante())
        primera.close()

        val segunda = abrir()
        assertEquals(3L, RoomCuentasClienteRepository(segunda).siguienteJustificante())
        segunda.close()
    }
}
