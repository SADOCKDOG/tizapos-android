package es.laterraza.tpv.ui.core.acceso

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todos los diálogos y menús de la tablet llevan `Modifier.dialogoDeTablet()`: se abren en otra ventana, la raíz
 * no ve sus toques, y sin él la sesión podría caducar a mitad de uso (spec §3). Revisa el código de `ui/core`.
 */
class DialogosDeTabletTest {

    private val raiz = File("src/main/java/es/laterraza/tpv/ui/core")
    private val llamada = Regex("""(?<![A-Za-z.])(AlertDialog|DropdownMenu|ExposedDropdownMenu|Dialog)\(""")

    /** Lo que hay entre el paréntesis de la llamada y su cierre, más su lambda final si la tiene. */
    private fun argumentos(s: String, abre: Int): String {
        var prof = 0
        var i = abre
        while (i < s.length) {
            when (s[i]) {
                '(', '{', '[' -> prof++
                ')', '}', ']' -> if (--prof == 0) break
            }
            i++
        }
        // Dialog lleva el contenido en la lambda final: el modificador va en su Surface.
        val resto = s.substring(i + 1).trimStart()
        val lambda = if (resto.startsWith("{")) resto.take(300) else ""
        return s.substring(abre, i + 1) + lambda
    }

    @Test
    fun `cada diálogo y menú de la tablet cuenta sus toques y retiene la sesión`() {
        assertTrue("No encuentro $raiz", raiz.isDirectory)
        val sinModificador = mutableListOf<String>()
        var vistos = 0
        raiz.walkTopDown().filter { it.extension == "kt" && it.name != "AccesoPantalla.kt" }.forEach { f ->
            val s = f.readText()
            llamada.findAll(s).forEach { m ->
                val linea = s.substring(s.lastIndexOf('\n', m.range.first) + 1, m.range.first)
                if (linea.trimStart().startsWith("import") || linea.endsWith("fun ")) return@forEach
                vistos++
                if ("dialogoDeTablet" !in argumentos(s, m.range.last)) {
                    sinModificador += "${f.name}:${s.substring(0, m.range.first).count { it == '\n' } + 1}"
                }
            }
        }
        assertTrue("Solo he visto $vistos", vistos > 40)
        assertTrue("Sin Modifier.dialogoDeTablet(): $sinModificador", sinModificador.isEmpty())
    }
}
