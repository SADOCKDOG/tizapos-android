package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import android.os.SystemClock
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.DialogoCantidad
import es.laterraza.tpv.ui.core.cuenta.EstadoEnvio
import es.laterraza.tpv.ui.core.cuenta.toqueDeCartaValido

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
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CuentaMovil(vm: CuentaViewModel, cuentaId: String, alPedirVolver: () -> Unit) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    var familia by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var pidiendo by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    val visibleDesde = remember { SystemClock.uptimeMillis() }
    var hoja by rememberSaveable(cuentaId) { mutableStateOf(false) }
    var notaDe by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }

    val envio by vm.envio.collectAsStateWithLifecycle()
    val cuenta = v.cuenta
    if (!v.cargada || v.cuentaId != cuentaId) {
        Cargando()
        return
    }
    val sinEnviar = cuenta?.lineasSinEnviarDelMovil().orEmpty().size

    Column(Modifier.fillMaxSize()) {
        BarraSuperior(v.titulo + (cuenta?.comensales?.let { " · $it pers." }.orEmpty()), alVolver = alPedirVolver)
        if (cuenta == null) {
            Text("Esta cuenta ya no existe.", Modifier.padding(16.dp))
            return@Column
        }
        if (v.cabeceraFranja.isNotEmpty()) {
            Text(v.cabeceraFranja, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        }
        val familias = v.carta.familias.sortedBy { it.orden }
        val actual = familias.firstOrNull { it.id == familia } ?: familias.firstOrNull()
        BarraFamilias(familias.map { it.id to it.nombre }, actual?.id) { familia = it }
        LazyColumn(Modifier.weight(1f)) {
            items(actual?.let { v.carta.productosDe(it.id) }.orEmpty(), key = { it.id }) { p ->
                val agotado = p.id in v.agotados
                FilaPlato(p, agotado = agotado, pendientes = v.pendientePorProducto[p.id] ?: 0) {
                    // Nunca se añade sin la ventana; un agotado no la abre: el ViewModel avisa «Agotado hoy».
                    if (toqueDeCartaValido(visibleDesde, SystemClock.uptimeMillis())) {
                        if (agotado) vm.anadir(p.id, p.formatos.first().id) else pidiendo = p.id
                    }
                }
                HorizontalDivider()
            }
        }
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

    if (hoja && cuenta != null) {
        ModalBottomSheet(onDismissRequest = { hoja = false }) {
            LazyColumn(Modifier.padding(bottom = 24.dp)) {
                items(cuenta.lineas, key = { it.id }) { l ->
                    FilaLineaMovil(
                        l,
                        rechazo = v.rechazos[l.id],
                        alMenos = { if (l.cantidad > 1) vm.cambiarCantidad(l.id, l.cantidad - 1) },
                        alMas = { vm.cambiarCantidad(l.id, l.cantidad + 1) },
                        alNota = { notaDe = l.id },
                        alQuitar = { vm.quitar(l.id) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    notaDe?.let { id ->
        val l = cuenta?.lineas?.firstOrNull { it.id == id }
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

/**
 * Las familias en un marco tonal: la elegida bien marcada y, si hay más a un lado, un degradado
 * en ese borde. Al elegir una, la fila se desplaza para que se vea entera.
 */
@Composable
private fun BarraFamilias(familias: List<Pair<String, String>>, actualId: String?, alElegir: (String) -> Unit) {
    val lista = rememberLazyListState()
    val indice = familias.indexOfFirst { it.first == actualId }
    LaunchedEffect(actualId) { if (indice >= 0) lista.animateScrollToItem(indice) }
    val fondo = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        color = fondo,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        val izquierda = lista.canScrollBackward
        val derecha = lista.canScrollForward
        LazyRow(
            state = lista,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.drawWithContent {
                drawContent()
                val ancho = 24.dp.toPx()
                if (izquierda) {
                    drawRect(Brush.horizontalGradient(listOf(fondo, Color.Transparent), endX = ancho), size = Size(ancho, size.height))
                }
                if (derecha) {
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

@Composable
private fun FilaPlato(p: Producto, agotado: Boolean, pendientes: Int, alTocar: () -> Unit) {
    ListItem(
        headlineContent = {
            Text(p.nombre, textDecoration = if (agotado) TextDecoration.LineThrough else null)
        },
        supportingContent = {
            Text(if (agotado) "Agotado" else p.formatoUnico?.precio?.format() ?: "${p.formatos.size} formatos")
        },
        trailingContent = { if (pendientes > 0) Text("×$pendientes", style = MaterialTheme.typography.titleMedium) },
        modifier = Modifier.clickable(onClick = alTocar),
    )
}

@Composable
private fun FilaLineaMovil(l: LineaCuenta, rechazo: String?, alMenos: () -> Unit, alMas: () -> Unit, alNota: () -> Unit, alQuitar: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            "${l.cantidad} × ${l.nombre}" + (if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else ""),
            style = MaterialTheme.typography.titleMedium,
            color = if (l.estado == EstadoLinea.PENDIENTE) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        l.nota?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            when (l.estado) {
                EstadoLinea.PENDIENTE -> "Sin enviar"
                EstadoLinea.EN_ESPERA -> "En espera"
                EstadoLinea.MARCHADA -> "Marchado"
                EstadoLinea.SERVIDA -> "Servido"
                EstadoLinea.ANULADA -> "Anulado"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        rechazo?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        // Solo se toca lo del borrador de este móvil: lo pedido en la caja se cambia allí.
        if (l.esDelBorrador()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = alMenos) { Text("−") }
                OutlinedButton(onClick = alMas) { Text("+") }
                TextButton(onClick = alNota) { Text("Nota") }
                TextButton(onClick = alQuitar) { Text("Quitar") }
            }
        }
    }
}
