package es.laterraza.tpv.ui.core

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Base de los ViewModel del Core. Solo llaman a casos de uso: las reglas están
 * en el dominio, y lo que vuelve de él como `ErrorCuenta` es un texto para el
 * camarero.
 */
abstract class VistaModeloBase : ViewModel() {

    private val _mensaje = MutableStateFlow<String?>(null)

    /** Aviso pendiente de enseñar, o null. */
    val mensaje: StateFlow<String?> = _mensaje.asStateFlow()

    fun descartarMensaje() {
        _mensaje.value = null
    }

    /**
     * Ejecuta un caso de uso. Un `ErrorCuenta` acaba en `mensaje`; cualquier
     * otra excepción es un fallo de programación y no se oculta.
     */
    protected fun lanzar(bloque: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            bloque()
        } catch (e: ErrorCuenta) {
            _mensaje.value = e.message
        }
    }
}

/**
 * Crea (o recupera, tras un giro) el ViewModel de la actividad sin Hilt: los
 * casos de uso llegan por constructor.
 */
inline fun <reified VM : ViewModel> ComponentActivity.vistaModelo(noinline crear: () -> VM): VM =
    ViewModelProvider(this, viewModelFactory { initializer { crear() } })[VM::class.java]

fun minutosDesde(desde: Long, ahora: Long): Long = ((ahora - desde) / 60_000L).coerceAtLeast(0)

/** La hora, refrescada cada `cadaMs`, para los minutos que lleva abierta una cuenta. */
@Composable
fun ahoraCada(reloj: Clock, cadaMs: Long = 30_000L): State<Long> =
    produceState(reloj.ahora(), reloj, cadaMs) {
        while (true) {
            delay(cadaMs)
            value = reloj.ahora()
        }
    }

/** Enseña el aviso del ViewModel en el Snackbar y lo descarta cuando se va. */
@Composable
fun MostrarMensaje(vm: VistaModeloBase, avisos: SnackbarHostState) {
    val mensaje by vm.mensaje.collectAsStateWithLifecycle()
    LaunchedEffect(mensaje) {
        val texto = mensaje ?: return@LaunchedEffect
        avisos.showSnackbar(texto)
        vm.descartarMensaje()
    }
}

@Composable
fun BarraSuperior(
    titulo: String,
    alVolver: (() -> Unit)? = null,
    acciones: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (alVolver != null) {
                IconButton(onClick = alVolver) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            acciones()
        }
    }
}

@Composable
fun Cargando() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** Pantalla provisional mientras se construyen las demás (tareas 12 y 13). */
@Composable
fun EnConstruccion(titulo: String, alVolver: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        Button(onClick = alVolver) { Text("Volver") }
    }
}
