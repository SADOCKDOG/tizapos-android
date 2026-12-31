package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.ui.core.textoPrecioCarta
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.cuenta.anularPideEncargado
import es.laterraza.tpv.application.cuenta.pideEncargado
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.DialogoAnular
import es.laterraza.tpv.ui.core.cuenta.DialogoCantidad
import es.laterraza.tpv.ui.core.cuenta.DialogoInvitar
import es.laterraza.tpv.ui.core.cuenta.DialogoLinea
import es.laterraza.tpv.ui.core.cuenta.EstadoEnvio
import es.laterraza.tpv.ui.core.cuenta.IconoAlergenos
import es.laterraza.tpv.ui.core.cuenta.familiaMostrada
import es.laterraza.tpv.ui.core.cuenta.toqueDeCartaValido
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Las líneas sin enviar que son de este móvil (su borrador): las que se crearon en la caja
 * no se envían desde aquí y el Core no manda nada si no llegan líneas nuevas.
 */
internal fun Cuenta.lineasSinEnviarDelMovil(): List<LineaCuenta> =
    lineas.filter { it.esDelBorrador() }

internal fun LineaCuenta.esDelBorrador(): Boolean =
    estado == EstadoLinea.PENDIENTE && creadaPor.dispositivoId != DatosDeReferencia.DISPOSITIVO_CORE

/**
 * La Cuenta del camarero (spec de la entrega 2, §6.2): la carta a pantalla completa y una
 * barra fija con lo pendiente y «Enviar»; al tocarla sube la hoja con la cuenta entera.
 * Desde la hoja se dan las mismas órdenes que en la caja, salvo cobrar (ADR 0002).
 * [alAnulada] vuelve a la Sala tras anular la cuenta.
 * [avisos] es el de la raíz, que ya consume los mensajes: la hoja, en su propia ventana, lo enseña
 * también para que el aviso no quede detrás de ella.
 */
