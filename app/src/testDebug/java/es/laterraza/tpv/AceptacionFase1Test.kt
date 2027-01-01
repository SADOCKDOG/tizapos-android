package es.laterraza.tpv

import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.carta.Disponibles
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.inventario.MermaDeAnulacion
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomOfertasRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.COLUMNAS_PANTALLA
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.fila
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * El entregable de la fase 1 (especificación, §7): de abrir la mesa a la mesa
 * libre otra vez, con la base, la semilla y los casos de uso de verdad.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AceptacionFase1Test {

    private lateinit var db: PosDatabase

    // Las 14:00 en Madrid: dentro de la franja Comidas de la semilla, para poder pedir.
    private val reloj = RelojDelSistema(RelojDelSistema.ZONA_BAR, Clock.fixed(Instant.parse("2025-10-09T12:00:00Z"), ZoneOffset.UTC))
    private val ids = IdsAleatorios()
    private val actor = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)
    private val quien = QuienOpera { actor }

    private lateinit var catalogo: RoomCatalogRepository
    private lateinit var cuentas: RoomOrderRepository
    private lateinit var ventas: RoomSaleRepository
    private lateinit var auditoria: RoomAuditLog

    private lateinit var abrirMesa: AbrirCuentaMesa
    private lateinit var anadir: AnadirLinea
    private lateinit var enviar: EnviarComanda
    private lateinit var marchar: MarcharPase
    private lateinit var anularLinea: AnularLinea
    private lateinit var precuenta: PedirPrecuenta
    private lateinit var cobrar: CobrarEnEfectivo

    @Before
    fun montar() = runBlocking {
        db = baseEnMemoria()
        Inicializador(db, SemillaDebug()).asegurarDatos()

        val tx = RoomTransaccion(db)
        catalogo = RoomCatalogRepository(db)
        cuentas = RoomOrderRepository(db, reloj)
        ventas = RoomSaleRepository(db)
        auditoria = RoomAuditLog(db)
        val editor = EditorCuenta(tx, cuentas, RoomPrintJobRepository(db), IdsAleatorios(), ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db)))
        val disponibles = Disponibles(catalogo, RoomCalendarioRepository(db), RoomAgotadosRepository(db), RoomOfertasRepository(db), reloj, RelojDelSistema.ZONA_BAR)

        abrirMesa = AbrirCuentaMesa(tx, catalogo, cuentas, reloj, ids, quien)
        anadir = AnadirLinea(editor, catalogo, disponibles, auditoria, reloj, ids, quien)
        enviar = EnviarComanda(editor, catalogo, reloj, ids, quien)
        marchar = MarcharPase(editor, reloj, ids, quien)
        val almacenPin = FakeAlmacenPin().apply { pin = PIN }
        val autorizar = AutorizarEncargado(almacenPin, SesionEncargado(reloj, actor), auditoria, reloj, ids)
        val impresoras = RoomPrinterRepository(db)
        val ajustes = RoomAjustesRepository(db)
        val permiso = ExigirPermiso(autorizar, ajustes)
        val merma = MermaDeAnulacion(RoomStockRepository(db), RoomEscandallosRepository(db), catalogo, ids)
        anularLinea = AnularLinea(editor, catalogo, auditoria, reloj, ids, quien, permiso, JornadaDeNegocio(ajustes, reloj, RelojDelSistema.ZONA_BAR), merma)
        runBlocking {
            impresoras.insertar(Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = reloj.ahora()))
            ajustes.guardar(Ajuste.IMPRESORA_CAJA, "imp-caja")
        }
        precuenta = PedirPrecuenta(editor, impresoras, ajustes, RoomPrintJobRepository(db), reloj, ids, quien)
        val turnos = RoomTurnosRepository(db)
        val exigir = ExigirTurno(turnos, ajustes, reloj, RelojDelSistema.ZONA_BAR)
        runBlocking {
            val ahora = reloj.ahora()
            turnos.abrir(Turno("turno-1", jornadaDe(ahora, leerHora(null), RelojDelSistema.ZONA_BAR), ahora, actor.empleadoId, Cents.ZERO, null, null, null))
        }
        cobrar = CobrarEnEfectivo(tx, cuentas, ventas, RoomEmisorRepository(db), RoomPrintJobRepository(db), impresoras, ajustes, exigir, reloj, ids, quien, permiso, auditoria, DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids), ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db)))
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `de abrir I1 a la mesa libre, con ticket, auditoría y outbox`() = runBlocking<Unit> {
        // 1. Abrir I1 con 2 comensales.
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        assertEquals(2, c.comensales)
        assertEquals(c.id, cuentas.abiertaDeMesa(Ejemplos.I1.id)?.id)

        // 2. Pedir: dos cañas, una ensalada y un secreto en ración.
        c = anadir(c.id, c.version, CANA.id, "fmt-cana", cantidad = 2)
        c = anadir(c.id, c.version, ENSALADA.id, "fmt-ensalada")
        c = anadir(c.id, c.version, SECRETO.id, "fmt-secreto-racion")
        val ensalada = c.lineas.single { it.productoId == ENSALADA.id }.id
        val secreto = c.lineas.single { it.productoId == SECRETO.id }.id

        // 3. Enviar: bebidas y primeros marchan, los segundos esperan.
        c = enviar(c.id, c.version)
        assertEquals(EstadoLinea.MARCHADA, c.linea(ensalada).estado)
        assertEquals(EstadoLinea.EN_ESPERA, c.linea(secreto).estado)

        // 4. Marchar segundos.
        c = marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)
        assertEquals(EstadoLinea.MARCHADA, c.linea(secreto).estado)

        // 5. Anular la ensalada ya marchada: motivo y PIN del encargado.
        c = anularLinea(c.id, c.version, ensalada, Ejemplos.ERROR_AL_PEDIR.id, null, PIN)
        assertEquals(EstadoLinea.ANULADA, c.linea(ensalada).estado)
        assertEquals(Cents.of(21), c.total())

        // 6. Precuenta: la mesa pasa a PRECUENTA y el papel no es una factura.
        c = precuenta(c.id, c.version).cuenta
        assertEquals(EstadoCuenta.PRECUENTA, c.estado)
        val papel = maquetaPrecuenta(c, "Mesa I1", c.precuentaTs!!, null, RelojDelSistema.ZONA_BAR, COLUMNAS_PANTALLA).lineas(COLUMNAS_PANTALLA)
        assertTrue(papel.any { it.contains("NO ES FACTURA") })
        assertFalse(papel.any { it.contains("Ensalada") })
        assertTrue(papel.contains(fila("TOTAL", "21,00 €", COLUMNAS_PANTALLA)))

        // 7. Cobrar 50 € en efectivo.
        val cobro = cobrar(c.id, c.version, Cents.of(50))
        val venta = cobro.venta
        assertFalse(cobro.avisoFacturaCompleta)

        // El ticket: T-000001, 21,00 € con 19,09 € de base y 1,91 € de IVA, 29,00 € de cambio.
        assertEquals("T-000001", venta.ticket)
        assertEquals(Cents.of(21), venta.total)
        val iva = venta.desglose.single()
        assertEquals(VatRate.REDUCED, iva.iva)
        assertEquals(Cents.of(19, 9), iva.base)
        assertEquals(Cents.of(1, 91), iva.cuota)
        assertEquals(Cents.of(50), venta.pago.entregado)
        assertEquals(Cents.of(29), venta.pago.cambio)
        assertEquals(listOf(CANA.id, SECRETO.id), venta.lineas.map { it.productoId })
        assertEquals(DatosDeReferencia.ENCARGADO_ID, venta.empleadoId)

        // Lo guardado en la base es lo mismo que salió del cobro.
        assertEquals(venta, ventas.venta(venta.id))
        val papelTicket = maquetaTicket(ventas.venta(venta.id)!!, null, RelojDelSistema.ZONA_BAR, COLUMNAS_PANTALLA).lineas(COLUMNAS_PANTALLA)
        assertTrue(papelTicket.contains(fila("Factura simplificada", "T-000001", COLUMNAS_PANTALLA)))
        assertTrue(papelTicket.contains("09/10/2025 14:00"))
        assertTrue(papelTicket.contains(fila("Cambio", "29,00 €", COLUMNAS_PANTALLA)))

        // La mesa queda libre y la cuenta, cobrada y enlazada con su venta.
        assertNull(cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertTrue(cuentas.observarAbiertas().first().isEmpty())
        val cerrada = cuentas.cuenta(c.id)!!
        assertEquals(EstadoCuenta.COBRADA, cerrada.estado)
        assertEquals(venta.id, cerrada.ventaId)

        // Auditoría: la anulación, con su motivo y lo que valía.
        val eventos = auditoria.eventosDe(TipoEntidad.CUENTA, c.id)
        val anulacion = eventos.single { it.tipo == TipoEvento.LINEA_ANULADA }
        assertEquals(Ejemplos.ERROR_AL_PEDIR.id, anulacion.motivo)
        assertEquals(ensalada, anulacion.datos["lineaId"])
        assertEquals("800", anulacion.datos["importeCents"])
        assertEquals(DatosDeReferencia.ENCARGADO_ID, anulacion.empleadoId)

        // Comandas: dos al enviar (barra y cocina), una marcha y un aviso de anulación.
        val comandas = db.orders().ticketsOf(c.id).groupingBy { it.kind }.eachCount()
        assertEquals(
            mapOf(TipoComanda.COMANDA.name to 2, TipoComanda.MARCHA.name to 1, TipoComanda.ANULACION.name to 1),
            comandas,
        )

        // Outbox: la venta espera a sincronizarse.
        assertEquals(1, db.outbox().countByType("sale"))
    }

    @Test
    fun `la siguiente venta del día es la T-000002 y la mesa se puede volver a abrir`() = runBlocking<Unit> {
        repeat(2) { vez ->
            var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = anadir(c.id, c.version, CANA.id, "fmt-cana")
            c = enviar(c.id, c.version)
            val venta = cobrar(c.id, c.version, Cents.of(2)).venta
            assertEquals("T-00000${vez + 1}", venta.ticket)
            assertEquals(Cents.of(0, 50), venta.pago.cambio)
        }
        assertEquals(2, db.outbox().countByType("sale"))
    }

    private companion object {
        /** PIN del fake, no el de la tablet. */
        const val PIN = "1234"
    }
}
