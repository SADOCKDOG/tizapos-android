package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.carta.ErrorCampo

const val PUERTO_ESC_POS = 9100

/** Columnas de papel que se pueden elegir: 80 mm (48 y 42), 76 mm de matricial (40) y 58 mm (33). */
val COLUMNAS_POSIBLES = listOf(48, 42, 40, 33)

/** Una impresora ESC/POS en la red del bar. No se borra: se da de baja. */
data class Impresora(
    val id: String,
    val nombre: String,
    val host: String,
    val puerto: Int = PUERTO_ESC_POS,
    val columnas: Int,
    val tieneCajon: Boolean,
    val activa: Boolean = true,
    val creadaTs: Long,
) {
    fun resumen(): String = "$host:$puerto · $columnas col · " + if (tieneCajon) "con cajón" else "sin cajón"

    fun borrador() = BorradorImpresora(nombre, host, puerto.toString(), columnas, tieneCajon)
}

/** Lo que se escribe en la ficha; el puerto es texto porque así llega del teclado. */
data class BorradorImpresora(
    val nombre: String = "",
    val host: String = "",
    val puerto: String = PUERTO_ESC_POS.toString(),
    val columnas: Int = 48,
    val tieneCajon: Boolean = false,
) {
    /** Solo para un borrador sin errores. */
    fun aImpresora(id: String, ts: Long) =
        Impresora(id, nombre.trim(), host.trim(), puerto.trim().toInt(), columnas, tieneCajon, activa = true, creadaTs = ts)

    /** Solo para un borrador sin errores: conserva id, alta y si está activa. */
    fun aplicarA(i: Impresora) =
        i.copy(nombre = nombre.trim(), host = host.trim(), puerto = puerto.trim().toInt(), columnas = columnas, tieneCajon = tieneCajon)
}

/** Cuatro números de 0 a 255 separados por puntos, sin ceros a la izquierda. */
fun esIpv4(texto: String): Boolean {
    val partes = texto.split(".")
    return partes.size == 4 && partes.all { p ->
        p.length in 1..3 && p.all { it in '0'..'9' } && (p == "0" || !p.startsWith("0")) && p.toInt() <= 255
    }
}

/** Las de red local (RFC 1918): 10.x, 172.16 a 172.31.x y 192.168.x. Las impresoras están en la red del bar. */
fun esIpPrivada(texto: String): Boolean {
    if (!esIpv4(texto)) return false
    val (a, b) = texto.split(".").map { it.toInt() }
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}

/** Errores por campo; [otrasActivas] son las demás impresoras activas, para no repetir IP y puerto. */
fun erroresImpresora(b: BorradorImpresora, otrasActivas: List<Impresora>): List<ErrorCampo> = buildList {
    if (b.nombre.isBlank()) add(ErrorCampo("nombre", "Escribe un nombre"))
    val host = b.host.trim()
    val puerto = b.puerto.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    if (!esIpv4(host)) {
        add(ErrorCampo("host", "Escribe una IP como 192.168.1.50"))
    } else if (!esIpPrivada(host)) {
        add(ErrorCampo("host", "Esa IP no es de la red del bar: empieza por 192.168., 10. o 172.16 a 172.31."))
    } else if (puerto != null && otrasActivas.any { it.host == host && it.puerto == puerto }) {
        add(ErrorCampo("host", "Ya hay otra impresora activa en esa IP y puerto"))
    }
    if (puerto == null) add(ErrorCampo("puerto", "Puerto entre 1 y 65535"))
    if (b.columnas !in COLUMNAS_POSIBLES) add(ErrorCampo("columnas", "Elige 48, 42, 40 o 33 columnas"))
}
