package es.laterraza.tpv.ui.core

import es.laterraza.tpv.domain.carta.Producto
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

const val MENSAJE_FALLO_INESPERADO = "No se ha podido guardar. Inténtalo de nuevo."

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

    /** Aviso breve tras una acción que ha ido bien («Plato guardado»). */
    protected fun avisar(texto: String) {
        _mensaje.value = texto
    }

    /**
     * Ejecuta un caso de uso. Un `ErrorCuenta` o un `ErrorCaja` acaba en `mensaje`; cualquier
     * otra excepción se registra y se avisa con un texto genérico, para que un
     * fallo de la base de datos no cierre la app en mitad del servicio.
     */
    protected fun lanzar(bloque: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            bloque()
        } catch (e: ErrorCuenta) {
            _mensaje.value = e.message
        } catch (e: ErrorCaja) {
            _mensaje.value = e.message
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("VistaModeloBase", "Fallo inesperado en un caso de uso", e)
            _mensaje.value = MENSAJE_FALLO_INESPERADO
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

/** Lo que lleva abierta una cuenta: «45 min», «2 h 05» o, pasado un día, «22 d». */
fun textoTiempoAbierta(minutos: Long): String = when {
    minutos < 60 -> "$minutos min"
    minutos < 24 * 60 -> "${minutos / 60} h ${(minutos % 60).toString().padStart(2, '0')}"
    else -> "${minutos / (24 * 60)} d"
}

/**
 * Lo que se lee bajo un plato de la carta: con un solo formato, cuál es y su precio («0,5 L · 2,80 €»), salvo que el
 * formato se llame como el plato; con varios, cuántos hay.
 */
fun textoPrecioCarta(p: Producto): String {
    val unico = p.formatoUnico ?: return "${p.formatos.size} formatos"
    return if (unico.nombre.equals(p.nombre, ignoreCase = true)) unico.precio.format() else "${unico.nombre} · ${unico.precio.format()}"
}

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

/** Botón de texto para [BarraSuperior]: TextButton pinta con `primary`, el mismo color que el fondo de la barra. */
@Composable
fun AccionBarra(texto: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
        Text(texto)
    }
}

@Composable
fun Cargando() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** Un fallo del PIN se queda bajo su campo con el diálogo abierto; el resto va a `mensaje`. */
internal fun ErrorCuenta.esDelPin() = this is ErrorCuenta.PinIncorrecto || this is ErrorCuenta.PinBloqueado ||
    this is ErrorCuenta.PinSinCrear || this is ErrorCuenta.PinNecesario
