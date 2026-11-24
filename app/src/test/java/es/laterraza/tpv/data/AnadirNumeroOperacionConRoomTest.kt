package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.cuenta.AnadirNumeroOperacion
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.numeroVigente
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «Añadir nº» con la base de verdad: completar el número de un pago de fiado con tarjeta manual lee el movimiento por
 * su id dentro de la transacción de Room, guarda la fila y su evento, y no se queda esperando.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AnadirNumeroOperacionConRoomTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `completa el número de un pago de fiado dentro de la transacción de Room`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val ids = FakeIds("t")
        val actor = Ejemplos.ACTOR
        val clientes = RoomCuentasClienteRepository(db)
        val numeros = RoomNumerosOperacionRepository(db)
        val auditoria = RoomAuditLog(db)
        val ajustes = RoomAjustesRepository(db)
        val autorizar = AutorizarEncargado(FakeAlmacenPin(), SesionEncargado(reloj, actor), auditoria, reloj, ids)
        val anadir = AnadirNumeroOperacion(
            RoomTransaccion(db), RoomSaleRepository(db), clientes, numeros, auditoria, reloj, ids, QuienOpera { actor },
            ExigirPermiso(autorizar, ajustes), RoomIntentosCobroRepository(db),
        )

        // Un pago de fiado con tarjeta manual que quedó «Sin recibo», y otro en efectivo.
        clientes.insertar(CuentaCliente("cli-lola", "Lola"), Ejemplos.T0, actor.empleadoId)
        val pago = MovimientoFiado(
            "mov-1", "cli-lola", TipoMovimientoFiado.PAGO, Cents.of(15), null, Ejemplos.T0, actor.empleadoId,
            formaPago = MetodoPago.TARJETA_MANUAL, justificante = 1,
        )
        clientes.insertarMovimiento(pago)
        clientes.insertarMovimiento(pago.copy(id = "mov-2", formaPago = MetodoPago.EFECTIVO, justificante = 2))
        numeros.insertar(ReferenciaOperacion("r-0", OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, null, Ejemplos.T0, actor.empleadoId))
        assertEquals(pago, clientes.movimiento(pago.id))

        reloj.ts += 60_000
        withTimeout(10_000) { anadir(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, "482913") }

        val filas = numeros.de(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id)
        assertEquals(2, filas.size)
        assertEquals("482913", numeroVigente(filas))
        assertEquals(reloj.ts, filas.last().ts)
        val ev = auditoria.eventosDe(TipoEntidad.CLIENTE, "cli-lola").single { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO }
        assertEquals(pago.id, ev.datos["movimientoId"])
        assertEquals("482913", ev.datos["numeroOperacion"])

        // La segunda vez y el pago en efectivo se rechazan, también sin quedarse esperando.
        withTimeout(10_000) {
            esperaError<ErrorCuenta.TransicionInvalida> { anadir(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, "111") }
            esperaError<ErrorCuenta.TransicionInvalida> { anadir(OrigenCobroTarjeta.FIADO_PAYMENT, "mov-2", "111") }
            esperaError<ErrorCuenta.NoEncontrado> { anadir(OrigenCobroTarjeta.FIADO_PAYMENT, "no-existe", "111") }
        }
        assertEquals(2, numeros.de(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id).size)
    }
}
