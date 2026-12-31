package es.laterraza.tpv.ui.core.cuenta

import es.laterraza.tpv.ui.core.textoPrecioCarta
import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.cuenta.anularPideEncargado
import es.laterraza.tpv.application.cuenta.pideEncargado
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.ChipsImpresoras
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

@Composable
fun CuentaPantalla(
    vm: CuentaViewModel,
    impresion: AvisosImpresionViewModel,
    cuentaId: String,
    alVolver: () -> Unit,
    alCobrar: (String) -> Unit,
    alAnulada: () -> Unit,
) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val errorPin by vm.errorPin.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(impresion, avisos)

    var familia by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var pidiendo by remember { mutableStateOf<Producto?>(null) }
    var cambiandoLinea by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var lineaAbierta by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoLinea by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var invitando by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var anulandoCuenta by rememberSaveable(cuentaId) { mutableStateOf(false) }

    val cuenta = v.cuenta.takeIf { v.cargada && v.cuentaId == cuentaId }
    Scaffold(
        topBar = {
            BarraSuperior(if (cuenta != null) v.titulo else "Cuenta", alVolver = alVolver) {
                ChipsImpresoras(impresion)
                if (cuenta != null && cuenta.estado.viva) {
                    TextButton(onClick = { anulandoCuenta = true }) {
                        Text("Anular cuenta", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize()) {
            when {
                !v.cargada || v.cuentaId != cuentaId -> Cargando()
                cuenta == null -> Centrado("Esta cuenta no existe.")
                !cuenta.estado.viva -> Centrado("Esta cuenta ya está cerrada.")
                else -> Row(Modifier.fillMaxSize()) {
                    Carta(
                        v = v,
                        // La elegida puede haber desaparecido (a las 6:00 caduca «Fuera de carta»): se vuelve a la primera.
                        familia = familia?.takeIf { id -> v.carta.familias.any { it.id == id } } ?: v.carta.familias.minByOrNull { it.orden }?.id,
                        alElegirFamilia = { familia = it },
                        // Un agotado no abre la ventana: el vm avisa «Agotado hoy» y no añade.
                        alTocarProducto = { if (it.id in v.agotados) vm.anadir(it.id, it.formatos.first().id) else pidiendo = it },
                        alMarcarAgotado = vm::marcarAgotado,
                        alQuitarAgotado = vm::quitarAgotado,
                        modifier = Modifier.weight(0.55f).fillMaxHeight(),
                    )
                    Lineas(
                        v = v,
                        alTocarLinea = { lineaAbierta = it.id },
                        alEnviar = vm::enviar,
                        alMarchar = vm::marchar,
                        alPrecuenta = vm::pedirPrecuenta,
                        alCobrar = { vm.irACobro(alCobrar) },
                        modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    )
                }
            }
        }
    }

    val c = cuenta ?: return
    // Lo que hace el botón principal de la ventana de cantidad.
    val confirmarCantidad = { productoId: String, formatoId: String, pendiente: LineaCuenta?, cantidad: Int ->
        when (accionCantidad(pendiente?.cantidad, cantidad)) {
            AccionCantidad.ANADIR -> vm.anadir(productoId, formatoId, cantidad)
            AccionCantidad.MODIFICAR -> vm.cambiarCantidad(pendiente!!.id, cantidad)
            AccionCantidad.QUITAR -> anulandoLinea = pendiente!!.id
            AccionCantidad.SIN_CAMBIOS -> Unit
        }
    }
    pidiendo?.let { p ->
        val formatos = p.formatos.sortedBy { it.orden }
        DialogoCantidad(
            titulo = p.nombre,
            formatos = formatos,
            // Si ya hay algo sin enviar, la ventana se abre en ese formato.
            formatoInicial = formatos.firstOrNull { v.lineaPendiente(p.id, it.id) != null } ?: formatos.first(),
            pendienteDe = { v.lineaPendiente(p.id, it) },
            alConfirmar = { f, pendiente, cantidad ->
                pidiendo = null
                confirmarCantidad(p.id, f.id, pendiente, cantidad)
            },
            alCancelar = { pidiendo = null },
        )
    }
    cambiandoLinea?.let { id -> c.lineas.firstOrNull { it.id == id && it.estado == EstadoLinea.PENDIENTE } }?.let { l ->
        val formato = v.producto(l)?.formatos?.firstOrNull { it.id == l.formatoId }
            ?: Formato(l.formatoId, l.productoId, l.nombreFormato, l.precioUnitario, coste = null, orden = 0)
        DialogoCantidad(
            titulo = if (l.nombreFormato != l.nombre) "${l.nombre} (${l.nombreFormato})" else l.nombre,
            formatos = emptyList(),
            formatoInicial = formato,
            pendienteDe = { l },
            alConfirmar = { f, pendiente, cantidad ->
                cambiandoLinea = null
                confirmarCantidad(l.productoId, f.id, pendiente, cantidad)
            },
            alCancelar = { cambiandoLinea = null },
        )
    }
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
            alCambiarCantidad = {
                lineaAbierta = null
                cambiandoLinea = l.id
            },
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
        )
    }
    // Los diálogos de anular e invitar se cierran al terminar o con un error que no sea del PIN.
    // El encargado identificado en la tablet no escribe su PIN (spec de roles y permisos, §3 y §5); si aun así el caso
    // de uso lo pide, el campo sale con el error.
    val sinPin = vm.autorizaSinPin()
    anulandoLinea?.let { id -> c.lineas.firstOrNull { it.id == id } }?.let { l ->
        DialogoAnular(
            titulo = "Anular: ${l.nombre}",
            motivos = v.motivos,
            // Se recalcula con la línea de ahora: si se envía mientras tanto, sale el campo.
            pidePin = (pideEncargado(l) && !sinPin) || errorPin != null,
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
            pidePin = !sinPin || errorPin != null,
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
            pidePin = (c.anularPideEncargado() && !sinPin) || errorPin != null,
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

@Composable
private fun Centrado(texto: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(texto) }
}

/** Izquierda: una fila de familias y la rejilla de productos de la elegida. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Carta(
    v: VistaCuenta,
    familia: String?,
    alElegirFamilia: (String) -> Unit,
    alTocarProducto: (Producto) -> Unit,
    alMarcarAgotado: (Producto) -> Unit,
    alQuitarAgotado: (Producto) -> Unit,
    modifier: Modifier,
) {
    // Se cuenta desde que la carta aparece, no desde que se tocó la mesa.
    val visibleDesde = remember { SystemClock.uptimeMillis() }
    Column(modifier) {
        Text(
            v.cabeceraFranja,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        // En varias filas y no en una que se desliza: así no queda ninguna familia escondida.
        FlowRow(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            v.carta.familias.sortedBy { it.orden }.forEach { f ->
                if (f.id == familia) {
                    Button(onClick = { alElegirFamilia(f.id) }) { Text(f.nombre) }
                } else {
                    OutlinedButton(onClick = { alElegirFamilia(f.id) }) { Text(f.nombre) }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(140.dp),
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            val pendientes = v.pendientePorProducto
            items(familia?.let { v.carta.productosDe(it) }.orEmpty(), key = { it.id }) { p ->
                val agotado = p.id in v.agotados
                var menu by remember { mutableStateOf(false) }
                Box {
                    Surface(
                        color = if (agotado) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .padding(4.dp).fillMaxWidth().heightIn(min = ALTO_TARJETA)
                            .clip(MaterialTheme.shapes.medium)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = { if (toqueDeCartaValido(visibleDesde, SystemClock.uptimeMillis())) alTocarProducto(p) },
                                onLongClick = { if (v.puedeMarcarAgotado) menu = true },
                            ),
                    ) {
                        Column(Modifier.padding(10.dp).heightIn(min = ALTO_TARJETA - 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            // El nombre tiene todo el ancho: con los avisos al lado, «PATATAS» se partía a media palabra.
                            Text(
                                p.nombre,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (agotado) TextDecoration.LineThrough else null,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (agotado) {
                                    Text(
                                        "Agotado",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Text(
                                        textoPrecioCarta(p),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (p.alergenos.isNotEmpty()) IconoAlergenos()
                                pendientes[p.id]?.let { MarcaPendiente(it) }
                            }
                        }
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.dialogoDeTablet()) {
                        if (agotado) {
                            DropdownMenuItem(text = { Text("Ya hay otra vez") }, onClick = { menu = false; alQuitarAgotado(p) })
                        } else {
                            DropdownMenuItem(text = { Text("Marcar agotado") }, onClick = { menu = false; alMarcarAgotado(p) })
                        }
                    }
                }
            }
        }
    }
}

/** Derecha: las líneas, el total y los botones de la cuenta. */
@Composable
private fun Lineas(
    v: VistaCuenta,
    alTocarLinea: (LineaCuenta) -> Unit,
    alEnviar: () -> Unit,
    alMarchar: (String) -> Unit,
    alPrecuenta: () -> Unit,
    alCobrar: () -> Unit,
    modifier: Modifier,
) {
    val cuenta = v.cuenta ?: return
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(8.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(cuenta.lineas, key = { it.id }) { l ->
                    FilaLinea(l, conAlergenos = v.alergenosDe(l).isNotEmpty()) { alTocarLinea(l) }
                    HorizontalDivider()
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Total", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(cuenta.total().format(), style = MaterialTheme.typography.headlineSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = alEnviar, enabled = v.pendientes > 0, modifier = Modifier.weight(1f).height(56.dp)) {
                    Text(if (v.pendientes > 0) "Enviar (${v.pendientes})" else "Enviar")
                }
                BotonMarchar(v, alMarchar, Modifier.weight(1f).height(56.dp))
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = alPrecuenta, enabled = v.hayQueCobrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Precuenta") }
                Button(onClick = alCobrar, enabled = v.hayQueCobrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Cobrar") }
            }
        }
    }
}

/** Con un solo pase en espera lo marcha; con varios, pregunta cuál. */
@Composable
private fun BotonMarchar(v: VistaCuenta, alMarchar: (String) -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val pases = v.pasesEnEspera
    Box(modifier) {
        OutlinedButton(
            onClick = { if (pases.size == 1) alMarchar(pases.single().id) else menu = true },
            enabled = pases.isNotEmpty(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Text(if (pases.size == 1) "Marchar ${pases.single().nombre.lowercase()}" else "Marchar pase")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.dialogoDeTablet()) {
            pases.forEach { p ->
                DropdownMenuItem(text = { Text(p.nombre) }, onClick = {
                    menu = false
                    alMarchar(p.id)
                })
            }
        }
    }
}

@Composable
private fun FilaLinea(l: LineaCuenta, conAlergenos: Boolean, alTocar: () -> Unit) {
    Surface(onClick = alTocar, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${l.cantidad} × ${l.nombre}" + if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (l.viva) null else TextDecoration.LineThrough,
                    )
                    if (conAlergenos) IconoAlergenos()
                }
                val detalle = listOfNotNull(
                    textoEstado(l.estado),
                    l.nota,
                    if (l.esInvitacion) "Invitación: ${l.motivoInvitacion}" else null,
                )
                Text(detalle.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            Text(l.importe.format(), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Unidades sin enviar del producto: lo que el camarero lleva pedido en esta comanda. */
@Composable
private fun MarcaPendiente(unidades: Int) {
    Surface(
        color = MaterialTheme.colorScheme.primary,
        shape = CircleShape,
        modifier = Modifier.padding(start = 4.dp).sizeIn(minWidth = 28.dp, minHeight = 28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                "$unidades",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
internal fun IconoAlergenos() {
    Icon(
        Icons.Filled.Warning,
        contentDescription = "Tiene alérgenos",
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(start = 4.dp).size(18.dp),
    )
}

private fun textoEstado(e: EstadoLinea): String = when (e) {
    EstadoLinea.PENDIENTE -> "Sin enviar"
    EstadoLinea.EN_ESPERA -> "En espera"
    EstadoLinea.MARCHADA -> "Marchada"
    EstadoLinea.SERVIDA -> "Servida"
    EstadoLinea.ANULADA -> "Anulada"
}

/** Cabe un nombre de 3 líneas y el precio: «Tosta de guacamole, tomate y anchoas» entero. */
private val ALTO_TARJETA = 108.dp
