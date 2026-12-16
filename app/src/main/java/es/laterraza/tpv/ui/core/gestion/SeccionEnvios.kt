package es.laterraza.tpv.ui.core.gestion

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Lo que Gestión › Fiscal añade donde se emiten facturas. La caja real no tiene nada: usa [Ninguna]. */
interface SeccionEnvios {
    /** Se están emitiendo facturas con su QR; si no, la cadena es de ensayo. */
    val emite: StateFlow<Boolean>

    @Composable
    fun Contenido()

    object Ninguna : SeccionEnvios {
        override val emite: StateFlow<Boolean> = MutableStateFlow(false)

        @Composable
        override fun Contenido() = Unit
    }
}
