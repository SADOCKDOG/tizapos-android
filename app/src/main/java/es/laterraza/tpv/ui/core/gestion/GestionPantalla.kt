package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import kotlinx.coroutines.delay

/** Las pestañas crecen con cada bloque. */
enum class Pestana(val titulo: String) { CARTA("Carta"), SALA("Sala"), CALENDARIO("Calendario"), PERMISOS("Permisos"), CAJA("Caja"), VENTAS_CAMARERO("Ventas por camarero"), REGISTRO("Registro"), DATOS_BAR("Datos del bar"), IMPRESORAS("Impresoras"), TARJETA("Tarjeta"), WEB("Carta en la web"), PERSONAL("Personal"), FICHAJES("Fichajes"), CLIENTES("Clientes"), STOCK("Stock"), DISPOSITIVOS("Dispositivos"), FISCAL("Fiscal"), COPIAS("Copias") }

@Composable
fun GestionPantalla(vm: GestionViewModel, carta: CartaGestionViewModel, sala: SalaGestionViewModel, calendario: CalendarioViewModel, registro: RegistroViewModel, emisor: EmisorGestionViewModel, impresoras: ImpresorasGestionViewModel, personal: PersonalGestionViewModel, dispositivos: DispositivosGestionViewModel, cajaGestion: CajaGestionViewModel, ventasCamarero: VentasCamareroViewModel, fichajes: FichajesViewModel, clientes: ClientesViewModel, stock: StockViewModel, saldar: SaldarViewModel, caja: CajaViewModel, recuentoStock: RecuentoViewModel, mermasStock: MermasViewModel, fiscal: FiscalViewModel, copias: CopiasViewModel, tarjeta: TarjetaGestionViewModel, web: WebGestionViewModel, pestanaInicial: Pestana = Pestana.CARTA, exportarCopia: Boolean = false, alVolver: () -> Unit) {
    val paso by vm.paso.collectAsStateWithLifecycle()
    val errores by vm.erroresPin.collectAsStateWithLifecycle()
    val ocupado by vm.verificando.collectAsStateWithLifecycle()
    var pestana by remember(pestanaInicial) { mutableStateOf(pestanaInicial) }
    val avisos = remember { SnackbarHostState() }
    // El «Guardar como» al llegar se lanza una vez por llegada: se gasta al lanzarlo y sobrevive a un giro.
    // Solo vale si se llega con la pestaña Copias: con otra, la petición no se guarda para después.
    var exportarPendiente by rememberSaveable(exportarCopia, pestanaInicial) {
        mutableStateOf(exportarCopia && pestanaInicial == Pestana.COPIAS)
    }

    // El ViewModel vive tanto como la actividad: al entrar otra vez se recalcula el paso.
    LaunchedEffect(Unit) { vm.reabrir() }
    val actividad = LocalContext.current.actividad()
    // Girar la tablet recrea la actividad: eso no es salir de Gestión.
    DisposableEffect(Unit) { onDispose { if (actividad?.isChangingConfigurations != true) vm.salir() } }
    LaunchedEffect(paso) {
        while (paso == PasoPin.DENTRO) {
            delay(10_000)
            vm.comprobarSesion()
        }
    }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(carta, avisos)
    MostrarMensaje(sala, avisos)
    MostrarMensaje(calendario, avisos)
    MostrarMensaje(emisor, avisos)
    MostrarMensaje(impresoras, avisos)
    MostrarMensaje(personal, avisos)
    MostrarMensaje(dispositivos, avisos)
    MostrarMensaje(cajaGestion, avisos)
    MostrarMensaje(ventasCamarero, avisos)
    MostrarMensaje(fichajes, avisos)
    MostrarMensaje(clientes, avisos)
    MostrarMensaje(stock, avisos)
    MostrarMensaje(recuentoStock, avisos)
    MostrarMensaje(mermasStock, avisos)
    MostrarMensaje(fiscal, avisos)
    MostrarMensaje(copias, avisos)
    MostrarMensaje(tarjeta, avisos)
    MostrarMensaje(web, avisos)
    MostrarMensaje(saldar, avisos)

    Scaffold(
        topBar = {
            BarraSuperior("Gestión", alVolver = alVolver) {
                Text("Versión ${es.laterraza.tpv.BuildConfig.VERSION_NAME}", modifier = Modifier.padding(horizontal = 12.dp))
            }
        },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(
            Modifier.padding(relleno).fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        vm.tocar()
                    }
                }
            },
        ) {
            when (paso) {
                PasoPin.CARGANDO -> Cargando()
                PasoPin.CREAR -> PinPantalla(crear = true, errores, ocupado, vm::crear, vm::entrar)
                PasoPin.PEDIR -> PinPantalla(crear = false, errores, ocupado, vm::crear, vm::entrar)
                PasoPin.DENTRO -> Column {
                    val aviso by vm.avisoReloj.collectAsStateWithLifecycle()
                    aviso?.let {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                    ScrollableTabRow(selectedTabIndex = pestana.ordinal, edgePadding = 0.dp) {
                        Pestana.entries.forEach { p -> Tab(p == pestana, onClick = { pestana = p }, text = { Text(p.titulo) }) }
                    }
                    when (pestana) {
                        Pestana.CARTA -> CartaGestionPantalla(carta)
                        Pestana.SALA -> SalaGestionPantalla(sala)
                        Pestana.CALENDARIO -> CalendarioPantalla(calendario)
                        Pestana.PERMISOS -> PermisosPantalla(vm)
                        Pestana.CAJA -> CajaGestionPantalla(cajaGestion)
                        Pestana.VENTAS_CAMARERO -> VentasCamareroPantalla(ventasCamarero)
                        Pestana.REGISTRO -> RegistroPantalla(registro)
                        Pestana.DATOS_BAR -> EmisorGestionPantalla(emisor)
                        Pestana.IMPRESORAS -> ImpresorasGestionPantalla(impresoras)
                        Pestana.TARJETA -> TarjetaGestionPantalla(tarjeta)
                        Pestana.WEB -> WebGestionPantalla(web)
                        Pestana.PERSONAL -> PersonalGestionPantalla(personal)
                        Pestana.FICHAJES -> FichajesPantalla(fichajes)
                        Pestana.CLIENTES -> ClientesPantalla(clientes, saldar, caja)
                        Pestana.STOCK -> StockPantalla(stock, recuentoStock, mermasStock)
                        Pestana.DISPOSITIVOS -> DispositivosGestionPantalla(dispositivos)
                        Pestana.FISCAL -> FiscalPantalla(fiscal)
                        Pestana.COPIAS -> CopiasPantalla(copias, exportarAlAbrir = exportarPendiente, alLanzarExportacion = { exportarPendiente = false })
                    }
                }
            }
        }
    }
}

internal tailrec fun Context.actividad(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> null
}
