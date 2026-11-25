package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.db.CashCountEntity
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomTurnosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var turnos: RoomTurnosRepository
    private lateinit var ventas: RoomSaleRepository
    private lateinit var cuentas: RoomOrderRepository

    @Before
    fun abrir() {
        db = baseEnMemoria()
        turnos = RoomTurnosRepository(db)
        ventas = RoomSaleRepository(db)
        cuentas = RoomOrderRepository(db, FakeReloj())
        runBlocking { cargarFixture(db) }
    }

    @After
    fun cerrar() = db.close()

    private fun turno(id: String = "t1", jornada: String = "2026-11-05", abiertoTs: Long = 1_000) = Turno(
        id = id, jornada = LocalDate.parse(jornada), abiertoTs = abiertoTs, abiertoPor = "emp-encargado",
        fondo = Cents(15000), fondoEsperado = Cents(20000), motivoFondo = "Faltaba cambio", cerrado = null,
    )

    // Fondo 15000 + ventas en efectivo 300 + entradas 2000 - salidas 500.
    private val esperado = Cents(16800)

    private fun cierre(numeroZ: Int, recuento: Recuento = Recuento.dePiezas(mapOf(10000L to 1, 5000L to 1))) = Cierre(
        ts = 9_000, porId = "emp-encargado", recuento = recuento,
        esperado = esperado, descuadre = recuento.total - esperado,
        motivo = MotivoDescuadre.ERROR_AL_CONTAR, nota = null, numeroZ = numeroZ,
    )

    private fun resumen(turno: Turno, movimientos: List<Movimiento> = emptyList()) = ResumenCaja(
        jornada = turno.jornada, abiertoTs = turno.abiertoTs, abiertoPor = turno.abiertoPor, hastaTs = 9_000,
        numeroTickets = 1, primerTicket = "T-000001", ultimoTicket = "T-000001", total = Cents(1100),
        iva = listOf(Triple(10, Cents(1000), Cents(100))),
        porPago = listOf(LineaResumen("Efectivo", 1, Cents(800)), LineaResumen("Tarjeta", 1, Cents(300))),
        porFamilia = emptyList(), porZona = emptyList(),
        invitaciones = 0 to Cents.ZERO, anulaciones = 0 to Cents.ZERO, aperturasCajon = emptyList(),
        movimientos = movimientos,
        arqueo = Arqueo(turno.fondo, Cents(300), Cents(2000), Cents(500)),
    )

    private fun json(r: ResumenCaja) = Json.encodeToString(ResumenCaja.serializer(), r)

    private fun movimiento(id: String, turnoId: String, motivo: MotivoMovimiento, importe: Long, nota: String? = null) =
        Movimiento(id, turnoId, 2_000, motivo, Cents(importe), nota, "emp-encargado")

    private suspend fun cobrada(id: String, numero: Long, turnoId: String?, metodo: MetodoPago = MetodoPago.EFECTIVO): Venta {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2))
        if (cuentas.cuenta(cuenta.id) == null) cuentas.insertar(cuenta)
        val pago = if (metodo == MetodoPago.EFECTIVO) Pago.efectivo(cuenta.total(), Cents.of(20)) else Pago(metodo, cuenta.total(), null, null)
        return Venta.deCuenta(cuenta, id, "T", numero, Ejemplos.T0 + numero, Ejemplos.ACTOR, pago, Ejemplos.ids())
            .let { v -> v.copy(turnoId = turnoId, lineas = v.lineas.map { it.copy(id = "$id-${it.id}") }) }
            .also { ventas.registrar(it) }
    }

    @Test
    fun `abrir dos veces da falso la segunda y no deja dos turnos`() = runBlocking<Unit> {
        assertTrue(turnos.abrir(turno("t1")))
        assertFalse(turnos.abrir(turno("t2")))

        assertEquals(turno("t1"), turnos.abierto())
        assertEquals(turno("t1"), turnos.observarAbierto().first())
        assertNull(turnos.turno("t2"))
    }

    @Test
    fun `sin turno abierto no hay turno`() = runBlocking<Unit> {
        assertNull(turnos.abierto())
        assertNull(turnos.observarAbierto().first())
    }

    @Test
    fun `los movimientos se guardan por turno y en orden`() = runBlocking<Unit> {
        turnos.abrir(turno("t1"))
        val e = movimiento("m1", "t1", MotivoMovimiento.CAMBIO, 2000)
        val s = movimiento("m2", "t1", MotivoMovimiento.OTRA_SALIDA, 500, nota = "Hielo").copy(ts = 3_000)

        turnos.registrarMovimiento(s)
        turnos.registrarMovimiento(e)

        assertEquals(listOf(e, s), turnos.movimientos("t1"))
        assertEquals(emptyList<Movimiento>(), turnos.movimientos("otro"))
    }

    @Test
    fun `cerrar guarda el recuento, el Z y la foto del cierre`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)
        val m = listOf(
            movimiento("m1", "t1", MotivoMovimiento.CAMBIO, 2000),
            movimiento("m2", "t1", MotivoMovimiento.PAGO_PROVEEDOR, 500),
        )
        m.forEach { turnos.registrarMovimiento(it) }
        cobrada("v-efectivo", 1, "t1")
        cobrada("v-tarjeta", 2, "t1", MetodoPago.TARJETA)
        cobrada("v-manual", 3, "t1", MetodoPago.TARJETA_MANUAL)
        // A cuenta no tiene columna y las de otro turno no cuentan.
        cobrada("v-cuenta", 4, "t1", MetodoPago.A_CUENTA)
        cobrada("v-otro-turno", 5, null)
        val c = cierre(1)
        val zJson = json(resumen(t, m))

        turnos.cerrar("t1", c, zJson)

        assertNull(turnos.abierto())
        assertEquals(t.copy(cerrado = c), turnos.turno("t1"))
        assertEquals(zJson, turnos.resumenGuardado("t1"))
        val fila = db.cashShifts().byId("t1")!!
        assertEquals(300L, fila.cashSalesCents)
        assertEquals(600L, fila.cardSalesCents)
        assertEquals(0L, fila.qrSalesCents)
        assertEquals(2000L, fila.cashInCents)
        assertEquals(500L, fila.cashOutCents)
        assertEquals(15000L, fila.countedCents)
        assertEquals(-1800L, fila.discrepancyCents)
        assertEquals(
            mapOf(10000L to 1, 5000L to 1),
            db.cashShifts().counts("t1").associate { it.denominationCents to it.quantity },
        )
    }

    @Test
    fun `un recuento solo por total se lee sin denominaciones`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)
        val c = cierre(1, Recuento.deTotal(Cents(16000)))

        turnos.cerrar("t1", c, json(resumen(t)))

        assertEquals(c, turnos.turno("t1")!!.cerrado)
        assertTrue(db.cashShifts().counts("t1").isEmpty())
    }

    @Test
    fun `cerrar dos veces falla y deja el primer cierre intacto`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)
        val primero = cierre(1)
        turnos.cerrar("t1", primero, json(resumen(t)))

        val e = esperaError<IllegalStateException> {
            turnos.cerrar("t1", cierre(2, Recuento.deTotal(Cents(1))), json(resumen(t)))
        }

        assertEquals("El turno ya está cerrado", e.message)
        assertEquals(primero, turnos.turno("t1")!!.cerrado)
        assertEquals(2, turnos.siguienteNumeroZ())
    }

    @Test
    fun `si el Z no se puede guardar el turno sigue abierto y sin recuento`() = runBlocking<Unit> {
        val a = turno("t1")
        turnos.abrir(a)
        turnos.cerrar("t1", cierre(1), json(resumen(a)))
        val b = turno("t2", jornada = "2026-11-06", abiertoTs = 100_000)
        turnos.abrir(b)

        esperaError<Exception> { turnos.cerrar("t2", cierre(1), json(resumen(b))) }

        assertEquals(b, turnos.abierto())
        assertTrue(db.cashShifts().counts("t2").isEmpty())
        assertNull(turnos.resumenGuardado("t2"))
    }

    @Test
    fun `el número de Z empieza en 1 y crece`() = runBlocking<Unit> {
        assertEquals(1, turnos.siguienteNumeroZ())
        val a = turno("t1")
        turnos.abrir(a)
        turnos.cerrar("t1", cierre(1), json(resumen(a)))
        assertEquals(2, turnos.siguienteNumeroZ())
        val b = turno("t2", jornada = "2026-11-06", abiertoTs = 100_000)
        turnos.abrir(b)
        turnos.cerrar("t2", cierre(2), json(resumen(b)))
        assertEquals(3, turnos.siguienteNumeroZ())
    }

    @Test
    fun `sin ajuste ni Z el siguiente Z es el 1`() = runBlocking<Unit> {
        assertNull(db.gestion().setting(Ajuste.ULTIMO_Z))
        assertEquals(1, turnos.siguienteNumeroZ())
    }

    @Test
    fun `el último Z fijado al importar manda si es mayor que el de los turnos`() = runBlocking<Unit> {
        val a = turno("t1")
        turnos.abrir(a)
        turnos.cerrar("t1", cierre(3), json(resumen(a)))
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_Z, "14"))

        assertEquals(15, turnos.siguienteNumeroZ())
    }

    @Test
    fun `el último Z de los turnos manda si es mayor que el fijado al importar`() = runBlocking<Unit> {
        val a = turno("t1")
        turnos.abrir(a)
        turnos.cerrar("t1", cierre(20), json(resumen(a)))
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_Z, "14"))

        assertEquals(21, turnos.siguienteNumeroZ())
    }

    @Test
    fun `los cerrados salen del más reciente al más antiguo y respetan el límite`() = runBlocking<Unit> {
        val a = turno("t1")
        turnos.abrir(a)
        turnos.cerrar("t1", cierre(1), json(resumen(a)))
        val b = turno("t2", jornada = "2026-11-06", abiertoTs = 100_000)
        turnos.abrir(b)
        turnos.cerrar("t2", cierre(2).copy(ts = 200_000), json(resumen(b)))
        turnos.abrir(turno("t3", jornada = "2026-11-07", abiertoTs = 300_000))

        assertEquals(listOf("t2", "t1"), turnos.observarCerrados().first().map { it.id })
        assertEquals(listOf("t2"), turnos.observarCerrados(1).first().map { it.id })
    }

    @Test
    fun `una venta con turno sale en las ventas del turno y las de otro no`() = runBlocking<Unit> {
        turnos.abrir(turno("t1"))
        val conTurno = cobrada("v1", 1, "t1")
        cobrada("v2", 2, null)

        assertEquals(listOf(conTurno), ventas.ventasDelTurno("t1"))
        assertEquals("t1", ventas.venta("v1")!!.turnoId)
        assertNull(ventas.venta("v2")!!.turnoId)
        assertEquals(emptyList<Venta>(), ventas.ventasDelTurno("otro"))
    }

    @Test
    fun `cerrar con un esperado distinto del del Z falla y no escribe nada`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)

        esperaError<IllegalArgumentException> {
            turnos.cerrar("t1", cierre(1).copy(esperado = Cents(16000), descuadre = Cents(15000) - Cents(16000)), json(resumen(t)))
        }

        assertEquals(t, turnos.abierto())
        assertNull(turnos.resumenGuardado("t1"))
        assertTrue(db.cashShifts().counts("t1").isEmpty())
    }

    @Test
    fun `cerrar con un descuadre que no es contado menos esperado falla y no escribe nada`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)

        esperaError<IllegalArgumentException> { turnos.cerrar("t1", cierre(1).copy(descuadre = Cents(0)), json(resumen(t))) }

        assertEquals(t, turnos.abierto())
        assertNull(turnos.resumenGuardado("t1"))
        assertTrue(db.cashShifts().counts("t1").isEmpty())
    }

    @Test
    fun `un movimiento en un turno cerrado o inexistente falla y no se guarda`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)
        turnos.cerrar("t1", cierre(1), json(resumen(t)))

        esperaError<IllegalStateException> { turnos.registrarMovimiento(movimiento("m1", "t1", MotivoMovimiento.CAMBIO, 100)) }
        esperaError<IllegalStateException> { turnos.registrarMovimiento(movimiento("m2", "no-existe", MotivoMovimiento.CAMBIO, 100)) }

        assertEquals(emptyList<Movimiento>(), turnos.movimientos("t1"))
    }

    @Test
    fun `un recuento en un turno cerrado o inexistente falla y no se guarda`() = runBlocking<Unit> {
        val t = turno("t1")
        turnos.abrir(t)
        turnos.cerrar("t1", cierre(1, Recuento.deTotal(Cents(15000))), json(resumen(t)))

        esperaError<IllegalStateException> { db.cashShifts().insertCounts(listOf(CashCountEntity("t1", 500, 1))) }
        esperaError<IllegalStateException> { db.cashShifts().insertCounts(listOf(CashCountEntity("no-existe", 500, 1))) }

        assertTrue(db.cashShifts().counts("t1").isEmpty())
    }

    @Test
    fun `un turno anterior a la versión 9 se lee sin fallar`() = runBlocking<Unit> {
        // 2026-11-05 22:30 en Madrid (21:30 UTC).
        val abierto = java.time.ZonedDateTime.of(2026, 11, 5, 22, 30, 0, 0, java.time.ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        db.cashShifts().insert(CashShiftEntity("viejo-cerrado", abierto, abierto + 1000, 15000, 0, 0, 0, 0, 0, 14000, -1000, null))
        db.cashShifts().insert(CashShiftEntity("viejo-abierto", abierto + 5000, null, 15000, 0, 0, 0, 0, 0, null, null, null))

        val cerrado = turnos.turno("viejo-cerrado")!!
        assertEquals(LocalDate.parse("2026-11-05"), cerrado.jornada)
        assertEquals("", cerrado.abiertoPor)
        assertEquals(
            Cierre(abierto + 1000, "", Recuento.deTotal(Cents(14000)), Cents(15000), Cents(-1000), null, null, 0),
            cerrado.cerrado,
        )
        assertEquals(listOf("viejo-cerrado"), turnos.observarCerrados().first().map { it.id })
        assertEquals("viejo-abierto", turnos.abierto()!!.id)
    }
}
