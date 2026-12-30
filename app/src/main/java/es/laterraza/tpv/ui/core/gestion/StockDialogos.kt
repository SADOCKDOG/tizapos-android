package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.inventario.ResultadoVistaPrevia
import es.laterraza.tpv.application.inventario.ResumenImportacion
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.inventario.GeneroExistente
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.motivosMermaAMano
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** La etiqueta de prueba del error de la ficha, que se pinta en rojo debajo de los botones. */
internal const val ETIQUETA_ERROR_FICHA = "error-ficha"

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

/**
 * Los diálogos de Gestión › Stock: alta, importar géneros, ficha, elaborar un lote, entrada (con su pregunta si el coste es 0),
 * corrección, merma, cambiar datos y las listas de familias, proveedores y ubicaciones (con el diálogo de su nombre).
 */
@Composable
internal fun StockDialogos(v: VistaStock, vm: StockViewModel) {
    v.alta?.let { AltaDialogo(it, v, vm) }
    v.importacion?.let { ImportarGenerosDialogo(it, vm) }
    v.ficha?.let { FichaDialogo(it, v, vm) }
    v.ficha?.fila?.producto?.let { p ->
        v.elaborar?.let { ElaborarDialogo(it, p, v, vm) }
        v.entrada?.let { EntradaDialogo(it, p.unidad, v.avisoEntrada, vm) }
        v.correccion?.let { CorreccionDialogo(it, p.unidad, vm) }
        v.merma?.let { MermaDialogo(it, p.unidad, vm) }
        v.cambiar?.let { CambiarDialogo(it, p.unidad, v, vm) }
    }
    v.maestros?.let { d ->
        ListaMaestrosDialogo(d, v.listaDe(d.tipo), vm)
        d.edicion?.let { NombreMaestroDialogo(d.tipo, it, vm) }
    }
    if (v.entrada?.confirmarSinCoste == true) ConfirmarSinCoste(v.preguntaRegalo, vm)
    if (v.confirmarDeshacer) v.ficha?.let { f -> f.loteADeshacer?.let { ConfirmarDeshacerLote(f.fila.producto, it, vm) } }
    if (v.confirmarBaja) v.ficha?.fila?.producto?.let { ConfirmarBaja(it.nombre, vm) }
}

