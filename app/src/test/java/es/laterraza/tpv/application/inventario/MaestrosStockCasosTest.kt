package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import es.laterraza.tpv.ui.core.gestion.queEsMaestroStock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaestrosStockCasosTest {

    private val e = Escenario()
    private val maestros = e.maestrosStock

    private val alta = AltaMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids)
    private val renombrar = RenombrarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids)
    private val baja = BajaMaestroStock(e.tx, maestros, e.stock, e.sesion, e.auditoria, e.reloj, e.ids)
    private val recuperar = RecuperarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids)
    private val ordenar = OrdenarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids)

    private fun eventos(tipo: String) = e.auditoria.eventos.filter { it.tipo == tipo }

    private suspend fun nombres(tipo: TipoMaestroStock) = maestros.todos(tipo).map { it.nombre }

    /** Un producto de stock con la clasificación dada, directo en el puerto. */
    private suspend fun producto(
        nombre: String,
        activo: Boolean = true,
        familiaId: String? = null,
        proveedorId: String? = null,
        ubicacionId: String? = null,
    ) {
        e.stock.insertar(
            ProductoStock(
                "p-$nombre", nombre, UnidadStock.KG, Cents(100), null, activo, e.reloj.ts,
                familiaId = familiaId, proveedorId = proveedorId, ubicacionId = ubicacionId,
            ),
        )
    }

    @Test
    fun `sin el encargado nada se guarda y el permiso es el del stock`() = runTest {
        val id = e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "Makro") }
        val antes = maestros.todos(TipoMaestroStock.PROVEEDOR)
        val eventosAntes = e.auditoria.eventos.size
        assertFalse(e.sesion.activa())
        val error = esperaError<ErrorCuenta.SinPermiso> { alta(TipoMaestroStock.PROVEEDOR, "Otro") }
        assertEquals("No tienes permiso para gestionar el stock", error.message)
        esperaError<ErrorCuenta.SinPermiso> { renombrar(TipoMaestroStock.PROVEEDOR, id, "Otro") }
        esperaError<ErrorCuenta.SinPermiso> { baja(TipoMaestroStock.PROVEEDOR, id) }
        esperaError<ErrorCuenta.SinPermiso> { ordenar(TipoMaestroStock.PROVEEDOR, id, subir = true) }
        e.comoEncargado { baja(TipoMaestroStock.PROVEEDOR, id) }
        esperaError<ErrorCuenta.SinPermiso> { recuperar(TipoMaestroStock.PROVEEDOR, id) }
        assertEquals(antes.map { it.nombre }, nombres(TipoMaestroStock.PROVEEDOR))
        assertFalse(maestros.maestro(TipoMaestroStock.PROVEEDOR, id)!!.activo)
        // Solo el alta y la baja del encargado dejaron huella.
        assertEquals(eventosAntes + 1, e.auditoria.eventos.size)
    }

    @Test
    fun `el alta va al final, recorta el nombre y deja su evento`() = runTest {
        val id = e.comoEncargado { alta(TipoMaestroStock.FAMILIA, "  Postres  ") }
        val m = maestros.maestro(TipoMaestroStock.FAMILIA, id)!!
        assertEquals("Postres", m.nombre)
        assertEquals(16, m.orden)
        assertTrue(m.activo)
        val ev = eventos(TipoEvento.MAESTRO_STOCK_ALTA).single()
        assertEquals(TipoEntidad.MAESTRO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals("FAMILIA", ev.datos["tipo"])
        assertEquals("Postres", ev.datos["nombre"])
    }

    @Test
    fun `un nombre vacío, largo o repetido se rechaza en su tipo, también contra los de baja`() = runTest {
        val vacio = e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.FAMILIA, "   ") }
        assertEquals(listOf("nombre" to "Escribe un nombre."), vacio.errores.map { it.campo to it.texto })
        val largo = e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.FAMILIA, "x".repeat(61)) }
        assertEquals("nombre", largo.errores.single().campo)

        val familia = e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.FAMILIA, "  cervezas ") }
        assertEquals(listOf("nombre" to "Ya existe una familia con ese nombre"), familia.errores.map { it.campo to it.texto })
        val ubicacion = e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.UBICACION, "CÁMARA") }
        assertEquals("Ya existe una ubicación con ese nombre", ubicacion.errores.single().texto)

        val id = e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "Makro") }
        val proveedor = e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.PROVEEDOR, "makro") }
        assertEquals("Ya existe un proveedor con ese nombre", proveedor.errores.single().texto)
        // Contra los de baja también.
        e.comoEncargado { baja(TipoMaestroStock.PROVEEDOR, id) }
        e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { alta(TipoMaestroStock.PROVEEDOR, "Makro") }
        // Otro tipo con el mismo nombre sí vale.
        e.comoEncargado { alta(TipoMaestroStock.UBICACION, "Makro") }
        assertEquals(15, maestros.todos(TipoMaestroStock.FAMILIA).size)
        assertEquals(1, maestros.todos(TipoMaestroStock.PROVEEDOR).size)
    }

    @Test
    fun `renombrar guarda el antes y el después y permite cambiar solo las mayúsculas`() = runTest {
        val id = e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "makro") }
        e.comoEncargado { renombrar(TipoMaestroStock.PROVEEDOR, id, " Makro ") }
        assertEquals("Makro", maestros.maestro(TipoMaestroStock.PROVEEDOR, id)!!.nombre)
        val ev = eventos(TipoEvento.MAESTRO_STOCK_CAMBIADO).single()
        assertEquals(TipoEntidad.MAESTRO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals("PROVEEDOR", ev.datos["tipo"])
        assertEquals("Makro", ev.datos["nombre"])
        assertEquals("makro", ev.datos["antes"])
        assertEquals("Makro", ev.datos["despues"])
    }

    @Test
    fun `renombrar sin cambios no escribe y a un nombre ajeno se rechaza`() = runTest {
        val id = e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "Makro") }
        e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "Dia") }
        e.comoEncargado { renombrar(TipoMaestroStock.PROVEEDOR, id, " Makro") }
        assertTrue(eventos(TipoEvento.MAESTRO_STOCK_CAMBIADO).isEmpty())
        e.comoEncargadoError<ErrorCuenta.DatosNoValidos> { renombrar(TipoMaestroStock.PROVEEDOR, id, "dia") }
        e.comoEncargadoError<ErrorCuenta.NoEncontrado> { renombrar(TipoMaestroStock.PROVEEDOR, "no-existe", "Algo") }
        assertEquals("Makro", maestros.maestro(TipoMaestroStock.PROVEEDOR, id)!!.nombre)
    }

    @Test
    fun `no se da de baja una familia que usa un producto activo y dice cuál`() = runTest {
        val fam = maestros.todos(TipoMaestroStock.FAMILIA).first().id
        producto("Harina", familiaId = fam)
        val uno = e.comoEncargadoError<ErrorCuenta.TransicionInvalida> { baja(TipoMaestroStock.FAMILIA, fam) }
        assertEquals("La usa 1 producto de inventario activo: Harina", uno.message)
        producto("Azúcar", familiaId = fam)
        val dos = e.comoEncargadoError<ErrorCuenta.TransicionInvalida> { baja(TipoMaestroStock.FAMILIA, fam) }
        assertEquals("La usan 2 productos de inventario activos: Azúcar, Harina", dos.message)
        assertTrue(maestros.maestro(TipoMaestroStock.FAMILIA, fam)!!.activo)
        assertTrue(eventos(TipoEvento.MAESTRO_STOCK_BAJA).isEmpty())
    }

    @Test
    fun `un producto de baja no impide dar de baja y sin productos se da de baja y se recupera`() = runTest {
        val fam = maestros.todos(TipoMaestroStock.FAMILIA).first().id
        producto("Harina", activo = false, familiaId = fam)
        e.comoEncargado { baja(TipoMaestroStock.FAMILIA, fam) }
        assertFalse(maestros.maestro(TipoMaestroStock.FAMILIA, fam)!!.activo)
        val ev = eventos(TipoEvento.MAESTRO_STOCK_BAJA).single()
        assertEquals(fam, ev.entidadId)
        assertEquals("FAMILIA", ev.datos["tipo"])
        assertEquals("Cervezas", ev.datos["nombre"])
        // Ya de baja: no repite el evento.
        e.comoEncargado { baja(TipoMaestroStock.FAMILIA, fam) }
        assertEquals(1, eventos(TipoEvento.MAESTRO_STOCK_BAJA).size)

        e.comoEncargado { recuperar(TipoMaestroStock.FAMILIA, fam) }
        assertTrue(maestros.maestro(TipoMaestroStock.FAMILIA, fam)!!.activo)
        assertEquals("Cervezas", eventos(TipoEvento.MAESTRO_STOCK_RECUPERADO).single().datos["nombre"])
        e.comoEncargado { recuperar(TipoMaestroStock.FAMILIA, fam) }
        assertEquals(1, eventos(TipoEvento.MAESTRO_STOCK_RECUPERADO).size)
    }

    @Test
    fun `lo mismo con el proveedor, que dice Lo usa`() = runTest {
        val id = e.comoEncargado { alta(TipoMaestroStock.PROVEEDOR, "Makro") }
        producto("Harina", proveedorId = id)
        val error = e.comoEncargadoError<ErrorCuenta.TransicionInvalida> { baja(TipoMaestroStock.PROVEEDOR, id) }
        assertEquals("Lo usa 1 producto de inventario activo: Harina", error.message)
        producto("Sal", proveedorId = id)
        val dos = e.comoEncargadoError<ErrorCuenta.TransicionInvalida> { baja(TipoMaestroStock.PROVEEDOR, id) }
        assertEquals("Lo usan 2 productos de inventario activos: Harina, Sal", dos.message)
    }

    @Test
    fun `lo mismo con la ubicación`() = runTest {
        producto("Harina", ubicacionId = "loc-camara")
        producto("Sal", ubicacionId = "loc-camara")
        val error = e.comoEncargadoError<ErrorCuenta.TransicionInvalida> { baja(TipoMaestroStock.UBICACION, "loc-camara") }
        assertEquals("La usan 2 productos de inventario activos: Harina, Sal", error.message)
        e.comoEncargado { baja(TipoMaestroStock.UBICACION, "loc-congelador") }
        assertFalse(maestros.maestro(TipoMaestroStock.UBICACION, "loc-congelador")!!.activo)
    }

    @Test
    fun `el orden sube y baja sin huecos y en el borde no hace nada`() = runTest {
        val antes = nombres(TipoMaestroStock.UBICACION)
        assertEquals(listOf("Almacén", "Cámara", "Congelador", "Barra"), antes)
        e.comoEncargado { ordenar(TipoMaestroStock.UBICACION, "loc-camara", subir = true) }
        assertEquals(listOf("Cámara", "Almacén", "Congelador", "Barra"), nombres(TipoMaestroStock.UBICACION))
        e.comoEncargado { ordenar(TipoMaestroStock.UBICACION, "loc-camara", subir = false) }
        e.comoEncargado { ordenar(TipoMaestroStock.UBICACION, "loc-camara", subir = false) }
        assertEquals(listOf("Almacén", "Congelador", "Cámara", "Barra"), nombres(TipoMaestroStock.UBICACION))
        assertEquals(listOf(1, 2, 3, 4), maestros.todos(TipoMaestroStock.UBICACION).map { it.orden })

        val eventosAntes = e.auditoria.eventos.size
        e.comoEncargado { ordenar(TipoMaestroStock.UBICACION, "loc-almacen", subir = true) }
        e.comoEncargado { ordenar(TipoMaestroStock.UBICACION, "loc-barra", subir = false) }
        assertEquals(eventosAntes, e.auditoria.eventos.size)

        val ev = eventos(TipoEvento.MAESTRO_STOCK_CAMBIADO).last()
        assertEquals("loc-camara", ev.entidadId)
        assertEquals("Posición: 2", ev.datos["antes"])
        assertEquals("Posición: 3", ev.datos["despues"])
        assertNull(ev.datos["producto"])
    }

    @Test
    fun `los textos del Registro llevan el género de cada tipo`() {
        assertEquals("Familia de stock nueva", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_ALTA, "FAMILIA"))
        assertEquals("Proveedor nuevo", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_ALTA, "PROVEEDOR"))
        assertEquals("Ubicación nueva", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_ALTA, "UBICACION"))
        assertEquals("Familia de stock cambiada", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_CAMBIADO, "FAMILIA"))
        assertEquals("Proveedor cambiado", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_CAMBIADO, "PROVEEDOR"))
        assertEquals("Ubicación dada de baja", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_BAJA, "UBICACION"))
        assertEquals("Proveedor dado de baja", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_BAJA, "PROVEEDOR"))
        assertEquals("Familia de stock recuperada", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_RECUPERADO, "FAMILIA"))
        assertEquals("Proveedor recuperado", queEsMaestroStock(TipoEvento.MAESTRO_STOCK_RECUPERADO, "PROVEEDOR"))
    }

    /** Como el encargado, esperando el error [T]. */
    private suspend inline fun <reified T : Throwable> Escenario.comoEncargadoError(crossinline bloque: suspend () -> Unit): T {
        try {
            comoEncargado { bloque() }
        } catch (ex: Throwable) {
            if (ex is T) return ex
            throw AssertionError("Se esperaba ${T::class.simpleName} y salió $ex", ex)
        }
        throw AssertionError("Se esperaba ${T::class.simpleName} y no falló")
    }
}
