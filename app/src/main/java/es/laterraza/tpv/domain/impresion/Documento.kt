package es.laterraza.tpv.domain.impresion

/** Cómo sale una línea. Las impresoras ESC/POS lo hacen con un solo `ESC !`. */
data class Estilo(
    val negrita: Boolean = false,
    val dobleAlto: Boolean = false,
    val dobleAncho: Boolean = false,
    val centrado: Boolean = false,
) {
    companion object {
        val NORMAL = Estilo()
    }
}

/** Una pieza del papel. El dominio no sabe de bytes: eso es cosa del codificador. */
sealed interface Bloque {
    /** Una línea; las maquetas se encargan de que quepa en el ancho. */
    data class Texto(val texto: String, val estilo: Estilo = Estilo.NORMAL) : Bloque
    /** QR fiscal; el dominio conserva el URL, el codificador decide cómo rasterizarlo. */
    data class CodigoQr(val url: String, val anchoDots: Int) : Bloque
    data object Raya : Bloque
    data object Salto : Bloque
    data object Corte : Bloque
    data object Cajon : Bloque
}

/** Lo que se manda a imprimir, de arriba abajo. */
data class Documento(val bloques: List<Bloque>)
