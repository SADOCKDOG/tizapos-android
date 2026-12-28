package es.laterraza.tpv.ui.comandera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.domain.cuenta.avisoEspera
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.sala.DialogoComensales
import es.laterraza.tpv.ui.core.sala.DialogoNombre
import es.laterraza.tpv.ui.core.sala.ListaBarra
import es.laterraza.tpv.ui.core.sala.SalaViewModel
import es.laterraza.tpv.ui.core.sala.TarjetaMesa
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** La Sala del camarero: una pestaña por zona; las que tienen mesas, en rejilla, y la barra, con sus cuentas con nombre. */
@Composable
fun SalaMovil(
    vm: SalaViewModel,
    nombre: String,
    conexion: StateFlow<EstadoConexion>,
    bandas: @Composable () -> Unit,
    alAbrirCuenta: (String) -> Unit,
    alCerrarSesion: () -> Unit,
    /** Abre los tickets de hoy; null, sin botón. */
    alTickets: (() -> Unit)? = null,
) {
    // En la Sala, atrás no hace nada (spec de la entrega 2, §8): para salir, el botón de inicio de Android.
    BackHandler(enabled = true) {}
    val estado by vm.estado.collectAsStateWithLifecycle()
    val elegida by vm.zonaElegida.collectAsStateWithLifecycle()
    val estadoConexion by conexion.collectAsStateWithLifecycle()
    val ahora by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    var pidiendo by rememberSaveable { mutableStateOf<String?>(null) }
    var pidiendoNombre by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(nombre, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (alTickets != null) TextButton(onClick = alTickets) { Text("Tickets") }
            TextButton(onClick = alCerrarSesion) { Text("Cerrar sesión") }
        }
        Text("Versión ${es.laterraza.tpv.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
        bandas()
        val zonas = estado.zonas
        when {
            !estado.cargada -> Cargando()
            zonas.isEmpty() -> Text("No hay zonas dadas de alta en la caja.")
            else -> {
                val actual = zonas.firstOrNull { it.zona.id == elegida } ?: zonas.first()
                ScrollableTabRow(selectedTabIndex = zonas.indexOf(actual), edgePadding = 0.dp) {
                    zonas.forEach { z ->
                        Tab(selected = z == actual, onClick = { vm.elegirZona(z.zona.id) }, text = { Text(z.zona.nombre) })
                    }
                }
                if (actual.zona.tieneMesas) {
                    LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f)) {
                        items(actual.mesas, key = { it.mesa.id }) { m ->
                            TarjetaMesa(m, m.cuenta?.avisoEspera(estado.pases, ahora), ahora) {
                                val c = m.cuenta
                                // Una cuenta abierta se sigue viendo sin red: el borrador depende de ella. Abrir mesa es una orden a la caja.
                                when {
                                    c != null -> alAbrirCuenta(c.id)
                                    estadoConexion == EstadoConexion.CONECTADO -> pidiendo = m.mesa.id
                                    else -> vm.avisarSinConexion()
                                }
                            }
                        }
                    }
                } else {
                    // Abrir una cuenta de barra es una orden a la caja: sin conexión, el botón no se pulsa.
                    Box(Modifier.weight(1f)) {
                        ListaBarra(
                            actual.cuentas, estado.pases, ahora,
                            alAbrir = alAbrirCuenta,
                            alNueva = { pidiendoNombre = true },
                            nuevaActiva = estadoConexion == EstadoConexion.CONECTADO,
                        )
                    }
                }
            }
        }
    }
    // El nombre se busca en la sala de ahora: si la mesa ya no está, el diálogo no sale.
    pidiendo?.let { id ->
        val mesa = estado.zonas.firstNotNullOfOrNull { z -> z.mesas.firstOrNull { it.mesa.id == id } }
        if (mesa != null) {
            DialogoComensales(
                mesa.mesa.nombre,
                alElegir = { n ->
                    pidiendo = null
                    vm.abrirMesa(id, n, alAbrirCuenta)
                },
                alCancelar = { pidiendo = null },
            )
        }
    }
    if (pidiendoNombre) {
        DialogoNombre(
            alAceptar = { nombreCuenta ->
                pidiendoNombre = false
                vm.abrirBarra(nombreCuenta, alAbrirCuenta)
            },
            alCancelar = { pidiendoNombre = false },
        )
    }
}
