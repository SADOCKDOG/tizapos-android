package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomMaestrosStockRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los maestros de la clasificación del stock y la clasificación de los productos, contra Room. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomMaestrosStockTest {

    private lateinit var db: PosDatabase
    private lateinit var maestros: RoomMaestrosStockRepository
    private lateinit var stock: RoomStockRepository

    @Before
    fun abrir() {
        db = baseEnMemoria()
        maestros = RoomMaestrosStockRepository(db)
        stock = RoomStockRepository(db)
    }

    @After
    fun cerrar() = db.close()

    private fun producto(id: String, nombre: String = "Producto") =
        ProductoStock(id, nombre, UnidadStock.KG, Cents(95), Milesimas(5_000), true, Ejemplos.T0)

    @Test
    fun `las 15 familias sembradas salen en orden`() = runBlocking<Unit> {
        val familias = maestros.todos(TipoMaestroStock.FAMILIA)
        assertEquals(15, familias.size)
        assertEquals("Cervezas", familias.first().nombre)
        assertEquals("Consumibles y limpieza", familias.last().nombre)
        assertEquals((1..15).toList(), familias.map { it.orden })
        assertEquals(true, familias.all { it.activo && it.tipo == TipoMaestroStock.FAMILIA })
    }

    @Test
    fun `las ubicaciones sembradas salen en orden y no hay proveedores`() = runBlocking<Unit> {
        assertEquals(listOf("Almacén", "Cámara", "Congelador", "Barra"), maestros.todos(TipoMaestroStock.UBICACION).map { it.nombre })
        assertEquals(emptyList<MaestroStock>(), maestros.todos(TipoMaestroStock.PROVEEDOR))
    }

    @Test
    fun `inserta y lee un proveedor y observa los cambios`() = runBlocking<Unit> {
        val p = MaestroStock("prov-1", TipoMaestroStock.PROVEEDOR, "Mercadona", 1, true)
        maestros.insertar(p)
        assertEquals(p, maestros.maestro(TipoMaestroStock.PROVEEDOR, "prov-1"))
        assertEquals(listOf(p), maestros.observar(TipoMaestroStock.PROVEEDOR).first())
        assertNull(maestros.maestro(TipoMaestroStock.FAMILIA, "prov-1"))
    }

    @Test
    fun `actualizar con activo falso no borra la fila`() = runBlocking<Unit> {
        val f = maestros.todos(TipoMaestroStock.FAMILIA).first()
        maestros.actualizar(f.copy(nombre = "Cañas", activo = false))
        val leida = maestros.maestro(TipoMaestroStock.FAMILIA, f.id)
        assertNotNull(leida)
        assertEquals(false, leida!!.activo)
        assertEquals("Cañas", leida.nombre)
        assertEquals(15, maestros.todos(TipoMaestroStock.FAMILIA).size)
    }

    @Test
    fun `guarda y lee familia, tipo, proveedor y ubicacion de un producto`() = runBlocking<Unit> {
        val p = producto("st-1").copy(
            familiaId = "fam-stock-01", tipo = TipoArticulo.MERCANCIA, proveedorId = "prov-1", ubicacionId = "loc-barra",
        )
        stock.insertar(p)
        assertEquals(p, stock.producto("st-1"))
    }

    @Test
    fun `un producto sin clasificar se lee sin familia y como materia prima`() = runBlocking<Unit> {
        stock.insertar(producto("st-2"))
        val leido = stock.producto("st-2")!!
        assertNull(leido.familiaId)
        assertEquals(TipoArticulo.MATERIA_PRIMA, leido.tipo)
        assertNull(leido.proveedorId)
        assertNull(leido.ubicacionId)
    }

    @Test
    fun `un tipo desconocido en la base se lee como materia prima`() = runBlocking<Unit> {
        stock.insertar(producto("st-3"))
        db.openHelper.writableDatabase.execSQL("UPDATE stock_products SET kind = 'RARO' WHERE id = 'st-3'")
        assertEquals(TipoArticulo.MATERIA_PRIMA, stock.producto("st-3")!!.tipo)
    }

    @Test
    fun `actualizar un producto guarda su clasificacion`() = runBlocking<Unit> {
        stock.insertar(producto("st-4"))
        val c = producto("st-4").copy(
            familiaId = "fam-stock-03", tipo = TipoArticulo.ELABORACION_PROPIA, proveedorId = null, ubicacionId = "loc-camara",
        )
        stock.actualizar(c)
        assertEquals(c, stock.producto("st-4"))
    }
}
