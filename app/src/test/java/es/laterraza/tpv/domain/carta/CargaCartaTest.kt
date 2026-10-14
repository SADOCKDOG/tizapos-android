package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CargaCartaTest {

    private fun formato(id: String, producto: String, precio: Long = 800) =
        Formato(id, producto, "Unidad", Cents(precio), coste = null, orden = 1)

    private fun producto(
        id: String = "prod-tosta",
        familia: String = "fam-tostas",
        puesto: String = "puesto-cocina",
        pase: String = "pase-primeros",
        iva: Int = 10,
        alergenos: Set<Alergeno> = emptySet(),
        formatos: List<Formato> = listOf(formato("$id-1", id)),
    ) = Producto(id, familia, "Tosta", VatRate(iva), puesto, pase, formatos, alergenos, orden = 1)

    private fun valida() = CargaCarta(
        zonas = listOf(
            Zona("zona-terraza", "Terraza", tieneMesas = true, orden = 1),
            Zona("zona-barra", "Barra", tieneMesas = false, orden = 2),
        ),
        mesas = listOf(Mesa("mesa-t1", "zona-terraza", "T1", plazas = 4, orden = 1)),
        puestos = listOf(Puesto("puesto-cocina", "Cocina", avisaPedidosBarra = true)),
        pases = listOf(Pase("pase-primeros", "Primeros", orden = 1, marchaAlEnviar = true)),
        familias = listOf(Familia("fam-tostas", "Tostas", orden = 1)),
        productos = listOf(producto()),
        notas = listOf(NotaRapida("nota-1", "fam-tostas", "Sin anchoas", orden = 1)),
    )

    @Test
    fun `una carta completa y coherente no tiene errores`() {
        assertEquals(emptyList<String>(), valida().errores())
    }

    @Test
    fun `los identificadores repetidos se señalan`() {
        val c = valida().copy(
            productos = listOf(producto("prod-a"), producto("prod-a", formatos = listOf(formato("prod-a-2", "prod-a")))),
        )

        assertEquals(listOf("Producto repetido: prod-a"), c.errores())
    }

    @Test
    fun `un formato repetido se señala aunque sea de otro producto`() {
        val c = valida().copy(
            productos = listOf(
                producto("prod-a", formatos = listOf(formato("fmt-x", "prod-a"))),
                producto("prod-b", formatos = listOf(formato("fmt-x", "prod-b"))),
            ),
        )

        assertEquals(listOf("Formato repetido: fmt-x"), c.errores())
    }

    @Test
    fun `lo que cita un producto tiene que existir`() {
        val c = valida().copy(productos = listOf(producto(familia = "fam-x", puesto = "puesto-x", pase = "pase-x")))

        assertEquals(
            listOf(
                "Tosta (prod-tosta): no existe la familia fam-x",
                "Tosta (prod-tosta): no existe el puesto puesto-x",
                "Tosta (prod-tosta): no existe el pase pase-x",
            ),
            c.errores(),
        )
    }

    @Test
    fun `una mesa va en una zona con mesas que exista`() {
        val c = valida().copy(
            mesas = listOf(
                Mesa("mesa-x", "zona-x", "X", plazas = 4, orden = 1),
                Mesa("mesa-b", "zona-barra", "B", plazas = 4, orden = 2),
                Mesa("mesa-t1", "zona-terraza", "T1", plazas = 0, orden = 3),
            ),
        )

        assertEquals(
            listOf(
                "Mesa X (mesa-x): no existe la zona zona-x",
                "Mesa B (mesa-b): la zona zona-barra es de barra y no lleva mesas",
                "Mesa T1 (mesa-t1): tiene que tener al menos una plaza",
            ),
            c.errores(),
        )
    }

    @Test
    fun `una zona con mesas sin ninguna mesa y dos barras son errores`() {
        val c = valida().copy(
            zonas = valida().zonas + listOf(
                Zona("zona-salon", "Salón", tieneMesas = true, orden = 3),
                Zona("zona-barra2", "Barra 2", tieneMesas = false, orden = 4),
            ),
        )

        assertEquals(
            listOf("La zona Salón (zona-salon) no tiene mesas", "Solo puede haber una zona de barra y hay 2"),
            c.errores(),
        )
    }

    @Test
    fun `precio a cero, coste negativo, IVA raro y alérgeno desconocido`() {
        val c = valida().copy(
            productos = listOf(
                producto(
                    iva = 7,
                    alergenos = setOf(Alergeno.GLUTEN, Alergeno("PIMIENTA")),
                    formatos = listOf(
                        formato("f-1", "prod-tosta", precio = 0),
                        Formato("f-2", "prod-tosta", "Ración", Cents(900), coste = Cents(-1), orden = 2),
                    ),
                ),
            ),
        )

        assertEquals(
            listOf(
                "Tosta (prod-tosta): el IVA 7 % no es un tipo admitido (0, 4, 10, 21)",
                "Tosta (prod-tosta): alérgeno desconocido PIMIENTA",
                "Tosta (prod-tosta), Unidad: el precio tiene que ser mayor que 0",
                "Tosta (prod-tosta), Ración: el coste no puede ser negativo",
            ),
            c.errores(),
        )
    }

    @Test
    fun `una nota de una familia que no existe es un error`() {
        val c = valida().copy(notas = listOf(NotaRapida("nota-1", "fam-x", "Sin sal", orden = 1)))

        assertEquals(listOf("Nota «Sin sal»: no existe la familia fam-x"), c.errores())
    }

    @Test
    fun `los nombres no pueden ir vacíos`() {
        val c = valida().copy(familias = listOf(Familia("fam-tostas", " ", orden = 1)))

        assertEquals(listOf("Familia fam-tostas: falta el nombre"), c.errores())
    }

    @Test
    fun `un formato sin nombre en el fichero se rechaza`() {
        val vacio = Formato("f-1", "prod-tosta", " ", Cents(800), coste = null, orden = 1)
        val c = valida().copy(productos = listOf(producto(formatos = listOf(vacio))))

        val errores = c.errores()
        assertEquals(1, errores.size)
        assertTrue(errores.single().contains("un formato no tiene nombre"))
    }

    @Test
    fun `validar lanza CartaNoValida con todos los errores`() {
        val c = valida().copy(productos = listOf(producto(familia = "fam-x", iva = 7)))

        val e = try {
            c.validar(); null
        } catch (e: CartaNoValida) {
            e
        }

        assertEquals(2, e!!.errores.size)
        assertTrue(e.message!!.contains("no existe la familia fam-x"))
    }

    @Test
    fun `el precio se escribe en euros con coma o punto`() {
        assertEquals(Cents(800), precioEnEuros("8"))
        assertEquals(Cents(850), precioEnEuros("8,50"))
        assertEquals(Cents(850), precioEnEuros("8.5"))
        assertEquals(Cents(1600), precioEnEuros(" 16,00 "))
        assertNull(precioEnEuros("8,505"))
        assertNull(precioEnEuros("ocho"))
        assertNull(precioEnEuros("-2"))
        assertNull(precioEnEuros(""))
        assertNull(precioEnEuros("9".repeat(25)))
        assertNull(precioEnEuros("92233720368547759")) // 17 cifras: al pasar a céntimos se desborda
    }
}
