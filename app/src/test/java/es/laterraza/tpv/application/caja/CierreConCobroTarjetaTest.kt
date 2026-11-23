package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El cierre de caja con cobros con tarjeta integrados sin resolver (spec §6). */
class CierreConCobroTarjetaTest {

    private val e = Escenario().also {
        it.almacenPin.pin = "1234"
        runBlocking { it.abrirCaja() }
    }

    private suspend fun mesaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return e.enviar(c.id, c.version)
    }

    private suspend fun intento(c: Cuenta, estado: EstadoIntento, id: String = "int-1", ts: Long = e.reloj.ts): IntentoCobroTarjeta {
        val i = IntentoCobroTarjeta(
            id = id, cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
            referenciaCliente = "ref-$id", referenciaProveedor = null, estado = estado, codigoTransaccion = null,
            motivoDenegacion = null,
            resolucion = if (estado == EstadoIntento.IN_PROGRESS || estado == EstadoIntento.UNKNOWN) null else ResolucionIntento.AUTO,
            ventaId = null, creadoTs = ts, actualizadoTs = ts, empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
        )
        e.intentos.insertar(i)
        return i
    }

    private suspend fun cerrar() = e.cerrarTurno("1234", Recuento.deTotal(Cents.ZERO), null, null)

    @Test
    fun `con un intento sin resolver el cierre falla con el nombre de la mesa y no cierra`() = runTest {
        val c = mesaEnviada()
        intento(c, EstadoIntento.UNKNOWN)

        val fallo = esperaError<ErrorCaja.CobroTarjetaSinResolver> { cerrar() }

        assertEquals("Hay un cobro con tarjeta sin resolver en la mesa I1", fallo.message)
        assertNotNull(e.turnos.abierto())
    }

    @Test
    fun `un intento todavía en curso también bloquea el cierre`() = runTest {
        intento(mesaEnviada(), EstadoIntento.IN_PROGRESS)
        esperaError<ErrorCaja.CobroTarjetaSinResolver> { cerrar() }
    }

    @Test
    fun `resuelto el intento, el cierre sigue adelante`() = runTest {
        val c = mesaEnviada()
        val i = intento(c, EstadoIntento.UNKNOWN)
        esperaError<ErrorCaja.CobroTarjetaSinResolver> { cerrar() }

        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        cerrar()

        assertNull(e.turnos.abierto())
    }

    @Test
    fun `los intentos denegados, cancelados o fallados no bloquean`() = runTest {
        val c = mesaEnviada()
        intento(c, EstadoIntento.DECLINED, "a")
        intento(c, EstadoIntento.CANCELLED, "b")
        intento(c, EstadoIntento.FAILED, "c")

        cerrar()

        assertNull(e.turnos.abierto())
    }

    @Test
    fun `los aprobados sin venta se enseñan pero no bloquean`() = runTest {
        val c = mesaEnviada()
        val i = intento(c, EstadoIntento.APPROVED)

        val p = e.pendientesTarjeta()

        assertTrue(p.sinResolver.isEmpty())
        assertEquals(listOf(i), p.sinVenta)
        cerrar()
        assertNull(e.turnos.abierto())
    }

    @Test
    fun `los pendientes enseñan el intento con el nombre de su mesa`() = runTest {
        val c = mesaEnviada()
        val i = intento(c, EstadoIntento.UNKNOWN)

        val p = e.pendientesTarjeta()

        assertEquals(listOf(i to "I1"), p.sinResolver)
        assertTrue(p.sinVenta.isEmpty())
    }

    @Test
    fun `sin venta solo cuenta lo aprobado desde que se abrió el turno`() = runTest {
        val c = mesaEnviada()
        val turno = e.turnos.abierto()!!
        intento(c, EstadoIntento.APPROVED, "viejo", ts = turno.abiertoTs - 1)
        val nuevo = intento(c, EstadoIntento.APPROVED, "nuevo", ts = turno.abiertoTs + 1)

        assertEquals(listOf(nuevo), e.pendientesTarjeta().sinVenta)
    }
}
