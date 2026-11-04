package es.laterraza.tpv.application.lan

import kotlinx.coroutines.flow.Flow

/** Un anuncio de la red: solo dice dónde probar. Nada de lo que trae es de fiar por sí mismo. */
data class CandidatoCaja(val host: String, val puerto: Int, val huellaCorta: String)

/** Los anuncios que se van viendo. Sin datos que no sean de fiar en ningún otro sitio. */
interface BuscadorCaja {
    fun buscar(): Flow<CandidatoCaja>
}