/** Dar de baja es reversible pero deja un apunte en el Registro y saca el producto de la lista: se pregunta antes. */
@Composable
private fun ConfirmarBaja(nombre: String, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cancelarBaja,
        title = { Text("¿Dar de baja “$nombre”?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("No admitirá movimientos ni cambios hasta que lo recuperes. Su libro se conserva.")
            }
        },
        confirmButton = { Button(onClick = vm::darDeBaja) { Text("Dar de baja") } },
        dismissButton = { TextButton(onClick = vm::cancelarBaja) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Un campo de texto de los diálogos de Stock, con su unidad y su error debajo. */
@Composable
internal fun Campo(
    valor: String,
    alCambiar: (String) -> Unit,
    etiqueta: String,
    error: String?,
    numerico: Boolean = false,
    sufijo: String? = null,
    habilitado: Boolean = true,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        valor, alCambiar,
        enabled = habilitado,
        label = { Text(etiqueta) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        suffix = sufijo?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = if (numerico) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun TextoError(texto: String) = Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

/** Los nombres de cada maestro en la lista y en el diálogo de su nombre, con su género. */
private class TextosMaestro(val titulo: String, val nuevo: String, val tituloNuevo: String, val tituloCambiar: String)

private fun TipoMaestroStock.textos() = when (this) {
    TipoMaestroStock.FAMILIA -> TextosMaestro("Familias", "+ Nueva familia", "Nueva familia", "Cambiar nombre de la familia")
    TipoMaestroStock.PROVEEDOR -> TextosMaestro("Proveedores", "+ Nuevo proveedor", "Nuevo proveedor", "Cambiar nombre del proveedor")
    TipoMaestroStock.UBICACION -> TextosMaestro("Ubicaciones", "+ Nueva ubicación", "Nueva ubicación", "Cambiar nombre de la ubicación")
}

/**
 * Un selector de un maestro: solo los activos, por su orden, y [ninguno] («Ninguno», «Ninguna») si se puede dejar sin
 * elegir. El que tiene ahora el producto, si está de baja, se enseña marcado «(de baja)» y no se ofrece de otro modo.
 */
@Composable
private fun SelectorMaestro(
    etiqueta: String,
    maestros: List<MaestroStock>,
    elegido: String?,
    ninguno: String?,
    error: String?,
    habilitado: Boolean = true,
    alElegir: (String?) -> Unit,
) {
    val deBaja = maestros.firstOrNull { it.id == elegido && !it.activo }
    val opciones = listOfNotNull(ninguno?.let { "" to it }) +
        maestros.filter { it.activo }.map { it.id to it.nombre } +
        listOfNotNull(deBaja?.let { it.id to "${it.nombre} (de baja)" })
    Elegir(etiqueta, opciones, elegido.orEmpty(), error, Modifier.fillMaxWidth(), habilitado) { alElegir(it.ifEmpty { null }) }
}

/** La unidad de un producto nuevo. */
@Composable
private fun SelectorUnidad(unidad: UnidadStock, habilitado: Boolean = true, alElegir: (UnidadStock) -> Unit) {
    Text("Unidad (no se puede cambiar después)", style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UnidadStock.entries.forEach { u ->
            FilterChip(unidad == u, onClick = { alElegir(u) }, label = { Text(u.texto) }, enabled = habilitado)
        }
    }
}

@Composable
private fun SelectorTipo(tipo: TipoArticulo, habilitado: Boolean = true, alElegir: (TipoArticulo) -> Unit) {
    Text("Tipo", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TipoArticulo.entries.forEach { t ->
            FilterChip(tipo == t, onClick = { alElegir(t) }, label = { Text(t.texto) }, enabled = habilitado)
        }
    }
}

/** Familia, tipo, proveedor y ubicación: los mismos cuatro datos en el alta y al cambiar un producto. */
@Composable
private fun Clasificacion(
    v: VistaStock,
    familiaId: String?,
    tipo: TipoArticulo,
    proveedorId: String?,
    ubicacionId: String?,
    errores: List<ErrorCampo>,
    alFamilia: (String?) -> Unit,
    alTipo: (TipoArticulo) -> Unit,
    alProveedor: (String?) -> Unit,
    alUbicacion: (String?) -> Unit,
) {
    SelectorMaestro("Familia", v.familias, familiaId, null, errores.de("familia"), alElegir = alFamilia)
    SelectorTipo(tipo, alElegir = alTipo)
    SelectorMaestro("Proveedor", v.proveedores, proveedorId, "Ninguno", errores.de("proveedor"), alElegir = alProveedor)
    SelectorMaestro("Ubicación", v.ubicaciones, ubicacionId, "Ninguna", errores.de("ubicacion"), alElegir = alUbicacion)
}

/**
 * La lista de un maestro, con los de baja en gris y en su sitio: «↑» y «↓» mueven un puesto, «Cambiar nombre», «Dar de
 * baja» o «Recuperar». Lo que rechaza un cambio (una baja de uno en uso) sale arriba y no cierra la lista.
 */
@Composable
private fun ListaMaestrosDialogo(d: MaestrosDialogo, lista: List<MaestroStock>, vm: StockViewModel) {
    val textos = d.tipo.textos()
    AlertDialog(
        onDismissRequest = vm::cerrarMaestros,
        properties = SIN_TOQUE_FUERA,
        title = { Text(textos.titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Fuera de la columna que se desplaza: con muchas familias el error no queda fuera de la vista.
                d.error?.let { TextoError(it) }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lista.forEachIndexed { i, m ->
                        if (i > 0) HorizontalDivider()
                        // El nombre, en su línea: al lado de los cuatro botones quedaba en una columna de letras.
                        Text(
                            if (m.activo) m.nombre else "${m.nombre} (de baja)",
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (m.activo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.moverMaestro(m.id, subir = true) }, enabled = i > 0) { Text("↑") }
                            TextButton(onClick = { vm.moverMaestro(m.id, subir = false) }, enabled = i < lista.lastIndex) { Text("↓") }
                            TextButton(onClick = { vm.renombrarMaestro(m.id) }) { Text("Cambiar nombre") }
                            if (m.activo) TextButton(onClick = { vm.bajaMaestro(m.id) }) { Text("Dar de baja") }
                            else TextButton(onClick = { vm.recuperarMaestro(m.id) }) { Text("Recuperar") }
                        }
                    }
                    OutlinedButton(onClick = vm::nuevoMaestro, modifier = Modifier.heightIn(min = 48.dp)) { Text(textos.nuevo) }
                }
            }
        },
        confirmButton = { Button(onClick = vm::cerrarMaestros) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** El nombre de un maestro, nuevo o para cambiar; un nombre repetido o vacío se dice aquí, sin cerrar el diálogo. */
@Composable
private fun NombreMaestroDialogo(tipo: TipoMaestroStock, e: EdicionMaestro, vm: StockViewModel) {
    val textos = tipo.textos()
    AlertDialog(
        onDismissRequest = vm::cancelarEdicionMaestro,
        properties = SIN_TOQUE_FUERA,
        title = { Text(if (e.id == null) textos.tituloNuevo else textos.tituloCambiar) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Campo(e.texto, vm::cambiarNombreMaestro, "Nombre", e.error)
            }
        },
        confirmButton = { Button(onClick = vm::guardarMaestro, enabled = !e.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cancelarEdicionMaestro) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun AltaDialogo(d: AltaStockDialogo, v: VistaStock, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarAlta,
        title = { Text("Añadir producto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo(d.nombre, { vm.cambiarAlta(d.copy(nombre = it)) }, "Nombre", d.errores.de("nombre"))
                SelectorUnidad(d.unidad) { vm.cambiarAlta(d.copy(unidad = it)) }
                Campo(d.coste, { vm.cambiarAlta(d.copy(coste = it)) }, "Coste por unidad (€)", d.errores.de("coste"), numerico = true, sufijo = "€/${d.unidad.texto}")
                Campo(d.inicial, { vm.cambiarAlta(d.copy(inicial = it)) }, "Existencia inicial", d.errores.de("inicial"), numerico = true, sufijo = d.unidad.texto)
                Campo(d.minimo, { vm.cambiarAlta(d.copy(minimo = it)) }, "Mínimo (opcional)", d.errores.de("minimo"), numerico = true, sufijo = d.unidad.texto)
                Clasificacion(
                    v, d.familiaId, d.tipo, d.proveedorId, d.ubicacionId, d.errores,
                    alFamilia = { vm.cambiarAlta(d.copy(familiaId = it)) },
                    alTipo = { vm.cambiarAlta(d.copy(tipo = it)) },
                    alProveedor = { vm.cambiarAlta(d.copy(proveedorId = it)) },
                    alUbicacion = { vm.cambiarAlta(d.copy(ubicacionId = it)) },
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarAlta, enabled = !d.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarAlta) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * El alta corta que se abre desde la referencia a inventario de la carta: sin existencias, mínimo, proveedor ni
 * ubicación, que se completan en Stock.
 */
@Composable
internal fun AltaInventarioDialogo(d: AltaInventario, familias: List<MaestroStock>, vm: CartaGestionViewModel) {
    // Guardar puede tardar unos segundos y mientras tanto no se admite nada: que se vea.
    val libre = !d.guardando
    AlertDialog(
        onDismissRequest = vm::cerrarAltaInventario,
        properties = SIN_TOQUE_FUERA,
        title = { Text("Nuevo producto de inventario") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo(d.nombre, { vm.cambiarAltaInventario(d.copy(nombre = it)) }, "Nombre", d.errores.de("nombre"), habilitado = libre)
                SelectorMaestro("Familia", familias, d.familiaId, null, d.errores.de("familia"), libre) { vm.cambiarAltaInventario(d.copy(familiaId = it)) }
                SelectorTipo(d.tipo, libre) { vm.cambiarAltaInventario(d.copy(tipo = it)) }
                SelectorUnidad(d.unidad, libre) { vm.cambiarAltaInventario(d.copy(unidad = it)) }
                Campo(d.coste, { vm.cambiarAltaInventario(d.copy(coste = it)) }, "Coste por unidad (€)", d.errores.de("coste"), numerico = true, sufijo = "€/${d.unidad.texto}", habilitado = libre)
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarAltaInventario, enabled = libre) { Text(if (libre) "Guardar" else "Guardando…") } },
        dismissButton = { TextButton(onClick = vm::cerrarAltaInventario, enabled = libre) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** «Se darán de alta 3 géneros» o «Se dará de alta 1 género». */
internal fun textoAltasGeneros(n: Int): String = if (n == 1) "Se dará de alta 1 género" else "Se darán de alta $n géneros"

/** «2 ya existen y se saltan» o «1 ya existe y se salta». */
internal fun textoYaExisten(m: Int): String = if (m == 1) "1 ya existe y se salta" else "$m ya existen y se saltan"

/** «Sal», «Sal · de baja» o «Aceite · en la tablet kg, en el fichero L». */
internal fun textoGeneroExistente(g: GeneroExistente): String = listOfNotNull(
    g.nombre,
    "de baja".takeIf { g.deBaja },
    "en la tablet ${g.unidadTablet.texto}, en el fichero ${g.unidadFichero.texto}".takeIf { g.otraUnidad },
).joinToString(" · ")

/** «Se reclasificarán 3 géneros» o «Se reclasificará 1 género». */
internal fun textoReclasificaciones(n: Int): String = if (n == 1) "Se reclasificará 1 género" else "Se reclasificarán $n géneros"

/** «Cerveza · ud · Cervezas · Mercancía · Barra»: con la clasificación del fichero (versión 2) si la trae. */
internal fun textoGeneroNuevo(g: GeneroFichero): String =
    listOfNotNull(g.nombre, g.unidad.texto, g.familia, g.tipo?.texto, g.ubicacion).joinToString(" · ")

/** «Harina · Familia: Cervezas → Despensa y salsas · Tipo: Materia prima → Mercancía · Ubicación: sin ubicación → Almacén». */
internal fun textoReclasificacion(g: GeneroExistente): String = listOfNotNull(
    g.nombre,
    g.familia?.let { "Familia: ${it.antes ?: "sin familia"} → ${it.despues ?: "sin familia"}" },
    g.tipo?.let { "Tipo: ${it.antes.texto} → ${it.despues.texto}" },
    g.ubicacion?.let { "Ubicación: ${it.antes ?: "sin ubicación"} → ${it.despues ?: "sin ubicación"}" },
).joinToString(" · ")

/** «Familia que no existe o está de baja: Barra» o «Familias que no existen o están de baja: Barra, Postres». */
internal fun textoFamiliasDesconocidas(nombres: List<String>): String =
    (if (nombres.size == 1) "Familia que no existe o está de baja: " else "Familias que no existen o están de baja: ") +
        nombres.joinToString(", ")

/** «Ubicación que no existe o está de baja: Sótano» y su plural. */
internal fun textoUbicacionesDesconocidas(nombres: List<String>): String =
    (if (nombres.size == 1) "Ubicación que no existe o está de baja: " else "Ubicaciones que no existen o están de baja: ") +
        nombres.joinToString(", ")

/**
 * «Importados 2 géneros», «Importado 1 género»; con reclasificados, «…; reclasificados K» (o solo «Reclasificados K
 * géneros» si no se dio de alta ninguno) y, si alguno falló, «…; no se pudo importar 1» o «…; no se pudieron importar K».
 */
internal fun textoResumenImportacion(r: ResumenImportacion): String {
    val reclasificados = r.reclasificados
    val base = when {
        r.importados == 0 && reclasificados > 0 ->
            if (reclasificados == 1) "Reclasificado 1 género" else "Reclasificados $reclasificados géneros"
        r.importados == 1 -> "Importado 1 género"
        else -> "Importados ${r.importados} géneros"
    }
    val conReclasificados = if (r.importados > 0 && reclasificados > 0) "; reclasificado${if (reclasificados == 1) "" else "s"} $reclasificados" else ""
    return base + conReclasificados + if (r.fallidos.isEmpty()) "" else if (r.fallidos.size == 1) "; no se pudo importar 1" else "; no se pudieron importar ${r.fallidos.size}"
}

/**
 * «Importar géneros»: la vista previa del fichero (nuevos, los que ya existen con sus marcas, o los errores) con
 * «Importar» y «Cancelar» y, tras importar, el resumen con «Cerrar». Sin fichero, con un fallo o leyendo, no hay
 * nada que importar: con errores o sin nuevos, «Importar» sale desactivado.
 */
@Composable
private fun ImportarGenerosDialogo(d: ImportacionDialogo, vm: StockViewModel) {
    val resumen = d.resumen
    val vistaPrevia = d.vistaPrevia
    // Sin fichero o con un fallo solo queda cerrar; tras importar, «Cerrar».
    val soloCerrar = d.fallo != null || vistaPrevia == ResultadoVistaPrevia.SinFichero
    AlertDialog(
        onDismissRequest = vm::cerrarImportacion,
        title = { Text("Importar géneros") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    d.fallo != null -> TextoError(d.fallo)
                    resumen != null -> {
                        Text(textoResumenImportacion(resumen), fontWeight = FontWeight.SemiBold)
                        resumen.fallidos.forEach { (nombre, motivo) -> TextoError("$nombre: $motivo") }
                    }
                    vistaPrevia == null -> Text("Leyendo el fichero…")
                    vistaPrevia == ResultadoVistaPrevia.SinFichero -> Text("No hay fichero de géneros en la tablet")
                    vistaPrevia is ResultadoVistaPrevia.NoValido -> {
                        Text("El fichero tiene errores; arréglalo y vuelve a importar:", fontWeight = FontWeight.SemiBold)
                        vistaPrevia.errores.forEach { TextoError(it) }
                    }
                    vistaPrevia is ResultadoVistaPrevia.Lista -> {
                        val vista = vistaPrevia.vista
                        if (vista.hayDesconocidas) {
                            Text("No se importará nada hasta corregir el fichero o crear o recuperar en Gestión lo que falta:", fontWeight = FontWeight.SemiBold)
                            if (vista.familiasDesconocidas.isNotEmpty()) TextoError(textoFamiliasDesconocidas(vista.familiasDesconocidas))
                            if (vista.ubicacionesDesconocidas.isNotEmpty()) TextoError(textoUbicacionesDesconocidas(vista.ubicacionesDesconocidas))
                            HorizontalDivider()
                        }
                        if (vista.nuevos.isNotEmpty() || vista.aReclasificar.isEmpty()) {
                            Text(
                                if (vista.nuevos.isEmpty()) "No hay géneros que importar" else textoAltasGeneros(vista.nuevos.size),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        vista.nuevos.forEach { Text(textoGeneroNuevo(it), style = MaterialTheme.typography.bodyMedium) }
                        if (vista.aReclasificar.isNotEmpty()) {
                            HorizontalDivider()
                            Text(textoReclasificaciones(vista.aReclasificar.size), fontWeight = FontWeight.SemiBold)
                            vista.aReclasificar.forEach { Text(textoReclasificacion(it), style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (vista.yaExisten.isNotEmpty()) {
                            HorizontalDivider()
                            Text(textoYaExisten(vista.yaExisten.size), fontWeight = FontWeight.SemiBold)
                            vista.yaExisten.forEach { g ->
                                Text(
                                    textoGeneroExistente(g),
                                    color = if (g.otraUnidad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                resumen != null -> TextButton(onClick = vm::cerrarImportacion) { Text("Cerrar") }
                soloCerrar -> TextButton(onClick = vm::cerrarImportacion) { Text("Cancelar") }
                else -> Button(onClick = vm::confirmarImportacion, enabled = d.sePuedeImportar) { Text("Importar") }
            }
        },
        dismissButton = if (resumen != null || soloCerrar) null else {
            { TextButton(onClick = vm::cerrarImportacion, enabled = !d.importando) { Text("Cancelar") } }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * La ficha: datos, existencias, valor, los botones y el libro. Uno de baja solo ofrece «Recuperar». Lo que falla
 * ([error]) sale en rojo debajo de los botones: el aviso general quedaría tapado por la ficha.
 */
@Composable
private fun FichaDialogo(f: FichaStock, v: VistaStock, vm: StockViewModel) {
    val error = v.errorFicha
    val fila = f.fila
    val p = fila.producto
    fun nombre(tipo: TipoMaestroStock, id: String?, sin: String) = v.listaDe(tipo).firstOrNull { it.id == id }?.nombre ?: sin
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(p.nombre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!p.activo) Text("Dado de baja: su libro se conserva, pero no admite movimientos", color = MaterialTheme.colorScheme.error)
                Text("Unidad: ${p.unidad.texto} · ${fila.textoCosteFicha} · ${p.minimo?.let { "Mínimo: ${textoCantidad(it, p.unidad)}" } ?: "Sin mínimo"}")
                Text("Familia: ${nombre(TipoMaestroStock.FAMILIA, p.familiaId, "Sin familia")} · Tipo: ${p.tipo.texto}")
                Text(
                    "Proveedor: ${nombre(TipoMaestroStock.PROVEEDOR, p.proveedorId, "Sin proveedor")} · " +
                        "Ubicación: ${nombre(TipoMaestroStock.UBICACION, p.ubicacionId, "Sin ubicación")}",
                )
                Text(
                    "Existencias: ${fila.textoExistencias} · Valor: ${fila.valor.format()}" + if (fila.bajoMinimos) " · Bajo mínimos" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (fila.negativas || fila.bajoMinimos) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                // Con la letra grande los botones llenan su fila y, sin este hueco, se tocan con los de abajo.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p.activo) {
                        if (p.tipo == TipoArticulo.ELABORACION_PROPIA) {
                            Button(onClick = vm::pedirElaborar) { Text("Elaborar") }
                            OutlinedButton(onClick = vm::pedirEntrada) { Text("Entrada de mercancía") }
                        } else {
                            Button(onClick = vm::pedirEntrada) { Text("Entrada de mercancía") }
                        }
                        OutlinedButton(onClick = vm::pedirCorreccion) { Text("Corrección") }
                        OutlinedButton(onClick = vm::pedirMerma) { Text("Merma") }
                        if (f.loteADeshacer != null) OutlinedButton(onClick = vm::pedirDeshacerLote) { Text("Deshacer el último lote") }
                        OutlinedButton(onClick = vm::pedirCambiar) { Text("Cambiar datos") }
                        OutlinedButton(onClick = vm::pedirBaja) { Text("Dar de baja") }
                    } else {
                        Button(onClick = vm::recuperar) { Text("Recuperar") }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(ETIQUETA_ERROR_FICHA))
                }
                if (f.usadoEn.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Se usa en", style = MaterialTheme.typography.titleSmall)
                    f.usadoEn.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                HorizontalDivider()
                Text("Libro de movimientos", style = MaterialTheme.typography.titleSmall)
                f.libro.forEach { l ->
                    Column {
                        Text(l.titulo, fontWeight = FontWeight.SemiBold)
                        l.gastado?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text(listOfNotNull(l.fecha, l.detalle, l.quien).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider()
                }
                if (f.hayMas) OutlinedButton(onClick = vm::verMas) { Text("Ver más") }
            }
        },
        confirmButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun EntradaDialogo(d: EntradaStockDialogo, unidad: UnidadStock, aviso: String?, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarEntrada,
        title = { Text("Entrada de mercancía") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo(d.cantidad, { vm.cambiarEntrada(d.copy(cantidad = it)) }, "Cantidad", d.errores.de("cantidad"), numerico = true, sufijo = unidad.texto)
                Campo(d.coste, { vm.cambiarEntrada(d.copy(coste = it)) }, "Coste por unidad (€)", d.errores.de("coste"), numerico = true, sufijo = "€/${unidad.texto}")
                aviso?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Campo(d.nota, { vm.cambiarEntrada(d.copy(nota = it)) }, "Nota (opcional: proveedor, albarán…)", d.errores.de("nota"))
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarEntrada, enabled = !d.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarEntrada) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Una entrada con coste 0 puede ser un regalo o un descuido: se pregunta antes, diciendo cómo queda el coste. */
@Composable
private fun ConfirmarSinCoste(pregunta: String, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cancelarSinCoste,
        title = { Text("Entrada sin coste") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(pregunta)
            }
        },
        confirmButton = { Button(onClick = vm::confirmarSinCoste) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cancelarSinCoste) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun CorreccionDialogo(d: CorreccionStockDialogo, unidad: UnidadStock, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarCorreccion,
        title = { Text("Corrección de existencias") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(d.sumar == true, onClick = { vm.cambiarCorreccion(d.copy(sumar = true)) }, label = { Text("Sumar") })
                    FilterChip(d.sumar == false, onClick = { vm.cambiarCorreccion(d.copy(sumar = false)) }, label = { Text("Restar") })
                }
                d.errores.de("signo")?.let { TextoError(it) }
                Campo(d.cantidad, { vm.cambiarCorreccion(d.copy(cantidad = it)) }, "Cantidad", d.errores.de("cantidad"), numerico = true, sufijo = unidad.texto)
                Text("Motivo", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MotivoCorreccionStock.entries.forEach { m ->
                        FilterChip(d.motivo == m, onClick = { vm.cambiarCorreccion(d.copy(motivo = m)) }, label = { Text(m.texto) })
                    }
                }
                Campo(
                    d.nota, { vm.cambiarCorreccion(d.copy(nota = it)) },
                    if (d.motivo.pideNota) "Nota" else "Nota (opcional)",
                    d.errores.de("nota"),
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarCorreccion, enabled = !d.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarCorreccion) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** La merma a mano: cantidad, uno de los cuatro motivos (ninguno marcado de partida) y nota, obligatoria con «Otro». */
@Composable
private fun MermaDialogo(d: MermaStockDialogo, unidad: UnidadStock, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarMerma,
        title = { Text("Merma") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo(d.cantidad, { vm.cambiarMerma(d.copy(cantidad = it)) }, "Cantidad", d.errores.de("cantidad"), numerico = true, sufijo = unidad.texto)
                Text("Motivo", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    motivosMermaAMano.forEach { m ->
                        FilterChip(d.motivo == m, onClick = { vm.cambiarMerma(d.copy(motivo = m)) }, label = { Text(m.texto) })
                    }
                }
                d.errores.de("motivo")?.let { TextoError(it) }
                Campo(
                    d.nota, { vm.cambiarMerma(d.copy(nota = it)) },
                    if (d.motivo?.pideNota == true) "Nota" else "Nota (opcional)",
                    d.errores.de("nota"),
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarMerma, enabled = !d.guardando) { Text("Apuntar") } },
        dismissButton = { TextButton(onClick = vm::cerrarMerma) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Nombre, coste, mínimo y clasificación; la unidad no se cambia. */
@Composable
private fun CambiarDialogo(d: CambiarStockDialogo, unidad: UnidadStock, v: VistaStock, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarCambiar,
        title = { Text("Cambiar datos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo(d.nombre, { vm.cambiarDatos(d.copy(nombre = it)) }, "Nombre", d.errores.de("nombre"))
                Text("Unidad: ${unidad.texto} (no se cambia)", style = MaterialTheme.typography.bodyMedium)
                Campo(d.coste, { vm.cambiarDatos(d.copy(coste = it)) }, "Coste por unidad (€)", d.errores.de("coste"), numerico = true, sufijo = "€/${unidad.texto}")
                Campo(d.minimo, { vm.cambiarDatos(d.copy(minimo = it)) }, "Mínimo (opcional)", d.errores.de("minimo"), numerico = true, sufijo = unidad.texto)
                Clasificacion(
                    v, d.familiaId, d.tipo, d.proveedorId, d.ubicacionId, d.errores,
                    alFamilia = { vm.cambiarDatos(d.copy(familiaId = it)) },
                    alTipo = { vm.cambiarDatos(d.copy(tipo = it)) },
                    alProveedor = { vm.cambiarDatos(d.copy(proveedorId = it)) },
                    alUbicacion = { vm.cambiarDatos(d.copy(ubicacionId = it)) },
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarCambiar, enabled = !d.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarCambiar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
