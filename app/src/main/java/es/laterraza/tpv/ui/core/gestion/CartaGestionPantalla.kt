package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.background
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.gestion.FALTA_REFERENCIA
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.CargaCarta
import es.laterraza.tpv.domain.carta.nombre
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** Solo en los de fuera de carta: a los demás se les exige al guardar. */
internal const val REFERENCIA_MAS_TARDE = "Puedes ponerla más tarde. Sin ella no descuenta inventario ni calcula el coste."

internal const val REVISA_LOS_ALERGENOS = "Has cambiado el plato: vuelve a revisar los alérgenos"
internal const val SIN_NINGUN_ALERGENO = "La web dirá que no lleva ninguno de los 14"

@Composable
fun CartaGestionPantalla(vm: CartaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val carta = v.carta ?: return
    val pendientes = remember(carta, v.escandallos) { v.sinReferencia.map { it.producto.id }.toSet() }

    Row(Modifier.fillMaxSize()) {
        // Izquierda, solo para elegir familia; lo que se hace con ella va a la derecha, junto a sus platos.
        Column(Modifier.width(260.dp).fillMaxHeight().padding(8.dp)) {
            Text("Familias", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(carta.familias.sortedBy { it.familia.orden }, key = { it.familia.id }) { f ->
                    val elegida = f.familia.id == v.familiaId
                    Text(
                        if (f.activa) f.familia.nombre else "${f.familia.nombre} (de baja)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (elegida) FontWeight.Bold else null,
                        color = when {
                            elegida -> MaterialTheme.colorScheme.onSecondaryContainer
                            !f.activa -> MaterialTheme.colorScheme.outline
                            else -> Color.Unspecified
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (elegida) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .clickable { vm.elegirFamilia(f.familia.id) }
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
            if (pendientes.isNotEmpty()) {
                OutlinedButton(
                    onClick = vm::abrirSinReferencia,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text("Sin referencia (${pendientes.size})") }
            }
            OutlinedButton(
                onClick = { vm.editarNombre(TipoBaja.FAMILIA, null) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("+ Nueva familia") }
            // Lo del día a día a la vista y lo demás en «Más»: con cinco botones cabían cinco familias.
            MenuMas(
                listOf(
                    OpcionMas("Formatos", accion = vm::abrirFormatos),
                    OpcionMas("Pases", accion = vm::abrirPases),
                    OpcionMas("Márgenes", accion = vm::abrirMargenes),
                    OpcionMas("Exportar carta", habilitada = !v.exportando, accion = vm::exportarCarta),
                ),
                Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        VerticalDivider()
        Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            val familia = carta.familias.firstOrNull { it.familia.id == v.familiaId }
            if (familia == null) {
                Text("Elige una familia a la izquierda.", modifier = Modifier.padding(16.dp))
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (familia.activa) familia.familia.nombre else "${familia.familia.nombre} (de baja)",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (familia.activa) Color.Unspecified else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { vm.editarNombre(TipoBaja.FAMILIA, familia.familia.id) }) { Text("Editar familia") }
                if (familia.activa) {
                    OutlinedButton(onClick = { vm.pedirBaja(TipoBaja.FAMILIA, familia.familia.id) }) { Text("Dar de baja la familia") }
                } else {
                    OutlinedButton(onClick = { vm.recuperarFamilia(familia.familia.id) }) { Text("Recuperar la familia") }
                }
            }
            HorizontalDivider()
            if (familia.activa) {
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.editar(null) }) { Text("+ Nuevo producto") }
                    DesdeInventario(v, vm)
                }
            }
            val puestos = carta.puestos.associate { it.id to it.nombre }
            val pases = carta.pases.associate { it.id to it.nombre }
            // Puesto y pase a la vista: el puesto decide si el plato sale en una franja sin cocina.
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val titulo = MaterialTheme.typography.labelLarge
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Text("Producto", style = titulo, color = color, modifier = Modifier.weight(1f))
                Text("Puesto", style = titulo, color = color, modifier = Modifier.width(ANCHO_COLUMNA))
                Text("Pase", style = titulo, color = color, modifier = Modifier.width(ANCHO_COLUMNA))
                Spacer(Modifier.width(ANCHO_ACCIONES))
            }
            LazyColumn {
                items(
                    carta.platos.filter { it.producto.familiaId == v.familiaId }.sortedBy { it.producto.orden },
                    key = { it.producto.id },
                ) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.editar(p.producto.id) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val color = if (p.activo) Color.Unspecified else MaterialTheme.colorScheme.outline
                        Column(Modifier.weight(1f)) {
                            Text(p.producto.nombre, color = color)
                            if (p.producto.id in pendientes) {
                                Text("Sin referencia", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                            }
                            if (p.producto.fueraDeCarta) FueraDeCartaEnLista(p, v, vm)
                        }
                        Text(
                            puestos[p.producto.puestoId] ?: "—", color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(ANCHO_COLUMNA),
                        )
                        Text(
                            pases[p.producto.paseId] ?: "—", color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(ANCHO_COLUMNA),
                        )
                        // Ancho fijo: con «Agotado» y «Ya hay otra vez» las columnas se movían de una fila a otra.
                        Row(Modifier.width(ANCHO_ACCIONES), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (p.activo) {
                            if (p.producto.id in v.agotados) {
                                Text("Agotado", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                TextButton(onClick = { vm.quitarAgotado(p.producto.id, p.producto.nombre) }) { Text("Ya hay otra vez") }
                            } else {
                                TextButton(onClick = { vm.marcarAgotado(p.producto.id, p.producto.nombre) }) { Text("Marcar agotado") }
                            }
                        }
                        if (p.activo) TextButton(onClick = { vm.pedirBaja(TipoBaja.PLATO, p.producto.id) }) { Text("Dar de baja") }
                        else TextButton(onClick = { vm.recuperar(p.producto.id) }) { Text("Recuperar") }
                        }
                    }
                }
            }
        }
    }

    // Antes que la ficha: la que se abre desde la lista queda encima, y al cerrarla se vuelve a ella.
    if (v.verSinReferencia) SinReferenciaDialogo(v, vm)
    if (v.verMargenes) MargenesDialogo(v, vm)
    v.borrador?.let { b -> FichaPlato(b, v, carta, vm) }
    v.edicionEscandallo?.let { EscandalloDialogo(it, v, vm) }
    v.altaInventario?.let { AltaInventarioDialogo(it, v.familiasStock, vm) }
    v.edicionNombre?.let { NombreDialogo(it, v.errores.firstOrNull { e -> e.campo == "nombre" }?.texto, v.webActiva, vm) }
    if (v.verFormatos) FormatosDialogo(carta, vm)
    if (v.verPases) PasesDialogo(carta, vm)
    v.edicionAviso?.let { AvisoDialogo(it, v.errores.firstOrNull { e -> e.campo == "aviso" }?.texto, vm) }
    v.dialogo?.let { DialogoCartaVista(it, vm) }
}

/** El nombre de una familia sobre sus filas, en las ventanas que agrupan por familia. */
@Composable
private fun CabeceraFamilia(texto: String) = CabeceraGrupo(texto, Modifier.testTag(ETIQUETA_CABECERA_FAMILIA))

/** El título de un grupo de filas dentro de una lista. */
@Composable
internal fun CabeceraGrupo(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 12.dp, bottom = 4.dp),
    )
    HorizontalDivider()
}

