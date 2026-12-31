package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.impresion.AVISO_LIMITE_PANTALLA
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.acceso.RetenerSesion
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.DialogoAbrirCaja
import es.laterraza.tpv.ui.core.caja.DialogoCajaDeOtraJornada
import es.laterraza.tpv.ui.core.cuenta.CampoPinEncargado
import es.laterraza.tpv.ui.core.cuenta.CobroACuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.DialogoCobroACuenta
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import kotlinx.coroutines.delay

@Composable
fun CobroPantalla(
    vm: CobroViewModel,
    caja: CajaViewModel,
    aCuenta: CobroACuentaViewModel,
    cuentaId: String,
    alVolver: () -> Unit,
    alCobrado: (String) -> Unit,
    ofreceCerrarCaja: Boolean = false,
    alCerrarCaja: () -> Unit = {},
) {
    // Un cobro a medias no se corta porque la sesión de la tablet lleve un rato sin toques (spec §7).
    RetenerSesion()
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(caja, avisos)
    val estadoCaja by caja.estado.collectAsStateWithLifecycle()
    val ocupadoCaja by caja.ocupado.collectAsStateWithLifecycle()
    var mostrarACuenta by remember { mutableStateOf(false) }
    var confirmandoTarjeta by remember { mutableStateOf(false) }
    val conDatafono by vm.conDatafono.collectAsStateWithLifecycle()
    val avisoTarjeta by vm.avisoTarjeta.collectAsStateWithLifecycle()
    val sinVenta by vm.cobrosSinVenta.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { BarraSuperior("Cobro", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize()) {
            val cuenta = v.cuenta
            when {
                !v.cargada || v.cuentaId != cuentaId -> Cargando()
                cuenta == null || !cuenta.estado.viva -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    sinVenta.forEach { AvisoSinVenta(it, vm::descartarCobroSinVenta) }
                    Text("Esta cuenta ya no se puede cobrar.")
                }
                else -> Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    // En la columna del total: ni tapa ni mueve los botones de cobrar.
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        sinVenta.forEach { AvisoSinVenta(it, vm::descartarCobroSinVenta) }
                        avisoTarjeta?.let {
                            AvisoFijo(it.titulo, listOfNotNull(it.detalle, "La cuenta sigue sin cobrar."), "Cerrar aviso", vm::descartarAvisoTarjeta)
                        }
                        Total(v)
                    }
                    Entregado(
                        v, vm, alCobrado, Modifier.weight(1f).fillMaxHeight(),
                        alTarjeta = { confirmandoTarjeta = true },
                        alDatafono = if (conDatafono) vm::cobrarConDatafono else null,
                    ) { aCuenta.preparar(cuenta.nombre); mostrarACuenta = true }
                }
            }
        }
    }
    val pidePin by vm.pidePin.collectAsStateWithLifecycle()
    val errorPin by vm.errorPin.collectAsStateWithLifecycle()
    if (pidePin) {
        DialogoPinCobro(
            errorPin, ocupado = v.cobrando, textoBoton = vm.textoBotonPin,
            alCobrar = { vm.cobrarConPin(it, alCobrado) }, alCancelar = vm::descartarPin,
        )
    }
    DialogosDatafono(vm, v, alCobrado)
    val sinEmpezar by vm.sinEmpezar.collectAsStateWithLifecycle()
    sinEmpezar?.let {
        AlertDialog(
            onDismissRequest = vm::descartarSinEmpezar,
            modifier = Modifier.dialogoDeTablet(),
            title = { Text("El cobro no ha empezado") },
            text = { Text("$it\n\nLa tarjeta del cliente no tiene ningún problema. Puedes cobrar en el datáfono y anotarlo con «Tarjeta (manual)».") },
            confirmButton = { TextButton(onClick = vm::descartarSinEmpezar) { Text("Entendido") } },
        )
    }
    // «Tarjeta (manual)» no toca el terminal: anota que ya se cobró en él, con el número del recibo o «Sin recibo».
    // Cancelar no cobra: la cuenta sigue abierta. El PIN del encargado, si hace falta, se pide después.
    if (confirmandoTarjeta) {
        DialogoNumeroOperacion(
            titulo = "Tarjeta (manual) · ${v.total.format()}",
            textoConfirmar = "Cobrar",
            ocupado = v.cobrando,
            alConfirmar = { numero ->
                confirmandoTarjeta = false
                vm.cobrarConTarjeta(numero, alCobrar = alCobrado)
            },
            alCancelar = { confirmandoTarjeta = false },
            alSinRecibo = {
                confirmandoTarjeta = false
                vm.cobrarConTarjeta(null, alCobrar = alCobrado)
            },
        )
    }
    // El diálogo «A cuenta» se cierra al cobrar (el ticket es quien sigue), como el resto del cobro.
    if (mostrarACuenta) v.cuenta?.let { c ->
        DialogoCobroACuenta(
            vm = aCuenta,
            cuentaId = c.id,
            version = c.version,
            alCobrado = { mostrarACuenta = false; alCobrado(it) },
            alCancelar = { mostrarACuenta = false },
        )
    }
    // Con la caja de otra jornada sin cerrar no se cobra: un diálogo que se queda, no un aviso breve.
    val otraJornada by vm.cajaDeOtraJornada.collectAsStateWithLifecycle()
    otraJornada?.let { texto ->
        DialogoCajaDeOtraJornada(
            texto, ofreceCerrarCaja,
            alCerrarCaja = {
                vm.descartarCajaDeOtraJornada()
                alCerrarCaja()
            },
            alEntendido = vm::descartarCajaDeOtraJornada,
        )
    }
    // Sin caja abierta no se cobra: al abrirla, el cobro se repite una sola vez.
    if (v.pideCaja) {
        DialogoAbrirCaja(
            fondoFijo = estadoCaja.fondoFijo,
            ocupado = ocupadoCaja,
            alAbrir = { contado, motivo -> caja.abrir(contado, motivo) { vm.cobrarTrasAbrirCaja(alCobrado) } },
            alCancelar = vm::descartarPeticionCaja,
        )
    }
}

