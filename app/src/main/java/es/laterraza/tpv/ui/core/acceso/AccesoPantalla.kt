package es.laterraza.tpv.ui.core.acceso

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.ui.comandera.QuienEresComun
import es.laterraza.tpv.ui.core.gestion.PinPantalla
import kotlinx.coroutines.delay

/** Cada cuánto se mira si la sesión de la tablet ha caducado. */
private const val COMPROBAR_CADA_MS = 10_000L

/**
 * El uso de la sesión de la tablet desde la pantalla: los toques ([tocar], que devuelve false si ese toque llega
 * con el tiempo ya pasado y cierra la sesión) y lo que la mantiene viva mientras está abierto ([retener]).
 */
interface UsoDeSesion {
    fun retener()
    fun soltar()
    fun tocar(): Boolean
}

/** Fuera de la tablet (el móvil, las pruebas de un diálogo suelto) no hay sesión: nada cambia. */
private object SinSesion : UsoDeSesion {
    override fun retener() = Unit
    override fun soltar() = Unit
    override fun tocar() = true
}

val LocalUsoDeSesion = staticCompositionLocalOf<UsoDeSesion> { SinSesion }

/**
 * Mientras esté en pantalla, la sesión de la tablet no caduca mientras se usa; si se abandona todo el tiempo,
 * el siguiente toque la cierra (spec §3 y §7).
 * La usa la pantalla de cobro; los diálogos y los menús llevan [dialogoDeTablet].
 */
@Composable
fun RetenerSesion() {
    val uso = LocalUsoDeSesion.current
    DisposableEffect(uso) {
        uso.retener()
        onDispose { uso.soltar() }
    }
}

/**
 * Cada toque (en el pase `Initial`, antes que los botones) cuenta como uso. Si llega con el tiempo ya pasado, la
 * sesión se cierra y el toque no llega a lo de debajo: nadie opera con la sesión del anterior.
 */
private fun Modifier.toquesDeSesion(uso: UsoDeSesion): Modifier = pointerInput(uso) {
    awaitPointerEventScope {
        while (true) {
            val evento = awaitPointerEvent(PointerEventPass.Initial)
            if (!uso.tocar()) evento.changes.forEach { it.consume() }
        }
    }
}

/**
 * Para todo diálogo y menú de la tablet, que se abren en otra ventana y la raíz no ve sus toques: mientras está
 * abierto la sesión no caduca sola, y sus toques cuentan como uso (spec §3: no caduca mientras se usa; abandonado, el siguiente toque la cierra).
 * Fuera de la tablet no hace nada.
 */
fun Modifier.dialogoDeTablet(): Modifier = composed {
    val uso = LocalUsoDeSesion.current
    DisposableEffect(uso) {
        uso.retener()
        onDispose { uso.soltar() }
    }
    toquesDeSesion(uso)
}

/**
 * Lo que se escribe con el teclado en pantalla no pasa por los toques de la app: cada tecla cuenta como uno
 * ([alTeclear]). Envuelve la conexión del teclado con el campo.
 */
fun conTeclasComoToques(conexion: InputConnection, alTeclear: () -> Unit): InputConnection =
    object : InputConnectionWrapper(conexion, false) {
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            alTeclear()
            return super.commitText(text, newCursorPosition)
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            alTeclear()
            return super.setComposingText(text, newCursorPosition)
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            alTeclear()
            return super.deleteSurroundingText(beforeLength, afterLength)
        }

        override fun sendKeyEvent(event: KeyEvent?): Boolean {
            alTeclear()
            return super.sendKeyEvent(event)
        }
    }

/** Intercepta los campos de texto de la tablet (también los de los diálogos) para contar sus teclas. */
@OptIn(ExperimentalComposeUiApi::class)
private class TeclasComoToques(private val uso: UsoDeSesion) : PlatformTextInputInterceptor {
    override suspend fun interceptStartInputMethod(
        request: PlatformTextInputMethodRequest,
        nextHandler: PlatformTextInputSession,
    ): Nothing {
        val contando = object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
                conTeclasComoToques(request.createInputConnection(outAttributes)) { uso.tocar() }
        }
        nextHandler.startInputMethod(contando)
    }
}

/**
 * La raíz de la tablet: sin nadie identificado, «¿Quién eres?»; con alguien, [contenido]. Cualquier toque, en la
 * pantalla, en un diálogo ([dialogoDeTablet]) o en el teclado, alarga la sesión; cada 10 s se mira si ha caducado.
 * [alEntrar] se llama al entrar (para ir a la Sala).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TabletIdentificada(vm: AccesoViewModel, alEntrar: () -> Unit, contenido: @Composable (Operador) -> Unit) {
    val operador by vm.operador.collectAsStateWithLifecycle()
    val uso = remember(vm) {
        object : UsoDeSesion {
            override fun retener() = vm.retener()
            override fun soltar() = vm.soltar()
            override fun tocar() = vm.tocar()
        }
    }
    val teclas = remember(uso) { TeclasComoToques(uso) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(COMPROBAR_CADA_MS)
            vm.comprobar()
        }
    }
    CompositionLocalProvider(LocalUsoDeSesion provides uso) {
        InterceptPlatformTextInput(teclas) {
            Box(Modifier.fillMaxSize().toquesDeSesion(uso)) {
                val op = operador
                if (op == null) {
                    // Atrás no sale de la app desde «¿Quién eres?», igual que en la Sala.
                    BackHandler {}
                    AccesoPantalla(vm, alEntrar)
                } else {
                    contenido(op)
                }
            }
            // Fichar se abre desde «¿Quién eres?» o desde la Sala; al cerrarse se sigue donde se estaba.
            val aviso by vm.avisoSinFichar.collectAsStateWithLifecycle()
            val fichar by vm.fichar.collectAsStateWithLifecycle()
            if (aviso && operador != null) AvisoSinFichar(alFicharAhora = vm::ficharAhora, alSeguir = vm::seguirSinFichar)
            fichar?.let {
                FicharDialogo(
                    it, alElegir = vm::elegirFichar, alTeclear = vm::teclearFichar, alBorrar = vm::borrarFichar,
                    alFichar = vm::confirmarFichar, alCerrar = vm::cerrarFichar,
                )
            }
        }
    }
}

/** «¿Quién eres?» en la tablet; la primera vez, sin PIN del encargado, se crea al elegirle. */
@Composable
fun AccesoPantalla(vm: AccesoViewModel, alEntrar: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val errores by vm.erroresPin.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (v.faltaPinEncargado && v.elegido == SesionEncargado.ENCARGADO_ID) {
                Text("Crea el PIN del encargado", style = MaterialTheme.typography.headlineSmall)
                v.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Box(Modifier.weight(1f)) {
                    PinPantalla(
                        crear = true, errores, v.entrando,
                        alCrear = { pin, repetido -> vm.crearPinEncargado(pin, repetido, alEntrar) },
                        alEntrar = {},
                    )
                }
                TextButton(onClick = vm::cargar) { Text("Volver") }
            } else {
                Box(Modifier.weight(1f)) {
                    QuienEresComun(
                        empleados = v.empleados,
                        elegido = v.elegido,
                        pin = v.pin,
                        error = v.error,
                        entrando = v.entrando,
                        alElegir = vm::elegir,
                        alTeclear = vm::teclear,
                        alBorrar = vm::borrar,
                        alEntrar = { vm.entrar(alEntrar) },
                    )
                }
                // Fichar no abre la sesión: es aparte de Entrar (spec §3).
                OutlinedButton(onClick = { vm.abrirFichar() }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Fichar") }
            }
        }
    }
}
