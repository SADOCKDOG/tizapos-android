package es.laterraza.tpv.domain.personal

/** Un móvil emparejado como comandera (spec §5). El token no está aquí: solo su hash en la base. */
data class Dispositivo(
    val id: String,
    val nombre: String,
    val empleadoPorDefectoId: String,
    val creadoTs: Long,
    val ultimoContactoTs: Long? = null,
    val revocadoTs: Long? = null,
) {
    val activo: Boolean get() = revocadoTs == null
}

const val NOMBRE_DISPOSITIVO_MAXIMO = 40

fun errorNombreDispositivo(nombre: String): String? = when {
    nombre.isBlank() -> "Escribe un nombre para el móvil"
    nombre.trim().length > NOMBRE_DISPOSITIVO_MAXIMO -> "Como mucho 40 letras"
    else -> null
}
