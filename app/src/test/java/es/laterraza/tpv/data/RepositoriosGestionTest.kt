package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.DarDeBajaPlato
import es.laterraza.tpv.application.web.ArmarCartaPublica
import es.laterraza.tpv.application.gestion.GuardarPlato
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.repo.RoomGestionSalaRepository
import es.laterraza.tpv.data.repo.RoomOfertasRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Zona
import java.time.DayOfWeek
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoriosGestionTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `el calendario de partida y sus no disponibles`() = runBlocking<Unit> {
        val repo = RoomCalendarioRepository(db)
        val cal = repo.calendario()
        assertEquals(listOf("Comidas", "Cenas", "Fuera de servicio"), cal.franjas.map { it.nombre })
        assertEquals(DayOfWeek.entries.toSet(), cal.franja("franja-comidas")!!.dias)
        repo.cambiarNoDisponible("franja-cenas", "x", true)
        assertEquals(setOf("x"), repo.calendario().franja("franja-cenas")!!.noDisponibles)
        repo.cambiarNoDisponible("franja-cenas", "x", false)
        assertEquals(emptySet<String>(), repo.observar().first().franja("franja-cenas")!!.noDisponibles)
        repo.guardarFranja(cal.franja("franja-cenas")!!.copy(nombre = "Noches"))
        assertEquals("Noches", repo.calendario().franja("franja-cenas")!!.nombre)
    }

    @Test
    fun `agotados y ajustes`() = runBlocking<Unit> {
        val agotados = RoomAgotadosRepository(db)
        agotados.marcar(Agotado("a", "p", 0, 100, "emp-camarero"))
        assertEquals("a", agotados.vigente("p", 10)?.id)
        assertEquals(1, agotados.observarVigentes(10).first().size)
        agotados.quitar("a", 20, "emp-encargado")
        assertNull(agotados.vigente("p", 30))

        val ajustes = RoomAjustesRepository(db)
        assertEquals("1", ajustes.valor("waiters_can_mark_sold_out"))
        ajustes.guardar("waiters_can_mark_sold_out", "0")
        assertEquals("0", ajustes.observar("waiters_can_mark_sold_out").first())
    }

    @Test
    fun `las ofertas del día se guardan, caducan y se cierran sin borrarse`() = runBlocking<Unit> {
        val ofertas = RoomOfertasRepository(db)
        val o = OfertaDelDia("o", "p", 0, 100, "emp-encargado")
        ofertas.marcar(o)
        assertEquals(o, ofertas.vigente("p", 99))
        assertNull(ofertas.vigente("p", 100))
        assertNull(ofertas.vigente("otro", 10))
        assertEquals(listOf(o), ofertas.observarVigentes(10).first())
        assertTrue(ofertas.observarVigentes(100).first().isEmpty())
        ofertas.quitar("o", 20, "emp-encargado")
        ofertas.quitar("o", 25, "otro") // ya cerrada: no cambia
        assertNull(ofertas.vigente("p", 30))
        assertTrue(ofertas.observarVigentes(10).first().isEmpty())
        val fila = db.openHelper.readableDatabase.query("SELECT cleared_ts, cleared_by FROM daily_offers WHERE id = 'o'")
            .use { it.moveToFirst(); it.getLong(0) to it.getString(1) }
        assertEquals(20L to "emp-encargado", fila)
    }

    @Test
    fun `si falla el apunte de la retirada, ni el plato ni su oferta cambian`() = runBlocking<Unit> {
        val reloj = FakeReloj()
        val sesion = SesionEncargado(reloj, Ejemplos.ACTOR).also { it.abrir() }
        val gestion = RoomGestionCartaRepository(db)
        val ofertas = RoomOfertasRepository(db)
        val plato = gestion.carta().platos.first { it.producto.id == "prod-secreto" }.producto.copy(fueraDeCarta = true)
        gestion.guardarPlato(plato)
        ofertas.marcar(OfertaDelDia("o", plato.id, reloj.ts, reloj.ts + 1_000, "emp-encargado"))
        val auditoria = object : AuditLog by RoomAuditLog(db) {
            override suspend fun registrar(evento: EventoAuditoria) =
                if (evento.tipo == TipoEvento.OFERTA_RETIRADA) error("no se puede apuntar") else RoomAuditLog(db).registrar(evento)
        }
        val baja = DarDeBajaPlato(
            RoomTransaccion(db), gestion, sesion, auditoria, reloj, FakeIds("b"), RoomOrderRepository(db, reloj), RoomCatalogRepository(db), ofertas,
        )
        assertTrue(runCatching { baja(plato.id) }.exceptionOrNull() is IllegalStateException)
        assertTrue(gestion.carta().platos.first { it.producto.id == plato.id }.activo)
        assertEquals("o", ofertas.vigente(plato.id, reloj.ts)?.id)
        assertTrue(RoomAuditLog(db).recientes(10).none { it.tipo == TipoEvento.PRODUCTO_BAJA })
    }

    @Test
    fun `lo que se da de baja o se oculta desaparece de la carta pública`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val armar = ArmarCartaPublica(
            RoomCatalogRepository(db), RoomCalendarioRepository(db), RoomAgotadosRepository(db), RoomOfertasRepository(db),
            FakeReloj(), ZoneId.of("Europe/Madrid"),
        )
        suspend fun carta() = armar().familias.map { f -> f.nombre to f.productos.map { p -> p.nombre to p.formatos.map { it.nombre } } }
        val bebidas = "Bebidas" to listOf("Caña" to listOf("Caña"))
        val varios = "Varios" to listOf("Ensalada mixta" to listOf("Unidad"))
        assertEquals(listOf(bebidas, varios, "Carnes" to listOf("Secreto ibérico" to listOf("Plato", "Ración"))), carta())

        val secreto = gestion.carta().platos.first { it.producto.id == "prod-secreto" }.producto
        gestion.guardarPlato(secreto.copy(formatos = secreto.formatos.filter { it.nombre == "Plato" }))
        assertEquals(listOf(bebidas, varios, "Carnes" to listOf("Secreto ibérico" to listOf("Plato"))), carta())

        gestion.activarPlato("prod-secreto", false)
        assertEquals(listOf(bebidas, varios), carta())

        gestion.activarFamilia("fam-varios", false)
        assertEquals(listOf(bebidas), carta())

        gestion.guardarFamilia(gestion.carta().familias.first { it.familia.id == "fam-bebidas" }.familia.copy(enWeb = false))
        assertEquals(emptyList<Any>(), carta())
    }

    @Test
    fun `editar un plato cambia sus formatos y alérgenos sin borrar filas`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val plato = gestion.carta().platos.first().producto
        val nuevo = plato.copy(
            nombre = plato.nombre + " editado",
            formatos = listOf(plato.formatos.first().copy(nombre = "Media")),
            alergenos = setOf(Alergeno("GLUTEN")),
        )
        gestion.guardarPlato(nuevo)
        val leido = RoomCatalogRepository(db).producto(plato.id)!!
        assertEquals(nuevo.nombre, leido.nombre)
        assertEquals(listOf("Media"), leido.formatos.map { it.nombre })
        assertEquals(setOf(Alergeno("GLUTEN")), leido.alergenos)

        gestion.guardarPlato(nuevo.copy(alergenos = emptySet()))
        assertEquals(emptySet<Alergeno>(), RoomCatalogRepository(db).producto(plato.id)!!.alergenos)
        val inactivos = db.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM product_allergens WHERE product_id = ? AND is_active = 0", arrayOf(plato.id))
            .use { it.moveToFirst(); it.getInt(0) }
        assertEquals(1, inactivos) // la fila sigue, inactiva

        gestion.activarPlato(plato.id, false)
        assertNull(RoomCatalogRepository(db).producto(plato.id))
        assertFalse(gestion.carta().platos.first { it.producto.id == plato.id }.activo)
    }

    @Test
    fun `un plato sin formatos activos sigue a la vista y se puede recuperar`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val plato = gestion.carta().platos.first().producto
        db.openHelper.writableDatabase.execSQL("UPDATE product_formats SET is_active = 0 WHERE product_id = ?", arrayOf(plato.id))
        assertNull(RoomCatalogRepository(db).producto(plato.id)) // el camarero no lo ve
        val visto = gestion.carta().platos.first { it.producto.id == plato.id }.producto
        assertEquals(plato.formatos.map { it.id }, visto.formatos.map { it.id })
        assertEquals(plato.id, gestion.observar().first().platos.first { it.producto.id == plato.id }.producto.id)
        gestion.guardarPlato(visto) // al guardar, sus formatos vuelven a estar activos
        assertEquals(plato.formatos.map { it.id }, RoomCatalogRepository(db).producto(plato.id)!!.formatos.map { it.id })
    }

    @Test
    fun `un formato de otro plato no se reasigna ni siquiera dado de baja`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val (a, b) = gestion.carta().platos.map { it.producto }.take(2)
        val ajeno = b.formatos.first()
        db.openHelper.writableDatabase.execSQL("UPDATE product_formats SET is_active = 0 WHERE id = ?", arrayOf(ajeno.id))
        val error = try {
            gestion.guardarPlato(a.copy(formatos = a.formatos + ajeno.copy(productoId = a.id)))
            null
        } catch (x: ErrorCuenta.DatosNoValidos) { x }
        assertEquals("formato.${a.formatos.size}", error!!.errores.single().campo)
        val dueno = db.openHelper.readableDatabase.query("SELECT product_id FROM product_formats WHERE id = ?", arrayOf(ajeno.id))
            .use { it.moveToFirst(); it.getString(0) }
        assertEquals(b.id, dueno)
    }

    @Test
    fun `registro reciente y última venta`() = runBlocking<Unit> {
        assertEquals(emptyList<Any>(), RoomAuditLog(db).recientes(5))
        assertNull(RoomSaleRepository(db).ultimaVentaTs())
    }

    @Test
    fun `renombrar un maestro cambia la copia en los formatos`() = runBlocking<Unit> {
        val repo = RoomGestionCartaRepository(db)
        val plato = repo.carta().nombresFormato.first { it.id == "fn-plato" }
        repo.guardarNombreFormato(plato.copy(nombre = "Ración grande"))
        val carta = repo.carta()
        assertEquals("Ración grande", carta.nombresFormato.first { it.id == "fn-plato" }.nombre)
        assertTrue(carta.platos.flatMap { it.producto.formatos }.filter { it.nombreId == "fn-plato" }.all { it.nombre == "Ración grande" })
    }

    @Test
    fun `dar de baja un maestro lo deja en la lista`() = runBlocking<Unit> {
        val repo = RoomGestionCartaRepository(db)
        repo.activarNombreFormato("fn-tapa", false)
        assertFalse(repo.nombresFormato().first { it.id == "fn-tapa" }.activo)
    }

    @Test
    fun `la sala de gestión trae también lo dado de baja`() = runBlocking<Unit> {
        val repo = RoomGestionSalaRepository(db)
        repo.insertarZona(Zona("z-ter", "Terraza", tieneMesas = true, orden = 9))
        repo.insertarMesa(Mesa("m-t1", "z-ter", "T1", 2, 1))
        repo.activarMesa("m-t1", false)
        repo.actualizarZona(Zona("z-ter", "Patio", tieneMesas = false, orden = 4))
        val sala = repo.observar().first()
        val ter = sala.zona("z-ter")!!
        assertEquals("Patio", ter.zona.nombre)
        assertEquals(4, ter.zona.orden)
        assertTrue("has_tables no cambia", ter.zona.tieneMesas)
        assertFalse(sala.mesa("m-t1")!!.activa)
        assertEquals(sala, repo.sala())
    }

    @Test
    fun `renombrar una mesa cambia solo sus cuentas abiertas`() = runBlocking<Unit> {
        val cuentas = RoomOrderRepository(db, FakeReloj())
        cuentas.insertar(Cuenta.deMesa("vieja", Ejemplos.I1, 2, Ejemplos.T0, Ejemplos.ACTOR))
        db.openHelper.writableDatabase.execSQL("UPDATE orders SET status = 'COBRADA' WHERE id = 'vieja'")
        cuentas.insertar(Cuenta.deMesa("abierta", Ejemplos.I1, 2, Ejemplos.T0, Ejemplos.ACTOR))
        val antes = cuentas.cuenta("abierta")!!.version

        RoomGestionSalaRepository(db).actualizarMesa(Ejemplos.I1.copy(nombre = "I9"))

        assertEquals("I9", cuentas.cuenta("abierta")!!.mesaNombre)
        assertEquals(antes + 1, cuentas.cuenta("abierta")!!.version)
        assertEquals("I1", cuentas.cuenta("vieja")!!.mesaNombre)
        assertEquals("I9", db.catalog().table(Ejemplos.I1.id)!!.name)
    }

    @Test
    fun `renombrar una mesa no cambia el ticket de una cuenta ya cobrada`() = runBlocking<Unit> {
        val sala = RoomGestionSalaRepository(db)
        val t4 = Mesa("m-t4", Ejemplos.INTERIOR.id, "T4", 4, 5)
        sala.insertarMesa(t4)
        val cuentas = RoomOrderRepository(db, FakeReloj())
        val ventas = RoomSaleRepository(db)
        val abierta = Cuenta.deMesa("cuenta-t4", t4, 2, Ejemplos.T0, Ejemplos.ACTOR)
            .let { it.copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA).copy(estado = EstadoLinea.SERVIDA))) }
        cuentas.insertar(abierta)
        val cobrada = abierta.cobrar("venta-t4", Ejemplos.T0)
        ventas.registrar(Venta.deCuenta(cobrada, "venta-t4", "T", 1, Ejemplos.T0, Ejemplos.ACTOR, Pago.efectivo(cobrada.total(), Cents.of(20)), Ejemplos.ids()))
        cuentas.actualizar(cobrada, abierta.version)

        sala.actualizarMesa(t4.copy(nombre = "T10"))

        val reloj = FakeReloj(Ejemplos.T0)
        val tickets = ConsultarTickets(ventas, cuentas, RoomCatalogRepository(db), reloj).delDia().tickets
        assertEquals(listOf("Mesa T4"), tickets.map { it.donde })
        assertEquals("T10", RoomCatalogRepository(db).mesa("m-t4")!!.nombre)
    }

    @Test
    fun `si falla la referencia no queda el producto`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val sesion = SesionEncargado(reloj, Ejemplos.ACTOR).also { it.abrir() }
        val stock = RoomStockRepository(db)
        stock.insertar(ProductoStock("st-cerveza", "Cerveza", UnidadStock.UD, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
        val gestion = RoomGestionCartaRepository(db)
        val escandallos = object : EscandallosRepository by RoomEscandallosRepository(db) {
            override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) = error("no se puede guardar")
        }
        val guardar = GuardarPlato(
            RoomTransaccion(db), gestion, sesion, RoomAuditLog(db), reloj, FakeIds("g"), RoomOrderRepository(db, reloj),
            RoomCatalogRepository(db), escandallos, stock, RoomOfertasRepository(db),
        )
        val antes = gestion.carta().platos.map { it.producto.id }
        val viejo = gestion.carta().platos.first().producto
        val (uno, dos) = gestion.carta().nombresFormato.filter { it.activo }
        val nuevo = BorradorPlato(
            null, "Presa", viejo.familiaId, viejo.puestoId, viejo.paseId, 10,
            listOf(
                BorradorFormato(null, uno.id, "9", referencia = listOf(LineaEscandallo("st-cerveza", Milesimas(1_000)))),
                BorradorFormato(null, dos.id, "15", referencia = listOf(LineaEscandallo("st-cerveza", Milesimas(2_000)))),
            ),
            emptySet(),
        )

        try {
            guardar(nuevo)
            fail("tenía que fallar")
        } catch (_: IllegalStateException) {
        }

        assertEquals(antes, gestion.carta().platos.map { it.producto.id })
        val formatos = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM product_formats").use { it.moveToFirst(); it.getInt(0) }
        assertEquals(gestion.carta().platos.sumOf { it.producto.formatos.size }, formatos)
        assertTrue(RoomAuditLog(db).recientes(5).none { it.tipo == TipoEvento.PRODUCTO_CREADO })
    }

    @Test
    fun `quitar un formato y volver a añadirlo igual en un solo guardado guarda el formato nuevo con su referencia`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val sesion = SesionEncargado(reloj, Ejemplos.ACTOR).also { it.abrir() }
        val stock = RoomStockRepository(db)
        stock.insertar(ProductoStock("st-cerveza", "Cerveza", UnidadStock.UD, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
        val gestion = RoomGestionCartaRepository(db)
        val escandallos = RoomEscandallosRepository(db)
        val guardar = GuardarPlato(
            RoomTransaccion(db), gestion, sesion, RoomAuditLog(db), reloj, FakeIds("g"), RoomOrderRepository(db, reloj),
            RoomCatalogRepository(db), escandallos, stock, RoomOfertasRepository(db),
        )
        // La base de pruebas trae formatos con nombres que el maestro de referencia no tiene.
        val plato = gestion.carta().platos.first().producto
        plato.formatos.filter { f -> gestion.nombresFormato().none { it.id == f.nombreId } }
            .forEach { gestion.guardarNombreFormato(NombreFormato(it.nombreId, it.nombre, 90 + it.orden)) }
        val viejo = plato.formatos.first()
        val referencia = listOf(LineaEscandallo("st-cerveza", Milesimas(1_000)))
        val b = BorradorPlato.desde(plato)

        // Mismo nombre y mismo precio, pero es otro formato: sin id.
        val p = guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(id = null, referencia = referencia) else f }))

        val nuevo = p.formatos.first()
        assertTrue(nuevo.id != viejo.id)
        assertEquals(referencia, escandallos.escandallo(nuevo.id))
        assertEquals(
            p.formatos.map { it.id },
            gestion.carta().platos.first { it.producto.id == plato.id }.producto.formatos.map { it.id },
        )
    }

    @Test
    fun `el rendimiento de la referencia se guarda y se relee, y lo de antes se lee al 100`() = runBlocking<Unit> {
        val stock = RoomStockRepository(db)
        listOf("st-patata" to "Patata", "st-aceite" to "Aceite").forEach { (id, nombre) ->
            stock.insertar(ProductoStock(id, nombre, UnidadStock.KG, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
        }
        val escandallos = RoomEscandallosRepository(db)
        val lineas = listOf(LineaEscandallo("st-patata", Milesimas(250), 800), LineaEscandallo("st-aceite", Milesimas(15)))
        escandallos.guardar("fmt-ensalada", lineas)
        assertEquals(lineas, escandallos.escandallo("fmt-ensalada"))
        assertEquals(mapOf("fmt-ensalada" to lineas), escandallos.todos())

        // Como las escribía la versión anterior: sin decir el rendimiento.
        db.openHelper.writableDatabase.execSQL("INSERT INTO recipe_lines (format_id, stock_product_id, qty_milli) VALUES ('fmt-cana', 'st-patata', 200)")
        assertEquals(listOf(LineaEscandallo("st-patata", Milesimas(200), 1_000)), escandallos.escandallo("fmt-cana"))
    }

    @Test
    fun `la descripción, las marcas y la familia en la web se guardan y se releen`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val carta = gestion.carta()
        val plato = carta.platos.first().producto.copy(descripcion = "Con patatas", fueraDeCarta = true, alergenosRevisados = true)
        val familia = carta.familias.first().familia.copy(enWeb = false)
        gestion.guardarPlato(plato)
        gestion.guardarFamilia(familia)

        assertEquals(plato, gestion.carta().platos.first { it.producto.id == plato.id }.producto)
        assertEquals(plato, RoomCatalogRepository(db).producto(plato.id))
        assertEquals(familia, gestion.carta().familias.first { it.familia.id == familia.id }.familia)
    }
}
