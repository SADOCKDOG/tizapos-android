package es.laterraza.tpv.data

import java.io.File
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
 *
 * Gradle ejecuta las pruebas con el módulo `app/` como directorio de trabajo.
 */
class SinBorradosTest {

    private val carpeta = File("src/main/java/es/laterraza/tpv/data/db")
    private val excepciones = setOf("OutboxDao.kt", "EscandalloEntities.kt")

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
}
