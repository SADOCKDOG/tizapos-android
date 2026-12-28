package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas del consumo de una anulación y del informe de mermas. */
class MermasTest {

    private val barril = "barril"
    private val cana = listOf(LineaEscandallo(barril, Milesimas(200)))

    @Test
    fun `consumo de anulacion suma solo las lineas que se gastaron`() {
        val r = consumoDeAnulacion(
            listOf(LineaAnulada("cana", 2, seGasto = true), LineaAnulada("cana", 1, seGasto = false)),
        ) { cana }
        assertEquals(mapOf(barril to Milesimas(400)), r)
    }

    @Test
    fun `consumo de anulacion de un formato sin escandallo es vacio`() {
        val r = consumoDeAnulacion(listOf(LineaAnulada("agua", 3, seGasto = true))) { emptyList() }
        assertTrue(r.isEmpty())
    }

    @Test
    fun `consumo de anulacion suma el mismo ingrediente de dos formatos`() {
        val escandallos = mapOf(
            "cana" to cana,
            "pinta" to listOf(LineaEscandallo(barril, Milesimas(500))),
        )
        val r = consumoDeAnulacion(
            listOf(LineaAnulada("cana", 1, true), LineaAnulada("pinta", 2, true)),
        ) { escandallos[it].orEmpty() }
        assertEquals(mapOf(barril to Milesimas(1200)), r)
    }

    @Test
    fun `lo anulado que se gastó gasta la misma cantidad bruta que la venta`() {
        val bravas = listOf(LineaEscandallo("patata", Milesimas(250), 800))
        val anulado = consumoDeAnulacion(listOf(LineaAnulada("bravas", 2, seGasto = true))) { bravas }
        assertEquals(mapOf("patata" to Milesimas(626)), anulado)
        assertEquals(consumoDeVenta(listOf(LineaVendida("bravas", 2, anulada = false))) { bravas }, anulado)
    }

    @Test
    fun `consumo de venta no cambia`() {
        val r = consumoDeVenta(
            listOf(LineaVendida("cana", 2, anulada = false), LineaVendida("cana", 5, anulada = true)),
        ) { cana }
        assertEquals(mapOf(barril to Milesimas(400)), r)
    }

    private fun merma(
        producto: String,
        cantidad: Long,
        coste: Long?,
        motivo: MotivoMermaStock = MotivoMermaStock.ROTURA,
        anulacion: String? = null,
        tipo: TipoMovimientoStock = TipoMovimientoStock.MERMA,
    ) = MovimientoStock(
        id = "m-$producto-$cantidad-$motivo", productoId = producto, ts = 0L,
        jornada = LocalDate.of(2026, 11, 20), tipo = tipo, cantidad = Milesimas(cantidad),
        costeUnitario = coste?.let { Cents(it) }, motivo = null, nota = null, porId = "u1",
        motivoMerma = motivo, motivoAnulacionId = anulacion,
    )

    private fun informe(movs: List<MovimientoStock>) = informeMermas(
        movs,
        nombreProducto = { "N-$it" },
        unidadDe = { UnidadStock.L },
        textoMotivoAnulacion = { "Rotura o caída" },
    )

    @Test
    fun `informe reparte por motivo y por producto ordenado por valor`() {
        val r = informe(
            listOf(
                merma("a", -200, 300),
                merma("b", -400, 300, MotivoMermaStock.ANULACION, "mot1"),
                merma("a", 5000, 300, tipo = TipoMovimientoStock.RECUENTO),
                merma("a", -1000, 300, tipo = TipoMovimientoStock.VENTA),
            ),
        )
        assertEquals(Cents(180), r.total)
        assertEquals(listOf("Anulación · Rotura o caída", "Rotura"), r.porMotivo.map { it.texto })
        assertEquals(listOf(Cents(120), Cents(60)), r.porMotivo.map { it.valor })
        assertEquals(listOf("b", "a"), r.porProducto.map { it.clave })
        assertEquals(listOf("N-b", "N-a"), r.porProducto.map { it.texto })
        assertEquals(listOf(Cents(120), Cents(60)), r.porProducto.map { it.valor })
        assertEquals(listOf(Milesimas(400), Milesimas(200)), r.porProducto.map { it.cantidad })
        assertTrue(r.sinCoste.isEmpty())
    }

    @Test
    fun `informe pone en sin coste los productos con merma sin coste o a cero`() {
        val r = informe(listOf(merma("a", -200, null), merma("b", -200, 0), merma("c", -200, 300)))
        assertEquals(setOf("a", "b"), r.sinCoste)
        assertEquals(Cents(60), r.total)
    }

    @Test
    fun `informe vacio`() {
        val r = informe(emptyList())
        assertEquals(Cents.ZERO, r.total)
        assertTrue(r.porMotivo.isEmpty() && r.porProducto.isEmpty() && r.sinCoste.isEmpty())
    }
}
