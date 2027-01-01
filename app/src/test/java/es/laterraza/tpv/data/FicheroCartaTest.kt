package es.laterraza.tpv.data

import es.laterraza.tpv.data.seed.leerFicheroCarta
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.CartaNoValida
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FicheroCartaTest {

    @Test
    fun `el puesto de cocina se marca en el fichero`() {
        val carga = leerFicheroCarta(EJEMPLO)
        assertEquals(setOf("puesto-cocina"), carga.puestos.filter { it.esCocina }.map { it.id }.toSet())
    }

    @Test
    fun `lee zonas, mesas, familias, productos con formatos y notas`() {
        val c = leerFicheroCarta(EJEMPLO)

        assertEquals(listOf("zona-terraza", "zona-barra"), c.zonas.map { it.id })
        assertEquals(listOf(true, false), c.zonas.map { it.tieneMesas })
        assertEquals(listOf("T1", "T2"), c.mesas.map { it.nombre })
        assertEquals(listOf(1, 2), c.mesas.map { it.orden })
        assertEquals(listOf(4, 6), c.mesas.map { it.plazas })

        val canaLomo = c.productos.single { it.id == "prod-cana-lomo" }
        assertEquals("fam-varios", canaLomo.familiaId)
        assertEquals(VatRate(10), canaLomo.iva)
        // Puesto y pase de la familia, salvo que el producto diga otro.
        assertEquals("puesto-cocina", canaLomo.puestoId)
        assertEquals("pase-primeros", canaLomo.paseId)
        assertEquals(listOf("Tapa", "Plato", "Ración"), canaLomo.formatos.map { it.nombre })
        assertEquals(listOf(Cents(400), Cents(800), Cents(1600)), canaLomo.formatos.map { it.precio })
        assertEquals(listOf("prod-cana-lomo-1", "prod-cana-lomo-2", "prod-cana-lomo-3"), canaLomo.formatos.map { it.id })
        assertEquals(setOf(Alergeno.SULFITOS), canaLomo.alergenos)

        val caña = c.productos.single { it.id == "prod-cana" }
        assertEquals("puesto-barra", caña.puestoId)
        assertEquals("pase-bebidas", caña.paseId)
        assertEquals(VatRate(21), caña.iva)
        assertEquals(Cents(60), caña.formatos.single().coste)

        assertEquals(listOf(null, "fam-varios"), c.notas.map { it.familiaId })
        assertEquals(listOf("nota-1", "nota-2"), c.notas.map { it.id })
    }

    @Test
    fun `los errores de escritura y los de la carta salen juntos`() {
        val texto = EJEMPLO
            .replace("\"precio\": \"16,00\"", "\"precio\": \"16,005\"")
            .replace("\"puesto\": \"puesto-cocina\", \"pase\": \"pase-primeros\",", "")
            .replace("\"familia\": \"fam-varios\"", "\"familia\": \"fam-x\"")

        val e = esperaError<CartaNoValida> { leerFicheroCarta(texto) }

        assertEquals(
            listOf(
                "Caña de lomo (prod-cana-lomo): falta el puesto (ni en el producto ni en su familia)",
                "Caña de lomo (prod-cana-lomo): falta el pase (ni en el producto ni en su familia)",
                "Caña de lomo (prod-cana-lomo), Ración: precio no válido «16,005»",
                "Secreto (prod-secreto): falta el puesto (ni en el producto ni en su familia)",
                "Nota «Poco hecho»: no existe la familia fam-x",
            ),
            e.errores,
        )
    }

    @Test
    fun `un producto sin formatos es un error, no un cierre`() {
        val texto = EJEMPLO.replace(
            """"formatos": [{ "nombre": "Caña", "precio": "1,50", "coste": "0,60" }]""",
            """"formatos": []""",
        )

        val e = esperaError<CartaNoValida> { leerFicheroCarta(texto) }

        assertEquals(listOf("Caña (prod-cana): no tiene ningún formato"), e.errores)
    }

    @Test
    fun `un JSON roto o con un campo desconocido se explica`() {
        val roto = esperaError<CartaNoValida> { leerFicheroCarta("{ \"version\": 1, ") }
        val errata = esperaError<CartaNoValida> { leerFicheroCarta(EJEMPLO.replace("\"plazas\": 6", "\"plaza\": 6")) }

        assertTrue(roto.errores.single().startsWith("El fichero no se puede leer:"))
        assertTrue(errata.errores.single().contains("plaza"))
    }

    @Test
    fun `solo se entiende la versión 1`() {
        val e = esperaError<CartaNoValida> { leerFicheroCarta(EJEMPLO.replace("\"version\": 1", "\"version\": 2")) }

        assertEquals(listOf("Versión de fichero 2 desconocida: esta aplicación lee la 1"), e.errores)
    }

    @Test
    fun ficheroSinCamposNuevosSigueCargando() {
        val c = leerFicheroCarta(EJEMPLO)
        assertTrue(c.familias.all { it.enWeb })
        assertTrue(c.productos.all { it.descripcion == "" && !it.fueraDeCarta && !it.alergenosRevisados })
    }

    @Test
    fun `lee la descripción, fuera de carta, alérgenos revisados y si la familia se ve en la web`() {
        val c = leerFicheroCarta(CON_CAMPOS_NUEVOS)
        val lomo = c.productos.single { it.id == "prod-cana-lomo" }
        assertEquals("Lomo adobado", lomo.descripcion)
        assertTrue(lomo.fueraDeCarta && lomo.alergenosRevisados)
        assertEquals(mapOf("fam-bebidas" to false, "fam-varios" to true), c.familias.associate { it.id to it.enWeb })
    }

    @Test
    fun `una descripción de más de 200 caracteres en el fichero dice de qué producto es`() {
        val e = esperaError<CartaNoValida> { leerFicheroCarta(CON_CAMPOS_NUEVOS.replace("Lomo adobado", "x".repeat(201))) }
        assertEquals(listOf("Caña de lomo (prod-cana-lomo): la descripción no puede pasar de 200 caracteres"), e.errores)
    }

    companion object {
        val EJEMPLO = """
            {
              "version": 1,
              "zonas": [
                { "id": "zona-terraza", "nombre": "Terraza", "mesas": [
                  { "id": "mesa-t1", "nombre": "T1" },
                  { "id": "mesa-t2", "nombre": "T2", "plazas": 6 }
                ] },
                { "id": "zona-barra", "nombre": "Barra", "barra": true }
              ],
              "puestos": [
                { "id": "puesto-cocina", "nombre": "Cocina", "cocina": true },
                { "id": "puesto-barra", "nombre": "Barra", "avisaPedidosBarra": false }
              ],
              "pases": [
                { "id": "pase-bebidas", "nombre": "Bebidas" },
                { "id": "pase-primeros", "nombre": "Primeros" },
                { "id": "pase-segundos", "nombre": "Segundos", "marchaAlEnviar": false }
              ],
              "familias": [
                { "id": "fam-bebidas", "nombre": "Bebidas", "puesto": "puesto-barra", "pase": "pase-bebidas", "productos": [
                  { "id": "prod-cana", "nombre": "Caña", "iva": 21,
                    "formatos": [{ "nombre": "Caña", "precio": "1,50", "coste": "0,60" }] }
                ] },
                { "id": "fam-varios", "nombre": "Varios", "puesto": "puesto-cocina", "pase": "pase-primeros", "productos": [
                  { "id": "prod-cana-lomo", "nombre": "Caña de lomo", "alergenos": ["SULFITOS"],
                    "formatos": [
                      { "nombre": "Tapa", "precio": "4" },
                      { "nombre": "Plato", "precio": "8.00" },
                      { "nombre": "Ración", "precio": "16,00" }
                    ] },
                  { "id": "prod-secreto", "nombre": "Secreto", "pase": "pase-segundos",
                    "formatos": [{ "nombre": "Plato", "precio": "9" }] }
                ] }
              ],
              "notas": [
                { "texto": "Sin sal" },
                { "texto": "Poco hecho", "familia": "fam-varios" }
              ]
            }
        """.trimIndent()

        val CON_CAMPOS_NUEVOS = EJEMPLO
            .replace("\"nombre\": \"Bebidas\", \"puesto\"", "\"nombre\": \"Bebidas\", \"enWeb\": false, \"puesto\"")
            .replace(
                "\"nombre\": \"Caña de lomo\",",
                "\"nombre\": \"Caña de lomo\", \"descripcion\": \" Lomo adobado \", \"fueraDeCarta\": true, \"alergenosRevisados\": true,",
            )
    }
}
