package es.laterraza.tpv.ui.comandera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import es.laterraza.tpv.data.lan.cliente.CanalEventos
import es.laterraza.tpv.data.lan.cliente.ImpresorasRemotas
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.lan.ResultadoVersion
import es.laterraza.tpv.domain.lan.huellaCorta
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.EstadoEnvio
import es.laterraza.tpv.ui.core.sala.SalaViewModel

@Composable
fun ComanderaRaiz(
    vm: ComanderaViewModel,
    sala: SalaViewModel,
    cuenta: CuentaViewModel,
    canal: CanalEventos,
    impresoras: ImpresorasRemotas,
    actualizacion: ActualizacionViewModel,
) {
    val paso by vm.paso.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(sala, avisos)
    MostrarMensaje(cuenta, avisos)

    // Atrás: en la espera la cancela; con el PIN a medias lo borra; en el resto, lo normal del sistema
    // (en Inicio no cierra la sesión: un cierre sin querer es peor que salir de la app).
    val p = paso
    BackHandler(enabled = p is PasoComandera.Esperando) { vm.cancelarEspera() }
    BackHandler(enabled = p is PasoComandera.QuienEres && p.pin.isNotEmpty()) { vm.limpiarPin() }
    BackHandler(enabled = p is PasoComandera.Codigo || p is PasoComandera.ConfirmarHuella) { vm.volverDeCodigo() }

    // Versión de la caja (spec de la entrega 5, §5.1): al abrir, al entrar con el PIN y cada vez que se abre el canal.
    val versionR by actualizacion.resultado.collectAsStateWithLifecycle()
    val pasoAct by actualizacion.paso.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { actualizacion.comprobar() }
    // También al llegar al PIN o a la carga (p. ej. tras reiniciar la caja): con un protocolo incompatible el PIN
    // podría fallar y la pantalla de actualizar no saldría nunca. Solo al cambiar de clase de paso, no en cada tecla.
    var pasoAnterior by remember { mutableStateOf<PasoComandera>(p) }
    LaunchedEffect(p::class) {
        if (debeComprobarAlCambiarDePaso(pasoAnterior, p)) actualizacion.comprobar()
        pasoAnterior = p
    }
    // Al volver de Ajustes con el permiso de instalar, sigue por donde iba.
    LifecycleResumeEffect(Unit) {
        actualizacion.alVolverDeAjustes()
        onPauseOrDispose { }
    }
    val abierto by canal.abierto.collectAsStateWithLifecycle()
    LaunchedEffect(abierto) { if (abierto) actualizacion.comprobar() }
    val ocupadoCuenta by cuenta.ocupado.collectAsStateWithLifecycle()
    val envio by cuenta.envio.collectAsStateWithLifecycle()
    val enviando = envioEnCamino(ocupadoCuenta, envio)
    val emparejado = estaEmparejado(p)
    val pantallaActualizar = muestraPantallaActualizar(p, versionR)

    Scaffold(snackbarHost = { SnackbarHost(avisos) }) { relleno ->
        // La Sala y la Cuenta ponen sus propios márgenes (la barra de la Cuenta ocupa el borde de arriba).
        val caja = if (p is PasoComandera.Inicio) {
            Modifier.fillMaxSize().padding(bottom = relleno.calculateBottomPadding())
        } else {
            Modifier.padding(relleno).fillMaxSize().padding(16.dp)
        }
        Box(caja) {
            if (pantallaActualizar) {
                PantallaActualizar(
                    versionR, pasoAct,
                    ocupado = enviando,
                    alActualizar = actualizacion::actualizar,
                    alReintentar = actualizacion::actualizar,
                    alCancelar = actualizacion::cancelarInstalacion,
                )
            } else when (p) {
                PasoComandera.Cargando -> CargandoCaja(vm)
                PasoComandera.Emparejar -> Emparejar(vm)
                is PasoComandera.Codigo -> CodigoPantalla(p, vm)
                is PasoComandera.ConfirmarHuella -> ConfirmarHuellaPantalla(p, vm)
                is PasoComandera.Esperando -> Centrado(
                    if (p.reintentando) "Sin conexión con la caja. Reintentando…" else "Esperando a que el encargado acepte en la caja…",
                )
                is PasoComandera.QuienEres -> QuienEres(p, vm)
                is PasoComandera.Inicio -> Servicio(p, vm, sala, cuenta, canal, impresoras, avisos, versionR, actualizacion, enviando)
            }
        }
    }
    if (versionR == ResultadoVersion.HAY_NUEVA && emparejado) {
        DialogoActualizacion(
            pasoAct, alCerrar = actualizacion::limpiarError, alReintentar = actualizacion::actualizar,
            alCancelar = actualizacion::cancelarInstalacion, ocupado = enviando,
        )
    }
}

