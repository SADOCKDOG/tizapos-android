package es.laterraza.tpv.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regla del proyecto: los datos de negocio no se borran, se anulan. Esta prueba
 * lee el código de los DAO y falla si aparece un borrado o un `REPLACE` (que
 * por dentro es un borrado seguido de un alta).
 *
 * Hay dos excepciones: `OutboxDao.kt`, porque la outbox es una cola técnica y sus
 * filas se borran cuando el servidor confirma la recepción, y `EscandalloEntities.kt`,
 * porque el escandallo de un formato es configuración y guardarlo sustituye sus filas.
 * Esta última solo puede borrar con `DELETE FROM recipe_lines`: cualquier `@Delete`, `REPLACE`, `UPDATE` u
 * otro `DELETE` suyo hace fallar la prueba.
 *
 * Gradle ejecuta las pruebas con el módulo `app/` como directorio de trabajo.
 */
class SinBorradosTest {

    private val carpeta = File("src/main/java/es/laterraza/tpv/data/db")
    private val excepciones = setOf("OutboxDao.kt", "EscandalloEntities.kt")
    private val soloEscandallo = File(carpeta, "EscandalloEntities.kt")

    private fun ficheros(): List<File> =
        carpeta.listFiles { f -> f.name.endsWith(".kt") }.orEmpty().filter { it.name !in excepciones }

    @Test
    fun `la carpeta de la base existe y las excepciones también`() {
        assertTrue("No encuentro ${carpeta.absolutePath}", ficheros().size >= 10)
        excepciones.forEach { assertTrue("Falta $it", File(carpeta, it).exists()) }
    }

    @Test
    fun `ningún DAO de negocio borra filas`() {
        val borrado = Regex("""@Delete\b|@Query\(\s*"\s*DELETE""", RegexOption.IGNORE_CASE)
        val culpables = ficheros().filter { borrado.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("Borrados en: $culpables", culpables.isEmpty())
    }

    @Test
    fun `ningún DAO de negocio usa REPLACE`() {
        val culpables = ficheros().filter { "OnConflictStrategy.REPLACE" in it.readText() }.map { it.name }
        assertTrue("REPLACE en: $culpables", culpables.isEmpty())
    }

    @Test
    fun `los números de operación solo admiten inserciones`() {
        val texto = File(carpeta, "NumeroOperacionEntities.kt").readText()
        assertTrue("Debe tener su INSERT", "@Insert" in texto)
        val vetado = Regex("""@Delete\b|@Update\b|OnConflictStrategy\.(REPLACE|IGNORE)|@Query\(\s*"\s*(DELETE|UPDATE|INSERT|REPLACE)\b""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), vetado.findAll(texto).map { it.value }.toList())
    }

    @Test
    fun `los intentos de cobro solo admiten inserciones y cambios de estado, sin borrar ni reemplazar`() {
        val texto = File(carpeta, "IntentoCobroEntities.kt").readText()
        assertTrue("Debe tener su INSERT", "@Insert" in texto)
        assertTrue("Debe tener su UPDATE", "@Update" in texto)
        val vetado = Regex("""@Delete\b|OnConflictStrategy\.(REPLACE|IGNORE)|@Query\(\s*"\s*(DELETE|UPDATE|INSERT|REPLACE)\b""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), vetado.findAll(texto).map { it.value }.toList())
    }

    @Test
    fun `los maestros del stock y el detalle del consumo no tienen ningún borrado ni cambio de filas`() {
        val texto = File(carpeta, "ClasificacionStockEntities.kt").readText()
        // Entradas del libro y bajas lógicas con `is_active`: nada de @Delete, @Update, REPLACE ni consultas que escriban.
        val vetado = Regex("""@Delete\b|@Update\b|OnConflictStrategy\.(REPLACE|IGNORE)|@Query\(\s*"\s*(DELETE|UPDATE|INSERT|REPLACE)\b""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), vetado.findAll(texto).map { it.value }.toList())
        listOf("stock_families", "suppliers", "locations", "stock_movement_details").forEach {
            assertTrue("Falta la tabla $it", "tableName = \"$it\"" in texto)
        }
        assertTrue("Los maestros se dan de baja con is_active", "is_active" in texto)
    }

    @Test
    fun `ninguna consulta edita ni borra el libro de stock ni sus detalles`() {
        val escribe = Regex(
            """\b(UPDATE(\s+OR\s+\w+)?|DELETE\s+FROM|REPLACE\s+INTO|INSERT\s+OR\s+REPLACE\s+INTO|DROP\s+TABLE(\s+IF\s+EXISTS)?)\s+[`\[]?stock_movement(s|_details)\b""",
            RegexOption.IGNORE_CASE,
        )
        listOf(
            "DELETE FROM stock_movement_details WHERE movement_id = :id", "UPDATE stock_movement_details SET qty_milli = 0",
            "delete from `stock_movements`", "INSERT OR REPLACE INTO stock_movement_details VALUES (1)",
        ).forEach { assertTrue("Debería rechazar: $it", escribe.containsMatchIn(it)) }

        // Todo `data/`, no solo los DAO: también lo que escribe SQL a mano, como las migraciones.
        val fuentes = File("src/main/java/es/laterraza/tpv/data").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("Falta el DAO de los detalles", fuentes.any { "interface StockMovementDetailDao" in it.readText() })
        assertEquals(emptyList<String>(), fuentes.flatMap { f -> escribe.findAll(f.readText()).map { "${f.name}: ${it.value}" } })
    }

    /** Lo vetado que queda en un fichero tras quitar el único `DELETE FROM recipe_lines` permitido. */
    private fun infraccionesEscandallo(texto: String): List<String> {
        val permitido = Regex("""@Query\(\s*"\s*DELETE\s+FROM\s+recipe_lines\s+WHERE\s+format_id\s*=\s*:formatId\s*"\s*\)""", RegexOption.IGNORE_CASE)
        val vetado = Regex(
            """@Delete\b|@Update\b|OnConflictStrategy\.REPLACE|@Query\(\s*"\s*(DELETE|UPDATE|INSERT|REPLACE)\b""",
            RegexOption.IGNORE_CASE,
        )
        return vetado.findAll(texto.replace(permitido, "")).map { it.value }.toList()
    }

    @Test
    fun `el escandallo solo puede borrar con DELETE FROM recipe_lines`() {
        val texto = soloEscandallo.readText()
        assertTrue("Debe conservar su borrado permitido", "DELETE FROM recipe_lines" in texto)
        assertEquals(emptyList<String>(), infraccionesEscandallo(texto))
    }

    @Test
    fun `la regla del escandallo rechaza cualquier otro borrado o reemplazo`() {
        val permitido = """@Query("DELETE FROM recipe_lines WHERE format_id = :formatId")"""
        assertEquals(emptyList<String>(), infraccionesEscandallo(permitido))
        val malos = listOf(
            "@Delete suspend fun borrar(f: RecipeLineEntity)",
            "@Query(\"DELETE FROM recipe_lines\")",
            "@Query(\"DELETE FROM products WHERE id = :id\")",
            "@Query(\"UPDATE recipe_lines SET qty_milli = 1\")",
            "@Update suspend fun cambiar(f: RecipeLineEntity)",
            "@Insert(onConflict = OnConflictStrategy.REPLACE)",
        )
        malos.forEach { assertTrue("Debería rechazar: $it", infraccionesEscandallo(permitido + "\n" + it).isNotEmpty()) }
    }
}
