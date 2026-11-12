package es.laterraza.tpv.data

import es.laterraza.tpv.application.personal.QuienOpera
import android.app.Application
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StationTicketLineEntity
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.LineaComanda
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoriosRoomTest {

    private lateinit var db: PosDatabase
    private lateinit var tx: RoomTransaccion
    private lateinit var catalogo: RoomCatalogRepository
    private lateinit var cuentas: RoomOrderRepository
    private lateinit var ventas: RoomSaleRepository
    private lateinit var auditoria: RoomAuditLog

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        tx = RoomTransaccion(db)
        catalogo = RoomCatalogRepository(db)
        // FakeReloj cuenta los días en UTC: basta para probar que el número de
        // comanda vuelve a 1 al cambiar de día. La zona de Madrid la prueba
        // RelojDelSistemaTest.
        cuentas = RoomOrderRepository(db, FakeReloj())
        ventas = RoomSaleRepository(db)
        auditoria = RoomAuditLog(db)
    }

    @After
    fun cerrar() = db.close()

    // --- Cuentas ---

    @Test
    fun `una cuenta vuelve de la base igual que entró`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val conLineas = abierta
            .anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2, nota = "sin espuma"))
            .anadirLinea(Ejemplos.linea(Ejemplos.SECRETO, formato = Ejemplos.SECRETO.formatos[1]))
        cuentas.actualizar(conLineas, abierta.version)
        assertEquals(conLineas, cuentas.cuenta(abierta.id))

        val anulada = conLineas.anular(Ejemplos.OTRO, "se marchan", Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(anulada, conLineas.version)
        assertEquals(anulada, cuentas.cuenta(abierta.id))
        assertNull(cuentas.abiertaDeMesa(Ejemplos.I1.id))

        val barra = Ejemplos.barra("Paco")
        cuentas.insertar(barra)
        assertEquals(barra, cuentas.cuenta(barra.id))
    }

    @Test
    fun `guardar con una versión vieja falla y no escribe nada`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val primera = abierta.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(primera, 0)

        // Otro dispositivo partió de la versión 0 y añadió otra cosa.
        val segunda = abierta.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        val e = esperaError<ErrorCuenta.CuentaModificada> { cuentas.actualizar(segunda, 0) }

        assertEquals(0L, e.esperada)
        assertEquals(1L, e.actual)
        assertEquals(primera, cuentas.cuenta(abierta.id))
        esperaError<ErrorCuenta.NoEncontrado> { cuentas.actualizar(segunda.copy(id = "no-existe"), 0) }
    }

    @Test
    fun `una mesa con cuenta viva no admite otra`() = runBlocking<Unit> {
        cuentas.insertar(Ejemplos.mesaI1())

        val e = esperaError<ErrorCuenta.MesaOcupada> { cuentas.insertar(Ejemplos.mesaI1().copy(id = "cuenta-2")) }

        assertEquals("I1", e.mesa)
        assertNull(cuentas.cuenta("cuenta-2"))
    }

    @Test
    fun `diez aperturas a la vez de la misma mesa dejan una sola cuenta`() = runBlocking<Unit> {
        val abrir = AbrirCuentaMesa(tx, catalogo, cuentas, RelojDelSistema(), IdsAleatorios(), QuienOpera { Ejemplos.ACTOR })

        val resultados = withContext(Dispatchers.Default) {
            (1..10).map { async { runCatching { abrir(Ejemplos.I1.id, 2) } } }.awaitAll()
        }

        assertEquals(1, resultados.count { it.isSuccess })
        assertTrue(resultados.filter { it.isFailure }.all { it.exceptionOrNull() is ErrorCuenta.MesaOcupada })
        assertEquals(1, cuentas.observarAbiertas().first().size)
    }

    @Test
    fun `las abiertas son solo las vivas y llevan sus líneas`() = runBlocking<Unit> {
        val mesa = Ejemplos.mesaI1()
        cuentas.insertar(mesa)
        val conLinea = mesa.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        cuentas.actualizar(conLinea, 0)
        val barra = Ejemplos.barra()
        cuentas.insertar(barra)
        val barraAnulada = barra.anular(Ejemplos.ERROR_AL_PEDIR, null, Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(barraAnulada, 0)

        assertEquals(listOf(conLinea), cuentas.observarAbiertas().first())
        assertEquals(barraAnulada, cuentas.observarCuenta(barra.id).first())
    }

    @Test
    fun `abiertas devuelve las cuentas sin cerrar con sus líneas`() = runBlocking<Unit> {
        val abierta = Ejemplos.mesaI1()
        cuentas.insertar(abierta)
        val conLinea = abierta.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(conLinea, abierta.version)
        val barra = Ejemplos.barra()
        cuentas.insertar(barra)
        val barraConLinea = barra.anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        cuentas.actualizar(barraConLinea, barra.version)
        val anulada = barraConLinea.anular(Ejemplos.OTRO, "se marchan", Ejemplos.T0 + 1, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        cuentas.actualizar(anulada, barraConLinea.version)

        val r = cuentas.abiertas()

        assertEquals(listOf(abierta.id), r.map { it.id })
        assertEquals(1, r.single().lineas.size)
    }

    @Test
    fun `renombrar un maestro cambia la Sala pero no un ticket ya emitido`() = runBlocking<Unit> {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.SECRETO))
        val venta = Venta.deCuenta(cuenta, "venta-1", "T", 1, Ejemplos.T0, Ejemplos.ACTOR, Pago.efectivo(cuenta.total(), Cents.of(20)), Ejemplos.ids())
        ventas.registrar(venta)

        RoomGestionCartaRepository(db).guardarNombreFormato(NombreFormato("fn-plato", "Ración grande", 3))

        assertEquals("Plato", ventas.venta("venta-1")!!.lineas.single().nombreFormato)
        val sala = catalogo.observarCarta().first().productos.first { it.id == "prod-secreto" }
        assertEquals("Ración grande", sala.formatos.first { it.id == "fmt-secreto-plato" }.nombre)
    }

    // --- Comandas ---

    @Test
    fun `las comandas se numeran por puesto y el número vuelve a 1 cada día`() = runBlocking<Unit> {
        val ensalada = Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ens")
        val secreto = Ejemplos.linea(Ejemplos.SECRETO, id = "l-sec")
        val cana = Ejemplos.linea(Ejemplos.CANA, id = "l-cana")
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        cuentas.actualizar(cuenta.anadirLinea(ensalada).anadirLinea(secreto).anadirLinea(cana), 0)

        fun comanda(id: String, puestoId: String, linea: LineaCuenta, ts: Long) =
            ComandaPuesto(id, cuenta.id, puestoId, TipoComanda.COMANDA, ts, Ejemplos.ACTOR.empleadoId, listOf(LineaComanda.de(linea)))

        val dia = 86_400_000L
        cuentas.insertarComandas(
            listOf(
                comanda("c1", Ejemplos.COCINA.id, ensalada, Ejemplos.T0),
                comanda("c2", Ejemplos.PUESTO_BARRA.id, cana, Ejemplos.T0),
                comanda("c3", Ejemplos.COCINA.id, secreto, Ejemplos.T0),
            ),
        )
        cuentas.insertarComandas(listOf(comanda("c4", Ejemplos.COCINA.id, secreto, Ejemplos.T0 + dia)))

        val numeros = db.orders().ticketsOf(cuenta.id).associate { it.id to it.seq }
        assertEquals(mapOf("c1" to 1, "c2" to 1, "c3" to 2, "c4" to 1), numeros)
        assertEquals(
            listOf(StationTicketLineEntity("c1", "l-ens", qty = 1, notes = null)),
            db.orders().ticketLinesOf("c1"),
        )
    }

    // --- Ventas ---

    private fun ventaDePrueba(id: String = "venta-1", numero: Long = 1): Venta {
        val cuenta = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2))
            .anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        val pago = Pago.efectivo(cuenta.total(), Cents.of(20))
        return Venta.deCuenta(cuenta, id, "T", numero, Ejemplos.T0, Ejemplos.ACTOR, pago, Ejemplos.ids())
    }

    @Test
    fun `la serie se numera sin saltos ni repeticiones, también en paralelo`() = runBlocking<Unit> {
        assertEquals(1L, ventas.siguienteNumero("T"))
        assertEquals(2L, ventas.siguienteNumero("T"))

        val numeros = withContext(Dispatchers.Default) {
            (1..20).map { async { ventas.siguienteNumero("T") } }.awaitAll()
        }

        assertEquals((3L..22L).toList(), numeros.sorted())
        assertEquals(23L, db.sales().nextNumber("T"))
        esperaError<ErrorCuenta.NoEncontrado> { ventas.siguienteNumero("R") }
    }

    @Test
    fun `una venta se guarda con su pago y su fila en la outbox`() = runBlocking<Unit> {
        val venta = ventaDePrueba()

        ventas.registrar(venta)

        assertEquals(venta, ventas.venta(venta.id))
        val guardada = db.sales().findById(venta.id)!!
        assertEquals("T-000001", guardada.ticketNumber)
        assertEquals(1100L, guardada.totalCents)
        assertEquals(guardada.totalCents, guardada.subtotalCents + guardada.vatCents)
        assertNull(guardada.shiftId)
        assertEquals("pending", guardada.syncState)
        val pago = db.sales().paymentsOf(venta.id).single()
        assertEquals("EFECTIVO", pago.method)
        assertEquals(2000L, pago.cashGivenCents)
        assertEquals(900L, pago.cashChangeCents)
        assertEquals(1, db.outbox().countByType("sale"))
    }

    @Test
    fun `si algo falla dentro de la transacción no queda ni venta ni número gastado`() = runBlocking<Unit> {
        val resultado = runCatching {
            tx.ejecutar {
                val numero = ventas.siguienteNumero("T")
                ventas.registrar(ventaDePrueba(numero = numero))
                error("Se ha caído la luz")
            }
        }

        assertTrue(resultado.isFailure)
        assertEquals(1L, db.sales().nextNumber("T"))
        assertEquals(0, db.sales().countSales())
        assertEquals(0, db.outbox().count())
    }

    @Test
    fun `dos ventas con el mismo número de serie no caben y la segunda no deja rastro`() = runBlocking<Unit> {
        ventas.registrar(ventaDePrueba(id = "venta-1", numero = 1))

        val resultado = runCatching { ventas.registrar(ventaDePrueba(id = "venta-2", numero = 1)) }

        assertTrue(resultado.isFailure)
        assertNull(db.sales().findById("venta-2"))
        assertEquals(1, db.sales().countSales())
        assertEquals(1, db.outbox().countByType("sale"))
    }

    @Test
    fun `las completadas de un intervalo dejan fuera las ventas en otro estado`() = runBlocking<Unit> {
        ventas.registrar(ventaDePrueba(id = "venta-1", numero = 1))
        val segunda = ventaDePrueba(id = "venta-2", numero = 2)
        ventas.registrar(segunda.copy(lineas = segunda.lineas.map { it.copy(id = "v2-${it.id}") }))
        db.openHelper.writableDatabase.execSQL("UPDATE sales SET status = 'voided' WHERE id = 'venta-2'")
        assertEquals(setOf("venta-1", "venta-2"), ventas.ventasEntre(Ejemplos.T0, Ejemplos.T0 + 1).map { it.id }.toSet())
        assertEquals(listOf("venta-1"), ventas.completadasEntre(Ejemplos.T0, Ejemplos.T0 + 1).map { it.id })
        assertEquals(emptyList<Venta>(), ventas.completadasEntre(Ejemplos.T0 + 1, Ejemplos.T0 + 2))
    }

    @Test
    fun `quién abrió cada cuenta se lee de una vez, también con más ids de los que caben en una consulta`() = runBlocking<Unit> {
        cuentas.insertar(Ejemplos.mesaI1())
        cuentas.insertar(Ejemplos.barra().copy(abiertaPor = es.laterraza.tpv.domain.cuenta.Actor("emp-paco", "movil-1")))
        val ids = listOf("cuenta-1", "cuenta-b") + (1..2500).map { "no-existe-$it" }
        assertEquals(mapOf("cuenta-1" to Ejemplos.ACTOR.empleadoId, "cuenta-b" to "emp-paco"), cuentas.quienAbrio(ids))
        assertEquals(emptyMap<String, String>(), cuentas.quienAbrio(emptyList()))
    }

    // --- Catálogo y auditoría ---

    @Test
    fun `la carta, la sala y los motivos de la base son los de los ejemplos`() = runBlocking<Unit> {
        assertEquals(Ejemplos.SECRETO, catalogo.producto(Ejemplos.SECRETO.id))
        assertNull(catalogo.producto("no-existe"))
        val carta = catalogo.observarCarta().first()
        assertEquals(listOf(Ejemplos.CANA), carta.productosDe("fam-bebidas"))
        assertEquals(listOf("fam-bebidas", "fam-varios", "fam-carnes"), carta.familias.map { it.id })

        val sala = catalogo.observarSala().first()
        assertEquals(listOf(Ejemplos.I1), sala.mesasDe(Ejemplos.INTERIOR.id))
        assertEquals(Ejemplos.BARRA, catalogo.zonaBarra())
        assertEquals(Ejemplos.I1, catalogo.mesa(Ejemplos.I1.id))

        assertEquals(Ejemplos.PASES, catalogo.pases())
        assertEquals(Ejemplos.PUESTOS, catalogo.puestos())
        assertEquals(Ejemplos.OTRO, catalogo.motivoAnulacion(Ejemplos.OTRO.id))
        assertEquals(Ejemplos.MOTIVOS, catalogo.motivosAnulacion())
    }

    @Test
    fun `un evento de auditoría vuelve con sus datos`() = runBlocking<Unit> {
        val evento = EventoAuditoria(
            id = "ev-1", ts = Ejemplos.T0, empleadoId = "emp-encargado", dispositivoId = "core",
            tipo = TipoEvento.LINEA_ANULADA, tipoEntidad = TipoEntidad.CUENTA, entidadId = "cuenta-1",
            motivo = "vr-rotura", datos = mapOf("linea" to "l-1", "producto" to "Caña", "gastado" to "true"),
        )

        auditoria.registrar(evento)

        assertEquals(listOf(evento), auditoria.eventosDe(TipoEntidad.CUENTA, "cuenta-1"))
        assertEquals(emptyList<EventoAuditoria>(), auditoria.eventosDe(TipoEntidad.CUENTA, "otra"))
    }

    @Test
    fun `quitar datos personales solo borra esas claves de los eventos de esa entidad`() = runBlocking<Unit> {
        val alta = EventoAuditoria(
            id = "ev-alta", ts = Ejemplos.T0, empleadoId = "emp-encargado", dispositivoId = "core",
            tipo = TipoEvento.CLIENTE_DADO_DE_ALTA, tipoEntidad = TipoEntidad.CLIENTE, entidadId = "c-paco",
            motivo = null, datos = mapOf("nombre" to "Paco", "apodo" to "El del coche", "otro" to "x"),
        )
        val sinNombre = alta.copy(id = "ev-baja", tipo = TipoEvento.CLIENTE_BAJA, datos = emptyMap())
        val deAna = alta.copy(id = "ev-ana", entidadId = "c-ana", datos = mapOf("nombre" to "Ana"))
        listOf(alta, sinNombre, deAna).forEach { auditoria.registrar(it) }

        assertEquals(1, auditoria.quitarDatosPersonales(TipoEntidad.CLIENTE, "c-paco", setOf("nombre", "apodo")))

        assertEquals(
            listOf(alta.copy(datos = mapOf("otro" to "x")), sinNombre),
            auditoria.eventosDe(TipoEntidad.CLIENTE, "c-paco"),
        )
        assertEquals(listOf(deAna), auditoria.eventosDe(TipoEntidad.CLIENTE, "c-ana"))
        assertEquals(0, auditoria.quitarDatosPersonales(TipoEntidad.CLIENTE, "c-paco", setOf("nombre", "apodo")))
    }
}
