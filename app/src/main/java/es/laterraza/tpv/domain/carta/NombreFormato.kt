package es.laterraza.tpv.domain.carta

import java.text.Normalizer
import java.util.Locale

/**
 * Nombre de formato maestro (Tapa, Media Ración, Plato…). Los formatos de los
 * platos lo referencian por [id]; las líneas emitidas guardan copia del nombre.
 * Nunca se borra: se da de baja.
 */
data class NombreFormato(val id: String, val nombre: String, val orden: Int, val activo: Boolean = true)

const val NOMBRE_FORMATO_MAXIMO = 30

/**
 * Clave para comparar nombres: minúsculas, sin tildes y con los espacios
 * reducidos. La ñ se conserva: «Caña» y «Cana» son nombres distintos.
 */
fun normalizar(texto: String): String {
    val sinTildes = Normalizer.normalize(texto.lowercase(Locale.ROOT).replace('ñ', '\u0001'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace('\u0001', 'ñ')
    return sinTildes.replace(Regex("\\s+"), " ").trim()
}

fun erroresNombreFormato(nombre: String, otrosActivos: List<String>): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", "falta el nombre"))
    nombre.trim().length > NOMBRE_FORMATO_MAXIMO -> listOf(ErrorCampo("nombre", "como mucho $NOMBRE_FORMATO_MAXIMO letras"))
    otrosActivos.any { normalizar(it) == normalizar(nombre) } -> listOf(ErrorCampo("nombre", "ya hay un formato con ese nombre"))
    else -> emptyList()
}

const val NOMBRE_PASE_MAXIMO = 30

fun erroresNombrePase(nombre: String, otrosActivos: List<String>): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", "falta el nombre"))
    nombre.trim().length > NOMBRE_PASE_MAXIMO -> listOf(ErrorCampo("nombre", "como mucho $NOMBRE_PASE_MAXIMO letras"))
    otrosActivos.any { normalizar(it) == normalizar(nombre) } -> listOf(ErrorCampo("nombre", "ya hay un pase con ese nombre"))
    else -> emptyList()
}

const val AVISO_PASE_MAXIMO = 180

/** Sin aviso (null) vale; si hay, entre 1 y [AVISO_PASE_MAXIMO] minutos. */
fun erroresAvisoPase(minutos: Int?): List<ErrorCampo> =
    if (minutos != null && minutos !in 1..AVISO_PASE_MAXIMO) listOf(ErrorCampo("aviso", "entre 1 y $AVISO_PASE_MAXIMO minutos")) else emptyList()
