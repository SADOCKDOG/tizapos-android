package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.CORRECCION
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.COSTE
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.ENTRADA
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.INICIAL
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.MERMA
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.PRODUCCION
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.RECUENTO
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock.VENTA
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas del coste medio de compra, calculado desde el libro. Las cantidades van en milésimas y los costes en céntimos. */
class CosteMedioTest {

    private fun mov(tipo: TipoMovimientoStock, cantidad: Long, coste: Long? = null) = MovimientoStock(
        id = "m", productoId = "p1", ts = 0L, jornada = LocalDate.of(2026, 11, 12), tipo = tipo,
        cantidad = Milesimas(cantidad), costeUnitario = coste?.let(::Cents), motivo = null, nota = null, porId = "e1",
    )

    private fun estado(existencias: Long, medio: Long?) = EstadoCoste(Milesimas(existencias), medio?.let(::Cents))

    private fun tras(vararg movimientos: MovimientoStock) = estadoCoste(EstadoCoste.VACIO, movimientos.toList())

    @Test
    fun `dos entradas promedian y vender no cambia la media`() {
        val dos = tras(mov(ENTRADA, 10_000, 100), mov(ENTRADA, 10_000, 200))
        assertEquals(estado(20_000, 150), dos)
        val vendido = dos.tras(mov(VENTA, -5_000))
        assertEquals(estado(15_000, 150), vendido)
        assertEquals(estado(15_000, 150), dos.tras(mov(VENTA, -5_000, 150)))
        assertEquals(estado(20_000, 188), vendido.tras(mov(ENTRADA, 5_000, 300)))   // 1,875: la mitad, hacia arriba
    }

    @Test
    fun `lo contado sin coste toma el de la primera compra con precio`() {
        val contado = tras(mov(INICIAL, 0, 0), mov(RECUENTO, 50_000, 0))
        assertEquals(estado(50_000, null), contado)
        assertEquals(Cents(45), costeActual(contado, ultimaCompra = Cents(45)))
        assertEquals(estado(74_000, 45), contado.tras(mov(ENTRADA, 24_000, 45)))
    }

    @Test
    fun `un regalo baja la media y sin nada antes no se sabe el coste`() {
        assertEquals(estado(20_000, 50), tras(mov(ENTRADA, 10_000, 100), mov(ENTRADA, 10_000, 0)))
        assertEquals(estado(10_000, null), tras(mov(ENTRADA, 10_000, 0)))
    }

    @Test
    fun `una entrada sin coste escrito conserva la media que hay`() {
        assertEquals(estado(20_000, 100), estado(10_000, 100).tras(mov(ENTRADA, 10_000)))
        assertEquals(estado(20_000, null), estado(10_000, null).tras(mov(ENTRADA, 10_000)))
        assertEquals(estado(10_000, null), estado(0, 100).tras(mov(ENTRADA, 10_000)))
    }

    @Test
    fun `al reponer desde negativo la media es la de la reposición`() {
        val negativo = tras(mov(ENTRADA, 5_000, 100), mov(VENTA, -10_000, 100))
        assertEquals(estado(-5_000, 100), negativo)
        assertEquals(estado(5_000, 120), negativo.tras(mov(ENTRADA, 10_000, 120)))
    }

    @Test
    fun `sin existencias el coste actual es el de la última compra`() {
        val corta = tras(mov(VENTA, -5_000), mov(ENTRADA, 3_000, 120))
        assertEquals(estado(-2_000, 120), corta)
        assertEquals(Cents(130), costeActual(corta, ultimaCompra = Cents(130)))
        assertEquals(Cents(130), costeActual(estado(0, 120), ultimaCompra = Cents(130)))
        assertEquals(Cents(120), costeActual(estado(1, 120), ultimaCompra = Cents(130)))
    }

    @Test
    fun `cambiar el coste fija la media y la entrada siguiente promedia desde ella`() {
        val fijado = tras(mov(ENTRADA, 10_000, 450), mov(COSTE, 0, 45))
        assertEquals(estado(10_000, 45), fijado)
        assertEquals(estado(20_000, 50), fijado.tras(mov(ENTRADA, 10_000, 55)))
        assertEquals(estado(10_000, null), fijado.tras(mov(COSTE, 0, 0)))
        assertEquals(estado(10_000, null), fijado.tras(mov(COSTE, 0)))
    }

    @Test
    fun `una corrección o un recuento no cambian la media de lo que hay`() {
        val antes = tras(mov(ENTRADA, 10_000, 100))
        assertEquals(estado(15_000, 100), antes.tras(mov(CORRECCION, 5_000)))
        assertEquals(estado(15_000, 100), antes.tras(mov(RECUENTO, 5_000, 200)))
        assertEquals(estado(7_000, 100), antes.tras(mov(CORRECCION, -3_000)))
    }

    @Test
    fun `lo que suma sin existencias entra a su coste, si lo trae`() {
        assertEquals(estado(10_000, 80), tras(mov(INICIAL, 10_000, 80)))
        assertEquals(estado(5_000, 90), estado(-5_000, 70).tras(mov(RECUENTO, 10_000, 90)))
        assertEquals(estado(5_000, null), estado(0, 70).tras(mov(CORRECCION, 5_000)))
    }