/** Sin emparejar no hay token para descargar y la comprobación de versión no aplica (spec de la entrega 5, §5.2). */
internal fun estaEmparejado(paso: PasoComandera): Boolean = when (paso) {
    PasoComandera.Emparejar, is PasoComandera.Codigo, is PasoComandera.ConfirmarHuella, is PasoComandera.Esperando -> false
    PasoComandera.Cargando, is PasoComandera.QuienEres, is PasoComandera.Inicio -> true
}

/** ¿Hay que comprobar la versión al pasar de [anterior] a [nuevo]? Solo al cambiar de clase de paso y llegando a uno emparejado. */
internal fun debeComprobarAlCambiarDePaso(anterior: PasoComandera, nuevo: PasoComandera): Boolean =
    anterior::class != nuevo::class &&
        (nuevo is PasoComandera.Cargando || nuevo is PasoComandera.QuienEres || nuevo is PasoComandera.Inicio)

/** La pantalla completa de actualizar solo sale con una versión incompatible y el móvil emparejado. */
internal fun muestraPantallaActualizar(paso: PasoComandera, resultado: ResultadoVersion): Boolean = when (resultado) {
    ResultadoVersion.ACTUALIZAR_MOVIL, ResultadoVersion.ACTUALIZAR_CAJA -> estaEmparejado(paso)
    ResultadoVersion.HAY_NUEVA, ResultadoVersion.SIN_CAMBIOS -> false
}

/** Un envío en camino (spec §5.3.1): Android cierra la app al instalar y lo cortaría sin respuesta. */
internal fun envioEnCamino(ocupadoCuenta: Boolean, envio: EstadoEnvio): Boolean = ocupadoCuenta || envio == EstadoEnvio.Enviando

