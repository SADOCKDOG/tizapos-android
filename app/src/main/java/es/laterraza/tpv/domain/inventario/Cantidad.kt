package es.laterraza.tpv.domain.inventario

/**
 * Cantidad de stock en milésimas enteras: 1,250 kg son `Milesimas(1250)`.
 *
 * Igual que con `Cents`, no hay números de coma flotante ni decimales de precisión arbitraria en el dominio del
 * inventario: la lectura y el texto se hacen con enteros, para que 0,1 + 0,2 sea exactamente 0,3.
 */
@JvmInline
value class Milesimas(val value: Long) : Comparable<Milesimas> {

    operator fun plus(other: Milesimas) = Milesimas(value + other.value)

    operator fun minus(other: Milesimas) = Milesimas(value - other.value)

    /** -1, 0 o 1 según la cantidad sea negativa, cero o positiva. */
    val signo: Int get() = java.lang.Long.signum(value)

    override fun compareTo(other: Milesimas): Int = value.compareTo(other.value)

    override fun toString(): String = "Milesimas($value)"

    companion object {
        val CERO = Milesimas(0)
    }
}

/** Unidades de stock: lista cerrada. Sin gramos ni mililitros: se escribe 0,250 kg o 0,330 L. */
enum class UnidadStock(val texto: String, val admiteDecimales: Boolean) {
    UD("ud", false),
    KG("kg", true),
    L("L", true),
}

/** Decimales máximos de una cantidad: tres, porque se guarda en milésimas. */
private const val DECIMALES = 3

/**
 * Cifras enteras máximas al leer: hasta 9.999.999 unidades. Así ×1000 y × un coste de hasta 999.999,99 € nunca
 * desbordan un `Long` (9,99 × 10^9 milésimas × 10^8 céntimos ≈ 10^18, por debajo de 9,2 × 10^18). El rendimiento de una
 * referencia ([LineaEscandallo.bruta]) puede multiplicar la cantidad por 100 y pasar de ahí: ese extremo no se cubre,
 * porque pide cifras imposibles en un bar y no impide cobrar.
 */
private const val ENTEROS_MAXIMOS = 7

private fun esCifra(c: Char) = c in '0'..'9'

/**
 * Lee «1,5», «1.5», «0,250», «,5» o «12» como milésimas.
 *
 * Devuelve `null` si no es un número, si lleva signo o espacios (el signo de una corrección lo pone
 * quien llama), si tiene más de tres decimales o si la unidad es «ud» y trae parte decimal.
 */
fun leerCantidad(texto: String, unidad: UnidadStock): Milesimas? {
    val separador = texto.indexOfFirst { it == ',' || it == '.' }
    val enteros = if (separador < 0) texto else texto.substring(0, separador)
    val decimales = if (separador < 0) "" else texto.substring(separador + 1)

    if (!enteros.all(::esCifra) || !decimales.all(::esCifra)) return null   // también rechaza un segundo separador
    if (separador < 0 && enteros.isEmpty()) return null                      // texto vacío
    if (separador >= 0 && decimales.isEmpty()) return null                   // «1,» y «,»
    if (enteros.length > ENTEROS_MAXIMOS || decimales.length > DECIMALES) return null
    if (decimales.isNotEmpty() && !unidad.admiteDecimales) return null

    val parteEntera = if (enteros.isEmpty()) 0L else enteros.toLong()
    val parteDecimal = if (decimales.isEmpty()) 0L else decimales.padEnd(DECIMALES, '0').toLong()
    return Milesimas(parteEntera * 1000 + parteDecimal)
}

/** «1,25 kg», «3 ud», «0,33 L», «-0,5 L»: [textoNumero] con su unidad. */
fun textoCantidad(cantidad: Milesimas, unidad: UnidadStock): String = "${textoNumero(cantidad)} ${unidad.texto}"

/** «1,25», «3» o «-0,5»: coma decimal, sin ceros de más a la derecha y sin separador de millares. */
fun textoNumero(cantidad: Milesimas): String {
    val signo = if (cantidad.value < 0) "-" else ""
    val absoluto = if (cantidad.value < 0) -cantidad.value else cantidad.value
    val enteros = absoluto / 1000
    val decimales = (absoluto % 1000).toString().padStart(DECIMALES, '0').trimEnd('0')
    val numero = if (decimales.isEmpty()) "$enteros" else "$enteros,$decimales"
    return "$signo$numero"
}
