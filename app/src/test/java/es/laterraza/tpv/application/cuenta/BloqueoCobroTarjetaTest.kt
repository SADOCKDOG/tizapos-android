package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.tarjeta.COBRO_TARJETA_EN_CURSO
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.pasarA
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** Con un cobro con tarjeta pendiente en la cuenta (spec §4.1), nada la cambia ni la cobra. */
class BloqueoCobroTarjetaTest {

    private val e = Escenario().also {
        runBlocking {
            it.abrirCaja()
            it.configurarCaja()
        }
    }

    /** Una caña enviada en la I1: 1,50 €. */
    private suspend fun mesaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return e.enviar(c.id, c.version)
    }

    private suspend fun pendiente(c: Cuenta, estado: EstadoIntento, id: String = "int-1"): IntentoCobroTarjeta {
        val i = IntentoCobroTarjeta(
            id = id, cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
            referenciaCliente = "ref-$id", referenciaProveedor = null, estado = estado, codigoTransaccion = null,
            motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = e.reloj.ts, actualizadoTs = e.reloj.ts,
            empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
        )
        e.intentos.insertar(i)
        return i
    }

    private suspend fun bloqueada(bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals(COBRO_TARJETA_EN_CURSO, x.message)
            return
        }
        fail("Se esperaba el bloqueo por el cobro con tarjeta")
    }

    @Test
    fun `con un intento en curso o desconocido no se edita, no se cobra y la cuenta no cambia`() = runTest {
        val cliente = e.nuevoCliente("Paco")
        var n = 0
        for (estado in listOf(EstadoIntento.IN_PROGRESS, EstadoIntento.UNKNOWN)) {
            val c = mesaEnviada()
            val i = pendiente(c, estado, "int-${++n}")
            val antes = e.cuenta(c.id)
            val ventas = e.ventas.ventas.size
            val trabajos = e.trabajos.flujo.value
            bloqueada { e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana") }
            bloqueada { e.precuenta(c.id, c.version) }
            bloqueada { e.cobrar(c.id, c.version, Cents.of(50)) }
            bloqueada { e.cobrarConTarjetaManual(c.id, c.version, null) }
            bloqueada { e.cobrarACuenta(c.id, c.version, cliente.id) }
            assertEquals(antes, e.cuenta(c.id))
            assertEquals(ventas, e.ventas.ventas.size)
            assertEquals(trabajos, e.trabajos.flujo.value)
            // Se libera y se cobra, para que la mesa quede libre en la siguiente vuelta.
            e.intentos.actualizar(i.pasarA(EstadoIntento.FAILED, e.reloj.ts))
            e.cobrar(c.id, c.version, Cents.of(50))
        }
    }

    @Test
    fun `con el intento resuelto se vuelve a editar y a cobrar en efectivo`() = runTest {
        val c = mesaEnviada()
        val i = pendiente(c, EstadoIntento.IN_PROGRESS)
        bloqueada { e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana") }
        e.intentos.actualizar(i.pasarA(EstadoIntento.DECLINED, e.reloj.ts))

        val otra = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val enviada = e.enviar(otra.id, otra.version)
        e.cobrar(enviada.id, enviada.version, Cents.of(50))
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }

    @Test
    fun `con el intento resuelto vuelve a funcionar la tarjeta manual`() = runTest {
        val c = mesaEnviada()
        val i = pendiente(c, EstadoIntento.UNKNOWN)
        bloqueada { e.cobrarConTarjetaManual(c.id, c.version, null) }
        e.intentos.actualizar(i.pasarA(EstadoIntento.FAILED, e.reloj.ts))
        e.cobrarConTarjetaManual(c.id, c.version, null)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }

    @Test
    fun `con el intento resuelto vuelve a funcionar el cobro a cuenta`() = runTest {
        val cliente = e.nuevoCliente("Paco")
        val c = mesaEnviada()
        val i = pendiente(c, EstadoIntento.IN_PROGRESS)
        bloqueada { e.cobrarACuenta(c.id, c.version, cliente.id) }
        e.intentos.actualizar(i.pasarA(EstadoIntento.CANCELLED, e.reloj.ts))
        e.cobrarACuenta(c.id, c.version, cliente.id)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }

    @Test
    fun `un intento de otra cuenta no bloquea esta`() = runTest {
        val c = mesaEnviada()
        e.intentos.insertar(
            IntentoCobroTarjeta(
                "int-otra", "otra-cuenta", 1, Cents.of(3), ProveedorTarjeta.FAKE, "ref-otra", null, EstadoIntento.IN_PROGRESS,
                null, null, null, null, e.reloj.ts, e.reloj.ts, Ejemplos.ACTOR.empleadoId, null,
            ),
        )
        e.cobrar(c.id, c.version, Cents.of(50))
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }
}