@Composable
private fun CargandoCaja(vm: ComanderaViewModel) {
    var confirmando by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        OutlinedButton(onClick = vm::reintentar) { Text("Reintentar") }
        TextButton(onClick = { confirmando = true }) { Text("Emparejar de nuevo") }
    }
    if (confirmando) {
        AlertDialog(
            onDismissRequest = { confirmando = false },
            title = { Text("¿Emparejar este móvil de nuevo?") },
            text = { Text("Habrá que leer otra vez el QR en la caja. Los pedidos sin enviar de este móvil se borran.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmando = false
                    vm.emparejarDeNuevo()
                }) { Text("Emparejar de nuevo") }
            },
            dismissButton = { TextButton(onClick = { confirmando = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Centrado(texto: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(texto, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Emparejar(vm: ComanderaViewModel) {
    val contexto = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Este móvil todavía no está emparejado con la caja.", style = MaterialTheme.typography.titleMedium)
        Text("En la tablet: Gestión › Dispositivos › Emparejar comandera.", style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                val opciones = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(contexto, opciones).startScan()
                    .addOnSuccessListener { vm.leido(it.rawValue) }
                    .addOnFailureListener { vm.falloEscaner() }
            },
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) { Text("Escanear el QR de la caja") }
        OutlinedButton(onClick = vm::abrirCodigo, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Emparejar con código") }
    }
}

@Composable
private fun CodigoPantalla(p: PasoComandera.Codigo, vm: ComanderaViewModel) {
    var direccion by rememberSaveable { mutableStateOf("") }
    var codigo by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text("Emparejar con código", style = MaterialTheme.typography.headlineSmall)
        Text("En la tablet, bajo el QR, salen la dirección, el código y la huella.", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(direccion, { direccion = it.take(21) }, label = { Text("Dirección de la caja") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(codigo, { codigo = it.take(9) }, label = { Text("Código") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth())
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { vm.comprobarCodigo(direccion, codigo) }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Seguir") }
    }
}

@Composable
private fun ConfirmarHuellaPantalla(p: PasoComandera.ConfirmarHuella, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text("Huella de la caja: ${huellaCorta(p.huella)}. ¿Es la misma que se ve en la tablet?", style = MaterialTheme.typography.titleMedium)
        Button(onClick = vm::confirmarHuella, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Sí, es la misma") }
        OutlinedButton(onClick = vm::huellaNoCoincide, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("No coincide") }
    }
}

@Composable
private fun QuienEres(p: PasoComandera.QuienEres, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("¿Quién eres?", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(p.empleados, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.elegir(e.id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = e.id == p.elegido, onClick = { vm.elegir(e.id) })
                    Text(e.nombre, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Text(
            "PIN: " + "•".repeat(p.pin.length),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val filas = listOf("123", "456", "789")
        filas.forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { c ->
                    OutlinedButton(onClick = { vm.teclear(c) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(c.toString()) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
            OutlinedButton(onClick = { vm.teclear('0') }, modifier = Modifier.weight(1f).height(56.dp)) { Text("0") }
            Button(
                onClick = vm::entrar,
                enabled = p.elegido != null && p.pin.length >= ReglasPin.MINIMO && !p.entrando,
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("Entrar") }
        }
    }
}

/** Ya identificado: la Sala y, al tocar una mesa, su Cuenta (spec de la entrega 2, §6). */
@Composable
private fun Servicio(
    p: PasoComandera.Inicio,
    vm: ComanderaViewModel,
    sala: SalaViewModel,
    cuenta: CuentaViewModel,
    canal: CanalEventos,
    impresoras: ImpresorasRemotas,
    avisos: SnackbarHostState,
    versionR: ResultadoVersion,
    actualizacion: ActualizacionViewModel,
    enviando: Boolean,
) {
    // El canal vive lo que la app en primer plano; al volver, reconecta y relee.
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(p.sesion.token) { ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) { canal.ejecutar() } }
    var abierta by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmando by rememberSaveable { mutableStateOf(false) }
    val conexion by cuenta.conexion.collectAsStateWithLifecycle()
    val listaImpresoras by impresoras.lista.collectAsStateWithLifecycle()
    val bandas: @Composable () -> Unit = {
        BandaConexion(conexion)
        BandaImpresoras(listaImpresoras)
    }
    // La banda de versión nueva solo va en la Sala, no dentro de una cuenta.
    val bandasSala: @Composable () -> Unit = {
        if (versionR == ResultadoVersion.HAY_NUEVA) BandaActualizacion(actualizacion::actualizar, activa = !enviando)
        bandas()
    }
    val id = abierta
    if (id == null) {
        SalaMovil(sala, p.sesion.nombre, cuenta.conexion, bandasSala, alAbrirCuenta = { abierta = it }, alCerrarSesion = vm::cerrarSesion)
        return
    }
    BackHandler { confirmando = true }
    // Anulada la cuenta, a la Sala como con el atrás confirmado.
    CuentaMovil(
        cuenta, id, avisos, bandas,
        alPedirVolver = { confirmando = true },
        alAnulada = {
            cuenta.estado.value.cuenta?.let { sala.elegirZona(it.zonaId) }
            abierta = null
        },
    )
    if (confirmando) {
        val v by cuenta.estado.collectAsStateWithLifecycle()
        val sinEnviar = v.cuenta?.lineasSinEnviarDelMovil().orEmpty().size
        AlertDialog(
            onDismissRequest = { confirmando = false },
            title = { Text("¿Volver a la sala?") },
            text = { if (sinEnviar > 0) Text("Hay $sinEnviar líneas sin enviar: se quedan guardadas en el móvil.") },
            confirmButton = {
                Button(onClick = {
                    confirmando = false
                    v.cuenta?.let { sala.elegirZona(it.zonaId) }
                    abierta = null
                }) { Text("Volver") }
            },
            dismissButton = { TextButton(onClick = { confirmando = false }) { Text("Seguir aquí") } },
        )
    }
}