@Composable
fun CuentaMovil(
    vm: CuentaViewModel,
    cuentaId: String,
    avisos: SnackbarHostState,
    bandas: @Composable () -> Unit,
    alPedirVolver: () -> Unit,
    alAnulada: () -> Unit,
) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val familia = rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var pidiendo by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var hoja by rememberSaveable(cuentaId) { mutableStateOf(false) }
    var notaDe by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var lineaAbierta by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoLinea by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var invitando by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoCuenta by rememberSaveable(cuentaId) { mutableStateOf(false) }
    var menuAgotado by remember(cuentaId) { mutableStateOf<String?>(null) }

    val envio by vm.envio.collectAsStateWithLifecycle()
    val ocupado by vm.ocupado.collectAsStateWithLifecycle()
    val conexion by vm.conexion.collectAsStateWithLifecycle()
    val errorPin by vm.errorPin.collectAsStateWithLifecycle()
    val cuenta = v.cuenta
    if (!v.cargada || v.cuentaId != cuentaId) {
        // Sin conexión esta espera no acaba sola: la banda dice por qué y la barra deja volver.
        Column(Modifier.fillMaxSize()) {
            BarraSuperior("", alVolver = alPedirVolver)
            bandas()
            Cargando()
        }
        return
    }
    // Se cuenta desde que se ve la carta de esta cuenta, no desde el «Cargando».
    val visibleDesde = remember(v.cargada, cuentaId) { SystemClock.uptimeMillis() }
    // Con una orden en camino o sin red no se lanza otra; añadir y enviar siguen como siempre.
    val bloqueadas = ocupado || conexion != EstadoConexion.CONECTADO
    val sinEnviar = cuenta?.lineasSinEnviarDelMovil().orEmpty().size

    Column(Modifier.fillMaxSize()) {
        BarraSuperior(v.titulo + (cuenta?.comensales?.let { " · $it pers." }.orEmpty()), alVolver = alPedirVolver)
        bandas()
        if (cuenta == null) {
            Text("Esta cuenta ya no existe.", Modifier.padding(16.dp))
            return@Column
        }
        if (v.cabeceraFranja.isNotEmpty()) {
            Text(v.cabeceraFranja, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        }
        val familias = v.carta.familias.sortedBy { it.orden }
        val actual = familiaMostrada(familia, familias)
        BarraFamilias(familias.map { it.id to it.nombre }, actual) { familia.value = it }
        LazyColumn(Modifier.weight(1f)) {
            items(actual?.let { v.carta.productosDe(it) }.orEmpty(), key = { it.id }) { p ->
                val agotado = p.id in v.agotados
                Box {
                    FilaPlato(
                        p,
                        agotado = agotado,
                        pendientes = v.pendientePorProducto[p.id] ?: 0,
                        alTocar = {
                            // Nunca se añade sin la ventana; un agotado no la abre: el ViewModel avisa «Agotado hoy».
                            if (toqueDeCartaValido(visibleDesde, SystemClock.uptimeMillis())) {
                                if (agotado) vm.anadir(p.id, p.formatos.first().id) else pidiendo = p.id
                            }
                        },
                        // Solo con sesión de encargado; la caja lo vuelve a comprobar.
                        alPulsarLargo = if (v.puedeMarcarAgotado) ({ menuAgotado = p.id }) else null,
                    )
                    DropdownMenu(expanded = menuAgotado == p.id, onDismissRequest = { menuAgotado = null }) {
                        DropdownMenuItem(
                            text = { Text(if (agotado) "Quitar agotado" else "Marcar agotado") },
                            enabled = !bloqueadas,
                            onClick = {
                                menuAgotado = null
                                if (agotado) vm.quitarAgotado(p) else vm.marcarAgotado(p)
                            },
                        )
                    }
                }
                HorizontalDivider()
            }
        }
        if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { hoja = true }.padding(vertical = 8.dp)) {
                    Text(
                        (if (sinEnviar > 0) "$sinEnviar sin enviar" else "Nada pendiente") + " · ${cuenta.total().format()}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            "Toca para ver la cuenta",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(onClick = vm::enviarConEstado, enabled = sinEnviar > 0 && envio != EstadoEnvio.Enviando, modifier = Modifier.height(56.dp)) { Text("Enviar") }
            }
        }
    }

    VentanaEnvio(envio, alCerrar = vm::cerrarEnvio)

    pidiendo?.let { id ->
        val p = v.carta.productos.firstOrNull { it.id == id }
        if (p == null || p.formatos.isEmpty()) {
            pidiendo = null
        } else {
            val formatos = p.formatos.sortedBy { it.orden }
            DialogoCantidad(
                titulo = p.nombre,
                formatos = formatos,
                formatoInicial = p.formatoUnico ?: formatos.first(),
                pendienteDe = { lineaDelBorrador(cuenta, p.id, it) },
                alConfirmar = { f, pendiente, cantidad ->
                    pidiendo = null
                    aplicarCantidad(
                        pendiente, cantidad,
                        anadir = { vm.anadir(p.id, f.id, it) },
                        cambiar = vm::cambiarCantidad,
                        quitar = vm::quitar,
                    )
                },
                alCancelar = { pidiendo = null },
                formatosEnColumna = true,
            )
        }
    }

    val c = cuenta ?: return

    if (hoja) {
        HojaCuentaMovil(
            v = v,
            cuenta = c,
            avisos = avisos,
            bloqueadas = bloqueadas,
            ocupado = ocupado,
            alMarchar = vm::marchar,
            alTocarEnviada = { lineaAbierta = it.id },
            alCambiarCantidad = vm::cambiarCantidad,
            alNota = { notaDe = it },
            alQuitar = vm::quitar,
            alPrecuenta = vm::pedirPrecuenta,
            alAnularCuenta = { anulandoCuenta = true },
            alCerrar = { hoja = false },
        )
    }

    notaDe?.let { id ->
        val l = c.lineas.firstOrNull { it.id == id }
        var texto by rememberSaveable(id) { mutableStateOf(l?.nota.orEmpty()) }
        AlertDialog(
            onDismissRequest = { notaDe = null },
            title = { Text("Nota") },
            text = { OutlinedTextField(texto, { texto = it.take(80) }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    notaDe = null
                    vm.anotar(id, texto)
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { notaDe = null }) { Text("Cancelar") } },
        )
    }

    // Como en la Cuenta de la caja (CuentaPantalla), sin cobrar y sin cambiar la cantidad de lo enviado.
    lineaAbierta?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        val familiaDeLinea = v.producto(l)?.familiaId
        DialogoLinea(
            linea = l,
            alergenos = v.alergenosDe(l),
            notasRapidas = familiaDeLinea?.let { v.cartaCompleta.notasPara(it) }.orEmpty(),
            alGuardarNota = { nota ->
                lineaAbierta = null
                vm.anotar(l.id, nota)
            },
            alCambiarCantidad = {},
            alServir = {
                lineaAbierta = null
                vm.servir(l.id)
            },
            alInvitar = {
                lineaAbierta = null
                invitando = l.id
            },
            alAnular = {
                lineaAbierta = null
                anulandoLinea = l.id
            },
            alCerrar = { lineaAbierta = null },
            ordenesActivas = !bloqueadas,
        )
    }
    // El PIN solo se pide (y se manda) si hace falta: la caja cuenta cada PIN fallido.
    // Los diálogos se cierran al terminar o con un error que no sea del PIN.
    anulandoLinea?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        DialogoAnular(
            titulo = "Anular: ${l.nombre}",
            motivos = v.motivos,
            // Se recalcula con la línea de ahora: si se envía mientras tanto, sale el campo.
            pidePin = (pideEncargado(l) && !vm.autorizaSinPin()) || errorPin != null,
            errorPin = errorPin,
            alAnular = { motivoId, nota, pin -> vm.anularLinea(l.id, motivoId, nota, pin) { anulandoLinea = null } },
            alCancelar = {
                anulandoLinea = null
                vm.descartarErrorPin()
            },
        )
    }
    invitando?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        DialogoInvitar(
            linea = l,
            // Tras un «pin_necesario» el campo sale ya, diga lo que diga el rol de la sesión.
            pidePin = !vm.autorizaSinPin() || errorPin != null,
            errorPin = errorPin,
            alInvitar = { motivo, pin -> vm.invitar(l.id, motivo, pin) { invitando = null } },
            alCancelar = {
                invitando = null
                vm.descartarErrorPin()
            },
        )
    }
    if (anulandoCuenta) {
        DialogoAnular(
            titulo = "Anular toda la cuenta",
            motivos = v.motivos,
            pidePin = (c.anularPideEncargado() && !vm.autorizaSinPin()) || errorPin != null,
            errorPin = errorPin,
            alAnular = { motivoId, nota, pin ->
                vm.anularCuenta(motivoId, nota, pin, alCerrar = { anulandoCuenta = false }, alAnular = alAnulada)
            },
            alCancelar = {
                anulandoCuenta = false
                vm.descartarErrorPin()
            },
        )
    }
}