    @Test
    fun `antes de una entrada se fija el coste de lo que hay si solo se sabe la última compra`() {
        val contado = tras(mov(RECUENTO, 50_000, 0))
        assertEquals(Cents(45), contado.costePorFijar(Cents(45)))
        assertEquals(estado(74_000, 50), contado.trasEntrada(Milesimas(24_000), Cents(60), Cents(45)))   // 49,86
        assertEquals(estado(100_000, 23), contado.trasEntrada(Milesimas(50_000), Cents.ZERO, Cents(45)))   // un regalo
        // Es lo mismo que quedará en el libro.
        assertEquals(estado(74_000, 50), contado.tras(mov(COSTE, 0, 45)).tras(mov(ENTRADA, 24_000, 60)))
    }

    @Test
    fun `no se fija nada con la última compra a 0, sin existencias o si la media ya se sabe`() {
        for ((antes, ultima) in listOf(
            estado(50_000, null) to Cents.ZERO,
            estado(0, null) to Cents(45),
            estado(-5_000, null) to Cents(45),
            estado(50_000, 30) to Cents(45),
        )) {
            assertNull("$antes", antes.costePorFijar(ultima))
            assertEquals("$antes", antes.tras(mov(ENTRADA, 24_000, 60)), antes.trasEntrada(Milesimas(24_000), Cents(60), ultima))
        }
    }

    @Test
    fun `partir de la última salida con coste da lo mismo que recorrer todo el libro`() {
        val azar = Random(20261222)
        var conSalida = 0
        repeat(100) { n ->
            val libro = libroAlAzar(azar)
            val completo = estadoCoste(EstadoCoste.VACIO, libro)
            assertEquals("libro $n", existencias(libro), completo.existencias)
            val i = libro.indexOfLast { it.cantidad.value < 0 && (it.costeUnitario?.value ?: 0) > 0 }
            if (i < 0) return@repeat
            conSalida++
            val partida = EstadoCoste(existencias(libro.take(i + 1)), libro[i].costeUnitario)
            assertEquals("libro $n", completo, estadoCoste(partida, libro.drop(i + 1)))
        }
        assertTrue("solo $conSalida libros con salida", conSalida > 80)
    }

    /**
     * Un libro como los que escribe la aplicación: cada salida guarda el coste actual de su momento. Hay más salidas que
     * entradas para que pase a menudo por debajo de 0, donde lo que guardan no es la media sino la última compra. Un
     * regalo no la cambia, y cambiar el coste sin existencias no se apunta en el libro.
     */
    private fun libroAlAzar(azar: Random): List<MovimientoStock> {
        var ultimaCompra = Cents(azar.nextLong(0, 3) * 100)
        val libro = mutableListOf(mov(INICIAL, azar.nextLong(0, 3) * 5_000, ultimaCompra.value))
        var estado = EstadoCoste.VACIO.tras(libro.first())
        repeat(azar.nextInt(5, 40)) {
            val cantidad = azar.nextLong(1, 20_000)
            val actual = costeActual(estado, ultimaCompra).value
            val m = when (azar.nextInt(12)) {
                0, 1 -> mov(ENTRADA, cantidad, if (azar.nextInt(5) == 0) 0 else azar.nextLong(1, 1_000))
                2 -> mov(COSTE, 0, azar.nextLong(0, 1_000))
                3 -> mov(CORRECCION, cantidad)
                4 -> mov(RECUENTO, cantidad, actual)
                5 -> mov(RECUENTO, -cantidad, actual)
                6 -> mov(MERMA, -cantidad, actual)
                else -> mov(VENTA, -cantidad, actual)
            }
            if (m.tipo == ENTRADA) {
                estado.costePorFijar(ultimaCompra)?.let { fijado ->
                    libro += mov(COSTE, 0, fijado.value)
                    estado = estado.tras(libro.last())
                }
                ultimaCompra = ultimaCompraTras(m.costeUnitario!!, anterior = ultimaCompra)
            }
            if (m.tipo == COSTE) {
                ultimaCompra = m.costeUnitario!!
                if (estado.existencias.value <= 0) return@repeat
            }
            libro += m
            estado = estado.tras(m)
        }
        return libro
    }

    @Test
    fun `una salida que trae coste deja ese como media`() {
        assertEquals(estado(-7_000, 130), estado(-5_000, 100).tras(mov(VENTA, -2_000, 130)))
        assertEquals(estado(3_000, 130), estado(5_000, null).tras(mov(MERMA, -2_000, 130)))
        assertEquals(estado(3_000, 100), estado(5_000, 100).tras(mov(RECUENTO, -2_000, 0)))
    }

    @Test
    fun `un lote con coste hace media como una entrada`() {
        assertEquals(estado(2_000, 450), estado(1_000, 400).tras(mov(PRODUCCION, 1_000, 500)))
        assertEquals(estado(1_000, 500), estado(0, 400).tras(mov(PRODUCCION, 1_000, 500)))
        assertEquals(estado(2_000, 500), estado(1_000, null).tras(mov(PRODUCCION, 1_000, 500)))
    }

    @Test
    fun `un lote sin coste no baja la media`() {
        assertEquals(estado(2_000, 400), estado(1_000, 400).tras(mov(PRODUCCION, 1_000, 0)))
        assertEquals(estado(2_000, 400), estado(1_000, 400).tras(mov(PRODUCCION, 1_000)))
        assertEquals(estado(1_000, null), estado(0, 400).tras(mov(PRODUCCION, 1_000, 0)))
    }

    @Test
    fun `lo gastado en un lote deja la media como estaba`() =
        assertEquals(estado(700, 400), estado(1_000, 400).tras(mov(PRODUCCION, -300, 400)))

    @Test
    fun `un millón de kilos a casi diez mil euros no desborda`() {
        val millon = mov(ENTRADA, 1_000_000_000, 999_999)
        assertEquals(estado(2_000_000_000, 999_999), tras(millon, millon))
    }
}
