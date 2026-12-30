package es.laterraza.tpv.domain.impresion

/** Arriba y abajo de todo papel del bar de ejemplo: nadie puede tomarlo por un ticket de verdad. */
const val AVISO_DEMO = "*** DEMOSTRACIÓN: SIN VALIDEZ ***"

private val EN_NEGRITA = Estilo(negrita = true, centrado = true)

/** [d] con [AVISO_DEMO] al principio y al final, antes del corte. Lo que solo abre el cajón se queda igual. */
fun conAvisoDemo(d: Documento, columnas: Int): Documento {
    if (d.bloques.none { it is Bloque.Texto }) return d
    val aviso = partir(AVISO_DEMO, columnas).map { Bloque.Texto(it, EN_NEGRITA) }
    val corte = d.bloques.indexOfLast { it == Bloque.Corte }.takeIf { it >= 0 } ?: d.bloques.size
    return Documento(aviso + d.bloques.take(corte) + aviso + d.bloques.drop(corte))
}
