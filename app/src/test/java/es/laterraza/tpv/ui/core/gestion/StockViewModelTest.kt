package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.inventario.DetalleMovimiento
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.LocalDateTime
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Gestión › Stock: la lista con su buscador y el valor del almacén, la ficha con su libro y los diálogos. */
class StockViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private fun producto(
        nombre: String,
        unidad: UnidadStock = UnidadStock.KG,
        coste: Long = 120,
        inicial: Long = 1_250,
        minimo: Long? = null,
    ): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(coste), Milesimas(inicial), minimo?.let(::Milesimas), "fam-stock-01") }
    }

    private fun baja(id: String) = runBlocking { e.comoEncargado { casos.bajaProductoStock(id) } }

    private fun abierto(c: CasosGestion = casos): StockViewModel {
        e.sesion.abrir()
        return StockViewModel(c).also { it.abrir() }
    }

    private fun StockViewModel.nombres() = estado.value.visibles.map { it.producto.nombre }

    private fun movimientos(id: String) = e.stock.guardadosDe(id)

    // --- Lista ---

    @Test
    fun `crear el ViewModel no consulta nada y abrir la pestaña lista existencias, coste, valor y bajo mínimos`() {
        val id = producto("Harina", inicial = 1_250, minimo = 2_000)
        e.sesion.abrir()
        val vm = StockViewModel(casos)
        assertTrue(vm.estado.value.productos.isEmpty())

        vm.abrir()
        val fila = vm.estado.value.productos.single()
        assertEquals(id, fila.producto.id)
        assertEquals("1,25 kg", fila.textoExistencias)
        assertEquals("1,20 €/kg", fila.textoCoste)
        assertEquals(Cents(150), fila.valor)
        assertTrue(fila.bajoMinimos)
        assertFalse(fila.negativas)
    }

    @Test
    fun `las existencias negativas se marcan y su valor cuenta como 0`() {
        val id = producto("Harina", inicial = 1_000)
        runBlocking { e.comoEncargado { casos.corregirStock(id, Milesimas(-1_500), MotivoCorreccionStock.ERROR, null) } }
        val vm = abierto()
        val fila = vm.estado.value.productos.single()
        assertEquals("-0,5 kg", fila.textoExistencias)
        assertTrue(fila.negativas)
        assertEquals(Cents.ZERO, fila.valor)
    }

    @Test
    fun `se ordena por nombre sin distinguir mayúsculas ni tildes, con los de baja al final, que se pueden ocultar`() {
        producto("harina")
        producto("Zumo")
        producto("Ácido cítrico")
        producto("aceite")
        val azucar = producto("Azúcar")
        baja(azucar)
        val vm = abierto()
        assertEquals(listOf("aceite", "Ácido cítrico", "harina", "Zumo", "Azúcar"), vm.nombres())

        vm.cambiarOcultarBaja(true)
        assertEquals(listOf("aceite", "Ácido cítrico", "harina", "Zumo"), vm.nombres())
    }

    @Test
    fun `el buscador no distingue mayúsculas ni tildes`() {
        producto("Ácido cítrico")
        producto("Azúcar")
        producto("Harina")
        val vm = abierto()
        vm.buscar("ACIDO")
        assertEquals(listOf("Ácido cítrico"), vm.nombres())
        vm.buscar("azucar")
        assertEquals(listOf("Azúcar"), vm.nombres())
        vm.buscar("  ")
        assertEquals(3, vm.nombres().size)
    }

    @Test
    fun `el valor del almacén suma los activos y no cuenta los de baja ni las existencias negativas`() {
        producto("Harina", coste = 120, inicial = 1_250) // 1,50 €
        producto("Latas", unidad = UnidadStock.UD, coste = 90, inicial = 12_000) // 10,80 €
        val vieja = producto("Sal", coste = 100, inicial = 5_000) // 5,00 €, de baja
        baja(vieja)
        val negativo = producto("Aceite", coste = 300, inicial = 0)
        runBlocking { e.comoEncargado { casos.corregirStock(negativo, Milesimas(-1_000), MotivoCorreccionStock.ERROR, null) } }
        val vm = abierto()
        assertEquals(Cents(1_230), vm.estado.value.valorAlmacen)
        // El buscador no cambia el total.
        vm.buscar("harina")
        assertEquals(Cents(1_230), vm.estado.value.valorAlmacen)
    }

    @Test
    fun `el valor de la fila y el del almacén son las existencias al coste medio`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        val vm = abierto()
        assertEquals(Cents.of(30), vm.estado.value.productos.single().valor)
        assertEquals(Cents.of(30), vm.estado.value.valorAlmacen)
        vm.verFicha("stk-refresco")
        assertEquals(Cents.of(30), vm.estado.value.ficha!!.fila.valor)
    }

    @Test
    fun `la venta y la corrección enseñan en el libro el coste que guardaron, y las antiguas ninguno`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        runBlocking { e.comoEncargado { casos.corregirStock("stk-refresco", Milesimas(-1_000), MotivoCorreccionStock.ERROR, null) } }
        val correccion = movimientos("stk-refresco").first()
        assertEquals(Cents.of(1, 50), correccion.costeUnitario)
        runBlocking {
            val venta = correccion.copy(tipo = TipoMovimientoStock.VENTA, motivo = null)
            e.stock.insertarMovimiento(venta.copy(id = "z-1", ts = venta.ts + 1))
            e.stock.insertarMovimiento(venta.copy(id = "z-2", ts = venta.ts + 2, costeUnitario = null))
            e.stock.insertarMovimiento(correccion.copy(id = "z-3", ts = venta.ts + 3, costeUnitario = null))
            // Guardó 0 porque no se sabía: no es un coste que enseñar.
            e.stock.insertarMovimiento(venta.copy(id = "z-4", ts = venta.ts + 4, costeUnitario = Cents.ZERO))
        }
        val vm = abierto()
        vm.verFicha("stk-refresco")
        assertEquals(
            listOf("Venta · -1 ud", "Corrección · -1 ud", "Venta · -1 ud", "Venta · -1 ud · 1,50 €/ud", "Corrección · -1 ud · 1,50 €/ud"),
            vm.estado.value.ficha!!.libro.take(5).map { it.titulo },
        )
    }

    @Test
    fun `la lista enseña el coste medio y la ficha, además, la última compra`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        val vm = abierto()
        val fila = vm.estado.value.productos.single()
        assertEquals("1,50 €/ud", fila.textoCoste)
        assertEquals("Coste medio: 1,50 €/ud · Última compra: 2,00 €/ud", fila.textoCosteFicha)
    }

    @Test
    fun `si la media y la última compra coinciden la ficha enseña un solo coste, y a 0 dice Sin coste`() {
        producto("Harina", coste = 120)
        producto("Sal", coste = 0)
        val filas = abierto().estado.value.productos
        assertEquals("Coste: 1,20 €/kg", filas[0].textoCosteFicha)
        assertEquals("Sin coste", filas[1].textoCoste)
        assertEquals("Sin coste", filas[1].textoCosteFicha)
    }

    @Test
    fun `la lista se refresca sola tras cada movimiento`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        runBlocking { e.comoEncargado { casos.entradaDeMercancia(id, Milesimas(500), Cents(120), null) } }
        assertEquals("1,5 kg", vm.estado.value.productos.single().textoExistencias)
    }

    @Test
    fun `cerrar la pestaña deja de mirar y borra la ficha y los diálogos`() {
        val vm = abierto()
        vm.nuevo()
        vm.cerrar()
        assertNull(vm.estado.value.alta)
        producto("Harina")
        assertTrue(vm.estado.value.productos.isEmpty())
    }

    // --- Alta ---

    @Test
    fun `el alta guarda el producto con su existencia inicial y su mínimo`() {
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(
            vm.estado.value.alta!!.copy(nombre = "Harina", unidad = UnidadStock.KG, coste = "1,20", inicial = "1,25", minimo = "2", familiaId = "fam-stock-01"),
        )
        vm.guardarAlta()
        assertNull(vm.estado.value.alta)
        assertEquals("Producto dado de alta", vm.mensaje.value)
        val p = vm.estado.value.productos.single().producto
        assertEquals("Harina", p.nombre)
        assertEquals(UnidadStock.KG, p.unidad)
        assertEquals(Cents(120), p.coste)
        assertEquals(Milesimas(2_000), p.minimo)
        assertEquals(Milesimas(1_250), vm.estado.value.productos.single().existencias)
    }

    @Test
    fun `el alta sin mínimo lo deja vacío`() {
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Latas", unidad = UnidadStock.UD, coste = "0,90", inicial = "12", minimo = " ", familiaId = "fam-stock-01"))
        vm.guardarAlta()
        assertNull(vm.estado.value.productos.single().producto.minimo)
    }

    @Test
    fun `los errores del dominio se quedan en el diálogo y no se guarda nada`() {
        producto("Harina")
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "harina", coste = "1", inicial = "0", familiaId = "fam-stock-01"))
        vm.guardarAlta()
        val alta = vm.estado.value.alta!!
        assertEquals("Ya hay un producto con ese nombre.", alta.errores.single { it.campo == "nombre" }.texto)
        assertFalse(alta.guardando)
        assertEquals(1, vm.estado.value.productos.size)

        // Al escribir de nuevo se borran los errores.
        vm.cambiarAlta(alta.copy(nombre = ""))
        assertTrue(vm.estado.value.alta!!.errores.isEmpty())
        vm.guardarAlta()
        assertEquals("Escribe un nombre.", vm.estado.value.alta!!.errores.single { it.campo == "nombre" }.texto)
        assertEquals(1, vm.estado.value.productos.size)
    }

    @Test
    fun `una cantidad mal escrita dice Cantidad no válida y no guarda`() {
        val vm = abierto()
        vm.nuevo()
        // «2,5» en ud y un mínimo con cuatro decimales.
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Latas", unidad = UnidadStock.UD, coste = "1", inicial = "2,5", minimo = "1,2345", familiaId = "fam-stock-01"))
        vm.guardarAlta()
        val errores = vm.estado.value.alta!!.errores
        assertEquals("Cantidad no válida", errores.single { it.campo == "inicial" }.texto)
        assertEquals("Cantidad no válida", errores.single { it.campo == "minimo" }.texto)
        assertTrue(vm.estado.value.productos.isEmpty())

        vm.cambiarAlta(vm.estado.value.alta!!.copy(unidad = UnidadStock.KG, inicial = "1,2345", minimo = ""))
        vm.guardarAlta()
        assertEquals("Cantidad no válida", vm.estado.value.alta!!.errores.single { it.campo == "inicial" }.texto)
        assertTrue(vm.estado.value.productos.isEmpty())
    }

    @Test
    fun `un coste mal escrito se dice en su campo y no guarda`() {
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Harina", coste = "uno", inicial = "1", familiaId = "fam-stock-01"))
        vm.guardarAlta()
        assertEquals(MENSAJE_COSTE, vm.estado.value.alta!!.errores.single { it.campo == "coste" }.texto)
        assertTrue(vm.estado.value.productos.isEmpty())
    }

    // --- Ficha ---

    @Test
    fun `la ficha enseña los datos y el libro, del más reciente al más antiguo`() {
        e.reloj.ts = ts("2026-11-12T10:30")
        val id = producto("Harina", coste = 120, inicial = 10_000, minimo = 2_000)
        e.reloj.ts = ts("2026-11-12T11:00")
        runBlocking { e.comoEncargado { casos.entradaDeMercancia(id, Milesimas(5_000), Cents(130), "Albarán 12") } }
        e.reloj.ts = ts("2026-11-12T12:00")
        runBlocking { e.comoEncargado { casos.corregirStock(id, Milesimas(-500), MotivoCorreccionStock.ERROR, null) } }
        e.reloj.ts = ts("2026-11-12T13:00")
        runBlocking { e.comoEncargado { casos.corregirStock(id, Milesimas(-1_000), MotivoCorreccionStock.OTRO, "Se cayó") } }

        val vm = abierto()
        vm.verFicha(id)
        val f = vm.estado.value.ficha!!
        assertEquals("Harina", f.fila.producto.nombre)
        assertEquals("13,5 kg", f.fila.textoExistencias)
        // 10 kg a 1,20 € y 5 a 1,30 €: 1,23 € de media por 13,5 kg.
        assertEquals(Cents(1_661), f.fila.valor)
        assertEquals(
            listOf(
                LineaLibro("12/11/2026 13:00", "Corrección", "-1 kg", "1,23 €/kg", "Otro · Se cayó", "Encargado"),
                LineaLibro("12/11/2026 12:00", "Corrección", "-0,5 kg", "1,23 €/kg", "Error al apuntar", "Encargado"),
                LineaLibro("12/11/2026 11:00", "Entrada", "+5 kg", "1,30 €/kg", "Albarán 12", "Encargado"),
                LineaLibro("12/11/2026 10:30", "Existencia inicial", "+10 kg", "1,20 €/kg", null, "Encargado"),
            ),
            f.libro,
        )

        vm.cerrarFicha()
        assertNull(vm.estado.value.ficha)
    }

    @Test
    fun `una existencia inicial de 0 sale sin signo`() {
        val id = producto("Harina", inicial = 0)
        val vm = abierto()
        vm.verFicha(id)
        assertEquals("0 kg", vm.estado.value.ficha!!.libro.single().cantidad)
    }

    @Test
    fun `baja y recuperar desde la ficha`() {
        val id = producto("Harina")
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirBaja()
        assertTrue(vm.estado.value.confirmarBaja)
        assertTrue(vm.estado.value.ficha!!.fila.producto.activo)
        vm.darDeBaja()
        assertFalse(vm.estado.value.confirmarBaja)
        assertEquals("Producto dado de baja", vm.mensaje.value)
        assertFalse(vm.estado.value.ficha!!.fila.producto.activo)

        vm.recuperar()
        assertEquals("Producto recuperado", vm.mensaje.value)
        assertTrue(vm.estado.value.ficha!!.fila.producto.activo)
    }

    @Test
    fun `dar de baja pide confirmación y cancelar no cambia nada`() {
        val id = producto("Harina")
        val vm = abierto()
        vm.verFicha(id)
        vm.darDeBaja()   // sin haber preguntado no hace nada
        assertTrue(vm.estado.value.ficha!!.fila.producto.activo)
        assertNull(vm.mensaje.value)

        vm.pedirBaja()
        vm.cancelarBaja()
        assertFalse(vm.estado.value.confirmarBaja)
        assertTrue(vm.estado.value.ficha!!.fila.producto.activo)
        assertNull(vm.mensaje.value)

        vm.pedirBaja()
        vm.cerrarFicha()
        assertFalse(vm.estado.value.confirmarBaja)
    }

    @Test
    fun `recuperar con el nombre de otro activo lo dice y no cambia nada`() {
        val vieja = producto("Harina")
        baja(vieja)
        producto("harina")
        val vm = abierto()
        vm.verFicha(vieja)
        vm.recuperar()
        assertEquals("Ya hay un producto activo llamado “harina”: cámbiale el nombre a uno de los dos antes de recuperarlo", vm.estado.value.errorFicha)
        assertNull(vm.mensaje.value)
        assertFalse(vm.estado.value.ficha!!.fila.producto.activo)
    }

    @Test
    fun `un producto de baja solo ofrece recuperar`() {
        val id = producto("Harina")
        baja(id)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.pedirCorreccion()
        vm.pedirCambiar()
        assertNull(vm.estado.value.entrada)
        assertNull(vm.estado.value.correccion)
        assertNull(vm.estado.value.cambiar)
    }

    // --- Entrada ---

    @Test
    fun `la entrada trae el coste de la última compra, suma existencias y cambia el coste`() {
        val id = producto("Harina", coste = 120, inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        val d = vm.estado.value.entrada!!
        assertEquals("1,20", d.coste)
        vm.cambiarEntrada(d.copy(cantidad = "2,5", coste = "1,35", nota = "Proveedor Pepe"))
        vm.guardarEntrada()
        assertNull(vm.estado.value.entrada)
        assertEquals("Entrada guardada", vm.mensaje.value)
        val m = movimientos(id).first()
        assertEquals(TipoMovimientoStock.ENTRADA, m.tipo)
        assertEquals(Milesimas(2_500), m.cantidad)
        assertEquals(Cents(135), m.costeUnitario)
        assertEquals("Proveedor Pepe", m.nota)
        // La ficha y la lista se refrescan solas.
        assertEquals("3,5 kg", vm.estado.value.ficha!!.fila.textoExistencias)
        // 1 kg a 1,20 € y 2,5 a 1,35 €.
        assertEquals("1,31 €/kg", vm.estado.value.productos.single().textoCoste)
        assertEquals("Entrada", vm.estado.value.ficha!!.libro.first().tipo)
    }

    /** El aviso de una entrada de [cantidad] a [coste] en el producto de la ficha. */
    private fun StockViewModel.aviso(cantidad: String, coste: String): String? {
        cambiarEntrada(estado.value.entrada!!.copy(cantidad = cantidad, coste = coste))
        return estado.value.avisoEntrada
    }

    @Test
    fun `la entrada se rellena con la última compra, no con la media, y dice cómo queda el coste`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        val vm = abierto()
        vm.verFicha("stk-refresco")
        assertNull(vm.estado.value.avisoEntrada)
        vm.pedirEntrada()
        assertEquals("2", vm.estado.value.entrada!!.coste)
        assertNull(vm.estado.value.avisoEntrada)
        assertEquals("El coste medio pasará de 1,50 € a 2,00 €/ud", vm.aviso("20", "2,5"))
        assertEquals("El coste medio pasará de 1,50 € a 0,75 €/ud", vm.aviso("20", "0"))
        // Sin cambio, sin leerse o sin cantidad, nada.
        assertNull(vm.aviso("20", "1,50"))
        assertNull(vm.aviso("2,5", "2"))
        assertNull(vm.aviso("20", "x"))
        assertNull(vm.aviso("0", "2"))
    }

    @Test
    fun `el aviso de la entrada dice el coste que habrá en un producto sin coste o sin existencias`() {
        val sal = producto("Sal", coste = 0, inicial = 5_000)
        val aceite = producto("Aceite", coste = 300, inicial = 0)
        val vm = abierto()
        vm.verFicha(sal)
        vm.pedirEntrada()
        assertEquals("El coste será 0,45 €/kg", vm.aviso("24", "0,45"))
        assertNull(vm.aviso("24", "0"))
        vm.cerrarFicha()
        vm.verFicha(aceite)
        vm.pedirEntrada()
        assertEquals("El coste pasará de 3,00 € a 3,50 €/kg", vm.aviso("2", "3,5"))
        assertNull(vm.aviso("2", "0"))
    }

    @Test
    fun `si la media no se sabe el aviso promedia con la última compra, y es lo que queda al guardar`() {
        // Contado a 0 € y con el coste puesto antes de que se apuntara en el libro.
        val id = producto("Sal", coste = 0, inicial = 5_000)
        runBlocking { e.stock.actualizar(e.stock.producto(id)!!.copy(coste = Cents(40))) }
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        assertEquals("El coste pasará de 0,40 € a 0,50 €/kg", vm.aviso("5", "0,6"))
        vm.guardarEntrada()
        assertEquals("0,50 €/kg", vm.estado.value.ficha!!.fila.textoCoste)
        assertEquals(listOf("Entrada", "Coste cambiado"), vm.estado.value.ficha!!.libro.take(2).map { it.tipo })
    }

    @Test
    fun `la pregunta del regalo dice lo que queda al guardar aunque la media no se sepa`() {
        val id = producto("Sal", coste = 0, inicial = 5_000)
        runBlocking { e.stock.actualizar(e.stock.producto(id)!!.copy(coste = Cents(40))) }
        assertEquals("¿Entrada sin coste? El coste pasará de 0,40 € a 0,20 €/kg", preguntaDe(id, "5"))
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "5", coste = "0"))
        vm.guardarEntrada()
        vm.confirmarSinCoste()
        assertEquals("0,20 €/kg", vm.estado.value.ficha!!.fila.textoCoste)
    }

    @Test
    fun `una entrada con coste 0 pregunta antes de guardar`() {
        val id = producto("Harina", coste = 120, inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1", coste = "0"))
        vm.guardarEntrada()
        assertTrue(vm.estado.value.entrada!!.confirmarSinCoste)
        assertEquals(1, movimientos(id).size)

        vm.cancelarSinCoste()
        assertFalse(vm.estado.value.entrada!!.confirmarSinCoste)
        assertEquals(1, movimientos(id).size)

        vm.guardarEntrada()
        vm.confirmarSinCoste()
        assertNull(vm.estado.value.entrada)
        assertEquals(2, movimientos(id).size)
        assertEquals(Cents(120), runBlocking { e.stock.producto(id)!!.coste })
        // La siguiente viene con lo último que se pagó.
        vm.pedirEntrada()
        assertEquals("1,20", vm.estado.value.entrada!!.coste)
    }

    /** Lo que se pregunta al apuntar [cantidad] sin coste en el producto [id]. */
    private fun preguntaDe(id: String, cantidad: String): String {
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = cantidad, coste = "0"))
        vm.guardarEntrada()
        assertTrue(vm.estado.value.entrada!!.confirmarSinCoste)
        return vm.estado.value.preguntaRegalo
    }

    @Test
    fun `la pregunta del regalo dice cómo queda el coste en cada caso`() {
        val harina = producto("Harina", coste = 45, inicial = 100_000)
        assertEquals("¿Entrada sin coste? El coste medio pasará de 0,45 € a 0,23 €/kg", preguntaDe(harina, "100"))
        assertEquals("¿Entrada sin coste? El coste medio seguirá en 0,45 €/kg", preguntaDe(harina, "1"))
        val aceite = producto("Aceite", coste = 300, inicial = 0)
        assertEquals("¿Entrada sin coste? El coste seguirá en 3,00 €/kg, el de la última compra", preguntaDe(aceite, "2"))
        val sal = producto("Sal", coste = 0, inicial = 5_000)
        assertEquals("¿Entrada sin coste? El producto seguirá sin coste", preguntaDe(sal, "2"))
    }

    @Test
    fun `la existencia inicial a 0 euros dice Sin coste en el libro, y una entrada a 0 sigue siendo un regalo`() {
        val id = producto("Sal", coste = 0, inicial = 5_000)
        e.reloj.ts += 1_000
        runBlocking { e.comoEncargado { casos.entradaDeMercancia(id, Milesimas(1_000), Cents.ZERO, null) } }
        val vm = abierto()
        vm.verFicha(id)
        assertEquals(
            listOf("Entrada · +1 kg · 0,00 €/kg", "Existencia inicial · +5 kg · Sin coste"),
            vm.estado.value.ficha!!.libro.map { it.titulo },
        )
    }

    @Test
    fun `la entrada con una cantidad mal escrita no guarda`() {
        val id = producto("Latas", unidad = UnidadStock.UD, coste = 90, inicial = 12_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "2,5"))
        vm.guardarEntrada()
        assertEquals("Cantidad no válida", vm.estado.value.entrada!!.errores.single { it.campo == "cantidad" }.texto)
        // Un cero sí se lee: lo rechaza el dominio, con su texto.
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "0"))
        vm.guardarEntrada()
        assertEquals("La cantidad no puede ser cero.", vm.estado.value.entrada!!.errores.single { it.campo == "cantidad" }.texto)
        assertEquals(1, movimientos(id).size)
    }

    /** Un puerto que espera en cada movimiento hasta que se abre [puerta]. */
    private class StockQueEspera(private val base: StockRepository) : StockRepository by base {
        val puerta = CompletableDeferred<Unit>()

        override suspend fun insertarMovimiento(m: MovimientoStock) {
            puerta.await()
            base.insertarMovimiento(m)
        }
    }

    @Test
    fun `guardar se desactiva mientras trabaja y dos toques dejan un solo movimiento`() {
        val id = producto("Harina", inicial = 1_000)
        val espera = StockQueEspera(e.stock)
        val vm = abierto(casosGestion(e, stock = espera))
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1"))
        vm.guardarEntrada()
        assertTrue(vm.estado.value.entrada!!.guardando)
        vm.guardarEntrada()

        espera.puerta.complete(Unit)
        assertNull(vm.estado.value.entrada)
        assertEquals(2, movimientos(id).size)
    }

    /** Un puerto que falla de forma inesperada en cada movimiento, tras esperar a [puerta]. */
    private class StockQueFalla(private val base: StockRepository) : StockRepository by base {
        val puerta = CompletableDeferred<Unit>()

        override suspend fun insertarMovimiento(m: MovimientoStock) {
            puerta.await()
            throw IllegalStateException("fallo de prueba")
        }
    }

    @Test
    fun `un fallo inesperado con el diálogo abierto sale solo en el diálogo`() {
        val id = producto("Harina", inicial = 1_000)
        val falla = StockQueFalla(e.stock)
        val vm = abierto(casosGestion(e, stock = falla))
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1"))
        vm.guardarEntrada()
        falla.puerta.complete(Unit)

        val d = vm.estado.value.entrada!!
        assertEquals(MENSAJE_FALLO_INESPERADO, d.errores.single { it.campo == CAMPO_GENERAL }.texto)
        assertFalse(d.guardando)
        assertNull(vm.mensaje.value)
        assertEquals(1, movimientos(id).size)
    }

    @Test
    fun `un fallo inesperado con el diálogo ya cerrado sale en la ficha, que taparía el aviso general`() {
        val id = producto("Harina", inicial = 1_000)
        val falla = StockQueFalla(e.stock)
        val vm = abierto(casosGestion(e, stock = falla))
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1"))
        vm.guardarEntrada()
        vm.cerrarEntrada()
        falla.puerta.complete(Unit)

        assertNull(vm.estado.value.entrada)
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.estado.value.errorFicha)
        assertNull(vm.mensaje.value)
        assertEquals(1, movimientos(id).size)
    }

    @Test
    fun `un fallo inesperado sin diálogo ni ficha abiertos sale solo en el aviso general`() {
        val id = producto("Harina", inicial = 1_000)
        val falla = StockQueFalla(e.stock)
        val vm = abierto(casosGestion(e, stock = falla))
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1"))
        vm.guardarEntrada()
        vm.cerrarFicha()
        falla.puerta.complete(Unit)

        assertNull(vm.estado.value.ficha)
        assertNull(vm.estado.value.errorFicha)
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.mensaje.value)
        assertEquals(1, movimientos(id).size)
    }

    // --- Corrección ---

    @Test
    fun `la corrección pide el signo y resta o suma la cantidad`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCorreccion()
        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(cantidad = "0,5"))
        vm.guardarCorreccion()
        assertEquals(MENSAJE_SIGNO, vm.estado.value.correccion!!.errores.single { it.campo == "signo" }.texto)
        assertEquals(1, movimientos(id).size)

        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(sumar = false))
        vm.guardarCorreccion()
        assertNull(vm.estado.value.correccion)
        assertEquals("Corrección guardada", vm.mensaje.value)
        val m = movimientos(id).first()
        assertEquals(Milesimas(-500), m.cantidad)
        assertEquals(MotivoCorreccionStock.ERROR, m.motivo)

        vm.pedirCorreccion()
        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(sumar = true, cantidad = "0,25"))
        vm.guardarCorreccion()
        assertEquals(Milesimas(250), movimientos(id).first().cantidad)
        assertEquals("0,75 kg", vm.estado.value.ficha!!.fila.textoExistencias)
    }

    @Test
    fun `la corrección con Otro pide nota`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCorreccion()
        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(sumar = false, cantidad = "1", motivo = MotivoCorreccionStock.OTRO))
        vm.guardarCorreccion()
        assertEquals("Escribe una nota que explique el motivo.", vm.estado.value.correccion!!.errores.single { it.campo == "nota" }.texto)
        assertEquals(1, movimientos(id).size)

        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(nota = "Se cayó"))
        vm.guardarCorreccion()
        assertNull(vm.estado.value.correccion)
        assertEquals("Se cayó", movimientos(id).first().nota)
    }

    @Test
    fun `la corrección con una cantidad mal escrita no guarda`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCorreccion()
        vm.cambiarCorreccion(vm.estado.value.correccion!!.copy(sumar = true, cantidad = "1,2345"))
        vm.guardarCorreccion()
        assertEquals("Cantidad no válida", vm.estado.value.correccion!!.errores.single { it.campo == "cantidad" }.texto)
        assertEquals(1, movimientos(id).size)
    }

    // --- Merma ---

    @Test
    fun `la merma empieza sin motivo y no apunta hasta elegir uno`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirMerma()
        assertEquals(MermaStockDialogo(), vm.estado.value.merma)
        assertNull(vm.estado.value.merma!!.motivo)
        vm.cambiarMerma(vm.estado.value.merma!!.copy(cantidad = "0,2"))
        vm.guardarMerma()
        assertEquals(MENSAJE_MOTIVO, vm.estado.value.merma!!.errores.single { it.campo == "motivo" }.texto)
        assertEquals(1, movimientos(id).size)
    }

    @Test
    fun `la merma resta existencias con su motivo y no cambia el coste`() {
        val id = producto("Harina", coste = 120, inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirMerma()
        vm.cambiarMerma(vm.estado.value.merma!!.copy(cantidad = "0,2", motivo = MotivoMermaStock.ROTURA))
        vm.guardarMerma()
        assertNull(vm.estado.value.merma)
        assertEquals("Merma apuntada", vm.mensaje.value)
        val m = movimientos(id).first()
        assertEquals(TipoMovimientoStock.MERMA, m.tipo)
        assertEquals(Milesimas(-200), m.cantidad)
        assertEquals(MotivoMermaStock.ROTURA, m.motivoMerma)
        assertEquals("0,8 kg", vm.estado.value.ficha!!.fila.textoExistencias)
        assertEquals("1,20 €/kg", vm.estado.value.ficha!!.fila.textoCoste)
    }

    @Test
    fun `la merma con Otro pide nota y el error se queda en el diálogo`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirMerma()
        vm.cambiarMerma(vm.estado.value.merma!!.copy(cantidad = "1", motivo = MotivoMermaStock.OTRO))
        vm.guardarMerma()
        assertEquals("Escribe una nota que explique el motivo.", vm.estado.value.merma!!.errores.single { it.campo == "nota" }.texto)
        assertNull(vm.estado.value.errorFicha)
        assertNull(vm.mensaje.value)
        assertEquals(1, movimientos(id).size)

        vm.cambiarMerma(vm.estado.value.merma!!.copy(nota = "Se la comió el perro"))
        vm.guardarMerma()
        assertNull(vm.estado.value.merma)
        assertEquals("Se la comió el perro", movimientos(id).first().nota)
    }

    @Test
    fun `la merma con una cantidad mal escrita o 0 no apunta`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirMerma()
        vm.cambiarMerma(vm.estado.value.merma!!.copy(cantidad = "1,2345", motivo = MotivoMermaStock.ROTURA))
        vm.guardarMerma()
        assertEquals(MENSAJE_CANTIDAD, vm.estado.value.merma!!.errores.single { it.campo == "cantidad" }.texto)
        vm.cambiarMerma(vm.estado.value.merma!!.copy(cantidad = "0"))
        vm.guardarMerma()
        assertEquals("La cantidad no puede ser cero.", vm.estado.value.merma!!.errores.single { it.campo == "cantidad" }.texto)
        assertEquals(1, movimientos(id).size)
    }

    @Test
    fun `un producto de baja no ofrece merma y cerrar la ficha cierra la merma`() {
        val id = producto("Harina")
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirMerma()
        vm.cerrarFicha()
        assertNull(vm.estado.value.merma)
        baja(id)
        vm.verFicha(id)
        vm.pedirMerma()
        assertNull(vm.estado.value.merma)
    }

    @Test
    fun `el libro lee las mermas a mano, las de anulación y los recuentos con su valor`() {
        val id = runBlocking { e.comoEncargado { casos.altaProductoStock("Cerveza barril", UnidadStock.L, Cents(300), Milesimas(10_000), null, "fam-stock-01") } }
        e.reloj.ts += 1_000
        runBlocking {
            e.comoEncargado { casos.mermaDeStock(id, Milesimas(200), MotivoMermaStock.ROTURA, null) }
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "m-anul", id, e.reloj.ts + 60_000, LocalDate.of(2026, 11, 12), TipoMovimientoStock.MERMA, Milesimas(-200),
                    Cents(300), motivo = null, nota = "Rotura o caída · I1", porId = "emp-encargado",
                    motivoMerma = MotivoMermaStock.ANULACION, motivoAnulacionId = "mot-rotura", cuentaId = "cuenta-1",
                ),
            )
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "m-rec", id, e.reloj.ts + 120_000, LocalDate.of(2026, 11, 12), TipoMovimientoStock.RECUENTO, Milesimas(400),
                    Cents(300), motivo = null, nota = null, porId = "emp-encargado", recuentoId = "rec-1",
                ),
            )
        }
        val vm = abierto()
        vm.verFicha(id)
        val libro = vm.estado.value.ficha!!.libro
        assertEquals("Recuento · +0,4 L · 1,20 €", libro[0].titulo)
        assertEquals("Merma · Anulación · Rotura o caída · I1 · -0,2 L · 0,60 €", libro[1].titulo)
        assertNull(libro[1].detalle)
        assertEquals("Merma · Rotura · -0,2 L · 0,60 €", libro[2].titulo)
        assertNull(libro[2].detalle)
    }

    @Test
    fun `el libro lee un cambio de coste`() {
        val id = runBlocking { e.comoEncargado { casos.altaProductoStock("Leche", UnidadStock.L, Cents(100), Milesimas(10_000), null, "fam-stock-01") } }
        runBlocking {
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "m-coste", id, e.reloj.ts + 1_000, LocalDate.of(2026, 11, 12), TipoMovimientoStock.COSTE, Milesimas.CERO,
                    Cents(120), motivo = null, nota = null, porId = "emp-encargado",
                ),
            )
        }
        val vm = abierto()
        vm.verFicha(id)
        assertEquals("Coste cambiado · 1,20 €/L", vm.estado.value.ficha!!.libro.first().titulo)
        assertNull(vm.estado.value.ficha!!.libro.first().cantidad)
    }

    @Test
    fun `la merma a mano con nota la enseña en el detalle`() {
        val id = runBlocking { e.comoEncargado { casos.altaProductoStock("Leche", UnidadStock.L, Cents(100), Milesimas(10_000), null, "fam-stock-01") } }
        e.reloj.ts += 1_000
        runBlocking { e.comoEncargado { casos.mermaDeStock(id, Milesimas(1_000), MotivoMermaStock.OTRO, "Cortada") } }
        val vm = abierto()
        vm.verFicha(id)
        val l = vm.estado.value.ficha!!.libro.first()
        assertEquals("Merma · Otro · -1 L · 1,00 €", l.titulo)
        assertEquals("Cortada", l.detalle)
    }

    // --- Subpantallas ---

    @Test
    fun `Recuento, Recuentos y Mermas cambian de pantalla y volver deja la lista`() {
        val vm = abierto()
        assertEquals(SubpantallaStock.LISTA, vm.estado.value.subpantalla)
        vm.verRecuento()
        assertEquals(SubpantallaStock.RECUENTO, vm.estado.value.subpantalla)
        vm.volverALista()
        vm.verRecuentos()
        assertEquals(SubpantallaStock.RECUENTOS, vm.estado.value.subpantalla)
        vm.verMermas()
        assertEquals(SubpantallaStock.MERMAS, vm.estado.value.subpantalla)
        vm.cerrar()
        assertEquals(SubpantallaStock.LISTA, vm.estado.value.subpantalla)
    }

    // --- Cambiar datos ---

    @Test
    fun `cambiar datos trae los de ahora y guarda nombre, coste y mínimo`() {
        val id = producto("Harina", coste = 120, minimo = 2_500)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCambiar()
        val d = vm.estado.value.cambiar!!
        assertEquals(CambiarStockDialogo("Harina", "1,20", "2,5", familiaId = "fam-stock-01"), d)
        vm.cambiarDatos(d.copy(nombre = "Harina de trigo", coste = "1,5", minimo = ""))
        vm.guardarCambiar()
        assertNull(vm.estado.value.cambiar)
        assertEquals("Datos guardados", vm.mensaje.value)
        val p = vm.estado.value.ficha!!.fila.producto
        assertEquals("Harina de trigo", p.nombre)
        assertEquals(Cents(150), p.coste)
        assertNull(p.minimo)
    }

    @Test
    fun `cambiar datos trae el coste medio y guardar sin tocarlo no cambia ningún coste`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        val vm = abierto()
        vm.verFicha("stk-refresco")
        vm.pedirCambiar()
        assertEquals("1,50", vm.estado.value.cambiar!!.coste)
        // Otra compra mientras el diálogo está abierto: lo no tocado sigue sin tocarse.
        e.reloj.ts += 1_000
        runBlocking { e.comoEncargado { casos.entradaDeMercancia("stk-refresco", Milesimas(20_000), Cents.of(3), null) } }
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(nombre = "Refresco de limón"))
        vm.guardarCambiar()
        assertNull(vm.estado.value.cambiar)
        val fila = vm.estado.value.ficha!!.fila
        assertEquals("Refresco de limón", fila.producto.nombre)
        assertEquals("Coste medio: 2,25 €/ud · Última compra: 3,00 €/ud", fila.textoCosteFicha)
        assertEquals(3, movimientos("stk-refresco").size)
    }

    @Test
    fun `cambiar el coste con existencias lo deja en la ficha y en el libro, y a 0 queda Sin coste`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        val vm = abierto()
        vm.verFicha("stk-refresco")
        vm.pedirCambiar()
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(coste = "0,45"))
        vm.guardarCambiar()
        assertEquals("Coste: 0,45 €/ud", vm.estado.value.ficha!!.fila.textoCosteFicha)
        assertEquals("Coste cambiado · 0,45 €/ud", vm.estado.value.ficha!!.libro.first().titulo)

        e.reloj.ts += 1_000
        vm.pedirCambiar()
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(coste = "0"))
        vm.guardarCambiar()
        assertEquals("Sin coste", vm.estado.value.ficha!!.fila.textoCosteFicha)
        assertEquals("Coste cambiado · Sin coste", vm.estado.value.ficha!!.libro.first().titulo)
    }

    @Test
    fun `cambiar datos con errores los deja en el diálogo`() {
        producto("Sal")
        val id = producto("Harina")
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCambiar()
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(nombre = "sal", minimo = "x"))
        vm.guardarCambiar()
        assertEquals("Cantidad no válida", vm.estado.value.cambiar!!.errores.single { it.campo == "minimo" }.texto)

        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(minimo = ""))
        vm.guardarCambiar()
        assertEquals("Ya hay un producto con ese nombre.", vm.estado.value.cambiar!!.errores.single { it.campo == "nombre" }.texto)
        assertEquals("Harina", runBlocking { e.stock.producto(id)!!.nombre })
    }

    @Test
    fun `sin la sesión del encargado no se guarda y lo dice en el diálogo`() {
        val id = producto("Harina", inicial = 1_000)
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirEntrada()
        vm.cambiarEntrada(vm.estado.value.entrada!!.copy(cantidad = "1"))
        e.sesion.cerrar()
        vm.guardarEntrada()
        val d = vm.estado.value.entrada!!
        assertEquals("No tienes permiso para gestionar el stock", d.errores.single { it.campo == CAMPO_GENERAL }.texto)
        assertFalse(d.guardando)
        assertEquals(1, movimientos(id).size)
    }

    // --- Escandallos y libro paginado ---

    private fun movimiento(
        id: String,
        productoId: String,
        ts: Long,
        cantidad: Long = -100,
        tipo: TipoMovimientoStock = TipoMovimientoStock.CORRECCION,
        ventaId: String? = null,
    ) = runBlocking {
        e.stock.insertarMovimiento(
            MovimientoStock(
                id, productoId, ts, LocalDate.of(2026, 11, 12), tipo, Milesimas(cantidad), costeUnitario = null,
                motivo = if (tipo == TipoMovimientoStock.CORRECCION) MotivoCorreccionStock.ERROR else null,
                nota = null, porId = "emp-encargado", ventaId = ventaId,
            ),
        )
    }

    private fun venta(id: String, numero: Long) {
        e.ventas.ventas[id] = Venta(
            id, "T", numero, "cuenta-x", e.reloj.ts, "emp-encargado", "disp-1", emptyList(),
            Pago(MetodoPago.EFECTIVO, Cents.ZERO, null, null),
        )
    }

    @Test
    fun `el libro carga 50 movimientos y Ver más trae los siguientes hasta que no quedan`() {
        e.reloj.ts = ts("2026-11-12T08:00")
        val id = producto("Harina", inicial = 1_000)
        (1..119).forEach { movimiento("m-%03d".format(it), id, ts("2026-11-12T08:00") + it * 60_000L) }
        val vm = abierto()
        vm.verFicha(id)
        assertEquals(50, vm.estado.value.ficha!!.libro.size)
        assertTrue(vm.estado.value.ficha!!.hayMas)

        vm.verMas()
        assertEquals(100, vm.estado.value.ficha!!.libro.size)
        assertTrue(vm.estado.value.ficha!!.hayMas)

        vm.verMas()
        val libro = vm.estado.value.ficha!!.libro
        assertEquals(120, libro.size)
        assertFalse(vm.estado.value.ficha!!.hayMas)
        assertEquals(120, libro.map { it.fecha }.distinct().size)
        assertEquals("Existencia inicial", libro.last().tipo)
    }

    @Test
    fun `con justo 50 movimientos Ver más no trae nada y desaparece`() {
        e.reloj.ts = ts("2026-11-12T08:00")
        val id = producto("Harina", inicial = 1_000)
        (1..49).forEach { movimiento("m-%03d".format(it), id, ts("2026-11-12T08:00") + it * 60_000L) }
        val vm = abierto()
        vm.verFicha(id)
        assertTrue(vm.estado.value.ficha!!.hayMas)
        vm.verMas()
        assertEquals(50, vm.estado.value.ficha!!.libro.size)
        assertFalse(vm.estado.value.ficha!!.hayMas)
    }

    @Test
    fun `tras Ver más, un movimiento nuevo sale arriba sin perder lo cargado`() {
        e.reloj.ts = ts("2026-11-12T08:00")
        val id = producto("Harina", inicial = 1_000)
        (1..119).forEach { movimiento("m-%03d".format(it), id, ts("2026-11-12T08:00") + it * 60_000L) }
        val vm = abierto()
        vm.verFicha(id)
        vm.verMas()
        e.reloj.ts = ts("2026-11-13T09:00")
        runBlocking { e.comoEncargado { casos.entradaDeMercancia(id, Milesimas(1_000), Cents(120), null) } }
        val f = vm.estado.value.ficha!!
        assertEquals("Entrada", f.libro.first().tipo)
        assertEquals(100, f.libro.size)
        assertTrue(f.hayMas)
        vm.verMas()
        assertEquals(121, vm.estado.value.ficha!!.libro.size)
        assertEquals(121, vm.estado.value.ficha!!.libro.map { it.fecha }.distinct().size)
    }

    @Test
    fun `un movimiento de venta se lee con su ticket`() {
        e.reloj.ts = ts("2026-11-12T08:00")
        val id = producto("Cerveza barril", unidad = UnidadStock.L, inicial = 10_000)
        venta("venta-1", 123)
        movimiento("m-1", id, ts("2026-11-12T21:00"), -400, TipoMovimientoStock.VENTA, ventaId = "venta-1")
        movimiento("m-2", id, ts("2026-11-12T22:00"), -200, TipoMovimientoStock.VENTA, ventaId = "venta-que-no-esta")
        val vm = abierto()
        vm.verFicha(id)
        val libro = vm.estado.value.ficha!!.libro
        assertEquals("Venta · -0,2 L", libro[0].titulo)
        assertEquals("Venta · T-000123 · -0,4 L", libro[1].titulo)
        assertEquals("12/11/2026 21:00", libro[1].fecha)
        assertEquals("Existencia inicial · +10 L · 1,20 €/L", libro[2].titulo)
    }

    @Test
    fun `la ficha dice en qué platos y formatos se usa`() {
        val id = producto("Cerveza barril", unidad = UnidadStock.L)
        val otro = producto("Limón", unidad = UnidadStock.UD, inicial = 1_000)
        runBlocking {
            e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(id, Milesimas(100))))
            e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(id, Milesimas(200))))
        }
        val vm = abierto()
        vm.verFicha(id)
        assertEquals(listOf("Caña · Caña", "Secreto ibérico · Ración"), vm.estado.value.ficha!!.usadoEn)
        vm.verFicha(otro)
        assertTrue(vm.estado.value.ficha!!.usadoEn.isEmpty())
    }

    @Test
    fun `un producto en uso no se da de baja y sale el mensaje del caso de uso`() {
        val id = producto("Cerveza barril", unidad = UnidadStock.L)
        runBlocking { e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(id, Milesimas(200)))) }
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirBaja()
        vm.darDeBaja()
        // En la ficha, no en el aviso general, que la ficha taparía.
        assertEquals("Quítalo antes de: Caña · Caña", vm.estado.value.errorFicha)
        assertNull(vm.mensaje.value)
        assertTrue(runBlocking { e.stock.producto(id)!!.activo })
        assertTrue(vm.estado.value.ficha!!.fila.producto.activo)
    }

    @Test
    fun `el error de la ficha se queda hasta otra acción o hasta cerrarla`() {
        val id = producto("Cerveza barril", unidad = UnidadStock.L)
        runBlocking { e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(id, Milesimas(200)))) }
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirBaja()
        vm.darDeBaja()
        assertEquals("Quítalo antes de: Caña · Caña", vm.estado.value.errorFicha)
        // Un movimiento que refresca la ficha no lo borra.
        runBlocking { e.comoEncargado { casos.corregirStock(id, Milesimas(1_000), MotivoCorreccionStock.ERROR, "") } }
        assertEquals("Quítalo antes de: Caña · Caña", vm.estado.value.errorFicha)

        vm.pedirEntrada()
        assertNull(vm.estado.value.errorFicha)
        vm.cerrarEntrada()

        vm.pedirBaja()
        vm.darDeBaja()
        assertEquals("Quítalo antes de: Caña · Caña", vm.estado.value.errorFicha)
        vm.cerrarFicha()
        assertNull(vm.estado.value.errorFicha)
        vm.verFicha(id)
        assertNull(vm.estado.value.errorFicha)
    }

    // --- Clasificación: familias, buscador y maestros ---

    private fun sinFamilia(nombre: String): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, UnidadStock.KG, Cents(120), Milesimas(1_000), null, null, exigirFamilia = false) }
    }

    private fun clasificado(nombre: String, familiaId: String?): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, UnidadStock.KG, Cents(120), Milesimas(1_000), null, familiaId, exigirFamilia = false) }
    }

    @Test
    fun `abrir trae las familias, proveedores y ubicaciones con los de baja`() {
        val vm = abierto()
        assertEquals(15, vm.estado.value.familias.size)
        assertEquals("Cervezas", vm.estado.value.familias.first().nombre)
        assertTrue(vm.estado.value.proveedores.isEmpty())
        assertEquals(listOf("Almacén", "Cámara", "Congelador", "Barra"), vm.estado.value.ubicaciones.map { it.nombre })
    }

    @Test
    fun `el buscador encuentra por trozo del nombre sin mayúsculas ni tildes`() {
        producto("Refresco de cola")
        producto("Refresco de cola sin azúcar")
        producto("Harina")
        val vm = abierto()
        vm.buscar("cola")
        assertEquals(listOf("Refresco de cola", "Refresco de cola sin azúcar"), vm.nombres())
        vm.buscar("AZUCAR")
        assertEquals(listOf("Refresco de cola sin azúcar"), vm.nombres())
    }

    @Test
    fun `los grupos siguen el orden de las familias y Sin familia va al final`() {
        clasificado("Rioja", "fam-stock-03")
        clasificado("Barril", "fam-stock-01")
        sinFamilia("Suelto")
        val vm = abierto()
        assertEquals(
            listOf("Cervezas" to listOf("Barril"), "Vinos" to listOf("Rioja"), "Sin familia" to listOf("Suelto")),
            vm.estado.value.grupos.map { (g, l) -> g to l.map { it.producto.nombre } },
        )
    }

    @Test
    fun `el chip de una familia filtra y se combina con el buscador y con ocultar los de baja`() {
        clasificado("Barril", "fam-stock-01")
        clasificado("Lata", "fam-stock-01")
        val rioja = clasificado("Rioja", "fam-stock-03")
        sinFamilia("Suelto")
        val vm = abierto()
        vm.filtrarFamilia("fam-stock-01")
        assertEquals(listOf("Barril", "Lata"), vm.nombres())
        vm.buscar("lat")
        assertEquals(listOf("Lata"), vm.nombres())
        vm.buscar("")
        vm.filtrarFamilia(SIN_FAMILIA_ID)
        assertEquals(listOf("Suelto"), vm.nombres())
        vm.filtrarFamilia("fam-stock-03")
        baja(rioja)
        vm.cambiarOcultarBaja(true)
        assertTrue(vm.nombres().isEmpty())
        vm.filtrarFamilia(null)
        assertEquals(listOf("Barril", "Lata", "Suelto"), vm.nombres())
    }

    @Test
    fun `un producto de una familia dada de baja sigue en su grupo con su nombre`() {
        val id = clasificado("Rioja", "fam-stock-03")
        baja(id)
        runBlocking { e.comoEncargado { casos.bajaMaestroStock(TipoMaestroStock.FAMILIA, "fam-stock-03") } }
        runBlocking { e.comoEncargado { casos.recuperarProductoStock(id) } }
        val vm = abierto()
        assertEquals(listOf("Vinos"), vm.estado.value.grupos.map { it.first })
    }

    @Test
    fun `el alta guarda la clasificación elegida`() {
        val prov = runBlocking { e.comoEncargado { casos.altaMaestroStock(TipoMaestroStock.PROVEEDOR, "Makro") } }
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(
            vm.estado.value.alta!!.copy(
                nombre = "Rioja", unidad = UnidadStock.UD, coste = "3", inicial = "6", familiaId = "fam-stock-03",
                tipo = TipoArticulo.MERCANCIA, proveedorId = prov, ubicacionId = "loc-barra",
            ),
        )
        vm.guardarAlta()
        assertNull(vm.estado.value.alta)
        val p = vm.estado.value.productos.single().producto
        assertEquals("fam-stock-03", p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals(prov, p.proveedorId)
        assertEquals("loc-barra", p.ubicacionId)
    }

    @Test
    fun `el alta sin familia lo dice en su campo y no guarda`() {
        val vm = abierto()
        vm.nuevo()
        assertEquals(TipoArticulo.MATERIA_PRIMA, vm.estado.value.alta!!.tipo)
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Rioja", coste = "3", inicial = "6"))
        vm.guardarAlta()
        assertNotNull(vm.estado.value.alta!!.errores.firstOrNull { it.campo == "familia" })
        assertTrue(vm.estado.value.productos.isEmpty())
    }

    @Test
    fun `cambiar datos trae la clasificación de ahora y cambiar solo el coste la conserva`() {
        val prov = runBlocking { e.comoEncargado { casos.altaMaestroStock(TipoMaestroStock.PROVEEDOR, "Makro") } }
        val id = runBlocking {
            e.comoEncargado {
                casos.altaProductoStock("Rioja", UnidadStock.UD, Cents(300), Milesimas(1_000), null, "fam-stock-03", TipoArticulo.MERCANCIA, prov, "loc-barra")
            }
        }
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCambiar()
        val d = vm.estado.value.cambiar!!
        assertEquals("fam-stock-03", d.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, d.tipo)
        assertEquals(prov, d.proveedorId)
        assertEquals("loc-barra", d.ubicacionId)

        vm.cambiarDatos(d.copy(coste = "3,5"))
        vm.guardarCambiar()
        assertNull(vm.estado.value.cambiar)
        val p = runBlocking { e.stock.producto(id)!! }
        assertEquals(Cents(350), p.coste)
        assertEquals("fam-stock-03", p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals(prov, p.proveedorId)
        assertEquals("loc-barra", p.ubicacionId)
    }

    @Test
    fun `un producto sin familia se guarda sin elegirla y se puede clasificar después`() {
        val id = sinFamilia("Harina")
        val vm = abierto()
        vm.verFicha(id)
        vm.pedirCambiar()
        assertNull(vm.estado.value.cambiar!!.familiaId)
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(coste = "2"))
        vm.guardarCambiar()
        assertNull(vm.estado.value.cambiar)
        assertNull(runBlocking { e.stock.producto(id)!!.familiaId })

        vm.pedirCambiar()
        vm.cambiarDatos(vm.estado.value.cambiar!!.copy(familiaId = "fam-stock-13", ubicacionId = "loc-camara"))
        vm.guardarCambiar()
        val p = runBlocking { e.stock.producto(id)!! }
        assertEquals("fam-stock-13", p.familiaId)
        assertEquals("loc-camara", p.ubicacionId)
    }

    @Test
    fun `la lista de maestros se abre, da de alta, cambia el nombre y ordena`() {
        val vm = abierto()
        vm.verMaestros(TipoMaestroStock.PROVEEDOR)
        assertEquals(TipoMaestroStock.PROVEEDOR, vm.estado.value.maestros!!.tipo)

        vm.nuevoMaestro()
        vm.cambiarNombreMaestro("Makro")
        vm.guardarMaestro()
        assertNull(vm.estado.value.maestros!!.edicion)
        vm.nuevoMaestro()
        vm.cambiarNombreMaestro("Coca-Cola")
        vm.guardarMaestro()
        assertEquals(listOf("Makro", "Coca-Cola"), vm.estado.value.proveedores.map { it.nombre })

        val coca = vm.estado.value.proveedores[1]
        vm.moverMaestro(coca.id, subir = true)
        assertEquals(listOf("Coca-Cola", "Makro"), vm.estado.value.proveedores.map { it.nombre })

        vm.renombrarMaestro(coca.id)
        assertEquals("Coca-Cola", vm.estado.value.maestros!!.edicion!!.texto)
        vm.cambiarNombreMaestro("Coca Cola SL")
        vm.guardarMaestro()
        assertEquals("Coca Cola SL", vm.estado.value.proveedores.first().nombre)
        vm.cerrarMaestros()
        assertNull(vm.estado.value.maestros)
    }

    @Test
    fun `un nombre repetido se dice dentro del diálogo y no lo cierra`() {
        val vm = abierto()
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.nuevoMaestro()
        vm.cambiarNombreMaestro("cervezas")
        vm.guardarMaestro()
        val m = vm.estado.value.maestros!!
        assertEquals("Ya existe una familia con ese nombre", m.edicion!!.error)
        assertFalse(m.edicion!!.guardando)
        assertEquals(15, vm.estado.value.familias.size)
    }

    @Test
    fun `dar de baja un maestro en uso lo rechaza dentro de la lista y recuperar lo deja activo`() {
        clasificado("Barril", "fam-stock-01")
        val vm = abierto()
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.bajaMaestro("fam-stock-01")
        assertEquals("La usa 1 producto de inventario activo: Barril", vm.estado.value.maestros!!.error)
        assertTrue(vm.estado.value.familias.first { it.id == "fam-stock-01" }.activo)

        vm.bajaMaestro("fam-stock-02")
        assertNull(vm.estado.value.maestros!!.error)
        assertFalse(vm.estado.value.familias.first { it.id == "fam-stock-02" }.activo)
        vm.recuperarMaestro("fam-stock-02")
        assertTrue(vm.estado.value.familias.first { it.id == "fam-stock-02" }.activo)
    }

    @Test
    fun `sin la sesión del encargado un maestro no se cambia y lo dice`() {
        val vm = abierto()
        vm.verMaestros(TipoMaestroStock.UBICACION)
        vm.nuevoMaestro()
        vm.cambiarNombreMaestro("Terraza")
        e.sesion.cerrar()
        vm.guardarMaestro()
        assertEquals("No tienes permiso para gestionar el stock", vm.estado.value.maestros!!.edicion!!.error)
    }

    @Test
    fun `con ocultar los de baja no hay chip de una familia ni de Sin familia cuyos productos están todos de baja, salvo el marcado`() {
        clasificado("Barril", "fam-stock-01")
        baja(clasificado("Rioja", "fam-stock-03"))
        baja(sinFamilia("Suelto"))
        val vm = abierto()
        assertEquals(listOf("fam-stock-01", "fam-stock-03"), vm.estado.value.familiasConProductos.map { it.id })
        assertTrue(vm.estado.value.haySinFamilia)
        vm.cambiarOcultarBaja(true)
        assertEquals(listOf("fam-stock-01"), vm.estado.value.familiasConProductos.map { it.id })
        assertFalse(vm.estado.value.haySinFamilia)
        vm.filtrarFamilia("fam-stock-03")
        assertEquals(listOf("fam-stock-01", "fam-stock-03"), vm.estado.value.familiasConProductos.map { it.id })
        vm.filtrarFamilia(SIN_FAMILIA_ID)
        assertTrue(vm.estado.value.haySinFamilia)
    }

    @Test
    fun `el chip marcado sigue saliendo aunque ya no tenga productos`() {
        val id = sinFamilia("Suelto")
        val vm = abierto()
        vm.filtrarFamilia(SIN_FAMILIA_ID)
        runBlocking { e.comoEncargado { casos.cambiarProductoStock(id, "Suelto", Cents(120), null, "fam-stock-03", TipoArticulo.MATERIA_PRIMA, null, null) } }
        assertTrue(vm.estado.value.haySinFamilia)
        vm.filtrarFamilia("fam-stock-05")
        assertEquals(listOf("fam-stock-03", "fam-stock-05"), vm.estado.value.familiasConProductos.map { it.id })
        vm.filtrarFamilia(null)
        assertEquals(listOf("fam-stock-03"), vm.estado.value.familiasConProductos.map { it.id })
        assertFalse(vm.estado.value.haySinFamilia)
    }

    /** Un puerto de maestros cuyos cambios esperan a [puerta] y, con [fallar], fallan de forma inesperada. */
    private class MaestrosQueEspera(private val base: MaestrosStockRepository) : MaestrosStockRepository by base {
        val puerta = CompletableDeferred<Unit>()
        var fallar = false

        override suspend fun actualizar(m: MaestroStock) {
            puerta.await()
            if (fallar) throw IllegalStateException("fallo de prueba")
            base.actualizar(m)
        }
    }

    private fun VistaStock.idsFamilias() = familias.map { it.id }

    @Test
    fun `dos toques en subir mueven un solo puesto y al terminar el siguiente funciona`() {
        val espera = MaestrosQueEspera(e.maestrosStock)
        val vm = abierto(casosGestion(e, maestros = espera))
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.moverMaestro("fam-stock-03", subir = true)
        vm.moverMaestro("fam-stock-03", subir = true)
        espera.puerta.complete(Unit)
        assertEquals(listOf("fam-stock-01", "fam-stock-03", "fam-stock-02"), vm.estado.value.idsFamilias().take(3))

        vm.moverMaestro("fam-stock-03", subir = true)
        assertEquals(listOf("fam-stock-03", "fam-stock-01", "fam-stock-02"), vm.estado.value.idsFamilias().take(3))
    }

    @Test
    fun `dos bajas seguidas no dan un error falso`() {
        val espera = MaestrosQueEspera(e.maestrosStock)
        val vm = abierto(casosGestion(e, maestros = espera))
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.bajaMaestro("fam-stock-02")
        vm.bajaMaestro("fam-stock-02")
        espera.puerta.complete(Unit)
        assertNull(vm.estado.value.maestros!!.error)
        assertFalse(vm.estado.value.familias.first { it.id == "fam-stock-02" }.activo)
    }

    @Test
    fun `tras una acción que falla la siguiente funciona`() {
        val espera = MaestrosQueEspera(e.maestrosStock)
        espera.puerta.complete(Unit)
        espera.fallar = true
        val vm = abierto(casosGestion(e, maestros = espera))
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.moverMaestro("fam-stock-03", subir = true)
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.estado.value.maestros!!.error)

        espera.fallar = false
        vm.moverMaestro("fam-stock-03", subir = true)
        assertNull(vm.estado.value.maestros!!.error)
        assertEquals("fam-stock-03", vm.estado.value.familias[1].id)
    }

    @Test
    fun `al cerrar y reabrir la pestaña con una acción a medias la siguiente funciona`() {
        val espera = MaestrosQueEspera(e.maestrosStock)
        val vm = abierto(casosGestion(e, maestros = espera))
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.moverMaestro("fam-stock-03", subir = true)
        vm.cerrar()
        vm.abrir()
        espera.puerta.complete(Unit)
        vm.verMaestros(TipoMaestroStock.FAMILIA)
        vm.moverMaestro("fam-stock-03", subir = true)
        assertEquals("fam-stock-03", vm.estado.value.familias[1].id)
    }

    // --- Elaborar ---

    /** Un alioli sin elaborar todavía, con lo que lleva: 1 L de aceite, 0,1 kg de ajo y 6 huevos. */
    private inner class Alioli {
        val aceite = producto("Aceite", UnidadStock.L, coste = 400, inicial = 5_000)
        val ajo = producto("Ajo", coste = 500, inicial = 1_000)
        val huevo = producto("Huevo", UnidadStock.UD, coste = 20, inicial = 30_000)
        val id = elaboracion("Alioli")
        val receta = listOf(Gasto(aceite, Milesimas(1_000)), Gasto(ajo, Milesimas(100)), Gasto(huevo, Milesimas(6_000)))

        fun lote(salen: Long = 1_200, gastos: List<Gasto> = receta, nota: String? = null) = runBlocking {
            e.reloj.ts += 60_000
            e.comoEncargado { casos.elaborar(id, Milesimas(salen), gastos, nota) }
        }

        /** La ficha del alioli con la ventana de elaborar abierta. */
        fun elaborando(c: CasosGestion = casos) = abierto(c).also {
            it.verFicha(id)
            it.pedirElaborar()
        }
    }

    private fun elaboracion(nombre: String): String = runBlocking {
        e.comoEncargado {
            casos.altaProductoStock(nombre, UnidadStock.KG, Cents.ZERO, Milesimas.CERO, null, "fam-stock-10", TipoArticulo.ELABORACION_PROPIA)
        }
    }

    private fun StockViewModel.elaborar() = estado.value.elaborar!!

    private fun StockViewModel.cantidades() = elaborar().lineas.map { it.nombre to it.cantidad }

    private fun StockViewModel.libro() = estado.value.ficha!!.libro

    @Test
    fun `sin lotes la ventana de elaborar se abre vacía, y en lo que no es elaboración propia no se abre`() {
        val a = Alioli()
        val vm = a.elaborando()
        assertEquals(ElaborarStockDialogo(), vm.elaborar())
        vm.cerrarElaborar()
        vm.verFicha(a.aceite)
        vm.pedirElaborar()
        assertNull(vm.estado.value.elaborar)
    }

    @Test
    fun `ajustar parte siempre del lote anterior y respeta lo añadido y lo quitado a mano`() {
        val a = Alioli()
        val sal = producto("Sal", coste = 50)
        a.lote()
        val vm = a.elaborando()
        assertEquals("1,2", vm.elaborar().salen)
        assertEquals(listOf("Aceite" to "1", "Ajo" to "0,1", "Huevo" to "6"), vm.cantidades())
        assertFalse(vm.estado.value.sePuedeAjustar)

        vm.quitarGasto(a.ajo)
        vm.anadirGasto(sal)
        vm.cambiarGasto(sal, "0,01")
        for (malo in listOf("", "0", "x", "1,2", "1,20")) {
            vm.cambiarSalen(malo)
            assertFalse(malo, vm.estado.value.sePuedeAjustar)
        }
        vm.cambiarSalen("0,4")
        assertTrue(vm.estado.value.sePuedeAjustar)
        vm.ajustarGastos()
        assertEquals(listOf("Aceite" to "0,333", "Huevo" to "2", "Sal" to "0,01"), vm.cantidades())
        // De lo ya ajustado saldrían 0,999 L.
        vm.cambiarSalen("2,4")
        vm.ajustarGastos()
        assertEquals(listOf("Aceite" to "2", "Huevo" to "12", "Sal" to "0,01"), vm.cantidades())
        // Quitado y vuelto a añadir, es de quien lo escribe.
        vm.quitarGasto(a.aceite)
        vm.anadirGasto(a.aceite)
        vm.cambiarGasto(a.aceite, "3")
        vm.ajustarGastos()
        assertEquals("3", vm.elaborar().lineas.single { it.productoId == a.aceite }.cantidad)
    }

    @Test
    fun `tras ajustar, volver a la cantidad del lote anterior deja recuperar las suyas`() {
        val a = Alioli()
        a.lote()
        val vm = a.elaborando()
        val suyas = vm.cantidades()
        vm.cambiarSalen("2,4")
        assertTrue(vm.estado.value.sePuedeAjustar)
        vm.ajustarGastos()
        assertFalse(vm.estado.value.sePuedeAjustar)
        vm.cambiarSalen("1,2")
        assertTrue(vm.estado.value.sePuedeAjustar)
        vm.ajustarGastos()
        assertEquals(suyas, vm.cantidades())
        assertFalse(vm.estado.value.sePuedeAjustar)

        // Lo tocado a mano cuenta, aunque no se lea; lo mismo escrito de otra forma, no.
        for ((texto, sale) in listOf("0,3" to true, "" to true, "0,10" to false)) {
            vm.cambiarGasto(a.ajo, texto)
            assertEquals(texto, sale, vm.estado.value.sePuedeAjustar)
        }
        vm.cambiarGasto(a.ajo, "0,3")
        vm.ajustarGastos()
        assertEquals(suyas, vm.cantidades())
    }

    @Test
    fun `con muchos en negativo se nombran tres y se dice cuántos más`() {
        val a = Alioli()
        val vm = a.elaborando()
        fun gastaDeMas(nombre: String) = producto(nombre, inicial = 0).let { vm.anadirGasto(it); vm.cambiarGasto(it, "1") }
        listOf("Sal", "Limón", "Perejil").forEach(::gastaDeMas)
        assertEquals("Quedará en negativo: Sal (-1 kg), Limón (-1 kg), Perejil (-1 kg)", vm.estado.value.textoEnNegativo)
        listOf("Vinagre", "Pimienta").forEach(::gastaDeMas)
        assertEquals("Quedará en negativo: Sal (-1 kg), Limón (-1 kg), Perejil (-1 kg) y 2 más", vm.estado.value.textoEnNegativo)
    }

    @Test
    fun `tras deshacer el primer lote la ficha dice Sin coste`() {
        val a = Alioli()
        a.lote()
        val vm = abierto()
        vm.verFicha(a.id)
        assertEquals("Coste: 4,75 €/kg", vm.estado.value.ficha!!.fila.textoCosteFicha)
        vm.pedirDeshacerLote()
        vm.deshacerLote()
        assertEquals("Sin coste", vm.estado.value.ficha!!.fila.textoCosteFicha)
    }

    @Test
    fun `el coste del lote se recalcula al escribir, y mientras falte algo por leer no sale`() {
        val a = Alioli()
        a.lote()
        val vm = a.elaborando()
        assertEquals("Coste del lote: 5,70 € · 4,75 €/kg", vm.estado.value.textoCosteLote)
        vm.cambiarSalen("1")
        assertEquals("Coste del lote: 5,70 € · 5,70 €/kg", vm.estado.value.textoCosteLote)
        vm.cambiarSalen("")
        assertNull(vm.estado.value.textoCosteLote)
        vm.cambiarSalen("1")
        vm.cambiarGasto(a.ajo, "0,")
        assertNull(vm.estado.value.textoCosteLote)
        vm.cambiarGasto(a.ajo, "0")
        assertNull(vm.estado.value.textoCosteLote)
        a.receta.forEach { vm.quitarGasto(it.productoId) }
        assertNull(vm.estado.value.textoCosteLote)
    }

    @Test
    fun `los que no tienen coste se nombran todos`() {
        val a = Alioli()
        val vm = a.elaborando()
        vm.cambiarSalen("1")
        listOf("Sal", "Agua", "Hielo").forEachIndexed { i, nombre ->
            val id = producto(nombre, coste = 0)
            vm.anadirGasto(id)
            vm.cambiarGasto(id, "1")
            val esperado = listOf("Sal", "Sal y Agua", "Sal, Agua y Hielo")[i]
            assertEquals("Coste sin completar: falta el de $esperado", vm.estado.value.textoCosteLote)
        }
    }

    @Test
    fun `avisa de lo que queda por debajo de cero, no de lo que se queda a cero`() {
        val a = Alioli()
        runBlocking { e.comoEncargado { casos.corregirStock(a.ajo, Milesimas(-1_500), MotivoCorreccionStock.ERROR, null) } }
        val vm = a.elaborando()
        vm.anadirGasto(a.aceite)
        vm.cambiarGasto(a.aceite, "5")
        vm.anadirGasto(a.ajo)
        assertNull(vm.estado.value.textoEnNegativo)
        vm.cambiarGasto(a.ajo, "0,1")
        assertEquals("Quedará en negativo: Ajo (-0,6 kg)", vm.estado.value.textoEnNegativo)
        vm.cambiarGasto(a.aceite, "5,4")
        assertEquals("Quedará en negativo: Aceite (-0,4 L), Ajo (-0,6 kg)", vm.estado.value.textoEnNegativo)
    }

    @Test
    fun `el selector ofrece los activos menos el propio y los puestos, y no deja repetir`() {
        val a = Alioli()
        baja(producto("Sal"))
        val otra = elaboracion("Salsa verde")
        val vm = a.elaborando()
        vm.elegirGasto()
        assertTrue(vm.elaborar().eligiendo)
        vm.anadirGasto(a.aceite)
        assertFalse(vm.elaborar().eligiendo)
        vm.anadirGasto(a.aceite)
        vm.anadirGasto(a.id)
        assertEquals(listOf("Aceite" to ""), vm.cantidades())
        val grupos = vm.estado.value.opcionesParaElaborar("")
        assertEquals(setOf(a.ajo, a.huevo, otra), grupos.flatMap { it.second }.map { it.id }.toSet())
        assertEquals(2, grupos.size)
        assertEquals(listOf(a.huevo), vm.estado.value.opcionesParaElaborar("HUE").flatMap { it.second }.map { it.id })
    }

    @Test
    fun `guardar sin nada o con algo que no se lee lo dice en cada campo y no apunta nada`() {
        val a = Alioli()
        val vm = a.elaborando()
        val antes = e.stock.guardados.size
        fun errores() = vm.elaborar().errores.associate { it.campo to it.texto }
        vm.guardarElaborar()
        assertEquals(mapOf("salen" to "Escribe cuánto ha salido.", "gastos" to "Añade lo que lleva."), errores())
        // Cada uno se quita al cambiar lo suyo.
        vm.cambiarSalen("1,2345")
        assertEquals(setOf("gastos"), errores().keys)
        vm.anadirGasto(a.huevo)
        assertTrue(errores().isEmpty())
        vm.cambiarGasto(a.huevo, "1,5")
        vm.guardarElaborar()
        assertEquals(mapOf("salen" to "Cantidad no válida", "gasto-${a.huevo}" to "Cantidad no válida"), errores())
        // Lo que rechaza el caso de uso vuelve también a su campo.
        vm.cambiarSalen("1")
        vm.cambiarGasto(a.huevo, "0")
        vm.guardarElaborar()
        assertEquals(mapOf("gasto-${a.huevo}" to "La cantidad no puede ser cero."), errores())
        assertFalse(vm.elaborar().guardando)
        assertEquals(antes, e.stock.guardados.size)
    }

    @Test
    fun `dos toques en Guardar apuntan un solo lote, con su nota`() {
        val a = Alioli()
        a.lote()
        val antes = e.stock.guardados.size
        val espera = StockQueEspera(e.stock)
        val vm = a.elaborando(casosGestion(e, stock = espera))
        vm.cambiarNotaLote("Para el sábado")
        e.reloj.ts += 60_000
        vm.guardarElaborar()
        vm.guardarElaborar()
        assertTrue(vm.elaborar().guardando)
        espera.puerta.complete(Unit)
        assertNull(vm.estado.value.elaborar)
        assertEquals("Lote apuntado", vm.mensaje.value)
        assertEquals(antes + 4, e.stock.guardados.size)
        assertEquals("Para el sábado", vm.libro().first().detalle)
    }

    @Test
    fun `abrir y cerrar el selector no borra los errores, y corregir un campo solo quita el suyo`() {
        val a = Alioli()
        a.lote()
        val vm = a.elaborando()
        fun campos() = vm.elaborar().errores.map { it.campo }.toSet()
        vm.cambiarSalen("x")
        vm.cambiarGasto(a.ajo, "x")
        vm.cambiarGasto(a.huevo, "x")
        vm.guardarElaborar()
        val todos = setOf("salen", "gasto-${a.ajo}", "gasto-${a.huevo}")
        assertEquals(todos, campos())
        vm.elegirGasto()
        vm.cerrarSelectorGasto()
        vm.cambiarNotaLote("Para el sábado")
        vm.cambiarGasto(a.aceite, "2")
        assertEquals(todos, campos())
        vm.quitarGasto(a.ajo)
        assertEquals(setOf("salen", "gasto-${a.huevo}"), campos())
        vm.cambiarSalen("2,4")
        assertEquals(setOf("gasto-${a.huevo}"), campos())
        // Ajustar escribe la cantidad: deja de estar mal.
        vm.ajustarGastos()
        assertTrue(campos().isEmpty())
    }

    @Test
    fun `mientras se guarda el lote la ventana no se cierra, y un fallo sale en ella`() {
        val a = Alioli()
        a.lote()
        val falla = StockQueFalla(e.stock)
        val vm = a.elaborando(casosGestion(e, stock = falla))
        vm.guardarElaborar()
        vm.cerrarElaborar()
        assertTrue(vm.elaborar().guardando)
        falla.puerta.complete(Unit)
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.elaborar().errores.single { it.campo == CAMPO_GENERAL }.texto)
        assertNull(vm.estado.value.errorFicha)
        // Lo que no es de ningún campo se quita con el cambio siguiente.
        vm.cambiarNotaLote("Otra vez")
        assertTrue(vm.elaborar().errores.isEmpty())
        vm.cerrarElaborar()
        assertNull(vm.estado.value.elaborar)
    }

    /** Guarda un lote, sale de la pestaña antes de que acabe y abre otra ventana en la que escribe. */
    private fun otraVentanaMientrasGuarda(a: Alioli, c: CasosGestion): StockViewModel {
        val vm = a.elaborando(c)
        vm.guardarElaborar()
        vm.cerrar()
        vm.abrir()
        vm.verFicha(a.id)
        vm.pedirElaborar()
        vm.cambiarSalen("3")
        return vm
    }

    @Test
    fun `un guardado no cierra una ventana que no es la suya`() {
        val a = Alioli()
        a.lote()
        val antes = e.stock.guardados.size
        val espera = StockQueEspera(e.stock)
        val vm = otraVentanaMientrasGuarda(a, casosGestion(e, stock = espera))
        espera.puerta.complete(Unit)
        assertEquals(antes + 4, e.stock.guardados.size)
        assertEquals("3", vm.elaborar().salen)
    }

    @Test
    fun `el fallo de un guardado no sale en una ventana que no es la suya, sino en la ficha`() {
        val a = Alioli()
        a.lote()
        val falla = StockQueFalla(e.stock)
        val vm = otraVentanaMientrasGuarda(a, casosGestion(e, stock = falla))
        falla.puerta.complete(Unit)
        assertTrue(vm.elaborar().errores.isEmpty())
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.estado.value.errorFicha)
    }

    /** Un puerto que tarda en decir cuál fue el último lote hasta que se abre [puerta]. */
    private class LoteQueTarda(private val base: StockRepository) : StockRepository by base {
        var puerta: CompletableDeferred<Unit>? = null

        override suspend fun ultimoLote(productoId: String): MovimientoStock? {
            puerta?.await()
            return base.ultimoLote(productoId)
        }
    }

    @Test
    fun `si se cierra la ficha antes de leer el último lote la ventana no se abre`() {
        val a = Alioli()
        val lento = LoteQueTarda(e.stock)
        val vm = abierto(casosGestion(e, stock = lento))
        vm.verFicha(a.id)
        val puerta = CompletableDeferred<Unit>()
        lento.puerta = puerta
        vm.pedirElaborar()
        vm.cerrarFicha()
        puerta.complete(Unit)
        assertNull(vm.estado.value.elaborar)
    }

    @Test
    fun `el libro distingue un lote de uno deshecho, en lo elaborado y en lo gastado`() {
        val a = Alioli()
        a.lote(nota = "Para el sábado")
        val vm = abierto()
        vm.verFicha(a.id)
        assertEquals("Elaboración · +1,2 kg · 4,75 €/kg", vm.libro().first().titulo)
        assertEquals("Con: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud", vm.libro().first().gastado)
        assertEquals("Para el sábado", vm.libro().first().detalle)
        vm.verFicha(a.aceite)
        assertEquals("Elaboración · -1 L · 4,00 €/L", vm.libro().first().titulo)
        assertEquals("Alioli", vm.libro().first().detalle)
        assertNull(vm.libro().first().gastado)

        e.reloj.ts += 60_000
        vm.verFicha(a.id)
        assertEquals(Milesimas(1_200), vm.estado.value.ficha!!.loteADeshacer)
        vm.pedirDeshacerLote()
        assertTrue(vm.estado.value.confirmarDeshacer)
        vm.deshacerLote()
        vm.deshacerLote()
        assertEquals("Lote deshecho", vm.mensaje.value)
        assertNull(vm.estado.value.errorFicha)
        assertNull(vm.estado.value.ficha!!.loteADeshacer)
        assertEquals("Elaboración deshecha · -1,2 kg", vm.libro().first().titulo)
        assertEquals("Vuelve al inventario: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud", vm.libro().first().gastado)
        vm.verFicha(a.aceite)
        assertEquals("Elaboración deshecha · +1 L", vm.libro().first().titulo)
        assertEquals("Alioli", vm.libro().first().detalle)
    }

    @Test
    fun `una elaboración sin coste lo dice en el libro y en la ficha`() {
        val a = Alioli()
        val sal = producto("Sal", coste = 0)
        a.lote(gastos = listOf(Gasto(sal, Milesimas(500))))
        val vm = abierto()
        vm.verFicha(a.id)
        assertEquals("Elaboración · +1,2 kg · Sin coste", vm.libro().first().titulo)
        assertEquals("Sin coste", vm.estado.value.ficha!!.fila.textoCosteFicha)
        vm.verFicha(sal)
        assertEquals("Elaboración · -0,5 kg · Sin coste", vm.libro().first().titulo)
    }

    @Test
    fun `la ficha de una elaboración dice Último lote en lugar de Última compra`() {
        val a = Alioli()
        a.lote(salen = 1_200)
        a.lote(salen = 1_000)
        val vm = abierto()
        vm.verFicha(a.id)
        // 1,2 kg a 4,75 € y 1 kg a 5,70 €.
        assertEquals("Coste medio: 5,18 €/kg · Último lote: 5,70 €/kg", vm.estado.value.ficha!!.fila.textoCosteFicha)
    }

    /** Un puerto que cuenta cuántas veces se leen los detalles de unos movimientos. */
    private class DetallesContados(private val base: StockRepository) : StockRepository by base {
        val lecturas = mutableListOf<Int>()

        override suspend fun detalles(movimientoIds: Collection<String>): Map<String, List<DetalleMovimiento>> {
            lecturas += movimientoIds.size
            return base.detalles(movimientoIds)
        }
    }

    @Test
    fun `lo que llevó cada lote se lee de una vez por página`() {
        val a = Alioli()
        repeat(60) { a.lote(salen = 1_000, gastos = listOf(Gasto(a.huevo, Milesimas(1_000)))) }
        val contados = DetallesContados(e.stock)
        val vm = abierto(casosGestion(e, stock = contados))
        vm.verFicha(a.id)
        assertEquals(listOf(50), contados.lecturas)
        vm.verMas()
        assertEquals(2, contados.lecturas.size)
        assertEquals(60, vm.libro().count { it.gastado == "Con: Huevo 1 ud" })
    }
}
