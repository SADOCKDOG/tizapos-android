package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import es.laterraza.tpv.domain.carta.Familia

/**
 * La familia que enseña la rejilla de pedir: la [elegida] o, si no la hay o ya no está (a las 6:00 caduca «Fuera de
 * carta»), la primera. La que se enseña queda como elegida: si no, al ofrecer el primer plato del día la rejilla
 * cambiaría sola mientras se pide.
 */
@Composable
internal fun familiaMostrada(elegida: MutableState<String?>, familias: List<Familia>): String? {
    val mostrada = elegida.value?.takeIf { id -> familias.any { it.id == id } } ?: familias.minByOrNull { it.orden }?.id
    LaunchedEffect(mostrada) { if (mostrada != null) elegida.value = mostrada }
    return mostrada
}
