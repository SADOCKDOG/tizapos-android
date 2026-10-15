package es.laterraza.tpv.domain.emisor

import es.laterraza.tpv.domain.carta.ErrorCampo

/**
 * Datos fiscales del bar en un momento dado. Cada cambio es una versión nueva;
 * la venta guarda el id de la que estaba vigente al cobrar.
 */
data class Emisor(
    val id: String,
    val nombreComercial: String?,
    val titular: String,
    val nif: String,
    val direccion1: String?,
    val direccion2: String?,
    val telefono: String?,
    val ts: Long,
    val empleadoId: String,
) {
    /** Lo que se escribe en la ficha; sirve también para saber si hay cambios. */
    fun borrador() = BorradorEmisor(
        nombreComercial.orEmpty(), titular, nif, direccion1.orEmpty(), direccion2.orEmpty(), telefono.orEmpty(),
    )

    /** Una línea para el Registro: «Bar · Titular · NIF … · Tel. …». */
    fun resumen(): String =
        listOfNotNull(nombreComercial, titular, "NIF $nif", direccion1, direccion2, telefono?.let { "Tel. $it" }).joinToString(" · ")

    /** Encabezado del ticket, centrado y sin pasar de [ancho] columnas. */
    fun lineasCabecera(ancho: Int): List<String> = buildList {
        nombreComercial?.let { addAll(partir(it, ancho)) }
        addAll(partir(titular, ancho))
        add("NIF: $nif")
        direccion1?.let { addAll(partir(it, ancho)) }
        direccion2?.let { addAll(partir(it, ancho)) }
        telefono?.let { add("Tel. $it") }
    }.map { centrar(it, ancho) }
}

/** La ficha tal como se escribe, sin validar. */
data class BorradorEmisor(
    val nombreComercial: String = "",
    val titular: String = "",
    val nif: String = "",
    val direccion1: String = "",
    val direccion2: String = "",
    val telefono: String = "",
) {
    fun normalizado() = BorradorEmisor(
        nombreComercial.trim(),
        titular.trim(),
        normalizarNif(nif),
        direccion1.trim(),
        direccion2.trim(),
        telefono.trim().replace(ESPACIOS, " "),
    )

    /** Solo para un borrador sin errores ([erroresEmisor] vacío). */
    fun aEmisor(id: String, ts: Long, empleadoId: String): Emisor {
        val n = normalizado()
        return Emisor(
            id, n.nombreComercial.ifEmpty { null }, n.titular, n.nif,
            n.direccion1.ifEmpty { null }, n.direccion2.ifEmpty { null }, n.telefono.ifEmpty { null }, ts, empleadoId,
        )
    }
}

sealed interface ResultadoNif {
    data class Valido(val nif: String) : ResultadoNif
    data object Vacio : ResultadoNif
    data object Formato : ResultadoNif
    data object Letra : ResultadoNif
}

private const val LETRAS_NIF = "TRWAGMYFPDXBNJZSQVHLCKE"
private val DNI = Regex("[0-9]{8}[A-Z]")
private val NIE = Regex("[XYZ][0-9]{7}[A-Z]")
private val TELEFONO = Regex("\\+?[0-9][0-9 ]*")
private val ESPACIOS = Regex("\\s+")

/** Mayúsculas, sin espacios, guiones ni puntos. */
fun normalizarNif(texto: String): String = texto.uppercase().filterNot { it.isWhitespace() || it == '-' || it == '.' }

/** DNI (8 cifras y letra) o NIE (X, Y o Z, 7 cifras y letra). Comprueba la letra, no que exista. */
fun validarNif(texto: String): ResultadoNif {
    val nif = normalizarNif(texto)
    val cifras = when {
        nif.isEmpty() -> return ResultadoNif.Vacio
        DNI.matches(nif) -> nif.take(8)
        NIE.matches(nif) -> "XYZ".indexOf(nif[0]).toString() + nif.substring(1, 8)
        else -> return ResultadoNif.Formato
    }
    return if (LETRAS_NIF[cifras.toInt() % 23] == nif.last()) ResultadoNif.Valido(nif) else ResultadoNif.Letra
}

fun erroresEmisor(b: BorradorEmisor): List<ErrorCampo> {
    val n = b.normalizado()
    return buildList {
        if (n.nombreComercial.length > 40) add(ErrorCampo("nombreComercial", "El nombre comercial admite hasta 40 caracteres."))
        when {
            n.titular.isEmpty() -> add(ErrorCampo("titular", "Falta el nombre y apellidos del titular."))
            n.titular.length > 60 -> add(ErrorCampo("titular", "El titular admite hasta 60 caracteres."))
        }
        when (validarNif(n.nif)) {
            ResultadoNif.Vacio -> add(ErrorCampo("nif", "Falta el NIF."))
            ResultadoNif.Formato -> add(ErrorCampo("nif", "El NIF debe ser un DNI o un NIE."))
            ResultadoNif.Letra -> add(ErrorCampo("nif", "La letra del NIF no corresponde al número."))
            is ResultadoNif.Valido -> Unit
        }
        if (n.direccion1.length > 42) add(ErrorCampo("direccion1", "Cada línea de la dirección admite hasta 42 caracteres."))
        if (n.direccion2.length > 42) add(ErrorCampo("direccion2", "Cada línea de la dirección admite hasta 42 caracteres."))
        if (n.telefono.isNotEmpty() && !(TELEFONO.matches(n.telefono) && n.telefono.count { it.isDigit() } in 9..15)) {
            add(ErrorCampo("telefono", "El teléfono no es válido."))
        }
    }
}

const val SIN_DATOS_FISCALES = "Datos fiscales pendientes"

/** Encabezado del ticket o de la precuenta; sin emisor, el aviso de que faltan los datos. */
fun cabeceraTicket(emisor: Emisor?, ancho: Int): List<String> =
    emisor?.lineasCabecera(ancho) ?: listOf(centrar(SIN_DATOS_FISCALES, ancho))

private fun centrar(texto: String, ancho: Int): String =
    " ".repeat(((ancho - texto.length) / 2).coerceAtLeast(0)) + texto

/** Parte por palabras; una palabra que no cabe se corta. */
private fun partir(texto: String, ancho: Int): List<String> {
    val lineas = mutableListOf<String>()
    var actual = ""
    texto.split(' ').filter { it.isNotEmpty() }.flatMap { it.chunked(ancho) }.forEach { trozo ->
        actual = when {
            actual.isEmpty() -> trozo
            actual.length + 1 + trozo.length <= ancho -> "$actual $trozo"
            else -> { lineas += actual; trozo }
        }
    }
    if (actual.isNotEmpty()) lineas += actual
    return lineas
}
