package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.background
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun SalaGestionPantalla(vm: SalaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize()) {
        ColumnaZonas(v, vm)
        VerticalDivider()
        Column(Modifier.weight(1f).padding(16.dp)) {
            val zona = v.zonaElegida
            when {
                zona == null -> Text("Crea una zona para empezar.")
                !zona.tieneMesas -> Text("${zona.nombre} no tiene mesas: sus cuentas van por el nombre del cliente.")
                else -> MesasDeZona(v, vm)
            }
        }
    }
    v.fichaZona?.let { FichaZonaVista(it, vm) }
    v.fichaMesa?.let { FichaMesaVista(it, v, vm) }
    v.fichaSerie?.let { FichaSerieVista(it, v, vm) }
    v.dialogo?.let { DialogoSalaVista(it, vm) }
    if (v.verPuestos) PuestosDialogo(v, vm)
}

@Composable
private fun ColumnaZonas(v: VistaSalaGestion, vm: SalaGestionViewModel) {
    var verBaja by remember { mutableStateOf(false) }
    Column(Modifier.width(260.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        v.zonas.forEach { z ->
            val elegida = z.id == v.zonaId
            Text(
                if (z.tieneMesas) z.nombre else "${z.nombre} (fija)",
                Modifier.fillMaxWidth()
                    .then(if (elegida) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                    .clickable { vm.elegirZona(z.id) }
                    .padding(12.dp),
            )
        }
        OutlinedButton(onClick = vm::nuevaZona, modifier = Modifier.fillMaxWidth()) { Text("Nueva zona") }
        OutlinedButton(onClick = vm::abrirPuestos, modifier = Modifier.fillMaxWidth()) { Text("Puestos") }
        v.zonaElegida?.let { z ->
            OutlinedButton(onClick = { vm.editarZona(z.id) }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar nombre") }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { vm.ordenarZona(z.id, -1) }, modifier = Modifier.weight(1f)) { Text("Subir") }
                OutlinedButton(onClick = { vm.ordenarZona(z.id, 1) }, modifier = Modifier.weight(1f)) { Text("Bajar") }
            }
            OutlinedButton(onClick = { vm.pedirBaja(TipoSala.ZONA, z.id) }, enabled = z.tieneMesas, modifier = Modifier.fillMaxWidth()) { Text("Dar de baja") }
        }
        if (v.zonasDeBaja.isNotEmpty()) {
            TextButton(onClick = { verBaja = !verBaja }) { Text(if (verBaja) "Ocultar dadas de baja" else "Dadas de baja (${v.zonasDeBaja.size})") }
            if (verBaja) v.zonasDeBaja.forEach { z ->
                Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
                    Text(z.nombre, Modifier.weight(1f).padding(top = 12.dp))
                    TextButton(onClick = { vm.recuperar(TipoSala.ZONA, z.id) }) { Text("Recuperar") }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.MesasDeZona(v: VistaSalaGestion, vm: SalaGestionViewModel) {
    var verBaja by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = vm::nuevaMesa) { Text("Nueva mesa") }
        OutlinedButton(onClick = vm::nuevaSerie) { Text("Nueva serie") }
    }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.weight(1f).padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(v.mesas, key = { it.id }) { m ->
            Card(Modifier.clickable { vm.editarMesa(m.id) }) {
                Column(Modifier.padding(16.dp)) {
                    Text(m.nombre, style = MaterialTheme.typography.titleLarge)
                    Text("${m.plazas} ${if (m.plazas == 1) "plaza" else "plazas"}")
                }
            }
        }
    }
    if (v.mesasDeBaja.isNotEmpty()) {
        TextButton(onClick = { verBaja = !verBaja }) { Text(if (verBaja) "Ocultar mesas dadas de baja" else "Mesas dadas de baja (${v.mesasDeBaja.size})") }
        if (verBaja) v.mesasDeBaja.forEach { m ->
            Row(Modifier.fillMaxWidth()) {
                Text(m.nombre, Modifier.weight(1f).padding(top = 12.dp))
                TextButton(onClick = { vm.recuperar(TipoSala.MESA, m.id) }) { Text("Recuperar") }
            }
        }
    }
}

@Composable
private fun FichaZonaVista(f: FichaZona, vm: SalaGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text(if (f.id == null) "Nueva zona" else "Cambiar nombre") },
        text = { Campo("Nombre", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth(), alAceptar = vm::guardarZona, alCambiar = vm::cambiarNombreZona) },
        confirmButton = { Button(onClick = vm::guardarZona) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun FichaMesaVista(f: FichaMesa, v: VistaSalaGestion, vm: SalaGestionViewModel) {
    val b = f.borrador
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text(if (f.id == null) "Nueva mesa" else "Mesa ${f.original.nombre}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Nombre", b.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarMesa(b.copy(nombre = it)) }
                Campo("Plazas", b.plazas, f.errores.de("plazas"), Modifier.fillMaxWidth(), KeyboardType.Number, vm::guardarMesa) { vm.cambiarMesa(b.copy(plazas = it)) }
                Elegir("Zona", v.zonasConMesas.map { it.id to it.nombre }, b.zonaId, f.errores.de("zona"), Modifier.fillMaxWidth()) {
                    vm.cambiarMesa(b.copy(zonaId = it))
                }
                f.id?.let { id ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.ordenarMesa(id, -1) }) { Text("Subir") }
                        OutlinedButton(onClick = { vm.ordenarMesa(id, 1) }) { Text("Bajar") }
                        OutlinedButton(onClick = { vm.pedirBaja(TipoSala.MESA, id) }) { Text("Dar de baja") }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = vm::guardarMesa) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun FichaSerieVista(f: FichaSerie, v: VistaSalaGestion, vm: SalaGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text("Nueva serie de mesas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Prefijo (p. ej. T)", f.prefijo, f.errores.de("prefijo"), Modifier.fillMaxWidth()) { vm.cambiarSerie(f.copy(prefijo = it)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Desde", f.desde, f.errores.de("desde"), Modifier.weight(1f), KeyboardType.Number) { vm.cambiarSerie(f.copy(desde = it)) }
                    Campo("Hasta", f.hasta, f.errores.de("hasta"), Modifier.weight(1f), KeyboardType.Number) { vm.cambiarSerie(f.copy(hasta = it)) }
                }
                Campo("Plazas de cada mesa", f.plazas, f.errores.de("plazas"), Modifier.fillMaxWidth(), KeyboardType.Number, vm::crearSerie) { vm.cambiarSerie(f.copy(plazas = it)) }
                Elegir("Zona", v.zonasConMesas.map { it.id to it.nombre }, f.zonaId, f.errores.de("zona"), Modifier.fillMaxWidth()) {
                    vm.cambiarSerie(f.copy(zonaId = it))
                }
            }
        },
        confirmButton = { Button(onClick = vm::crearSerie) { Text("Crear") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun DialogoSalaVista(d: DialogoSala, vm: SalaGestionViewModel) {
    when (d) {
        is DialogoSala.ConfirmarBaja -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Dar de baja «${d.nombre}»?") },
            text = { Text("Deja de salir en la Sala. Las cuentas y los tickets de antes no cambian, y se puede recuperar.") },
            confirmButton = {
                Button(onClick = vm::confirmarBaja, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Dar de baja") }
            },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
        is DialogoSala.NoSePuede -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text(d.titulo) },
            text = { Column { d.vinculos.forEach { Text("• $it") }; Text(d.queHacer, Modifier.padding(top = 8.dp)) } },
            confirmButton = { Button(onClick = vm::cerrarDialogo) { Text("Entendido") } },
            modifier = Modifier.dialogoDeTablet(),
        )
        is DialogoSala.Descartar -> DescartarCambios(d.nombre, alSeguir = vm::cerrarDialogo, alDescartar = vm::descartar)
    }
}
