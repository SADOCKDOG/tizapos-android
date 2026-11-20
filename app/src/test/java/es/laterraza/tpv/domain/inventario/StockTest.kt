package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de existencias, valor, mínimos y validaciones del producto de stock. */
class StockTest {

    private fun mov(cantidad: Long, tipo: TipoMovimientoStock = TipoMovimientoStock.ENTRADA) =
        MovimientoStock(
            id = "m$cantidad", productoId = "p1", ts = 0L, jornada = LocalDate.of(2026, 11, 12),
            tipo = tipo, cantidad = Milesimas(cantidad), costeUnitario = null, motivo = null,
            nota = null, porId = "e1",
        )

    private fun producto(id: String, nombre: String, activo: Boolean = true) = ProductoStock(
        id = id, nombre = nombre, unidad = UnidadStock.KG, coste = Cents(100), minimo = null,
        activo = activo, creadoTs = 0L,
    )

    private fun errores(
        nombre: String = "Harina",
        coste: Long = 100,
        inicial: Long = 0,
        minimo: Long? = null,
        activos: List<ProductoStock> = emptyList(),
        ignorarId: String? = null,
    ) = erroresProducto(
        nombre, Cents(coste), Milesimas(inicial), minimo?.let { Milesimas(it) }, activos, ignorarId,
    )

    @Test
    fun `existencias suma con signo y la lista vacia da cero`() {
        assertEquals(Milesimas(0), existencias(emptyList()))
        assertEquals(
            Milesimas(1750),
            existencias(
                listOf(
                    mov(2000, TipoMovimientoStock.INICIAL),
                    mov(500),
                    mov(-750, TipoMovimientoStock.CORRECCION),
                ),
            ),
        )
        assertEquals(Milesimas(-250), existencias(listOf(mov(-250))))
    }

    @Test
    fun `valor redondea al centimo con mitad hacia arriba`() {
        assertEquals(Cents(100), valor(Milesimas(1250), Cents(80)))
        assertEquals(Cents(35), valor(Milesimas(330), Cents(105)))   // 34,65
        assertEquals(Cents(0), valor(Milesimas(-500), Cents(80)))
        assertEquals(Cents(0), valor(Milesimas(1), Cents(1)))
        assertEquals(Cents(1), valor(Milesimas(500), Cents(1)))      // 0,5 justo sube
        assertEquals(Cents(0), valor(Milesimas(499), Cents(1)))
        assertEquals(Cents(0), valor(Milesimas(0), Cents(80)))
    }

    @Test
    fun `valor con la cantidad máxima y un coste alto no desborda`() {
        val maxima = leerCantidad("9999999,999", UnidadStock.KG)!!
        // 9.999.999.999 milésimas × 999.999 céntimos ≈ 10^16: cabe de sobra en un Long.
        assertEquals(Cents(9_999_989_999_000), valor(maxima, Cents(999_999)))
    }

    @Test
    fun `bajoMinimos en sus tres casos`() {
        assertFalse(bajoMinimos(Milesimas(0), null))
        assertTrue(bajoMinimos(Milesimas(999), Milesimas(1000)))
        assertFalse(bajoMinimos(Milesimas(1000), Milesimas(1000)))
        assertFalse(bajoMinimos(Milesimas(1001), Milesimas(1000)))
    }

    @Test
    fun `un producto correcto no da errores`() {
        assertEquals(emptyList<ErrorStock>(), errores(inicial = 0, minimo = 0))
    }

    @Test
    fun `nombre vacio o largo`() {
        assertEquals(listOf(ErrorStock.NombreVacio), errores(nombre = "   "))
        assertEquals(emptyList<ErrorStock>(), errores(nombre = "a".repeat(NOMBRE_STOCK_MAXIMO)))
        assertEquals(
            listOf(ErrorStock.NombreLargo),
            errores(nombre = "a".repeat(NOMBRE_STOCK_MAXIMO + 1)),
        )
    }