/** La ventana de progreso del envío: no se cancela; «Enviada ✓» se cierra sola y el fallo pide «Aceptar». */
@Composable
private fun VentanaEnvio(envio: EstadoEnvio, alCerrar: () -> Unit) {
    when (envio) {
        EstadoEnvio.Nada -> Unit
        EstadoEnvio.Enviando -> AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text("Enviando…", style = MaterialTheme.typography.titleMedium)
                }
            },
        )
        EstadoEnvio.Enviada -> {
            LaunchedEffect(Unit) {
                delay(800)
                alCerrar()
            }
            AlertDialog(
                onDismissRequest = alCerrar,
                confirmButton = {},
                text = { Text("Enviada ✓", style = MaterialTheme.typography.titleMedium) },
            )
        }
        is EstadoEnvio.Fallo -> AlertDialog(
            onDismissRequest = alCerrar,
            title = { Text("No se ha podido enviar") },
            text = { Text(envio.mensaje) },
            confirmButton = { TextButton(onClick = alCerrar) { Text("Aceptar") } },
        )
    }
}

/** Ancho del degradado que avisa de que hay más familias a ese lado. */
private val ANCHO_DEGRADADO = 24.dp

/**
 * Las familias en un marco tonal: la elegida bien marcada y, si hay más a un lado, un degradado
 * en ese borde. Al elegir una que no se ve entera, la fila se desplaza para que se vea.
 */
@Composable
private fun BarraFamilias(familias: List<Pair<String, String>>, actualId: String?, alElegir: (String) -> Unit) {
    val lista = rememberLazyListState()
    val indice = familias.indexOfFirst { it.first == actualId }
    val anchoDegradadoPx = with(LocalDensity.current) { ANCHO_DEGRADADO.toPx() }
    LaunchedEffect(actualId) {
        if (indice < 0) return@LaunchedEffect
        val info = lista.layoutInfo
        val chip = info.visibleItemsInfo.firstOrNull { it.index == indice }
        // Lo que tapa el degradado de cada lado no cuenta como visto.
        val desde = info.viewportStartOffset + if (lista.canScrollBackward) anchoDegradadoPx else 0f
        val hasta = info.viewportEndOffset - if (lista.canScrollForward) anchoDegradadoPx else 0f
        val entero = chip != null && chip.offset >= desde && chip.offset + chip.size <= hasta
        if (!entero) lista.animateScrollToItem(indice, -anchoDegradadoPx.roundToInt())
    }
    val fondo = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        color = fondo,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        LazyRow(
            state = lista,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.drawWithContent {
                drawContent()
                // Se leen al dibujar: el degradado sigue al desplazamiento sin recomponer la fila.
                val ancho = ANCHO_DEGRADADO.toPx()
                if (lista.canScrollBackward) {
                    drawRect(Brush.horizontalGradient(listOf(fondo, Color.Transparent), endX = ancho), size = Size(ancho, size.height))
                }
                if (lista.canScrollForward) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, fondo), startX = size.width - ancho, endX = size.width),
                        topLeft = Offset(size.width - ancho, 0f),
                        size = Size(ancho, size.height),
                    )
                }
            },
        ) {
            items(familias, key = { it.first }) { (id, nombre) ->
                FilterChip(
                    selected = id == actualId,
                    onClick = { alElegir(id) },
                    label = { Text(nombre) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilaPlato(p: Producto, agotado: Boolean, pendientes: Int, alTocar: () -> Unit, alPulsarLargo: (() -> Unit)?) {
    ListItem(
        headlineContent = {
            Text(p.nombre, textDecoration = if (agotado) TextDecoration.LineThrough else null)
        },
        supportingContent = {
            Text(if (agotado) "Agotado" else textoPrecioCarta(p))
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.alergenos.isNotEmpty()) IconoAlergenos()
                if (pendientes > 0) {
                    Text("×$pendientes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        modifier = Modifier.combinedClickable(onClick = alTocar, onLongClick = alPulsarLargo),
    )
}
