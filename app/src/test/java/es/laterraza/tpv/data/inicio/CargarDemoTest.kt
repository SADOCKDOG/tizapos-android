package es.laterraza.tpv.data.inicio

import android.app.Application
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeCodificadorPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.cuenta.AltaCliente
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.application.gestion.GuardarFranja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.inicio.BarDemo
import es.laterraza.tpv.application.inicio.CargarDemo
import es.laterraza.tpv.application.inicio.FuenteDemo
import es.laterraza.tpv.application.inicio.PIN_DEMO
import es.laterraza.tpv.application.inicio.SinEstrenar
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.personal.AltaEmpleado
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.copias.CambioDeBase
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.repo.RoomMaestrosStockRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.bajoMinimos
import es.laterraza.tpv.domain.money.Cents
import java.io.File
import java.time.DayOfWeek
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El bar de ejemplo, con los ficheros y la base de verdad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CargarDemoTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking { DatosDeReferencia.cargar(db); DatosDeReferencia.asegurarBarra(db) }
    }

    @After
    fun cerrar() = db.close()

    private inner class Mundo(fuente: FuenteDemo = FuenteDemoAssets(app, db)) {
        val reloj = FakeReloj(Ejemplos.T0)
        val ids = FakeIds("d")
        val sesion = SesionEncargado(reloj, Ejemplos.ACTOR)
        val tx = RoomTransaccion(db)
        val ajustes = RoomAjustesRepository(db)
        val auditoria = RoomAuditLog(db)
        val pin = FakeAlmacenPin().also { it.pin = null }
        val stock = RoomStockRepository(db)
        val maestros = RoomMaestrosStockRepository(db)
        val escandallos = RoomEscandallosRepository(db)
        val emisores = RoomEmisorRepository(db)
        val empleados = RoomEmpleadosRepository(db)
        val clientes = RoomCuentasClienteRepository(db)
        val calendario = RoomCalendarioRepository(db)
        val carta = RoomGestionCartaRepository(db)
        val jornada = JornadaDeNegocio(ajustes, reloj, RelojDelSistema.ZONA_BAR)
        val sinEstrenar = SinEstrenar(pin, CajaSinDatosRoom(app, db))
        val cargar = CargarDemo(
            tx, ajustes, sinEstrenar, fuente, sesion,
            GuardarEmisor(tx, emisores, sesion, auditoria, reloj, ids),
            AltaEmpleado(tx, empleados, FakeCodificadorPin(), jornada, sesion, auditoria, reloj, ids),
            AltaCliente(tx, clientes, sesion, auditoria, reloj, ids),
            AltaProductoStock(tx, stock, maestros, jornada, sesion, auditoria, reloj, ids),
            GuardarFranja(tx, calendario, sesion, auditoria, reloj, ids),
            maestros, escandallos, calendario, CrearPin(pin, sesion, auditoria, reloj, ids), pin,
        )
    }

    /** Ni un producto, ni un género, ni un evento del Registro. */
    private suspend fun vacia() = db.withTransaction {
        db.query("SELECT (SELECT COUNT(*) FROM products) + (SELECT COUNT(*) FROM stock_products) + (SELECT COUNT(*) FROM audit_events)", null)
            .use { it.moveToFirst(); it.getInt(0) } == 0
    }

    @Test
    fun `carga el bar entero, marcado como demostración`() = runBlocking<Unit> {
        val m = Mundo()
        assertTrue(m.sinEstrenar())

        m.cargar()

        assertTrue(m.ajustes.esDemo())
        assertEquals(PIN_DEMO, m.pin.pin)
        assertFalse(m.sinEstrenar())
        assertFalse("la sesión de cargar no se queda abierta", m.sesion.activa())
        assertEquals(79, m.carta.carta().platos.size)
        assertEquals(46, m.stock.todos().size)
        assertEquals(10, db.catalog().allTables().size)
        val e = m.emisores.vigente()!!
        assertEquals("Bar La Terraza", e.nombreComercial)
        assertEquals("Titular de Ejemplo", e.titular)
        assertEquals("00000000T", e.nif)
        assertEquals(setOf("Ana", "Luis"), m.empleados.todos().filter { it.activo && it.tienePin }.map { it.nombre }.toSet())
        assertEquals("sin alérgenos inventados", 0, m.carta.carta().platos.count { it.producto.alergenos.isNotEmpty() })
    }

    @Test
    fun `bebidas, pizzas y montaos llevan referencia, con todos los costes puestos`() = runBlocking<Unit> {
        val m = Mundo()
        m.cargar()

        val refs = m.escandallos.todos()
        val stock = m.stock.todos().associateBy { it.id }
        val conReferencia = m.carta.carta().platos.map { it.producto }.filter { p ->
            p.id.startsWith("pizza-") || p.id.startsWith("montao-") || p.familiaId in setOf("fam-cervezas", "fam-refrescos", "fam-vinos", "fam-cafeteria", "fam-copas")
        }
        assertEquals(34, conReferencia.size)
        conReferencia.flatMap { it.formatos }.forEach { f -> assertTrue("${f.id} sin referencia", refs[f.id].orEmpty().isNotEmpty()) }
        assertTrue(refs.values.flatten().all { stock.getValue(it.productoStockId).coste.value > 0 })
        assertEquals(setOf("Pan de montao", "Pizza Tonno"), stock.values.filter { bajoMinimos(m.stock.existencias(it.id), it.minimo) }.map { it.nombre }.toSet())
    }

    @Test
    fun `hay cocina a cualquier hora`() = runBlocking<Unit> {
        val m = Mundo()
        m.cargar()

        val normales = m.calendario.calendario().normales
        assertTrue(normales.all { it.conCocina && it.dias == DayOfWeek.entries.toSet() })
        assertEquals(24 * 60, normales.sumOf { it.duracionMin })
    }

    @Test
    fun `si algo falla no queda nada, y la caja sigue sin estrenar`() = runBlocking<Unit> {
        val buena = FuenteDemoAssets(app, db)
        val rota = object : FuenteDemo by buena {
            override suspend fun bar(): BarDemo = buena.bar().let { b -> b.copy(stock = b.stock + b.stock.last()) }
        }
        val m = Mundo(rota)

        assertThrows(Exception::class.java) { runBlocking { m.cargar() } }

        assertTrue(vacia())
        assertNull(m.ajustes.valor(Ajuste.DEMO))
        assertNull(m.pin.pin)
        assertFalse(m.sesion.activa())
        assertTrue(m.sinEstrenar())
    }

    @Test
    fun `en una caja con PIN o con datos no se carga`() = runBlocking<Unit> {
        val conPin = Mundo().also { it.pin.pin = "4321" }
        assertThrows(Exception::class.java) { runBlocking { conPin.cargar() } }
        assertTrue(vacia())
        assertEquals("4321", conPin.pin.pin)

        db.catalog().insertAreas(listOf(DiningAreaEntity("z", "Sala", hasTables = true, sortOrder = 1)))
        db.catalog().insertTables(listOf(TableEntity("t", "z", "1", seats = 2, sortOrder = 1)))
        val conMesas = Mundo()
        assertFalse(conMesas.sinEstrenar())
        assertThrows(Exception::class.java) { runBlocking { conMesas.cargar() } }
        assertTrue(vacia())
        assertFalse(conMesas.ajustes.esDemo())
    }

    @Test
    fun `todo lo que identifica a alguien es inventado`() = runBlocking<Unit> {
        val b = FuenteDemoAssets(app, db).bar()

        assertEquals(BorradorEmisor("Bar La Terraza", "Titular de Ejemplo", "00000000T", "Calle de Ejemplo, 1", "00000 Ejemplo", "600 000 000"), b.emisor)
        assertEquals(listOf("Ana", "Luis"), b.camareros.map { it.nombre })
        assertEquals(listOf("Peña de ejemplo", "Cliente de ejemplo"), b.clientes)
        // Ningún número largo (teléfono, código postal, NIF) fuera del emisor inventado.
        val texto = listOf("demo/carta.json", "demo/bar.json").joinToString { f -> app.assets.open(f).bufferedReader().use { it.readText() } }
        assertEquals(setOf("00000000", "00000"), Regex("\\d{5,}").findAll(texto).map { it.value }.toSet())
    }

    @Test
    fun `cualquier dato de un bar deja la caja estrenada, aunque no haya carta ni PIN`() = runBlocking<Unit> {
        val datos: Map<String, suspend (Mundo) -> Unit> = mapOf(
            "datos del bar" to { m -> GuardarEmisor(m.tx, m.emisores, m.sesion, m.auditoria, m.reloj, m.ids)(BorradorEmisor("Bar", "Ana Pérez", "12345678Z")) },
            "empleado" to { m -> AltaEmpleado(m.tx, m.empleados, FakeCodificadorPin(), m.jornada, m.sesion, m.auditoria, m.reloj, m.ids)("Eva", "1111", "1111") },
            "cliente" to { m -> AltaCliente(m.tx, m.clientes, m.sesion, m.auditoria, m.reloj, m.ids)("Vecina") },
            "inventario" to { m ->
                val familia = m.maestros.todos(TipoMaestroStock.FAMILIA).first().id
                AltaProductoStock(m.tx, m.stock, m.maestros, m.jornada, m.sesion, m.auditoria, m.reloj, m.ids)("Sal", UnidadStock.KG, Cents(50), Milesimas(1_000), null, familia)
            },
        )
        for ((que, guardar) in datos) {
            cerrar()
            abrir()
            val m = Mundo()
            assertTrue(m.sinEstrenar())
            m.sesion.abrir()
            guardar(m)
            m.sesion.cerrar()

            assertFalse(que, m.sinEstrenar())
            assertThrows(que, Exception::class.java) { runBlocking { m.cargar() } }
            assertFalse(que, m.ajustes.esDemo())
        }
    }

    @Test
    fun `un apagado apuntado solo no estrena la caja, pero una copia lista para entrar sí`() = runBlocking<Unit> {
        val m = Mundo()
        m.auditoria.registrar(nuevoEvento(m.ids, m.reloj.ahora(), Ejemplos.ACTOR, TipoEvento.CAJA_APAGADA, TipoEntidad.TABLET, "caja", emptyMap()))
        assertTrue(m.sinEstrenar())

        // Como la deja `RestauracionSqlcipher.preparar`: en la carpeta de esa copia.
        val dir = File(app.cacheDir, CambioDeBase.DIRECTORIO)
        val copia = File(dir, "una-copia").also { it.mkdirs() }
        assertTrue("sin la marca no está lista", m.sinEstrenar())
        File(copia, CambioDeBase.LISTO).createNewFile()
        assertFalse(m.sinEstrenar())
        assertThrows(Exception::class.java) { runBlocking { m.cargar() } }
        dir.deleteRecursively()
    }

    @Test
    fun `al ejemplo le repone el PIN si le falta, y a otra caja no le pone ninguno`() = runBlocking<Unit> {
        val m = Mundo()
        assertFalse(m.cargar.ponerPin())
        assertNull(m.pin.pin)

        m.cargar()
        m.pin.pin = null
        assertTrue(m.cargar.ponerPin())
        assertEquals(PIN_DEMO, m.pin.pin)
        assertFalse(m.sesion.activa())

        m.pin.pin = "9999"
        m.cargar.ponerPin()
        assertEquals("9999", m.pin.pin)
    }
}
