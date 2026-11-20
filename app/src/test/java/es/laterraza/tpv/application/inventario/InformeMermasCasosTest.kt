package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Informe de mermas (spec §5): solo las del rango, con los textos del catálogo y los nombres de ahora. */
class InformeMermasCasosTest {

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(300), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(HARINA, "Harina", UnidadStock.KG, Cents(120), null, activo = true, creadoTs = Ejemplos.T0))        }
    }

    private val informe = InformeDeMermas(e.stock, e.catalogo, e.sesion)

    private val octubre = LocalDate.of(2026, 10, 1)..LocalDate.of(2026, 10, 31)

    private var siguiente = 0

    private suspend fun merma(
        productoId: String,
        cantidad: Long,
        coste: Long?,
        dia: LocalDate,
        motivo: MotivoMermaStock = MotivoMermaStock.ROTURA,
        anulacion: String? = null,
        tipo: TipoMovimientoStock = TipoMovimientoStock.MERMA,
    ) {
        e.stock.insertarMovimiento(
            MovimientoStock(
                "m-${siguiente++}", productoId, Ejemplos.T0 + siguiente, dia, tipo, Milesimas(-cantidad), coste?.let { Cents(it) },
                motivo = null, nota = null, porId = ENCARGADO_ID,
                motivoMerma = if (tipo == TipoMovimientoStock.MERMA) motivo else null,
                motivoAnulacionId = anulacion,
            ),
        )
    }

    @Test
    fun `solo cuentan las mermas del rango, con los totales por motivo y por producto`() = runTest {
        merma(BARRIL, 1_000, 300, LocalDate.of(2026, 10, 5))                                         // rotura 3,00 €
        merma(HARINA, 2_000, 120, LocalDate.of(2026, 10, 31), MotivoMermaStock.CADUCADO)             // 2,40 €
        merma(BARRIL, 200, 300, LocalDate.of(2026, 10, 7), MotivoMermaStock.ANULACION, Ejemplos.ROTURA.id)  // 0,60 €
        merma(BARRIL, 5_000, 300, LocalDate.of(2026, 9, 30))                                         // fuera: antes
        merma(HARINA, 5_000, 120, LocalDate.of(2026, 11, 1), MotivoMermaStock.CADUCADO)              // fuera: después
        merma(HARINA, 9_000, 120, LocalDate.of(2026, 10, 10), tipo = TipoMovimientoStock.RECUENTO)   // no es merma

        val r = e.comoEncargado { informe(octubre.start, octubre.endInclusive) }

        assertEquals(Cents(300 + 240 + 60), r.total)
        assertEquals(
            listOf("Rotura" to 300L, "Caducado o en mal estado" to 240L, "Anulación · Rotura o caída" to 60L),
            r.porMotivo.map { it.texto to it.valor.value },
        )
        assertEquals(
            listOf(Triple("Cerveza barril", Milesimas(1_200), Cents(360)), Triple("Harina", Milesimas(2_000), Cents(240))),
            r.porProducto.map { Triple(it.texto, it.cantidad, it.valor) },
        )
        assertTrue(r.sinCoste.isEmpty())
    }

    @Test
    fun `un id de motivo de anulación que no está en el catálogo se enseña tal cual`() = runTest {
        merma(BARRIL, 1_000, 300, LocalDate.of(2026, 10, 5), MotivoMermaStock.ANULACION, "vr-desaparecido")
        val r = e.comoEncargado { informe(octubre.start, octubre.endInclusive) }
        assertEquals("Anulación · vr-desaparecido", r.porMotivo.single().texto)
    }

    @Test
    fun `una merma sin coste cuenta cero y el producto sale en sin coste`() = runTest {
        merma(HARINA, 1_000, null, LocalDate.of(2026, 10, 5))
        merma(BARRIL, 1_000, 0, LocalDate.of(2026, 10, 5))
        val r = e.comoEncargado { informe(octubre.start, octubre.endInclusive) }
        assertEquals(Cents.ZERO, r.total)
        assertEquals(setOf(HARINA, BARRIL), r.sinCoste)
    }

    @Test
    fun `sin mermas en el rango el informe sale vacío`() = runTest {
        val r = e.comoEncargado { informe(octubre.start, octubre.endInclusive) }
        assertEquals(Cents.ZERO, r.total)
        assertTrue(r.porMotivo.isEmpty())
        assertTrue(r.porProducto.isEmpty())
    }

    @Test
    fun `un camarero no ve el informe`() = runTest {
        merma(BARRIL, 1_000, 300, LocalDate.of(2026, 10, 5))
        esperaError<ErrorCuenta.SinPermiso> { informe(octubre.start, octubre.endInclusive) }
    }

    private companion object {
        const val BARRIL = "st-barril"
        const val HARINA = "st-harina"
    }
}
