package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuentaLocal
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tabla de permisos (spec §5) aplicada a cada caso de uso, en la tablet y en las órdenes del móvil. */
class PermisosEnCasosTest {

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also {
        it.almacenPin.pin = PIN
        runBlocking { it.abrirCaja() }
    }
    private val encargado = Ejemplos.ACTOR
    private val camarero = Ejemplos.CAMARERO_TABLET

    private fun comoCamarero() {
        quien.actor = camarero
    }

    private suspend fun mesaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return e.enviar(c.id, c.version)
    }

    private fun eventos(tipo: String) = e.auditoria.eventos.filter { it.tipo == tipo }

    // Cobrar

    @Test
    fun `un camarero cobra sin PIN con el interruptor encendido`() = runTest {
        comoCamarero()
        val c = mesaEnviada()
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        assertEquals(camarero.empleadoId, venta.empleadoId)
        assertTrue(eventos(TipoEvento.COBRO_AUTORIZADO).isEmpty())
    }

    @Test
    fun `con el interruptor apagado el camarero cobra con el PIN y queda quién autorizó`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        comoCamarero()
        val c = mesaEnviada()
        esperaError<ErrorCuenta.PinNecesario> { e.cobrar(c.id, c.version, Cents.of(5)) }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        esperaError<ErrorCuenta.PinIncorrecto> { e.cobrar(c.id, c.version, Cents.of(5), pin = "9999") }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertTrue(e.ventas.ventas.isEmpty())

        val venta = e.cobrar(c.id, c.version, Cents.of(5), pin = PIN).venta
        assertEquals(camarero.empleadoId, venta.empleadoId)
        val ev = eventos(TipoEvento.COBRO_AUTORIZADO).single()
        assertEquals(camarero.empleadoId, ev.empleadoId)
        assertEquals(TipoEntidad.VENTA, ev.tipoEntidad)
        assertEquals(venta.id, ev.entidadId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        assertEquals(venta.ticket, ev.datos["ticket"])
        assertTrue(ev.datos.values.none { it == PIN })
    }

    @Test
    fun `el encargado cobra sin PIN aunque el interruptor esté apagado`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        val c = mesaEnviada()
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        assertEquals(encargado.empleadoId, venta.empleadoId)
        assertTrue(eventos(TipoEvento.COBRO_AUTORIZADO).isEmpty())
    }

    @Test
    fun `sin caja abierta no se gasta un intento de PIN al cobrar`() = runTest {
        val sinCaja = Escenario(quien = QuienCambiable(camarero)).also { it.almacenPin.pin = PIN }
        sinCaja.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        var c = sinCaja.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = sinCaja.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = sinCaja.enviar(c.id, c.version)
        esperaError<ErrorCaja.CajaCerrada> { sinCaja.cobrar(c.id, c.version, Cents.of(5), pin = "9999") }
        assertTrue(sinCaja.auditoria.eventos.none { it.tipo == TipoEvento.PIN_FALLIDO })
    }

    // Cajón

    @Test
    fun `el camarero abre el cajón con un motivo de la lista y sin PIN`() = runTest {
        e.configurarCaja()
        comoCamarero()
        val id = e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, null)
        val ev = eventos(TipoEvento.CAJON_ABIERTO).single()
        assertEquals(id, ev.id)
        assertEquals(camarero.empleadoId, ev.empleadoId)
        assertEquals("Dar cambio", ev.motivo)
        assertEquals(MotivoCajon.DAR_CAMBIO.name, ev.datos["motivoCajon"])
        assertEquals(camarero.empleadoId, ev.datos["autorizadoPor"])
        assertEquals(TipoTrabajo.CAJON, e.trabajos.flujo.value.single().tipo)
    }

    @Test
    fun `con Otro el cajón pide nota y la guarda`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCaja.NotaNecesaria> { e.abrirCajon(MotivoCajon.OTRO, null, null) }
        esperaError<ErrorCaja.NotaNecesaria> { e.abrirCajon(MotivoCajon.OTRO, "   ", null) }
        assertTrue(e.trabajos.flujo.value.isEmpty())
        e.abrirCajon(MotivoCajon.OTRO, " Cambiar el rollo ", null)
        val ev = eventos(TipoEvento.CAJON_ABIERTO).single()
        assertEquals("Otro", ev.motivo)
        assertEquals("Cambiar el rollo", ev.datos["nota"])
    }

    @Test
    fun `un motivo que no pide nota no la guarda vacía`() = runTest {
        e.configurarCaja()
        e.abrirCajon(MotivoCajon.ERROR_COBRO, "  ", null)
        val ev = eventos(TipoEvento.CAJON_ABIERTO).single()
        assertEquals("Error en un cobro", ev.motivo)
        assertNull(ev.datos["nota"])
    }

    @Test
    fun `con el interruptor del cajón apagado el camarero necesita el PIN`() = runTest {
        e.configurarCaja()
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
        comoCamarero()
        esperaError<ErrorCuenta.PinNecesario> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, null) }
        assertTrue(e.trabajos.flujo.value.isEmpty())
        e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, PIN)
        val ev = eventos(TipoEvento.CAJON_ABIERTO).single()
        assertEquals(camarero.empleadoId, ev.empleadoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
    }

    @Test
    fun `el encargado abre el cajón sin PIN`() = runTest {
        e.configurarCaja()
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
        e.abrirCajon(MotivoCajon.ERROR_COBRO, null, null)
        assertEquals(SesionEncargado.ENCARGADO_ID, eventos(TipoEvento.CAJON_ABIERTO).single().datos["autorizadoPor"])
    }

    // Movimientos

    @Test
    fun `una salida del camarero pide el PIN del encargado`() = runTest {
        comoCamarero()
        esperaError<ErrorCuenta.PinNecesario> { e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(10), null, null) }
        esperaError<ErrorCuenta.PinIncorrecto> { e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(10), null, "9999") }
        assertTrue(eventos(TipoEvento.MOVIMIENTO_CAJA).isEmpty())
        val m = e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(10), null, PIN)
        assertEquals(camarero.empleadoId, m.porId)
        val ev = eventos(TipoEvento.MOVIMIENTO_CAJA).single()
        assertEquals(camarero.empleadoId, ev.empleadoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
    }

    @Test
    fun `una entrada del camarero no pide PIN`() = runTest {
        comoCamarero()
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(10), null, null)
        assertNull(eventos(TipoEvento.MOVIMIENTO_CAJA).single().datos["autorizadoPor"])
    }

    @Test
    fun `el encargado identificado saca dinero sin PIN`() = runTest {
        e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(10), null, null)
        val ev = eventos(TipoEvento.MOVIMIENTO_CAJA).single()
        assertEquals(encargado.empleadoId, ev.empleadoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
    }

    // Informe X, cierre y reimprimir un Z

    @Test
    fun `el encargado saca el X, cierra y reimprime el Z sin PIN`() = runTest {
        e.configurarCaja()
        e.pedirInformeX(null)
        assertEquals(SesionEncargado.ENCARGADO_ID, eventos(TipoEvento.INFORME_X).single().datos["autorizadoPor"])
        val turno = e.cerrarTurno(null, Recuento.deTotal(Cents.ZERO), null, null)
        assertEquals(SesionEncargado.ENCARGADO_ID, eventos(TipoEvento.CAJA_CERRADA).single().datos["autorizadoPor"])
        e.trabajos.flujo.value.forEach { e.trabajos.actualizar(it.copy(estado = EstadoTrabajo.IMPRESO)) }
        e.reimprimirCierre(turno.id)
        assertEquals(1, eventos(TipoEvento.CIERRE_REIMPRESO).size)
    }

    @Test
    fun `el camarero no saca el X, no cierra ni reimprime un Z, ni con el PIN`() = runTest {
        e.configurarCaja()
        val abierto = e.turnos.abierto()!!
        comoCamarero()
        esperaError<ErrorCuenta.SinPermiso> { e.pedirInformeX(null) }
        esperaError<ErrorCuenta.SinPermiso> { e.pedirInformeX(PIN) }
        esperaError<ErrorCuenta.SinPermiso> { e.cerrarTurno(null, Recuento.deTotal(Cents.ZERO), null, null) }
        esperaError<ErrorCuenta.SinPermiso> { e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null) }
        assertNull(e.turnos.turno(abierto.id)!!.cerrado)
        // Lo cierra el encargado; el camarero no lo reimprime.
        quien.actor = encargado
        e.cerrarTurno(null, Recuento.deTotal(Cents.ZERO), null, null)
        val trabajos = e.trabajos.flujo.value.size
        comoCamarero()
        esperaError<ErrorCuenta.SinPermiso> { e.reimprimirCierre(abierto.id) }
        assertEquals(trabajos, e.trabajos.flujo.value.size)
        assertTrue(eventos(TipoEvento.INFORME_X).isEmpty())
        assertTrue(eventos(TipoEvento.CIERRE_REIMPRESO).isEmpty())
        assertTrue(eventos(TipoEvento.PIN_FALLIDO).isEmpty())
    }

    // Reimprimir un ticket

    @Test
    fun `el camarero reimprime un ticket`() = runTest {
        e.configurarCaja()
        val c = mesaEnviada()
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        e.trabajos.flujo.value.forEach { e.trabajos.actualizar(it.copy(estado = EstadoTrabajo.IMPRESO)) }
        comoCamarero()
        assertTrue(e.reimprimir(venta.id))
        assertEquals(camarero.empleadoId, eventos(TipoEvento.TICKET_REIMPRESO).single().empleadoId)
    }

    // Anular, invitar y anular la cuenta en la tablet

    @Test
    fun `el encargado identificado anula, invita y anula la cuenta sin PIN`() = runTest {
        var c = mesaEnviada()
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        c = e.enviar(c.id, c.version)
        val (una, otra) = c.lineas
        c = e.anularLinea(c.id, c.version, una.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        c = e.invitar(c.id, c.version, otra.id, "Cliente habitual", pin = null)
        e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        listOf(TipoEvento.LINEA_ANULADA, TipoEvento.INVITACION, TipoEvento.CUENTA_ANULADA).forEach { t ->
            val ev = eventos(t).single()
            assertEquals(t, encargado.empleadoId, ev.empleadoId)
            assertEquals(t, SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        }
        assertTrue(eventos(TipoEvento.PIN_FALLIDO).isEmpty())
    }

    @Test
    fun `el camarero anula, invita y anula la cuenta con el PIN del encargado`() = runTest {
        comoCamarero()
        var c = mesaEnviada()
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        c = e.enviar(c.id, c.version)
        val (una, otra) = c.lineas
        esperaError<ErrorCuenta.PinNecesario> { e.anularLinea(c.id, c.version, una.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null) }
        esperaError<ErrorCuenta.PinNecesario> { e.invitar(c.id, c.version, otra.id, "Cliente habitual", pin = null) }
        esperaError<ErrorCuenta.PinNecesario> { e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null) }
        assertTrue(e.cuenta(c.id).lineas.none { it.estado == EstadoLinea.ANULADA || it.motivoInvitacion != null })

        c = e.anularLinea(c.id, c.version, una.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = PIN)
        c = e.invitar(c.id, c.version, otra.id, "Cliente habitual", pin = PIN)
        e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = PIN)
        listOf(TipoEvento.LINEA_ANULADA, TipoEvento.INVITACION, TipoEvento.CUENTA_ANULADA).forEach { t ->
            val ev = eventos(t).single()
            assertEquals(t, camarero.empleadoId, ev.empleadoId)
            assertEquals(t, SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        }
    }

    @Test
    fun `el PIN malo de un camarero en la tablet queda a su nombre`() = runTest {
        comoCamarero()
        val c = mesaEnviada()
        esperaError<ErrorCuenta.PinIncorrecto> {
            e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = "9999")
        }
        assertEquals(camarero.empleadoId, eventos(TipoEvento.PIN_FALLIDO).single().empleadoId)
    }

    @Test
    fun `una línea sin enviar la quita el camarero sin PIN y sin autorización`() = runTest {
        comoCamarero()
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        assertNull(eventos(TipoEvento.LINEA_ANULADA).single().datos["autorizadoPor"])
    }

    // Órdenes del móvil: el mismo resultado que hoy, aunque en la tablet esté otro.

    @Test
    fun `desde el móvil un camarero sigue necesitando el PIN, esté quien esté en la tablet`() = runTest {
        val paco = Actor("emp-paco", "dev-1")
        val c = mesaEnviada()
        val linea = c.lineas.single()
        // En la tablet está el encargado: no autoriza las órdenes del móvil.
        esperaError<ErrorCuenta.PinNecesario> {
            e.anularLinea(c.id, c.version, linea.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null, por = paco)
        }
        esperaError<ErrorCuenta.PinNecesario> { e.invitar(c.id, c.version, linea.id, "Cliente habitual", pin = null, por = paco) }
        esperaError<ErrorCuenta.PinNecesario> {
            e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null, por = paco)
        }
        val v = e.invitar(c.id, c.version, linea.id, "Cliente habitual", pin = PIN, por = paco)
        val ev = eventos(TipoEvento.INVITACION).single()
        assertEquals("emp-paco", ev.empleadoId)
        assertEquals("dev-1", ev.dispositivoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        // El encargado en su móvil autoriza él mismo, como hoy.
        e.anularCuenta(c.id, v.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null,
            por = Actor(SesionEncargado.ENCARGADO_ID, "dev-2"), encargado = SesionEncargado.ENCARGADO_ID)
        assertEquals(SesionEncargado.ENCARGADO_ID, eventos(TipoEvento.CUENTA_ANULADA).single().datos["autorizadoPor"])
    }

    // La pantalla de la cuenta en la tablet

    /** La cuenta de la tablet tal como la monta la app: firma y decide quien está identificado. */
    private fun puertoTablet() = PuertoCuentaLocal(
        e.catalogo, e.cuentas,
        CasosCuenta(e.anadir, e.anotar, e.enviar, e.marchar, e.servir, e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad),
        GestionCuenta(e.calendario, e.agotados, e.ofertas, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
        MutableStateFlow(e.reloj.ts),
        quien = e.sesionTablet,
        operador = e.sesionTablet.operador,
    )

    /** Paco, camarero con PIN 1234, identificado en la tablet. El alta la hace el encargado en Gestión. */
    private suspend fun entraPaco(): String {
        e.sesion.abrir()
        val id = e.personal.alta("Paco", "1234", "1234")
        e.sesion.cerrar()
        e.sesionTablet.entrar(id, "1234")
        return id
    }

    @Test
    fun `la cuenta de la tablet no pide PIN al encargado y sí al camarero`() = runTest {
        val puerto = puertoTablet()
        assertFalse(puerto.autorizaSinPin())
        e.almacenPin.pin = "4321"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        assertTrue(puerto.autorizaSinPin())
    }

    @Test
    fun `un camarero identificado marca y quita un agotado a su nombre con el interruptor encendido`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "1")
        val paco = entraPaco()
        val puerto = puertoTablet()
        assertTrue(puerto.observarCarta().first().puedeMarcarAgotado)

        puerto.marcarAgotado(Ejemplos.SECRETO)
        assertEquals(paco, e.agotados.todos.value.single().marcadoPor)
        assertEquals(paco, eventos(TipoEvento.AGOTADO_MARCADO).single().empleadoId)

        puerto.quitarAgotado(Ejemplos.SECRETO)
        assertEquals(paco, e.agotados.todos.value.single().quitadoPor)
        assertEquals(paco, eventos(TipoEvento.AGOTADO_QUITADO).single().empleadoId)
    }

    @Test
    fun `con el interruptor apagado al camarero identificado no se le ofrece marcar agotado`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        entraPaco()
        // Aunque Gestión siga abierta (por ejemplo, la abrió el encargado antes), decide quien está en la tablet.
        e.sesion.abrir()
        val puerto = puertoTablet()
        assertFalse(puerto.observarCarta().first().puedeMarcarAgotado)
        esperaError<ErrorCuenta.SinPermiso> { puerto.marcarAgotado(Ejemplos.SECRETO) }
        assertTrue(e.agotados.todos.value.isEmpty())
    }

    @Test
    fun `el encargado identificado marca un agotado aunque haya salido de Gestión`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        e.almacenPin.pin = "4321"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321")
        e.sesion.cerrar() // sale de Gestión; sigue identificado en la tablet
        val puerto = puertoTablet()
        assertTrue(puerto.observarCarta().first().puedeMarcarAgotado)

        puerto.marcarAgotado(Ejemplos.SECRETO)
        assertEquals(SesionEncargado.ENCARGADO_ID, e.agotados.todos.value.single().marcadoPor)
        assertEquals(SesionEncargado.ENCARGADO_ID, eventos(TipoEvento.AGOTADO_MARCADO).single().empleadoId)
    }

    private companion object {
        const val PIN = "1234"
    }
}