/** Los productos a los que les falta la referencia de algún formato, por familia; tocar uno abre su ficha. */
@Composable
private fun SinReferenciaDialogo(v: VistaCartaGestion, vm: CartaGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarSinReferencia,
        properties = SIN_TOQUE_FUERA,
        title = { Text("Productos sin referencia a inventario") },
        text = {
            LazyColumn(Modifier.fillMaxWidth()) {
                v.sinReferenciaPorFamilia.forEach { (f, productos) ->
                    item(key = "familia-${f.familia.id}") {
                        CabeceraFamilia(if (f.activa) f.familia.nombre else "${f.familia.nombre} (de baja)")
                    }
                    items(productos, key = { it.producto.id }) { p ->
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable { vm.editar(p.producto.id) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(p.producto.nombre)
                            Text("Falta en: ${p.formatos.joinToString(", ") { it.nombre }}", style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::cerrarSinReferencia) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Lo que espera la ficha a recuperar la ventana al cerrar el escandallo antes de dejar entrar el foco otra vez. */
private const val ESPERA_VENTANA_MS = 1_000L

/** Los pases activos, en orden; más el que el plato tiene guardado si está de baja. */
private fun pasesDe(carta: CartaGestion, b: BorradorPlato): List<Pair<String, String>> {
    val suyo = carta.platos.firstOrNull { it.producto.id == b.id }?.producto?.paseId
    return carta.pases.filter { it.activo || it.id == suyo }.sortedBy { it.orden }
        .map { it.id to if (it.activo) it.nombre else "${it.nombre} (de baja)" }
}

@Composable
private fun FichaPlato(
    b: BorradorPlato,
    v: VistaCartaGestion,
    carta: CartaGestion,
    vm: CartaGestionViewModel,
) {
    val errores = v.errores
    val avisos = v.avisos
    val reactivaFormatos = v.reactivaFormatos
    fun error(campo: String) = errores.firstOrNull { it.campo == campo }?.texto
    val escandalloAbierto = v.edicionEscandallo != null
    var volviendoDelEscandallo by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        title = { Text(if (b.id == null) "Nuevo producto" else b.nombre) },
        text = {
            // El foco y la ventana son los del diálogo de la ficha, no los de la pantalla de debajo: se leen aquí dentro.
            val foco = LocalFocusManager.current
            val ventana = LocalWindowInfo.current
            // Al volver del escandallo, el campo que tenía el foco lo conservaría y, al soltarlo, Android se lo da al
            // primero («Nombre»): en los dos casos, con el teclado. Desde que se abre el escandallo hasta que la ficha
            // recupera la ventana, el foco no entra en la ficha; al cerrarlo se suelta el que hubiera. Tocar un campo
            // después funciona como siempre.
            LaunchedEffect(escandalloAbierto) { if (escandalloAbierto) volviendoDelEscandallo = true }
            LaunchedEffect(escandalloAbierto, volviendoDelEscandallo) {
                if (volviendoDelEscandallo && !escandalloAbierto) {
                    withFrameNanos { }
                    foco.clearFocus()
                    // La ventana de la ficha vuelve a tener el foco poco después; si no llega, no se bloquea la ficha.
                    withTimeoutOrNull(ESPERA_VENTANA_MS) { snapshotFlow { ventana.isWindowFocused }.first { it } }
                    withFrameNanos { }
                    volviendoDelEscandallo = false
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    Modifier
                        // Se lee al entrar el foco, no al componer: así vale el valor de ese momento.
                        .focusProperties { onEnter = { if (volviendoDelEscandallo) cancelFocusChange() } }
                        .focusGroup()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (reactivaFormatos) {
                        Text(
                            "Este producto tenía todos los formatos dados de baja; al guardar se activarán.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Campo("Nombre", b.nombre, error("nombre")) { vm.cambiarBorrador(b.copy(nombre = it)) }
                    Elegir("Familia", carta.familias.map { it.familia.id to it.familia.nombre }, b.familiaId, error("familia")) { vm.cambiarBorrador(b.copy(familiaId = it)) }
                    Elegir("Puesto", carta.puestos.map { it.id to it.nombre }, b.puestoId, error("puesto")) { vm.cambiarBorrador(b.copy(puestoId = it)) }
                    Elegir("Pase", pasesDe(carta, b), b.paseId, error("pase")) { vm.cambiarBorrador(b.copy(paseId = it)) }
                    Elegir("IVA", CargaCarta.IVA_ADMITIDOS.map { it.toString() to "$it %" }, b.iva.toString(), error("iva")) { vm.cambiarBorrador(b.copy(iva = it.toInt())) }
                    Text("Formatos", style = MaterialTheme.typography.titleSmall)
                    error("formatos")?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    b.formatos.forEachIndexed { i, f ->
                        fun cambiar(nuevo: BorradorFormato) =
                            vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { it[i] = nuevo }))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Elegir(
                                "Formato",
                                carta.nombresFormato.filter { it.activo || it.id == f.nombreId }
                                    .sortedBy { it.orden }
                                    .map { it.id to if (it.activo) it.nombre else "${it.nombre} (de baja)" },
                                f.nombreId,
                                error("formato.$i.nombre"),
                                Modifier.weight(1f),
                            ) { id -> cambiar(f.copy(nombreId = id)) }
                            Campo("Precio", f.precio, error("formato.$i.precio"), Modifier.weight(1f), KeyboardType.Decimal) { cambiar(f.copy(precio = it)) }
                            // Con referencia el coste es el calculado, debajo: el manual se oculta, pero no se toca.
                            if (f.conCosteManual) {
                                Campo("Coste", f.coste, error("formato.$i.coste"), Modifier.weight(1f), KeyboardType.Decimal, vm::guardar) { cambiar(f.copy(coste = it)) }
                            }
                            TextButton(onClick = {
                                if (i > 0) vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }))
                            }) { Text("↑") }
                            TextButton(onClick = { vm.cambiarBorrador(b.copy(formatos = b.formatos.filterIndexed { j, _ -> j != i })) }) { Text("Quitar") }
                        }
                        // En su propia línea: dentro de la fila dejaba sin sitio al formato, el precio y el coste.
                        OutlinedButton(onClick = { vm.abrirEscandallo(i) }) { Text("Referencia a inventario") }
                        val errorReferencia = error("formato.$i.referencia")
                        // Si falta, ya lo dice el error.
                        if (errorReferencia != FALTA_REFERENCIA) Text(v.resumenReferencia(f), style = MaterialTheme.typography.bodySmall)
                        if (b.fueraDeCarta == true && f.referencia.isNullOrEmpty()) {
                            Text(REFERENCIA_MAS_TARDE, style = MaterialTheme.typography.bodySmall)
                        }
                        errorReferencia?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        v.sinCosteDe(f).takeIf { it.isNotEmpty() }?.let {
                            Text(textoCosteSinCompletar(it), style = MaterialTheme.typography.bodySmall)
                        }
                        val importes = listOfNotNull(v.costeCalculado(f)?.let(::textoCosteCalculado), v.margenDe(f)?.let(::textoMargen))
                        if (importes.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                importes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        if (f.conCosteManual) {
                            avisos.firstOrNull { it.campo == "formato.$i.coste" }?.takeIf { error("formato.$i.coste") == null }?.let {
                                Text(it.texto, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            // El campo del coste manual está oculto, pero su error impide guardar el producto: se ve aquí.
                            error("formato.$i.coste")?.let {
                                Text("Coste manual: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        error("formato.$i")?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                    TextButton(onClick = {
                        val usados = b.formatos.map { it.nombreId }.toSet()
                        val libre = carta.nombresFormato.filter { it.activo && it.id !in usados }.minByOrNull { it.orden }
                        vm.cambiarBorrador(b.copy(formatos = b.formatos + BorradorFormato(null, libre?.id.orEmpty(), "")))
                    }) { Text("Añadir formato") }
                    // Debajo de los formatos: el precio y la referencia, que se tocan más, siguen a la vista al abrir.
                    Campo("Descripción", b.descripcion.orEmpty(), error("descripcion"), Modifier.fillMaxWidth()) { vm.cambiarBorrador(b.copy(descripcion = it)) }
                    FueraDeCarta(b, activo = b.id == null || carta.platos.any { it.producto.id == b.id && it.activo }, v, vm)
                    Text("Alérgenos", style = MaterialTheme.typography.titleSmall)
                    Alergeno.TODOS.forEach { a ->
                        Casilla(a.nombre, a in b.alergenos) { si -> vm.cambiarBorrador(b.copy(alergenos = if (si) b.alergenos + a else b.alergenos - a)) }
                    }
                    val revisados = b.alergenosRevisados == true && !v.hayQueRevisarAlergenos
                    Casilla("Alérgenos revisados", revisados) { vm.cambiarBorrador(b.copy(alergenosRevisados = it, revisadosAhora = it)) }
                    if (v.hayQueRevisarAlergenos) Text(REVISA_LOS_ALERGENOS, color = MaterialTheme.colorScheme.error)
                    if (revisados && b.alergenos.isEmpty()) Text(SIN_NINGUN_ALERGENO, style = MaterialTheme.typography.bodySmall)
                    Text("Sin esta marca, la carta de la web dice «Consúltanos».", style = MaterialTheme.typography.bodySmall)
                }
                // Fuera de lo que se desplaza: el campo con el error puede quedar bajo el borde.
                if (errores.isNotEmpty()) Text(AVISO_SIN_GUARDAR, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = vm::guardar, enabled = !v.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * La referencia a inventario de un formato: qué productos de stock, y cuánto de cada uno, lleva una unidad. Enseña el
 * coste calculado y el margen mientras se edita. «Aceptar» la deja en la ficha; se guarda con el producto.
 */
@Composable
private fun EscandalloDialogo(d: EdicionEscandallo, v: VistaCartaGestion, vm: CartaGestionViewModel) {
    val productos = v.stock.associateBy { it.id }
    fun errores(campo: String) = d.errores.filter { it.campo == campo }.joinToString(" ") { it.texto }.ifEmpty { null }
    AlertDialog(
        onDismissRequest = vm::cerrarEscandallo,
        properties = SIN_TOQUE_FUERA,
        title = { Text("Referencia a inventario · ${d.titulo}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.filas.isEmpty()) Text("Todavía no hay ningún producto de inventario.", style = MaterialTheme.typography.bodyMedium)
                d.filas.forEach { fila ->
                    val p = productos[fila.productoStockId]
                    val error = errores(fila.productoStockId)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p?.nombre ?: fila.productoStockId, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            fila.cantidad, { vm.cambiarCantidadIngrediente(fila.productoStockId, it) },
                            label = { Text("Cantidad") },
                            suffix = p?.let { { Text(it.unidad.texto) } },
                            isError = error != null,
                            supportingText = error?.let { { Text(it) } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(220.dp),
                        )
                        TextButton(onClick = { vm.quitarIngrediente(fila.productoStockId) }) { Text("Quitar") }
                    }
                    if (p?.unidad?.admiteDecimales == true) {
                        // En su propia línea: con la letra grande de la tablet, en la de la cantidad no cabe.
                        val errorRendimiento = errores(campoRendimiento(fila.productoStockId))
                        val apoyo = errorRendimiento ?: v.gastoDe(fila)
                        OutlinedTextField(
                            fila.rendimiento, { vm.cambiarRendimientoIngrediente(fila.productoStockId, it) },
                            label = { Text("Rendimiento %") },
                            isError = errorRendimiento != null,
                            supportingText = apoyo?.let { { Text(it) } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                AnadirIngrediente(v, vm)
                v.sinCosteEdicion.takeIf { it.isNotEmpty() }?.let { Text(textoCosteSinCompletar(it), fontWeight = FontWeight.SemiBold) }
                v.costeEdicion?.let { Text(textoCosteCalculado(it), fontWeight = FontWeight.SemiBold) }
                v.margenEdicion?.let { Text(textoMargen(it)) }
                errores(CAMPO_GENERAL)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = vm::aceptarEscandallo) { Text("Aceptar") } },
        dismissButton = { TextButton(onClick = vm::cerrarEscandallo) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * «Añadir producto de inventario»: abre el selector de los productos de stock activos que aún no están en la
 * referencia, o crear uno. La búsqueda empieza vacía cada vez que se abre.
 */
@Composable
private fun AnadirIngrediente(v: VistaCartaGestion, vm: CartaGestionViewModel) {
    var abierto by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { abierto = true }) { Text("Añadir producto de inventario") }
    if (abierto) {
        SelectorProductoInventario(
            opciones = v::opcionesAgrupadas,
            sinOpciones = { busqueda -> if (busqueda.isBlank()) SIN_MAS_PRODUCTOS else NADA_COINCIDE },
            alElegir = vm::anadirIngrediente,
            alCerrar = { abierto = false },
            alCrear = vm::abrirAltaInventario,
        )
    }
}

/** «+ Desde inventario»: elegir una mercancía para darla de alta en la carta. La que ya está lo dice, sin impedirlo. */
@Composable
private fun DesdeInventario(v: VistaCartaGestion, vm: CartaGestionViewModel) {
    var abierto by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { abierto = true }) { Text("+ Desde inventario") }
    if (abierto) {
        SelectorProductoInventario(
            opciones = v::mercanciaAgrupada,
            // Sin ninguna mercancía lo dice también al buscar: que nada coincida no explicaría por qué.
            sinOpciones = {
                if (v.mercancia.isEmpty()) "No hay mercancía en unidades en el inventario. Se marca en Gestión › Stock, en el tipo del producto"
                else NADA_COINCIDE
            },
            alElegir = vm::nuevoDesdeInventario,
            alCerrar = { abierto = false },
            detalle = { id -> v.enLaCarta(id).takeIf { it.isNotEmpty() }?.let { "Ya en la carta: ${it.joinToString(", ")}" } },
        )
    }
}

internal const val AVISO_SIN_GUARDAR = "No se ha guardado: revisa lo marcado en rojo"

internal const val SIN_MAS_PRODUCTOS = "No hay más productos de inventario para añadir"

internal const val NADA_COINCIDE = "Ningún producto coincide con la búsqueda"

/**
 * «Elegir producto de inventario»: un buscador y la lista de [opciones] agrupada por familia; tocar uno llama a
 * [alElegir] con su id y cierra. [sinOpciones] es lo que dice, según lo buscado, si no hay ninguna y [detalle], lo que va
 * bajo el nombre.
 * Con [alCrear] ofrece también crear uno: cierra y le pasa lo buscado, que será el nombre.
 */
@Composable
internal fun SelectorProductoInventario(
    opciones: (String) -> List<Pair<String, List<ProductoStock>>>,
    sinOpciones: (String) -> String,
    alElegir: (String) -> Unit,
    alCerrar: () -> Unit,
    detalle: (String) -> String? = { null },
    alCrear: ((String) -> Unit)? = null,
) {
    var busqueda by remember { mutableStateOf("") }
    val grupos = opciones(busqueda)
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Elegir producto de inventario") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    busqueda, { busqueda = it }, label = { Text("Buscar") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Encima de la lista: debajo, con muchos productos o con el teclado abierto, quedaría fuera de la vista.
                alCrear?.let { crear ->
                    OutlinedButton(onClick = { crear(busqueda); alCerrar() }) { Text("+ Crear producto de inventario") }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    if (grupos.isEmpty()) {
                        item { Text(sinOpciones(busqueda), style = MaterialTheme.typography.bodyMedium) }
                    }
                    // La clave es la posición: el nombre de una familia puede repetir el de «Sin familia».
                    grupos.forEachIndexed { posicion, (familia, productos) ->
                        item(key = "grupo-$posicion") {
                            CabeceraFamilia(familia)
                        }
                        items(productos, key = { it.id }) { p ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clickable { alElegir(p.id); alCerrar() }
                                    .padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.nombre)
                                    detalle(p.id)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                }
                                Text(p.unidad.texto, style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Campo de una línea. Sin [alAceptar], Enter pasa al campo siguiente; con él, Enter
 * hace lo mismo que el botón de guardar: se pone en el último campo de cada ficha.
 */
@Composable
internal fun Campo(
    etiqueta: String,
    valor: String,
    error: String?,
    modifier: Modifier = Modifier,
    teclado: KeyboardType = KeyboardType.Text,
    alAceptar: (() -> Unit)? = null,
    alCambiar: (String) -> Unit,
) {
    OutlinedTextField(
        valor, alCambiar, singleLine = true,
        // Una sola línea: en la fila de formatos el campo es estrecho y la etiqueta se partía.
        label = { Text(etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis) }, isError = error != null,
        supportingText = error?.let { { Text(it) } }, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = teclado, imeAction = if (alAceptar != null) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onDone = alAceptar?.let { { it() } }),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Elegir(
    etiqueta: String,
    opciones: List<Pair<String, String>>,
    elegido: String,
    error: String?,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    alElegir: (String) -> Unit,
) {
    var abierto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(abierto, { abierto = it }, modifier = modifier) {
        OutlinedTextField(
            opciones.firstOrNull { it.first == elegido }?.second.orEmpty(), {}, readOnly = true, enabled = habilitado,
            label = { Text(etiqueta) }, isError = error != null, supportingText = error?.let { { Text(it) } },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = habilitado),
        )
        ExposedDropdownMenu(abierto, { abierto = false }, modifier = Modifier.dialogoDeTablet()) {
            opciones.forEach { (id, nombre) -> DropdownMenuItem(text = { Text(nombre) }, onClick = { alElegir(id); abierto = false }) }
        }
    }
}

private val ANCHO_COLUMNA = 160.dp
private val ANCHO_ACCIONES = 380.dp
