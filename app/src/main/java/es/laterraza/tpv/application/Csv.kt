package es.laterraza.tpv.application

import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlin.coroutines.cancellation.CancellationException

private val BOM_UTF8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

/** Entre comillas solo si hace falta: con el separador, comillas (que se doblan) o un salto de línea dentro. */
private fun campoCsv(valor: String): String =
    if (valor.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
        "\"" + valor.replace("\"", "\"\"") + "\""
    } else valor

/** Un CSV en bytes, como lo abre Excel en español: BOM UTF-8, separador `;` y CRLF. [cabecera] va tal cual. */
fun csv(cabecera: String, filas: List<List<String>>): ByteArray {
    val lineas = listOf(cabecera) + filas.map { fila -> fila.joinToString(";") { campoCsv(it) } }
    return BOM_UTF8 + (lineas.joinToString("\r\n") + "\r\n").toByteArray(Charsets.UTF_8)
}

/**
 * Guarda un CSV en Descargas y devuelve el nombre final. Un fallo que no es de la app sale como `ErrorCuenta`, con su
 * motivo. Se llama fuera de cualquier transacción.
 */
internal suspend fun GuardarDescarga.guardarCsv(nombre: String, contenido: ByteArray): String = try {
    guardar(nombre, "text/csv", contenido)
} catch (e: ErrorCuenta) {
    throw e
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    val motivo = e.message?.takeIf { it.isNotBlank() }
    throw ErrorCuenta.TransicionInvalida(if (motivo == null) "No se pudo guardar el CSV" else "No se pudo guardar el CSV: $motivo")
}
