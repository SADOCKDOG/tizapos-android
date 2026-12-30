package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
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
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CobrosTarjetaTest {

    private val fake = FakeCardPayment()

    private fun escenario(camarero: Boolean = false, conCaja: Boolean = true) =
        Escenario(quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)).also {
            it.almacenPin.pin = "1234"
            if (conCaja) runBlocking { it.abrirCaja() }
        }

    /** Una caña enviada: 1,50 €. */
    private suspend fun Escenario.mesaEnviada(): Cuenta {
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return enviar(c.id, c.version)
    }

    private fun TestScope.cobros(e: Escenario, datafono: CardPaymentPort? = fake) = e.cobrosTarjeta(datafono, backgroundScope)

    private fun Escenario.intento(id: String): IntentoCobroTarjeta = intentos.todos.single { it.id == id }

    private fun esperando(despues: ChargeResult): CompletableDeferred<Unit> {
        val puerta = CompletableDeferred<Unit>()
        fake.programarCharge(RespuestaFake.Espera(puerta, RespuestaFake.Resultado(despues)))
        return puerta
    }

    /** Un intento que quedó a medias (la app se cerró durante el cobro). */
    private fun Escenario.intentoCortado(c: Cuenta, estado: EstadoIntento = EstadoIntento.IN_PROGRESS) = IntentoCobroTarjeta(
        id = "int-cortado", cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
        referenciaCliente = "ref-cortado", referenciaProveedor = "prov-cortado", estado = estado, codigoTransaccion = null,
        motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = reloj.ts, actualizadoTs = reloj.ts,
        empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
    )

    @Test
    fun `aprobado cierra la cuenta con una venta de tarjeta, su ticket sin cajón, el intento y el evento`() = runTest {
        val e = escenario().also { it.configurarCaja(conCajon = true) }
        val c = e.mesaEnviada()
        fake.cobrarAprobado(ref = "prov-1", codigo = "TX123")
        val cobros = cobros(e)

        val id = cobros.empezar(c.id, c.version)
        runCurrent()

        val venta = e.ventas.ventas.values.single()
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(Cents.of(1, 50), venta.pago.importe)
        assertNull(venta.pago.entregado)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(venta.id, e.cuenta(c.id).ventaId)
        assertEquals(e.turnos.abierto()?.id, venta.turnoId)
        assertEquals(listOf(TipoTrabajo.TICKET), e.trabajos.flujo.value.filter { it.origenId == venta.id }.map { it.tipo })
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.CAJON })
        val intento = e.intento(id)
        assertEquals(EstadoIntento.APPROVED, intento.estado)
        assertEquals(ResolucionIntento.AUTO, intento.resolucion)
        assertEquals(venta.id, intento.ventaId)
        assertEquals("TX123", intento.codigoTransaccion)
        assertEquals("prov-1", intento.referenciaProveedor)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA }
        assertEquals(TipoEntidad.VENTA, ev.tipoEntidad)
        assertEquals(venta.id, ev.entidadId)
        assertEquals("T-000001", ev.datos["ticket"])
        assertEquals("150", ev.datos["importe"])
        assertEquals("TX123", ev.datos["codigoTransaccion"])
        assertEquals(intento, cobros.observar(c.id).first())
    }

    private fun concepto(): String = fake.cobros.last().request.descripcion

    private suspend fun TestScope.conceptoCon(nombreComercial: String?): String {
        val e = escenario()
        e.emisores.insertar(Ejemplos.EMISOR.copy(nombreComercial = nombreComercial))
        val c = e.mesaEnviada()
        fake.cobrarAprobado()
        cobros(e).empezar(c.id, c.version)
        runCurrent()
        return concepto()
    }

    @Test
    fun `el cliente lee en el datáfono el nombre del bar`() = runTest {
        assertEquals("Bar Ejemplo", conceptoCon(" Bar Ejemplo "))
    }

    @Test
    fun `con el nombre comercial en blanco el concepto es la marca`() = runTest {
        assertEquals("TizaPOS", conceptoCon("  "))
    }

    @Test
    fun `sin nombre comercial el concepto es la marca`() = runTest {
        assertEquals("TizaPOS", conceptoCon(null))
    }

    @Test
    fun `sin datos del bar se cobra igual, con la marca de concepto`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.cobrarAprobado()

        val id = cobros(e).empezar(c.id, c.version)
        runCurrent()

        assertEquals("TizaPOS", concepto())
        assertEquals(EstadoIntento.APPROVED, e.intento(id).estado)
    }

    @Test
    fun `si no se pueden leer los datos del bar, llega un solo cobro al datáfono con la marca`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.cobrarAprobado()
        e.emisores.falloAlLeer = IllegalStateException("base ocupada")

        val id = cobros(e).empezar(c.id, c.version)
        runCurrent()

        assertEquals("TizaPOS", fake.cobros.single().request.descripcion)
        assertEquals(EstadoIntento.APPROVED, e.intento(id).estado)
    }

    @Test
    fun `el intento está guardado en curso antes de llamar al datáfono`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.cobrarAprobado()
        val vistos = mutableListOf<List<IntentoCobroTarjeta>>()
        val pedidos = mutableListOf<ChargeRequest>()
        val espia = object : CardPaymentPort by fake {
            override suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult {
                vistos += e.intentos.todos
                pedidos += request
                return fake.charge(request, alReferencia)
            }
        }
        val id = cobros(e, espia).empezar(c.id, c.version)
        runCurrent()

        val visto = vistos.single().single()
        assertEquals(id, visto.id)
        assertEquals(EstadoIntento.IN_PROGRESS, visto.estado)
        assertEquals(c.id, visto.cuentaId)
        assertEquals(c.version, visto.versionCuenta)
        assertEquals(Cents.of(1, 50), visto.importe)
        assertEquals(ProveedorTarjeta.FAKE, visto.proveedor)
        assertEquals(Ejemplos.ACTOR.empleadoId, visto.empleadoId)
        assertEquals(visto.referenciaCliente, pedidos.single().referenciaCliente)
        assertEquals(Cents.of(1, 50), pedidos.single().importe)
    }

    @Test
    fun `denegado deja la cuenta abierta, sin venta y con el motivo`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Declined(ProviderRef("p"), "Fondos insuficientes")))
        val id = cobros(e).empezar(c.id, c.version)
        runCurrent()

        val i = e.intento(id)
        assertEquals(EstadoIntento.DECLINED, i.estado)
        assertEquals("Fondos insuficientes", i.motivoDenegacion)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.COBRO_TARJETA })
        // La cuenta queda libre: se puede cobrar de otra forma.
        e.cobrarConTarjetaManual(c.id, c.version, null)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
    }

    @Test
    fun `cancelado, desconocido y un error de red dejan la cuenta abierta`() = runTest {
        val casos = listOf(
            RespuestaFake.Resultado(ChargeResult.Cancelled(null)) to EstadoIntento.CANCELLED,
            RespuestaFake.Resultado(ChargeResult.Unknown(null)) to EstadoIntento.UNKNOWN,
            RespuestaFake.Error() to EstadoIntento.UNKNOWN,
        )
        for ((respuesta, esperado) in casos) {
            val e = escenario()
            val c = e.mesaEnviada()
            fake.programarCharge(respuesta)
            val id = cobros(e).empezar(c.id, c.version)
            runCurrent()
            assertEquals(esperado, e.intento(id).estado)
            assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
            assertTrue(e.ventas.ventas.isEmpty())
        }
    }

    @Test
    fun `no se empieza un segundo cobro sobre la misma cuenta`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        esperando(ChargeResult.Approved(ProviderRef("p"), "TX"))
        val cobros = cobros(e)
        cobros.empezar(c.id, c.version)
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { cobros.empezar(c.id, c.version) }
        assertEquals(COBRO_TARJETA_EN_CURSO, fallo.message)
        runCurrent()
        assertEquals(1, e.intentos.todos.size)
        assertEquals(1, fake.cobros.size)
    }

    @Test
    fun `cancelar solo cancela si el datáfono lo confirma`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val puerta = esperando(ChargeResult.Cancelled(ProviderRef("prov-fake")))
        val cobros = cobros(e)
        val id = cobros.empezar(c.id, c.version)
        runCurrent()

        fake.cancelarDevuelve = false
        assertFalse(cobros.cancelar(id))
        runCurrent()
        assertEquals(EstadoIntento.IN_PROGRESS, e.intento(id).estado)

        fake.cancelarDevuelve = true
        assertTrue(cobros.cancelar(id))
        assertEquals(ProviderRef("prov-fake"), fake.cancelaciones.last().ref)
        // Hasta que el cobro no contesta, sigue en curso.
        assertEquals(EstadoIntento.IN_PROGRESS, e.intento(id).estado)
        puerta.complete(Unit)
        runCurrent()
        assertEquals(EstadoIntento.CANCELLED, e.intento(id).estado)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
    }

    @Test
    fun `comprobar un desconocido aprobado cierra la cuenta como el aprobado`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Unknown(ProviderRef("p-1"))))
        val cobros = cobros(e)
        val id = cobros.empezar(c.id, c.version)
        runCurrent()
        assertEquals(EstadoIntento.UNKNOWN, e.intento(id).estado)

        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Unknown(ProviderRef("p-1"))))
        cobros.comprobar(id)
        assertEquals(EstadoIntento.UNKNOWN, e.intento(id).estado)
        assertTrue(e.ventas.ventas.isEmpty())

        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("p-1"), "TX9")))
        cobros.comprobar(id)
        val consulta = fake.consultas.last()
        assertEquals(e.intento(id).referenciaCliente, consulta.referenciaCliente)
        assertEquals(ProviderRef("p-1"), consulta.ref)
        val venta = e.ventas.ventas.values.single()
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        val i = e.intento(id)
        assertEquals(EstadoIntento.APPROVED, i.estado)
        assertEquals(ResolucionIntento.AUTO, i.resolucion)
        assertEquals(venta.id, i.ventaId)
        assertEquals("TX9", i.codigoTransaccion)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.COBRO_TARJETA })
    }

    @Test
    fun `comprobar sin datáfono o con error de red no cambia nada`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        e.intentos.insertar(e.intentoCortado(c, EstadoIntento.UNKNOWN))
        cobros(e, datafono = null).comprobar("int-cortado")
        assertEquals(EstadoIntento.UNKNOWN, e.intento("int-cortado").estado)
        fake.programarQuery(RespuestaFake.Error())
        cobros(e).comprobar("int-cortado")
        assertEquals(EstadoIntento.UNKNOWN, e.intento("int-cortado").estado)
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `recuperar un cobro cortado que el datáfono aprobó cierra la cuenta`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        e.intentos.insertar(e.intentoCortado(c))
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-cortado"), "TX7")))

        cobros(e).recuperar()

        assertEquals("ref-cortado", fake.consultas.single().referenciaCliente)
        val venta = e.ventas.ventas.values.single()
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        val i = e.intento("int-cortado")
        assertEquals(EstadoIntento.APPROVED, i.estado)
        assertEquals(venta.id, i.ventaId)
        assertEquals("TX7", i.codigoTransaccion)
        assertTrue(fake.cobros.isEmpty())
    }

    @Test
    fun `recuperar con error de red deja el cobro cortado como desconocido`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        e.intentos.insertar(e.intentoCortado(c))
        fake.programarQuery(RespuestaFake.Error())

        cobros(e).recuperar()

        assertEquals(EstadoIntento.UNKNOWN, e.intento("int-cortado").estado)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `recuperar sin datáfono pasa los cortados a desconocido`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        e.intentos.insertar(e.intentoCortado(c))
        cobros(e, datafono = null).recuperar()
        assertEquals(EstadoIntento.UNKNOWN, e.intento("int-cortado").estado)
    }

    @Test
    fun `aprobado con la cuenta en otra versión queda aprobado sin venta y avisado`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val puerta = esperando(ChargeResult.Approved(ProviderRef("p"), "TX5"))
        val id = cobros(e).empezar(c.id, c.version)
        runCurrent()
        // Una reparación de datos cambia la cuenta mientras se cobra.
        val cambiada = e.cuenta(c.id).copy(version = c.version + 1)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to cambiada)
        puerta.complete(Unit)
        runCurrent()

        val i = e.intento(id)
        assertEquals(EstadoIntento.APPROVED, i.estado)
        assertEquals(ResolucionIntento.AUTO, i.resolucion)
        assertNull(i.ventaId)
        assertEquals("TX5", i.codigoTransaccion)
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(cambiada, e.cuenta(c.id))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA }
        assertEquals(TipoEntidad.CUENTA, ev.tipoEntidad)
        assertEquals(c.id, ev.entidadId)
        assertEquals(id, ev.datos["intentoId"])
        assertEquals("150", ev.datos["importe"])
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.COBRO_TARJETA })
    }

    @Test
    fun `sin datáfono no está disponible y no se empieza`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val cobros = cobros(e, datafono = null)
        assertFalse(cobros.observarDisponible().first())
        assertTrue(cobros(e).observarDisponible().first())
        esperaError<ErrorCuenta.TransicionInvalida> { cobros.empezar(c.id, c.version) }
        assertTrue(e.intentos.todos.isEmpty())
    }

    @Test
    fun `aprobado por otro importe no cierra la cuenta, queda por comprobar`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        fake.programarCharge(RespuestaFake.Error())
        val cobros = cobros(e)
        val id = cobros.empezar(c.id, c.version)
        runCurrent()
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-fake"), "TX1", Cents(149))))
        cobros.comprobar(id)
        assertEquals(EstadoIntento.UNKNOWN, e.intento(id).estado)
        assertTrue(e.ventas.ventas.isEmpty())
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-fake"), "TX1", Cents(150))))
        cobros.comprobar(id)
        assertEquals(EstadoIntento.APPROVED, e.intento(id).estado)
        assertEquals(1, e.ventas.ventas.size)
    }

    @Test
    fun `un cobro que empezó otro proveedor no se pregunta al de ahora`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        e.intentos.insertar(e.intentoCortado(c, EstadoIntento.UNKNOWN).copy(proveedor = ProveedorTarjeta.COMERCIA))
        cobros(e).comprobar("int-cortado")
        assertTrue(fake.consultas.isEmpty())
        assertEquals(EstadoIntento.UNKNOWN, e.intento("int-cortado").estado)
    }

    @Test
    fun `si el datáfono cambia justo al empezar no se cobra ni queda intento`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val cola = ArrayDeque<CardPaymentPort>(listOf(fake, FakeCardPayment()))
        val cobros = CobrosTarjeta(
            e.tx, e.cuentas, e.intentos, e.cerrarConTarjeta, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, e.auditoria,
            { cola.removeFirst() }, e.emisores, e.actor, e.esperasDatafono, backgroundScope,
        )
        esperaError<ErrorCuenta.TransicionInvalida> { cobros.empezar(c.id, c.version) }
        runCurrent()
        assertTrue(e.intentos.todos.isEmpty() && fake.cobros.isEmpty())
    }

    @Test
    fun `sin caja abierta no se guarda ningún intento`() = runTest {
        val e = escenario(conCaja = false)
        val c = e.mesaEnviada()
        esperaError<ErrorCaja.CajaCerrada> { cobros(e).empezar(c.id, c.version) }
        assertTrue(e.intentos.todos.isEmpty())
        assertTrue(fake.cobros.isEmpty())
    }

    @Test
    fun `el camarero sin permiso de cobrar necesita el PIN del encargado`() = runTest {
        val e = escenario(camarero = true)
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        val c = e.mesaEnviada()
        esperaError<ErrorCuenta.PinNecesario> { cobros(e).empezar(c.id, c.version) }
        assertTrue(e.intentos.todos.isEmpty())

        fake.cobrarAprobado()
        val id = cobros(e).empezar(c.id, c.version, pin = "1234")
        runCurrent()
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, e.intento(id).empleadoId)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_AUTORIZADO }
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])
        assertEquals(id, ev.datos["intentoId"])
    }

    @Test
    fun `una versión antigua o lo pendiente de enviar no empiezan el cobro`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        esperaError<ErrorCuenta.CuentaModificada> { cobros(e).empezar(c.id, c.version + 1) }
        val conPendiente = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.LineasSinEnviar> { cobros(e).empezar(conPendiente.id, conPendiente.version) }
        assertTrue(e.intentos.todos.isEmpty())
        assertTrue(fake.cobros.isEmpty())
    }
}
