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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `si se cobró con la caja abierta de otro día, la venta va a esa caja (para poder cerrarla)`() = runTest {
        val e = escenario()
        val turno = e.turnos.abierto()!!
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.reloj.ts += 86_400_000L * 2

        e.resolverCobroTarjeta(i.id, true, "1")

        val venta = e.ventas.ventas.values.single()
        assertEquals(turno.id, venta.turnoId)
        assertEquals(EstadoIntento.APPROVED, e.intento(i.id).estado)
        assertEquals(venta.id, e.intento(i.id).ventaId)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }

    @Test
    fun `si se cobró sin ninguna caja abierta, queda aprobado sin venta como el aprobado del datáfono`() = runTest {
        val e = Escenario(quien = QuienCambiable(Ejemplos.ACTOR))
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)

        e.resolverCobroTarjeta(i.id, true, "1")

        val actual = e.intento(i.id)
        assertEquals(EstadoIntento.APPROVED, actual.estado)
        assertNull(actual.ventaId)
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals("no hay caja abierta", e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA }.datos["motivo"])
    }

    @Test
    fun `no se resuelve a mano un cobro que el datáfono aún espera`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val puerta = CompletableDeferred<Unit>()
        fake.programarCharge(RespuestaFake.Espera(puerta, RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX7"))))
        val cobros = cobros(e)
        val id = cobros.empezar(c.id, c.version)
        testScheduler.runCurrent()
        assertTrue(cobros.enCurso(id))

        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(id, cobrado = false, numeroOperacion = null) }
        assertEquals("El datáfono aún está esperando este cobro", fallo.message)
        esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(id, cobrado = true, numeroOperacion = "1") }
        assertEquals(EstadoIntento.IN_PROGRESS, e.intento(id).estado)

        // El cliente pasa la tarjeta: una sola venta, la del datáfono.
        puerta.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(cobros.enCurso(id))
        assertEquals(1, e.ventas.ventas.size)
        assertEquals(ResolucionIntento.AUTO, e.intento(id).resolucion)
    }

    @Test
    fun `«No se cobró» y después un aprobado tardío del datáfono, sin venta, con el evento para devolverlo`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        val cobros = cobros(e)
        val puerta = CompletableDeferred<Unit>()
        // La consulta sale antes de resolver a mano y su respuesta llega después.
        fake.programarQuery(RespuestaFake.Espera(puerta, RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX-TARDE"))))
        backgroundScope.launch { cobros.comprobar(i.id) }
        testScheduler.runCurrent()

        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        val resuelto = e.intento(i.id)
        puerta.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(resuelto, e.intento(i.id))
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA }
        assertEquals(TipoEntidad.CUENTA, ev.tipoEntidad)
        assertEquals(c.id, ev.entidadId)
        assertEquals(i.id, ev.datos["intentoId"])
        assertEquals("150", ev.datos["importe"])
        assertEquals("TX-TARDE", ev.datos["codigoTransaccion"])
        assertEquals("resuelto a mano como no cobrado", ev.datos["motivo"])
        // También sale en el cierre, entre los cobrados sin venta.
        assertEquals(listOf(i.id), e.pendientesTarjeta().sinVenta.map { it.id })
    }

    @Test
    fun `con Comercia no se dice «No se cobró» mientras el cliente puede estar aún con la tarjeta`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.intentos.actualizar(i.copy(proveedor = ProveedorTarjeta.COMERCIA))
        e.reloj.ts += 179_000
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null) }
        assertEquals(COBRO_AUN_POSIBLE, fallo.message)
        assertEquals(EstadoIntento.UNKNOWN, e.intento(i.id).estado)
        e.reloj.ts += 1_000
        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        assertEquals(EstadoIntento.FAILED, e.intento(i.id).estado)
    }

    @Test
    fun `al arrancar se pregunta por un «No se cobró» y si el banco aprobó queda el aviso una sola vez`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        val resuelto = e.intento(i.id)
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX-TARDE")))
        cobros(e).recuperar()
        cobros(e).recuperar()
        assertEquals(1, fake.consultas.size)
        assertEquals(resuelto, e.intento(i.id))
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals("TX-TARDE", e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA }.datos["codigoTransaccion"])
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
    fun `resuelve un intento en curso que ya no espera al datáfono (colgado)`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c, EstadoIntento.IN_PROGRESS)
        assertFalse(cobros(e).enCurso(i.id))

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
    fun `un intento resuelto a mano no lo toca comprobar`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val i = e.sinRespuesta(c)
        val cobros = cobros(e)
        e.resolverCobroTarjeta(i.id, cobrado = false, numeroOperacion = null)
        val antes = e.intento(i.id)
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))

        cobros.comprobar(i.id)

        assertEquals(antes, e.intento(i.id))
        assertTrue(fake.consultas.isEmpty())
        assertTrue(e.ventas.ventas.isEmpty())
    }
}
