package es.laterraza.tpv.ui.core.avisos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.inventario.AvisoStock
import es.laterraza.tpv.application.inventario.TipoAvisoStock
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.bajoMinimos
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.ui.core.AccionBarra
import es.laterraza.tpv.ui.core.ColoresSala
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.gestion.ETIQUETA_NEGATIVAS

/** Etiqueta de prueba del fondo rojo de la insignia cuando hay algún «Sin existencias». */
internal const val ETIQUETA_AVISOS_DESTACADA = "avisos-stock-destacada"

private fun cabecera(t: TipoAvisoStock): String = when (t) {
    TipoAvisoStock.SIN_EXISTENCIAS -> "Sin existencias"
    TipoAvisoStock.BAJO_MINIMO -> "Bajo mínimo"
    TipoAvisoStock.HAY_OTRA_VEZ -> "Hay otra vez"
}

/**
 * «Avisos (N)» para la barra de la Sala (spec fase 5 entrega 4, §3.3). Con N = 0 no sale; con algún «Sin
 * existencias», sobre fondo rojo y en blanco. Al tocarla abre la lista, que se sigue recalculando mientras está abierta.
 */
@Composable
fun InsigniaAvisosStock(vm: AvisosStockViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var abierta by rememberSaveable { mutableStateOf(false) }
    // Si los avisos se resuelven con el diálogo abierto, se cierra: no vuelve a abrirse solo con el siguiente.
    LaunchedEffect(v.numero) { if (v.numero == 0) abierta = false }
    if (v.numero == 0) return

    val titulo = "Avisos (${v.numero})"
    if (v.destacada) {
        // Como los chips de impresora: fondo rojo y texto blanco. Teñir solo el texto de rojo sobre la barra azul
        // apenas se lee (≈1,3:1); blanco sobre el rojo de la Sala da ≈5,6:1.
        Surface(
            color = ColoresSala.espera,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.padding(horizontal = 4.dp).testTag(ETIQUETA_AVISOS_DESTACADA),
        ) {
            AccionBarra(titulo) { abierta = true }
        }
    } else {
        AccionBarra(titulo) { abierta = true }
    }
    if (abierta) {
        DialogoAvisosStock(titulo, v, alMarcar = vm::marcar, alQuitar = vm::quitar, alCerrar = { abierta = false })
    }
}

@Composable
private fun DialogoAvisosStock(
    titulo: String,
    v: VistaAvisosStock,
    alMarcar: (Producto) -> Unit,
    alQuitar: (Producto) -> Unit,
    alCerrar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Los avisos ya vienen ordenados por tipo: una cabecera por cada tipo que tenga alguno.
                for ((tipo, avisos) in v.avisos.groupBy { it.tipo }) {
                    Text(cabecera(tipo), style = MaterialTheme.typography.titleMedium)
                    for (a in avisos) {
                        LineaAviso(a)
                        if (tipo != TipoAvisoStock.HAY_OTRA_VEZ && a.producto.tipo == TipoArticulo.ELABORACION_PROPIA) {
                            Text("Hay que elaborarlo", style = MaterialTheme.typography.bodySmall)
                        }
                        if (v.puedeMarcar) {
                            for (plato in a.platos) {
                                when (tipo) {
                                    TipoAvisoStock.SIN_EXISTENCIAS ->
                                        OutlinedButton(onClick = { alMarcar(plato) }) { Text("Marcar agotado: ${plato.nombre}") }
                                    TipoAvisoStock.HAY_OTRA_VEZ ->
                                        OutlinedButton(onClick = { alQuitar(plato) }) { Text("Quitar el agotado: ${plato.nombre}") }
                                    TipoAvisoStock.BAJO_MINIMO -> Unit
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** «Cerveza barril · 0 L», con « (mínimo 1 L)» si está bajo mínimos; las existencias negativas, en rojo. */
@Composable
private fun LineaAviso(a: AvisoStock) {
    val p = a.producto
    val negativas = a.existencias.value < 0
    val rojo = MaterialTheme.colorScheme.error
    val texto = buildAnnotatedString {
        append("${p.nombre} · ")
        if (negativas) {
            withStyle(SpanStyle(color = rojo)) { append(textoCantidad(a.existencias, p.unidad)) }
        } else {
            append(textoCantidad(a.existencias, p.unidad))
        }
        val minimo = p.minimo
        if (minimo != null && bajoMinimos(a.existencias, minimo)) append(" (mínimo ${textoCantidad(minimo, p.unidad)})")
    }
    Text(texto, modifier = if (negativas) Modifier.testTag(ETIQUETA_NEGATIVAS) else Modifier)
}
