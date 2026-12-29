package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pruebas del coste y las reglas de un lote. Las cantidades van en milésimas y los costes en céntimos. */
class ElaboracionTest {

    private val aceite = Gasto("aceite", Milesimas(1_000))
    private val ajo = Gasto("ajo", Milesimas(100))
    private val huevo = Gasto("huevo", Milesimas(6_000))
    private val costes = mapOf("aceite" to Cents(400), "ajo" to Cents(500), "huevo" to Cents(20))

    @Test
    fun `el coste del lote es lo gastado entre lo que sale`() =
        assertEquals(Cents(475), costeLote(listOf(aceite, ajo, huevo), costes::getValue, Milesimas(1_200)))

    @Test
    fun `la mitad de un céntimo se redondea hacia arriba`() =
        assertEquals(Cents(3), costeLote(listOf(Gasto("ajo", Milesimas(1_000))), { Cents(5) }, Milesimas(2_000)))

    @Test
    fun `si a algo le falta el coste el del lote no se sabe`() =
        assertEquals(Cents.ZERO, costeLote(listOf(aceite, ajo), { if (it == "ajo") Cents.ZERO else Cents(400) }, Milesimas(1_000)))

    @Test
    fun `sin nada gastado o sin nada que salga el coste no se sabe`() {
        assertEquals(Cents.ZERO, costeLote(emptyList(), costes::getValue, Milesimas(1_000)))
        assertEquals(Cents.ZERO, costeLote(listOf(ajo), costes::getValue, Milesimas.CERO))
    }

    @Test
    fun `un coste que redondea a cero se queda en un céntimo`() =
        assertEquals(Cents(1), costeLote(listOf(Gasto("ajo", Milesimas(1))), { Cents(500) }, Milesimas(100_000)))

    @Test
    fun `ajustar al doble dobla lo gastado y en unidades redondea a enteras`() {
        val r = ajustar(listOf(aceite, Gasto("huevo", Milesimas(3_000))), Milesimas(1_000), Milesimas(1_500)) {
            if (it == "huevo") UnidadStock.UD else UnidadStock.L
        }
        assertEquals(listOf(Milesimas(1_500), Milesimas(5_000)), r.map { it.cantidad }) // 4,5 huevos → 5
    }

    @Test
    fun `ajustar redondea a la milésima con la mitad hacia arriba`() =
        assertEquals(Milesimas(2), ajustar(listOf(Gasto("ajo", Milesimas(3))), Milesimas(2_000), Milesimas(1_000)) { UnidadStock.KG }.single().cantidad)

    @Test
    fun `ajustar nunca deja nada a cero`() {
        assertEquals(Milesimas(1_000), ajustar(listOf(Gasto("huevo", Milesimas(1_000))), Milesimas(10_000), Milesimas(1_000)) { UnidadStock.UD }.single().cantidad)
        assertEquals(Milesimas(1), ajustar(listOf(Gasto("ajo", Milesimas(1))), Milesimas(10_000), Milesimas(1_000)) { UnidadStock.KG }.single().cantidad)
    }

    @Test
    fun `sin lo que salió antes no hay nada que ajustar`() {
        val gastos = listOf(aceite, huevo)
        assertEquals(gastos, ajustar(gastos, Milesimas.CERO, Milesimas(2_000)) { UnidadStock.UD })
        assertEquals(gastos, ajustar(gastos, Milesimas(-1_000), Milesimas(2_000)) { UnidadStock.UD })
    }

    @Test
    fun `no se lleva a sí mismo ni repite ni va vacío`() {
        assertEquals(listOf(ErrorElaboracion.SIN_GASTOS), erroresElaboracion("alioli", Milesimas(1_000), emptyList()))
        assertEquals(listOf(ErrorElaboracion.A_SI_MISMO), erroresElaboracion("alioli", Milesimas(1_000), listOf(Gasto("alioli", Milesimas(1)))))
        assertEquals(listOf(ErrorElaboracion.REPETIDO), erroresElaboracion("alioli", Milesimas(1_000), listOf(ajo, ajo)))
        assertEquals(listOf(ErrorElaboracion.CANTIDAD), erroresElaboracion("alioli", Milesimas.CERO, listOf(ajo)))
    }

    @Test
    fun `una cantidad gastada que no es positiva no vale`() =
        assertEquals(listOf(ErrorElaboracion.CANTIDAD), erroresElaboracion("alioli", Milesimas(1_000), listOf(Gasto("ajo", Milesimas.CERO))))

    @Test
    fun `cada error sale una vez y en orden`() {
        val mismo = Gasto("alioli", Milesimas.CERO)
        assertEquals(
            listOf(ErrorElaboracion.CANTIDAD, ErrorElaboracion.A_SI_MISMO, ErrorElaboracion.REPETIDO),
            erroresElaboracion("alioli", Milesimas.CERO, listOf(mismo, mismo, ajo, ajo)),
        )
    }
}
