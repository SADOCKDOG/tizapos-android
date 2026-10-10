package es.laterraza.tpv.ui.core.cuenta

/**
 * Tiempo, desde que aparece la carta, en el que los toques sobre productos se ignoran.
 *
 * En la tablet la mesa I1 de Sala y el botón «Caña» de la cuenta caen en el mismo
 * sitio: un doble toque sobre la mesa, o un segundo toque si la cuenta tarda en
 * abrirse, añadía una caña sin que el camarero lo viera.
 */
const val ESPERA_TOQUE_CARTA_MS = 400L

fun toqueDeCartaValido(visibleDesdeMs: Long, ahoraMs: Long): Boolean =
    ahoraMs - visibleDesdeMs >= ESPERA_TOQUE_CARTA_MS
