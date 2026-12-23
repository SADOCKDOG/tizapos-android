package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MargenesTest {

    private val costes = mapOf("refresco" to Cents(45), "patata" to Cents(200), "pan" to Cents.ZERO, "caro" to Cents(300))
    private val nombres = mapOf("refresco" to "Refresco", "patata" to "Patata", "pan" to "Pan", "caro" to "Caro")

    private fun formato(id: String, precio: Long, costeManual: Long? = null, orden: Int = 1) =
        Formato(id, "", "Formato $id", Cents(precio), costeManual?.let(::Cents), orden)

    private fun producto(nombre: String, vararg formatos: Formato, iva: VatRate = VatRate.REDUCED) =
        Producto("p-$nombre", "fam", nombre, iva, "puesto", "pase", formatos.toList())

    private fun linea(id: String, milesimas: Long = 1_000, rendimiento: Int = 1_000) = LineaEscandallo(id, Milesimas(milesimas), rendimiento)

    private fun filas(productos: List<Producto>, vararg referencias: Pair<String, List<LineaEscandallo>>) =
        filasDeMargen(productos, referencias.toMap(), costes::get) { nombres[it] ?: it }

    @Test
    fun `una fila por formato, con el precio, el coste y el margen sobre el precio sin IVA`() {
        val p = producto("Refresco", formato("a", 220), formato("b", 440, orden = 2))
        val filas = filas(listOf(p), "a" to listOf(linea("refresco")), "b" to listOf(linea("refresco", 4_000)))
        assertEquals(
            listOf(
                FilaMargen("p-Refresco", "Refresco", "Formato b", Cents(440), Cents(180), Margen(Cents(220), 55), costeAMano = false, falta = emptyList()),
                FilaMargen("p-Refresco", "Refresco", "Formato a", Cents(220), Cents(45), Margen(Cents(155), 78), costeAMano = false, falta = emptyList()),
            ),
            filas,
        )
    }

    @Test
    fun `van de menor a mayor porcentaje, lo negativo primero y a igualdad por nombre sin mirar mayúsculas ni tildes`() {
        val uno = listOf(linea("refresco"))
        val filas = filas(
            listOf(
                producto("Zumo", formato("z", 220)), producto("ñora", formato("n", 220)), producto("Ópera", formato("o", 220)),
                producto("nuez", formato("u", 220)), producto("Barato", formato("b", 1_000)), producto("Pierde", formato("p", 220)),
            ),
            "z" to uno, "n" to uno, "o" to uno, "u" to uno, "b" to uno, "p" to listOf(linea("caro")),
        )
        assertEquals(listOf("Pierde", "nuez", "ñora", "Ópera", "Zumo", "Barato"), filas.map { it.producto })
        assertEquals(Margen(Cents(-100), -50), filas.first().margen)
    }

    @Test
    fun `a igual porcentaje va delante el margen de menos importe, así que una pérdida que se redondea a 0 no queda detrás`() {
        val filas = filas(
            listOf(
                producto("Agua", formato("a", 2_200, costeManual = 2_000)), producto("Barato", formato("b", 440, costeManual = 90)),
                producto("Refresco", formato("r", 220, costeManual = 45)), producto("Pierde", formato("p", 2_200, costeManual = 2_005)),
            ),
        )
        assertEquals(listOf("Pierde", "Agua", "Refresco", "Barato"), filas.map { it.producto })
        assertEquals(listOf(Margen(Cents(-5), 0), Margen(Cents(0), 0), Margen(Cents(155), 78), Margen(Cents(310), 78)), filas.map { it.margen })
    }

    @Test
    fun `el margen se calcula con el IVA de cada producto`() {
        val filas = filas(listOf(producto("Copa", formato("c", 220), iva = VatRate(21))), "c" to listOf(linea("refresco")))
        assertEquals(Margen(Cents(137), 75), filas.single().margen)   // 1,82 € sin IVA
    }

    @Test
    fun `sin saber el coste entero no hay margen y va detrás, por nombre, con lo que falta`() {
        val filas = filas(
            listOf(
                producto("Tostada", formato("t", 300, costeManual = 50)), producto("Agua", formato("a", 150)),
                producto("Refresco", formato("r", 220)),
            ),
            "t" to listOf(linea("pan"), linea("patata"), linea("otro")), "a" to emptyList(), "r" to listOf(linea("refresco")),
        )
        assertEquals(listOf("Refresco", "Agua", "Tostada"), filas.map { it.producto })
        assertEquals(listOf(emptyList(), emptyList(), listOf("Pan", "otro")), filas.map { it.falta })
        for (f in filas.drop(1)) {
            assertNull(f.margen)
            assertNull(f.coste)
            assertEquals(false, f.costeAMano)
        }
    }

    @Test
    fun `sin referencia cuenta el coste a mano y se marca, y con ella no cuenta`() {
        val p = producto("Tostada", formato("sin", 220, costeManual = 45), formato("con", 220, costeManual = 10, orden = 2))
        val filas = filas(listOf(p), "con" to listOf(linea("refresco")))
        assertEquals(listOf("Formato sin" to true, "Formato con" to false), filas.map { it.formato to it.costeAMano })
        assertEquals(listOf(Margen(Cents(155), 78), Margen(Cents(155), 78)), filas.map { it.margen })
    }

    @Test
    fun `un coste a mano de 0 no es un coste, es que no se sabe, y va detrás como lo que no tiene referencia`() {
        val nada = CosteFormato(null, aMano = false, falta = emptyList())
        assertEquals(nada, costeDeFormato(emptyList(), Cents.ZERO, costes::get))
        assertEquals(nada, costeDeFormato(emptyList(), null, costes::get))
        assertEquals(CosteFormato(Cents(1), aMano = true, falta = emptyList()), costeDeFormato(emptyList(), Cents(1), costes::get))
        val filas = filas(
            listOf(producto("Agua", formato("a", 150, costeManual = 0)), producto("Refresco", formato("r", 220))),
            "r" to listOf(linea("refresco")),
        )
        assertEquals(listOf("Refresco", "Agua"), filas.map { it.producto })
        assertEquals(FilaMargen("p-Agua", "Agua", "Formato a", Cents(150), null, null, costeAMano = false, falta = emptyList()), filas.last())
    }

    @Test
    fun `el coste cuenta lo que se pierde al limpiar`() {
        val filas = filas(listOf(producto("Bravas", formato("b", 550))), "b" to listOf(linea("patata", 250, 800)))
        assertEquals(Cents(63), filas.single().coste)   // 0,313 kg × 2,00 €
    }
}
