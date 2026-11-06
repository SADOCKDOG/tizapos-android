package es.laterraza.tpv.ui.core.acceso

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.ui.comandera.QuienEresComun
import es.laterraza.tpv.ui.core.gestion.PinPantalla
import kotlinx.coroutines.delay

/** Cada cuánto se mira si la sesión de la tablet ha caducado. */
private const val COMPROBAR_CADA_MS = 10_000L

/** Lo que mantiene viva la sesión mientras hay un cobro o un diálogo abierto. */
interface Retencion {
    fun retener()
    fun soltar()
}

/** Fuera de la tablet (el móvil, las pruebas de un diálogo suelto) no hay sesión que retener. */
private object SinRetencion : Retencion {
    override fun retener() = Unit
    override fun soltar() = Unit
}

val LocalRetencion = staticCompositionLocalOf<Retencion> { SinRetencion }

/**
 * Mientras esté en pantalla, la sesión de la tablet no caduca (spec §7: el cierre espera a que termine).
 * La llaman la pantalla de cobro y los diálogos de PIN, caja y cajón.
 */
@Composable
fun RetenerSesion() {
    val retencion = LocalRetencion.current
    DisposableEffect(retencion) {
        retencion.retener()
        onDispose { retencion.soltar() }
    }
}

/**
 * La raíz de la tablet: sin nadie identificado, «¿Quién eres?»; con alguien, [contenido]. Cualquier toque
 * alarga la sesión, y cada 10 s se mira si ha caducado. [alEntrar] se llama al entrar (para ir a la Sala).
 */
@Composable
fun TabletIdentificada(vm: AccesoViewModel, alEntrar: () -> Unit, contenido: @Composable (Operador) -> Unit) {
    val operador by vm.operador.collectAsStateWithLifecycle()
    val retencion = remember(vm) {
        object : Retencion {
            override fun retener() = vm.retener()
            override fun soltar() = vm.soltar()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(COMPROBAR_CADA_MS)
            vm.comprobar()
        }
    }
    CompositionLocalProvider(LocalRetencion provides retencion) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        vm.tocar()
                    }
                }
            },
        ) {
            val op = operador
            if (op == null) {
                // Atrás no sale de la app desde «¿Quién eres?», igual que en la Sala.
                BackHandler {}
                AccesoPantalla(vm, alEntrar)
            } else {
                contenido(op)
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
        }
    }
}
