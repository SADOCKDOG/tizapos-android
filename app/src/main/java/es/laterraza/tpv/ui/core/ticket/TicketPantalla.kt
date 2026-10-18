package es.laterraza.tpv.ui.core.ticket

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.AVISO_LIMITE_PANTALLA
import es.laterraza.tpv.domain.impresion.COLUMNAS_PANTALLA
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import java.time.ZoneId

/**
 * La maqueta sobre fondo blanco y en letra fija, como el papel. Si la letra del
 * sistema está agrandada y la línea más larga no cabe, se reduce lo justo: un
 * ticket con los importes cortados no sirve.
 */
@Composable
fun Papel(lineas: List<String>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val medidor = rememberTextMeasurer()
        val estilo = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp)
        val margen = 16.dp
        val cabe = constraints.maxWidth - with(LocalDensity.current) { (margen * 2).roundToPx() }
        val larga = lineas.maxByOrNull { it.length }.orEmpty()
        val mide = medidor.measure(larga, estilo, softWrap = false).size.width
        // Un 2 % de holgura por el redondeo de cada carácter.
        val tamano = if (mide > cabe && mide > 0) estilo.fontSize * (cabe * 0.98f / mide) else estilo.fontSize
        Surface(color = Color.White, contentColor = Color.Black, shadowElevation = 4.dp) {
            Text(
                lineas.joinToString("\n"),
                style = estilo.copy(fontSize = tamano),
                softWrap = false,
                modifier = Modifier.padding(margen),
            )
        }
    }
}

@Composable
private fun EnPapel(lineas: List<String>, relleno: androidx.compose.foundation.layout.PaddingValues, botones: @Composable () -> Unit) {
    Column(
        Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Papel(lineas, Modifier.widthIn(max = 520.dp))
        botones()
    }
}

@Composable
fun TicketPantalla(
    vm: TicketViewModel,
    ventaId: String,
    zona: ZoneId,
    alTerminar: () -> Unit,
    textoTerminar: String = "Volver a la sala",
) {
    LaunchedEffect(ventaId) { vm.abrir(ventaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    val venta = v.venta.takeIf { v.cargada && v.ventaId == ventaId }
    Scaffold(
        topBar = { BarraSuperior(venta?.ticket ?: "Ticket", alVolver = alTerminar) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        when {
            !v.cargada || v.ventaId != ventaId -> Box(Modifier.padding(relleno)) { Cargando() }
            venta == null -> Box(Modifier.padding(relleno).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No se encuentra este ticket.")
            }
            else -> EnPapel(maquetaTicket(venta, v.emisor, zona, COLUMNAS_PANTALLA).lineas(COLUMNAS_PANTALLA), relleno) {
                if (venta.superaLimiteSimplificada) {
                    Text(
                        AVISO_LIMITE_PANTALLA,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Button(onClick = alTerminar, modifier = Modifier.height(56.dp)) { Text(textoTerminar) }
            }
        }
    }
}

@Composable
fun PrecuentaPantalla(
    vm: CuentaViewModel,
    cuentaId: String,
    emisor: Emisor?,
    zona: ZoneId,
    alVolver: () -> Unit,
    alCobrar: (String) -> Unit,
) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    val cuenta = v.cuenta.takeIf { v.cargada && v.cuentaId == cuentaId }
    Scaffold(
        topBar = { BarraSuperior("Precuenta", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        when {
            !v.cargada || v.cuentaId != cuentaId -> Box(Modifier.padding(relleno)) { Cargando() }
            cuenta == null -> Box(Modifier.padding(relleno).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Esta cuenta no existe.")
            }
            else -> {
                val ts = cuenta.precuentaTs ?: cuenta.abiertaTs
                EnPapel(maquetaPrecuenta(cuenta, v.titulo, ts, emisor, zona, COLUMNAS_PANTALLA).lineas(COLUMNAS_PANTALLA), relleno) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        OutlinedButton(onClick = alVolver, modifier = Modifier.height(56.dp)) { Text("Volver a la cuenta") }
                        Button(
                            onClick = { vm.irACobro(alCobrar) },
                            enabled = cuenta.estado.viva,
                            modifier = Modifier.height(56.dp),
                        ) { Text("Cobrar") }
                    }
                }
            }
        }
    }
}
