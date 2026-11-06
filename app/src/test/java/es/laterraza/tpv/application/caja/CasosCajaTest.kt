package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.SIN_FICHA
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CasosCajaTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val martes10 = ZonedDateTime.of(2025, 10, 14, 10, 0, 0, 0, madrid).toInstant().toEpochMilli()
    private val dia = 86_400_000L

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also {
        it.almacenPin.pin = PIN
        it.reloj.ts = martes10
    }

    private suspend fun cuentaEnviada(cantidad: Int = 1): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = cantidad)
        return e.enviar(c.id, c.version)
    }

    private suspend fun cobrarCana(cantidad: Int = 1): Venta {
        val c = cuentaEnviada(cantidad)
        return e.cobrar(c.id, c.version, Cents.of(50)).venta
    }

    private suspend fun resumenDe(turnoId: String): ResumenCaja =
        Json.decodeFromString(ResumenCaja.serializer(), e.turnos.resumenGuardado(turnoId)!!)

    @Test
    fun `cobrar sin caja abierta lanza CajaCerrada`() = runTest {
        val c = cuentaEnviada()
        esperaError<ErrorCaja.CajaCerrada> { e.cobrar(c.id, c.version, Cents.of(50)) }
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `cobrar con caja de ayer lanza CajaDeOtraJornada y no crea venta`() = runTest {
        e.reloj.ts = martes10 - dia
        val ayer = e.abrirTurno(Cents.ZERO, null)
        e.reloj.ts = martes10
        val c = cuentaEnviada()
        val fallo = esperaError<ErrorCaja.CajaDeOtraJornada> { e.cobrar(c.id, c.version, Cents.of(50)) }
        assertEquals(ayer.jornada, fallo.jornada)
        assertEquals(LocalDate.of(2025, 10, 13), ayer.jornada)
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(c.version, e.cuenta(c.id).version)
    }

    @Test
    fun `antes de la hora de inicio la caja es de la jornada anterior y la hora de inicio se respeta`() = runTest {
        e.reloj.ts = ZonedDateTime.of(2025, 10, 14, 2, 0, 0, 0, madrid).toInstant().toEpochMilli()
        val t = e.abrirTurno(Cents.ZERO, null)
        assertEquals(LocalDate.of(2025, 10, 13), t.jornada)
        assertEquals(t, e.exigirTurno())
        e.sesion.abrir()
        e.cambiarAjustesCaja.inicioJornada(LocalTime.of(1, 0))
        esperaError<ErrorCaja.CajaDeOtraJornada> { e.exigirTurno() }
    }

    @Test
    fun `abrir con el fondo fijo no pide motivo`() = runTest {
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        val t = e.abrirTurno(Cents.of(150), null)
        assertEquals(Cents.of(150), t.fondo)
        assertEquals(Cents.of(150), t.fondoEsperado)
        assertNull(t.motivoFondo)
        assertEquals(LocalDate.of(2025, 10, 14), t.jornada)
        assertEquals(e.actor.empleadoId, t.abiertoPor)
        assertEquals(t, e.turnos.abierto())
    }

    @Test
    fun `abrir con otro fondo exige motivo y lo guarda`() = runTest {
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        esperaError<ErrorCaja.MotivoNecesario> { e.abrirTurno(Cents.of(120), "  ") }
        assertNull(e.turnos.abierto())
        val t = e.abrirTurno(Cents.of(120), " Falta un billete ")
        assertEquals(Cents.of(120), t.fondo)
        assertEquals(Cents.of(150), t.fondoEsperado)
        assertEquals("Falta un billete", t.motivoFondo)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.CAJA_ABIERTA }
        assertEquals(TipoEntidad.TURNO, ev.tipoEntidad)
        assertEquals(t.id, ev.entidadId)
        assertEquals("12000", ev.datos["fondo"])
        assertEquals("15000", ev.datos["esperado"])
        assertEquals("Falta un billete", ev.datos["motivo"])
    }

    @Test
    fun `sin fondo fijo se abre con lo que se escriba y sin comparar`() = runTest {
        val t = e.abrirTurno(Cents.of(80), null)
        assertEquals(Cents.of(80), t.fondo)
        assertNull(t.fondoEsperado)
        assertNull(t.motivoFondo)
    }

    @Test
    fun `no se abren dos cajas`() = runTest {
        e.abrirTurno(Cents.ZERO, null)
        esperaError<ErrorCaja.YaAbierta> { e.abrirTurno(Cents.ZERO, null) }
        // Tampoco con la de otra jornada abierta.
        e.reloj.ts = martes10 + dia
        esperaError<ErrorCaja.YaAbierta> { e.abrirTurno(Cents.ZERO, null) }
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.CAJA_ABIERTA })
    }

    @Test
    fun `la venta cobrada queda en el turno`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val venta = cobrarCana()
        assertEquals(turno.id, e.ventas.venta(venta.id)!!.turnoId)
        assertEquals(listOf(venta.id), e.ventas.ventasDelTurno(turno.id).map { it.id })
    }

    @Test
    fun `una entrada no pide PIN y abre el cajón`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        val m = e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null)
        assertEquals(listOf(m), e.turnos.movimientos(turno.id))
        assertEquals(turno.id, m.turnoId)
        assertEquals(Cents.of(20), m.importe)
        val job = e.trabajos.flujo.value.single()
        assertEquals(TipoTrabajo.CAJON, job.tipo)
        assertEquals(m.id, job.origenId)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.MOVIMIENTO_CAJA }
        assertEquals("ENTRADA", ev.datos["tipo"])
        assertEquals("CAMBIO", ev.datos["motivo"])
        assertEquals("2000", ev.datos["importe"])
        assertNull(ev.datos["autorizadoPor"])
    }

    @Test
    fun `sin cajón en la caja el movimiento no encola el cajón`() = runTest {
        e.configurarCaja(conCajon = false)
        e.abrirTurno(Cents.ZERO, null)
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `una salida con PIN se guarda y deja quién la autorizó`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        val m = e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(35), null, PIN)
        assertEquals(listOf(m), e.turnos.movimientos(turno.id))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.MOVIMIENTO_CAJA }
        assertEquals("SALIDA", ev.datos["tipo"])
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])
    }

    @Test
    fun `una salida de un camarero sin PIN o con PIN malo no se guarda`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        quien.actor = Ejemplos.CAMARERO_TABLET
        esperaError<ErrorCuenta.PinNecesario> { e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(35), null, null) }
        esperaError<ErrorCuenta.PinIncorrecto> { e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(35), null, "9999") }
        assertTrue(e.turnos.movimientos(turno.id).isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.MOVIMIENTO_CAJA })
    }

    @Test
    fun `un movimiento sin caja abierta lanza CajaCerrada`() = runTest {
        esperaError<ErrorCaja.CajaCerrada> { e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(20), null, null) }
    }

    @Test
    fun `el importe del movimiento tiene que ser positivo`() = runTest {
        e.abrirTurno(Cents.ZERO, null)
        esperaError<ErrorCaja.ImporteNoValido> { e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.ZERO, null, null) }
        esperaError<ErrorCaja.ImporteNoValido> { e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents(-5), null, null) }
    }

    @Test
    fun `motivo Otro sin nota se rechaza`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        esperaError<ErrorCaja.NotaNecesaria> { e.registrarMovimiento(MotivoMovimiento.OTRA_ENTRADA, Cents.of(5), "  ", null) }
        assertTrue(e.turnos.movimientos(turno.id).isEmpty())
        val m = e.registrarMovimiento(MotivoMovimiento.OTRA_ENTRADA, Cents.of(5), " Propina de cambio ", null)
        assertEquals("Propina de cambio", m.nota)
    }

    @Test
    fun `cerrar sin descuadre no pide motivo y numera el Z`() = runTest {
        e.configurarCaja()
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        val turno = e.abrirTurno(Cents.of(150), null)
        cobrarCana()
        e.reloj.ts += 3_600_000
        val cerrado = e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(151, 50)), null, null)
        val cierre = cerrado.cerrado!!
        assertEquals(turno.id, cerrado.id)
        assertEquals(1, cierre.numeroZ)
        assertEquals(Cents.of(151, 50), cierre.esperado)
        assertEquals(Cents.ZERO, cierre.descuadre)
        assertNull(cierre.motivo)
        assertEquals(e.reloj.ts, cierre.ts)
        assertEquals(turno.jornada, cerrado.jornada)
        assertNull(e.turnos.abierto())
        val cola = e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.CIERRE }
        assertEquals(turno.id, cola.origenId)
        val resumen = resumenDe(turno.id)
        assertEquals(1, resumen.numeroTickets)
        assertEquals(Cents.of(151, 50), resumen.arqueo.esperado)
    }

    @Test
    fun `los Z son correlativos`() = runTest {
        e.abrirTurno(Cents.ZERO, null)
        assertEquals(1, e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null).cerrado!!.numeroZ)
        e.reloj.ts += 1000
        e.abrirTurno(Cents.ZERO, null)
        assertEquals(2, e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null).cerrado!!.numeroZ)
    }

    @Test
    fun `cerrar con descuadre exige motivo`() = runTest {
        val turno = e.abrirTurno(Cents.of(100), null)
        cobrarCana()
        val contado = Recuento.deTotal(Cents.of(100))
        esperaError<ErrorCaja.MotivoNecesario> { e.cerrarTurno(PIN, contado, null, null) }
        esperaError<ErrorCaja.NotaNecesaria> { e.cerrarTurno(PIN, contado, MotivoDescuadre.OTRO, " ") }
        assertNotNull(e.turnos.abierto())
        assertNull(e.turnos.turno(turno.id)!!.cerrado)

        val cierre = e.cerrarTurno(PIN, contado, MotivoDescuadre.CAMBIO_MAL_DADO, null).cerrado!!
        assertEquals(Cents(-150), cierre.descuadre)
        assertEquals(MotivoDescuadre.CAMBIO_MAL_DADO, cierre.motivo)
        assertEquals(Cents.of(101, 50), cierre.esperado)
    }

    @Test
    fun `un camarero no cierra nada`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        quien.actor = Ejemplos.CAMARERO_TABLET
        esperaError<ErrorCuenta.SinPermiso> { e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null) }
        assertNull(e.turnos.turno(turno.id)!!.cerrado)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `cerrar dos veces falla`() = runTest {
        e.abrirTurno(Cents.ZERO, null)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        esperaError<ErrorCaja.CajaCerrada> { e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null) }
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `cerrar la caja de ayer desbloquea el cobro de hoy`() = runTest {
        e.reloj.ts = martes10 - dia
        val ayer = e.abrirTurno(Cents.of(10), null)
        e.reloj.ts = martes10
        val c = cuentaEnviada()
        esperaError<ErrorCaja.CajaDeOtraJornada> { e.cobrar(c.id, c.version, Cents.of(50)) }

        val cerrado = e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(10)), null, null)
        assertEquals(ayer.jornada, cerrado.jornada)
        assertEquals(LocalDate.of(2025, 10, 13), resumenDe(ayer.id).jornada)

        val hoy = e.abrirTurno(Cents.of(10), null)
        val venta = e.cobrar(c.id, c.version, Cents.of(50)).venta
        assertEquals(hoy.id, e.ventas.venta(venta.id)!!.turnoId)
    }

    @Test
    fun `el resumen del Z cuenta solo ventas del turno`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val venta = cobrarCana(2)
        // Una venta anterior a la caja: sin turno, no entra en ningún Z.
        e.ventas.ventas["vieja"] = venta.copy(id = "vieja", numero = 99, turnoId = null)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(3)), null, null)
        val r = resumenDe(turno.id)
        assertEquals(1, r.numeroTickets)
        assertEquals(Cents.of(3), r.total)
        assertEquals(venta.ticket, r.primerTicket)
        assertEquals(Cents.of(3), r.arqueo.ventasEfectivo)
    }

    @Test
    fun `el resumen cuenta anulaciones, invitaciones, familias, zonas y aperturas del cajón`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada", cantidad = 2)
        val formatoSecreto = Ejemplos.SECRETO.formatos.first()
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, formatoSecreto.id)
        c = e.enviar(c.id, c.version)
        val ensalada = c.lineas.first { it.productoId == Ejemplos.ENSALADA.id }
        val secreto = c.lineas.first { it.productoId == Ejemplos.SECRETO.id }
        c = e.invitar(c.id, c.version, ensalada.id, "Cliente habitual", pin = PIN)
        c = e.anularLinea(c.id, c.version, secreto.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = PIN)
        e.cobrar(c.id, c.version, Cents.of(50))
        e.reloj.ts += 60_000
        val apertura = e.reloj.ts
        e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, null)

        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(1, 50)), null, null)
        val r = resumenDe(turno.id)
        assertEquals(2 to Ejemplos.ENSALADA.formatos.first().precio * 2, r.invitaciones)
        assertEquals(1 to formatoSecreto.precio, r.anulaciones)
        assertEquals(listOf(apertura to "Dar cambio"), r.aperturasCajon)
        assertEquals(listOf("Interior"), r.porZona.map { it.nombre })
        assertEquals(setOf("fam-bebidas", "fam-varios"), r.porFamilia.map { it.nombre }.toSet())
    }

    @Test
    fun `una mesa abierta por Paco en el móvil y cobrada por el encargado en la tablet cuenta para Paco`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val paco = Actor("emp-paco", "movil-1")
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2, por = paco)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(50)).venta
        // El cobro queda a nombre de quien cobró; la venta, para quien abrió la mesa.
        assertEquals(Ejemplos.ACTOR.empleadoId, venta.empleadoId)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(3)), null, null)
        assertEquals(listOf(LineaResumen("emp-paco", 1, venta.total)), resumenDe(turno.id).porCamarero)
    }

    @Test
    fun `el Z guarda los nombres de quien abrió, de quien cierra y de cada camarero`() = runTest {
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        val turno = e.abrirTurno(Cents.ZERO, null)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2, por = Actor("emp-paco", "movil-1"))
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, Cents.of(50))
        var d = e.abrirMesa(Ejemplos.I1.id, comensales = 2, por = Actor("emp-borrado", "movil-2"))
        d = e.anadir(d.id, d.version, Ejemplos.CANA.id, "fmt-cana")
        d = e.enviar(d.id, d.version)
        e.cobrar(d.id, d.version, Cents.of(50))
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(3)), null, null)
        assertEquals(
            mapOf(SesionEncargado.ENCARGADO_ID to "Encargado", "emp-paco" to "Paco", "emp-borrado" to SIN_FICHA),
            resumenDe(turno.id).nombres,
        )
    }

    @Test
    fun `una mesa abierta antes de esta versión cuenta para el encargado`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        // Antes, la tablet sin sesión de Gestión firmaba con el camarero genérico.
        quien.actor = Actor(SesionEncargado.CAMARERO_ID, "core")
        val vieja = cuentaEnviada()
        quien.actor = Ejemplos.ACTOR
        val v1 = e.cobrar(vieja.id, vieja.version, Cents.of(50)).venta
        val v2 = cobrarCana()
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(3)), null, null)
        assertEquals(
            listOf(LineaResumen(SesionEncargado.ENCARGADO_ID, 2, v1.total + v2.total)),
            resumenDe(turno.id).porCamarero,
        )
    }

    @Test
    fun `preparar el cierre enumera las cuentas abiertas y calcula el arqueo`() = runTest {
        e.abrirTurno(Cents.of(10), null)
        cobrarCana()
        cuentaEnviada()
        val p = e.prepararCierre()
        assertEquals(listOf("Mesa I1"), p.cuentasAbiertas)
        assertEquals(Cents.of(11, 50), p.arqueo.esperado)
    }

    @Test
    fun `preparar el cierre sin caja abierta lanza CajaCerrada`() = runTest {
        esperaError<ErrorCaja.CajaCerrada> { e.prepararCierre() }
    }

    @Test
    fun `el informe X lo pide el encargado, se encola y se registra`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        quien.actor = Ejemplos.CAMARERO_TABLET
        esperaError<ErrorCuenta.SinPermiso> { e.pedirInformeX(PIN) }
        assertTrue(e.trabajos.flujo.value.isEmpty())
        quien.actor = Ejemplos.ACTOR
        e.pedirInformeX(null)
        val job = e.trabajos.flujo.value.single()
        assertEquals(TipoTrabajo.INFORME_X, job.tipo)
        assertEquals(turno.id, job.origenId)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.INFORME_X })
        assertNull(e.turnos.turno(turno.id)!!.cerrado)
    }

    /** Una transacción que apunta si hay un bloque en curso, y repos que apuntan si cada escritura cayó dentro. */
    private inner class Vigilada {
        var abierta = false
        val escrituras = mutableListOf<Pair<String, Boolean>>()
        val tx = object : Transaccion {
            override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
                abierta = true
                try { return bloque() } finally { abierta = false }
            }
        }
        val trabajos = object : PrintJobRepository by e.trabajos {
            override suspend fun insertar(trabajos: List<TrabajoImpresion>) {
                escrituras += "trabajo" to abierta
                e.trabajos.insertar(trabajos)
            }
            override suspend fun actualizar(t: TrabajoImpresion) {
                escrituras += "trabajo" to abierta
                e.trabajos.actualizar(t)
            }
        }
        val auditoria = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) {
                escrituras += "registro" to abierta
                e.auditoria.registrar(evento)
            }
        }
    }

    @Test
    fun `el informe X escribe el trabajo y el registro en la misma transaccion`() = runTest {
        e.configurarCaja()
        e.abrirTurno(Cents.ZERO, null)
        val v = Vigilada()
        PedirInformeX(v.tx, e.exigirPermiso, e.exigirTurno, v.trabajos, e.impresoras, e.ajustes, v.auditoria, e.reloj, e.ids, e.quien)(PIN)
        assertEquals(listOf("trabajo" to true, "registro" to true), v.escrituras)
    }

    @Test
    fun `reimprimir un cierre escribe el trabajo y el registro en la misma transaccion`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        e.trabajos.actualizar(e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.CIERRE }.impreso("imp-caja", e.reloj.ts))
        val v = Vigilada()
        ReimprimirCierre(v.tx, v.trabajos, e.impresoras, e.ajustes, v.auditoria, e.turnos, e.reloj, e.ids, e.quien, e.exigirPermiso)(turno.id)
        assertEquals(listOf("trabajo" to true, "registro" to true), v.escrituras)
    }

    @Test
    fun `el informe X sin caja abierta lanza CajaCerrada`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCaja.CajaCerrada> { e.pedirInformeX(PIN) }
    }

    @Test
    fun `reimprimir un cierre encola otro como copia cuando el primero salió`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        val primero = e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.CIERRE }
        esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirCierre(turno.id) }
        e.trabajos.actualizar(primero.impreso("imp-caja", e.reloj.ts))

        assertTrue(e.reimprimirCierre(turno.id))
        val cierres = e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.CIERRE }
        assertEquals(2, cierres.size)
        assertTrue(cierres.last().esCopia)
        assertEquals(EstadoTrabajo.PENDIENTE, cierres.last().estado)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.CIERRE_REIMPRESO })
    }

    @Test
    fun `no se reimprime un turno abierto ni uno que no existe`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirCierre(turno.id) }
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirCierre("nada") }
    }

    @Test
    fun `cada acción deja su evento en el Registro`() = runTest {
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.ZERO, null)
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(5), null, null)
        e.pedirInformeX(PIN)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(5)), null, null)
        e.trabajos.actualizar(e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.CIERRE }.impreso("imp-caja", e.reloj.ts))
        e.reimprimirCierre(turno.id)

        val tipos = e.auditoria.eventos.map { it.tipo }
        assertEquals(
            listOf(
                TipoEvento.CAJA_ABIERTA, TipoEvento.MOVIMIENTO_CAJA, TipoEvento.INFORME_X,
                TipoEvento.CAJA_CERRADA, TipoEvento.CIERRE_REIMPRESO,
            ),
            tipos,
        )
        assertTrue(e.auditoria.eventos.all { it.tipoEntidad == TipoEntidad.TURNO && it.entidadId == turno.id })
        val cerrada = e.auditoria.eventos.single { it.tipo == TipoEvento.CAJA_CERRADA }
        assertEquals("1", cerrada.datos["numeroZ"])
        assertEquals("500", cerrada.datos["esperado"])
        assertEquals("500", cerrada.datos["contado"])
        assertEquals("0", cerrada.datos["descuadre"])
    }

    @Test
    fun `abrir el cajón sin caja abierta lanza CajaCerrada antes de pedir el PIN`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCaja.CajaCerrada> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "9999") }
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `abrir el cajón deja el turno y el motivo en el evento`() = runTest {
        e.configurarCaja()
        val turno = e.abrirCaja()
        e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, null)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals(turno.id, ev.datos["turnoId"])
        assertEquals("Dar cambio", ev.motivo)
    }

    @Test
    fun `observar la caja dice si hay turno, si es de otra jornada y el fondo fijo`() = runTest {
        var s = e.observarCaja().first()
        assertNull(s.turno)
        assertFalse(s.deOtraJornada)
        assertNull(s.fondoFijo)

        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        e.reloj.ts = martes10 - dia
        val ayer = e.abrirTurno(Cents.of(150), null)
        e.reloj.ts = martes10
        s = e.observarCaja().first()
        assertEquals(ayer, s.turno)
        assertTrue(s.deOtraJornada)
        assertEquals(Cents.of(150), s.fondoFijo)
    }

    @Test
    fun `cambiar el fondo fijo y el inicio de jornada pide al encargado y lo registra`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.cambiarAjustesCaja.fondoFijo(Cents.of(150)) }
        e.sesion.abrir()
        e.cambiarAjustesCaja.fondoFijo(Cents.of(150))
        e.cambiarAjustesCaja.fondoFijo(Cents.of(150))
        e.cambiarAjustesCaja.inicioJornada(LocalTime.of(5, 30))
        assertEquals("15000", e.ajustes.valor(Ajuste.FONDO_FIJO_CENTS))
        assertEquals("05:30", e.ajustes.valor(Ajuste.INICIO_JORNADA))
        val evs = e.auditoria.eventos.filter { it.tipo == TipoEvento.AJUSTE_CAMBIADO }
        assertEquals(listOf(Ajuste.FONDO_FIJO_CENTS, Ajuste.INICIO_JORNADA), evs.map { it.entidadId })
        assertEquals("", evs[0].datos["antes"])
        assertEquals("15000", evs[0].datos["despues"])
        assertEquals("06:00", evs[1].datos["antes"])
        assertEquals("05:30", evs[1].datos["despues"])
        esperaError<ErrorCuenta.DatosNoValidos> { e.cambiarAjustesCaja.fondoFijo(Cents(-1)) }
    }

    private companion object {
        const val PIN = "1234"
    }
}
