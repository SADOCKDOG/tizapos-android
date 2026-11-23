package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.numeroVigente
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverCobroTarjetaTest {

    private val fake = FakeCardPayment()

    private fun escenario(camarero: Boolean = false) =
        Escenario(quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)).also {
            it.almacenPin.pin = "1234"
            runBlocking { it.abrirCaja() }
        }

    /** Una caña enviada: 1,50 €. */
    private suspend fun Escenario.mesaEnviada(): Cuenta {
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return enviar(c.id, c.version)
    }

    /** Un intento al que el datáfono no dio respuesta. */
    private suspend fun Escenario.sinRespuesta(c: Cuenta, estado: EstadoIntento = EstadoIntento.UNKNOWN): IntentoCobroTarjeta {
        val i = IntentoCobroTarjeta(
            id = "int-1", cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
            referenciaCliente = "ref-1", referenciaProveedor = "prov-1", estado = estado, codigoTransaccion = null,
            motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = reloj.ts, actualizadoTs = reloj.ts,
            empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
        )
        intentos.insertar(i)
        return i
    }

    private fun Escenario.intento(id: String) = intentos.todos.single { it.id == id }

    @Test
    fun `si se cobró con número cierra la cuenta con una venta de tarjeta y deja intento, fila y evento`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.reloj.ts += 5_000

        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = " 48 29 13 ")

        val venta = e.ventas.ventas.values.single()
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(Cents.of(1, 50), venta.pago.importe)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(listOf(TipoTrabajo.TICKET), e.trabajos.flujo.value.filter { it.origenId == venta.id }.map { it.tipo })
        val actual = e.intento(i.id)
        assertEquals(EstadoIntento.APPROVED, actual.estado)
        assertEquals(ResolucionIntento.MANUAL, actual.resolucion)
        assertEquals(venta.id, actual.ventaId)
        assertEquals(Ejemplos.ACTOR.empleadoId, actual.resueltoPor)
        val fila = e.numerosOperacion.de(OrigenCobroTarjeta.SALE, venta.id).single()
        assertEquals("482913", fila.numero)
        assertEquals(e.reloj.ahora(), fila.ts)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO }
        assertEquals(TipoEntidad.CUENTA, ev.tipoEntidad)
        assertEquals(c.id, ev.entidadId)
        assertEquals("cobrado", ev.datos["resultado"])
        assertEquals(i.id, ev.datos["intentoId"])
        assertEquals("482913", ev.datos["numeroOperacion"])
        assertEquals(venta.ticket, ev.datos["ticket"])
        assertNull(ev.datos["autorizadoPor"])
        val cobro = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA }
        assertEquals("MANUAL", cobro.datos["resolucion"])
    }

    @Test
    fun `si se cobró sin recibo la fila queda con el número vacío`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)

        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = null)

        val venta = e.ventas.ventas.values.single()
        val filas = e.numerosOperacion.de(OrigenCobroTarjeta.SALE, venta.id)
        assertEquals(1, filas.size)
        assertNull(filas.single().numero)
        assertNull(numeroVigente(filas))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO }
        assertEquals("true", ev.datos["sinRecibo"])
    }

    @Test
    fun `un número no válido no resuelve nada`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)

        esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(i.id, true, "12a") }

        assertEquals(EstadoIntento.UNKNOWN, e.intento(i.id).estado)
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `si se cobró, sin caja de hoy no se resuelve`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.reloj.ts += 86_400_000L * 2

        esperaError<es.laterraza.tpv.domain.caja.ErrorCaja.CajaDeOtraJornada> { e.resolverCobroTarjeta(i.id, true, "1") }

        assertEquals(EstadoIntento.UNKNOWN, e.intento(i.id).estado)
    }

    @Test
    fun `no se cobró deja el intento fallado a mano y la cuenta abierta y libre`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)

        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)

        val actual = e.intento(i.id)
        assertEquals(EstadoIntento.FAILED, actual.estado)
        assertEquals(ResolucionIntento.MANUAL, actual.resolucion)
        assertEquals(Ejemplos.ACTOR.empleadoId, actual.resueltoPor)
        assertNull(actual.ventaId)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO }
        assertEquals("no cobrado", ev.datos["resultado"])
        // Libre: se puede seguir editando la cuenta.
        e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
    }

    @Test
    fun `también resuelve un intento todavía en curso`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c, EstadoIntento.IN_PROGRESS)

        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)

        assertEquals(EstadoIntento.FAILED, e.intento(i.id).estado)
    }

    @Test
    fun `un camarero sin PIN no resuelve, y con el PIN del encargado sí y queda quién autorizó`() = runTest {
        val e = escenario(camarero = true)
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)

        esperaError<ErrorCuenta.PinNecesario> { e.resolverCobroTarjeta(i.id, true, "1", null) }
        assertEquals(EstadoIntento.UNKNOWN, e.intento(i.id).estado)
        assertTrue(e.ventas.ventas.isEmpty())

        e.resolverCobroTarjeta(i.id, true, "1", "1234")

        val actual = e.intento(i.id)
        assertEquals(EstadoIntento.APPROVED, actual.estado)
        assertEquals(SesionEncargado.ENCARGADO_ID, actual.resueltoPor)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO }
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, ev.empleadoId)
    }

    @Test
    fun `un intento ya resuelto no se resuelve otra vez`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = "1")

        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(i.id, true, "2") }
        assertEquals("Ese cobro ya está resuelto", fallo.message)
        esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(i.id, false, null) }
        assertEquals(1, e.ventas.ventas.size)
        assertEquals(1, e.numerosOperacion.guardadas.size)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO })
    }

    @Test
    fun `un intento que no existe no se encuentra`() = runTest {
        val e = escenario()
        esperaError<ErrorCuenta.NoEncontrado> { e.resolverCobroTarjeta("no-existe", false, null) }
    }

    @Test
    fun `si se cobró pero la cuenta ya cambió, queda aprobado sin venta y sin fila`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        // La cuenta cambia a espaldas del intento (por ejemplo, un cambio que no pasó por el bloqueo).
        e.cuentas.actualizar(e.cuenta(c.id).copy(version = c.version + 1), c.version)

        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = "9")

        val actual = e.intento(i.id)
        assertEquals(EstadoIntento.APPROVED, actual.estado)
        assertNull(actual.ventaId)
        assertEquals(ResolucionIntento.MANUAL, actual.resolucion)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        assertTrue(e.auditoria.eventos.any { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA })
        assertEquals("true", e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_RESUELTO }.datos["sinVenta"])
    }

    // --- Review Focus 5: una sola venta ---

    private fun TestScope.cobros(e: Escenario) = e.cobrosTarjeta(fake, backgroundScope)

    @Test
    fun `resuelto a mano, un aprobado del datáfono después no vuelve a cobrar`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        val cobros = cobros(e)
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))

        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = "5")
        cobros.comprobar(i.id)

        assertEquals(1, e.ventas.ventas.size)
        assertTrue(fake.consultas.isEmpty())
        assertNull(e.intento(i.id).codigoTransaccion)
    }

    @Test
    fun `aprobado por el datáfono, resolver a mano después no vuelve a cobrar`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        val cobros = cobros(e)
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))

        cobros.comprobar(i.id)
        esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(i.id, true, "5") }

        assertEquals(1, e.ventas.ventas.size)
        assertEquals("TX9", e.intento(i.id).codigoTransaccion)
        assertEquals(ResolucionIntento.AUTO, e.intento(i.id).resolucion)
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
    }

    @Test
    fun `un intento resuelto a mano no lo toca comprobar ni recuperar`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        val cobros = cobros(e)
        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        val antes = e.intento(i.id)
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))

        cobros.comprobar(i.id)
        cobros.recuperar()

        assertEquals(antes, e.intento(i.id))
        assertTrue(fake.consultas.isEmpty())
        assertTrue(e.ventas.ventas.isEmpty())
    }
}