/** Un camarero sin permiso para cobrar: el PIN del encargado en ese momento. Un PIN malo deja el diálogo abierto. */
@Composable
private fun DialogoPinCobro(
    errorPin: String?,
    ocupado: Boolean,
    alCobrar: (String) -> Unit,
    alCancelar: () -> Unit,
    textoBoton: String = "Cobrar con el PIN",
) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Hace falta el encargado") },
        text = { CampoPinEncargado(pin, errorPin) { pin = it } },
        confirmButton = {
            TextButton(onClick = { alCobrar(pin) }, enabled = !ocupado && pin.length >= ReglasPin.MINIMO) { Text(textoBoton) }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Cada cuánto se pregunta solo al datáfono mientras se enseña un cobro desconocido (spec §5). */
private const val CADA_COMPROBACION_MS = 10_000L

/**
 * El cobro con tarjeta integrado de la cuenta (spec §4 y §5): la espera mientras el datáfono cobra y, si no se sabe
 * qué pasó, el desconocido, que pregunta solo cada [CADA_COMPROBACION_MS] mientras está a la vista, con «Resolver a
 * mano». El aprobado va al ticket como los demás cobros.
 */
@Composable
private fun DialogosDatafono(vm: CobroViewModel, v: VistaCobro, alCobrado: (String) -> Unit) {
    val cobrada by vm.cobradaConTarjeta.collectAsStateWithLifecycle()
    LaunchedEffect(cobrada) {
        cobrada?.let {
            vm.descartarCobradaConTarjeta()
            alCobrado(it)
        }
    }
    val intento by vm.intento.collectAsStateWithLifecycle()
    val comprobando by vm.comprobando.collectAsStateWithLifecycle()
    val esperando by vm.esperandoDatafono.collectAsStateWithLifecycle()
    // «Resolver a mano» abierto; se olvida con otro intento.
    var resolviendo by remember(intento?.id) { mutableStateOf(false) }
    val i = intento ?: return
    when {
        // Esperando al datáfono: solo «Cancelar». Se vuelve a mirar por si el cobro se quedó colgado sin resultado.
        i.estado == EstadoIntento.IN_PROGRESS && esperando -> {
            LaunchedEffect(i.id) {
                while (true) {
                    delay(CADA_COMPROBACION_MS)
                    vm.revisarEspera()
                }
            }
            DialogoEsperaTarjeta(i.importe, alCancelar = vm::cancelarDatafono)
        }
        resolviendo -> DialogoResolverTarjeta(
            importe = i.importe,
            ocupado = v.cobrando,
            alResolver = { cobrado, numero, _ ->
                resolviendo = false
                vm.resolverDatafono(cobrado, numero, alCobrado)
            },
            alCancelar = { resolviendo = false },
        )
        // Desconocido, o IN_PROGRESS que ya no espera al datáfono (colgado): igual, con «Resolver a mano».
        else -> {
            // Se cancela al salir de la pantalla o al dejar de estar desconocido.
            LaunchedEffect(i.id) {
                while (true) {
                    delay(CADA_COMPROBACION_MS)
                    vm.comprobarDatafono()
                }
            }
            DialogoTarjetaDesconocida(
                i.importe, comprobando,
                alComprobar = vm::comprobarDatafono,
                alResolverAMano = { resolviendo = true },
            )
        }
    }
}

/** Lo que pasó con la tarjeta, en grande y hasta que se cierre: quien cobra puede no estar mirando. */
@Composable
private fun AvisoFijo(titulo: String, textos: List<String>, cerrar: String, alCerrar: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null)
                Text(titulo, style = MaterialTheme.typography.headlineMedium)
            }
            textos.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
            OutlinedButton(onClick = alCerrar) { Text(cerrar, color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

/** Hay dinero del cliente cobrado de más: dice cuánto y de qué cuenta, porque puede verse ya en otra. */
@Composable
private fun AvisoSinVenta(c: CobroSinVenta, alCerrar: (String) -> Unit) {
    val operacion = c.codigo?.let { " (Op. $it)" }.orEmpty()
    val cuenta = c.cuenta?.let { " en la cuenta $it" }.orEmpty()
    AvisoFijo(
        "Cobro con tarjeta sin venta",
        listOf("El datáfono ha cobrado ${c.importe.format()}$operacion$cuenta, pero no hay ninguna venta.", "Revisa y devuelve el dinero en el datáfono."),
        "Ya lo he revisado",
    ) { alCerrar(c.intentoId) }
}

/** Izquierda: el total en grande, el IVA desglosado y el aviso de los 3.000 €. */
@Composable
private fun Total(v: VistaCobro) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Total", style = MaterialTheme.typography.titleLarge)
        Text(v.total.format(), style = MaterialTheme.typography.displayLarge)
        v.desglose.forEach { d ->
            Text(
                "IVA ${d.iva.percent} %: base ${d.base.format()}, cuota ${d.cuota.format()}",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (v.superaLimite) {
            Text(
                "$AVISO_LIMITE_PANTALLA Se puede cobrar igualmente.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/** Derecha: lo entregado, los billetes rápidos, el cambio y el botón de cobrar. */
@Composable
private fun Entregado(
    v: VistaCobro,
    vm: CobroViewModel,
    alCobrado: (String) -> Unit,
    modifier: Modifier,
    alTarjeta: () -> Unit,
    alDatafono: (() -> Unit)?,
    alACuenta: () -> Unit,
) {
    // Desplazable, con espacio al final: un teclado flotante no cambia los insets y puede tapar los botones.
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = v.texto,
            onValueChange = vm::teclear,
            label = { Text("Entregado (€)") },
            singleLine = true,
            isError = v.texto.isNotEmpty() && v.entregado == null,
            // Cobrar emite el ticket: Enter solo cierra el teclado, el cobro es con el botón.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            textStyle = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BILLETES.forEach { b ->
                OutlinedButton(onClick = { vm.billete(b) }, modifier = Modifier.weight(1f).height(56.dp)) { Text("$b €") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::exacto, modifier = Modifier.weight(1f).height(56.dp)) { Text("Exacto") }
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
        }
        val entregado = v.entregado
        val cambio = v.cambio
        Text(
            when {
                entregado == null -> "Cambio: —"
                cambio == null -> "Faltan ${(v.total - entregado).format()}"
                else -> "Cambio: ${cambio.format()}"
            },
            style = MaterialTheme.typography.headlineLarge,
            color = if (entregado != null && cambio == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Button(
            onClick = { vm.cobrar(alCobrar = alCobrado) },
            enabled = v.puedeCobrar,
            modifier = Modifier.fillMaxWidth().height(72.dp),
        ) { Text("Cobrar", style = MaterialTheme.typography.titleLarge) }
        // Solo con datáfono: sin él, la pantalla es la de siempre.
        if (alDatafono != null) {
            OutlinedButton(
                // «Tarjeta» cobra el total con el datáfono: no pide entregado ni cambio.
                onClick = alDatafono,
                enabled = v.puedeCobrarSinEntregado,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Tarjeta", style = MaterialTheme.typography.titleMedium) }
        }
        OutlinedButton(
            // «Tarjeta (manual)» no pide entregado ni cambio: ya se cobró en el terminal.
            onClick = alTarjeta,
            enabled = v.puedeCobrarSinEntregado,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Tarjeta (manual)", style = MaterialTheme.typography.titleMedium) }
        OutlinedButton(
            // «A cuenta» no pide entregado ni cambio: la deuda es el total.
            onClick = alACuenta,
            enabled = v.puedeCobrarSinEntregado,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("A cuenta", style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.height(ESPACIO_TECLADO_FLOTANTE))
    }
}

/** Espacio al final de la columna desplazable para que el último botón suba por encima de un teclado flotante. */
private val ESPACIO_TECLADO_FLOTANTE = 300.dp