    @Test
    fun `nombre repetido sin distinguir mayusculas ni espacios y solo entre activos`() {
        val activos = listOf(producto("p1", "Harina de trigo"), producto("p2", "Sal", activo = false))
        assertEquals(
            listOf(ErrorStock.NombreRepetido),
            errores(nombre = "  HARINA DE TRIGO ", activos = activos),
        )
        assertEquals(emptyList<ErrorStock>(), errores(nombre = "Sal", activos = activos))
        assertEquals(
            emptyList<ErrorStock>(),
            errores(nombre = "Harina de trigo", activos = activos, ignorarId = "p1"),
        )
    }

    @Test
    fun `coste, inicial y minimo negativos`() {
        assertEquals(listOf(ErrorStock.CosteNegativo), errores(coste = -1))
        assertEquals(listOf(ErrorStock.CantidadNoValida), errores(inicial = -1))
        assertEquals(listOf(ErrorStock.MinimoNegativo), errores(minimo = -1))
        assertEquals(
            listOf(ErrorStock.CosteNegativo, ErrorStock.CantidadNoValida, ErrorStock.MinimoNegativo),
            errores(coste = -1, inicial = -1, minimo = -1),
        )
    }

    @Test
    fun `los errores llevan mensaje en espanol`() {
        val todos = listOf(
            ErrorStock.NombreVacio, ErrorStock.NombreLargo, ErrorStock.NombreRepetido,
            ErrorStock.CantidadNoValida, ErrorStock.CosteNegativo, ErrorStock.MinimoNegativo,
            ErrorStock.NotaObligatoria, ErrorStock.CantidadCero,
        )
        assertTrue(todos.all { it.mensaje.isNotBlank() })
        assertEquals(todos.size, todos.map { it.mensaje }.toSet().size)
    }

    @Test
    fun `valor de un movimiento es el valor absoluto por el coste con la mitad hacia arriba`() {
        assertEquals(Cents(60), valorMovimiento(Milesimas(-200), Cents(300)))
        assertEquals(Cents(60), valorMovimiento(Milesimas(200), Cents(300)))
        assertEquals(Cents(19), valorMovimiento(Milesimas(-15), Cents(1240)))   // 18,6 -> 19
        assertEquals(Cents.ZERO, valorMovimiento(Milesimas(-200), null))
        assertEquals(Cents.ZERO, valorMovimiento(Milesimas(-200), Cents(0)))
    }

    @Test
    fun `motivos de merma`() {
        assertEquals("Rotura", MotivoMermaStock.ROTURA.texto)
        assertEquals("Caducado o en mal estado", MotivoMermaStock.CADUCADO.texto)
        assertEquals("Consumo del personal", MotivoMermaStock.PERSONAL.texto)
        assertEquals("Otro", MotivoMermaStock.OTRO.texto)
        assertEquals("Anulación", MotivoMermaStock.ANULACION.texto)
        assertEquals(listOf(MotivoMermaStock.OTRO), MotivoMermaStock.entries.filter { it.pideNota })
        assertEquals(
            listOf(MotivoMermaStock.ROTURA, MotivoMermaStock.CADUCADO, MotivoMermaStock.PERSONAL, MotivoMermaStock.OTRO),
            motivosMermaAMano,
        )
    }

    @Test
    fun `los campos nuevos del movimiento son opcionales`() {
        val m = mov(1000)
        assertEquals(null, m.motivoMerma)
        assertEquals(null, m.recuentoId)
        assertEquals(null, m.motivoAnulacionId)
        assertEquals(null, m.cuentaId)
    }

    @Test
    fun `textos de los motivos de correccion`() {
        assertEquals("Error al apuntar", MotivoCorreccionStock.ERROR.texto)
        assertFalse(MotivoCorreccionStock.ERROR.pideNota)
        assertEquals("Otro", MotivoCorreccionStock.OTRO.texto)
        assertTrue(MotivoCorreccionStock.OTRO.pideNota)
    }
}
