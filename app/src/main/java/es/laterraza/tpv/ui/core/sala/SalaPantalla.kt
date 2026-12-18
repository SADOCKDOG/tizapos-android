package es.laterraza.tpv.ui.core.sala

import es.laterraza.tpv.ui.core.textoTiempoAbierta
import es.laterraza.tpv.ui.core.cuenta.textoDeuda
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.cuenta.clienteDeBarra
import es.laterraza.tpv.application.cuenta.ClienteConSaldo
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.apagado.EstadoBateria
import es.laterraza.tpv.domain.apagado.avisoBateria
import es.laterraza.tpv.domain.cuenta.AvisoEspera
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.avisoEspera
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.ui.core.AccionBarra
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.ColoresSala
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.acceso.PermisosOperador
import es.laterraza.tpv.ui.core.ahoraCada
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.AvisosStockViewModel
import es.laterraza.tpv.ui.core.avisos.InsigniaAvisosStock
import es.laterraza.tpv.ui.core.avisos.BandaCaidas
import es.laterraza.tpv.ui.core.avisos.ChipsImpresoras
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.DialogoAbrirCaja
import es.laterraza.tpv.ui.core.caja.DialogoAbrirCajon
import es.laterraza.tpv.ui.core.caja.DialogoCajaDeOtraJornada
import es.laterraza.tpv.ui.core.caja.DialogoCaja
import es.laterraza.tpv.ui.core.caja.CierreCaja
import es.laterraza.tpv.ui.core.caja.PasoCierre
import es.laterraza.tpv.ui.core.caja.DialogoInformeX
import es.laterraza.tpv.ui.core.caja.DialogoMovimiento
import es.laterraza.tpv.ui.core.cuenta.DialogoSaldar
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel
import es.laterraza.tpv.ui.core.minutosDesde
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * La Sala de la tablet. Arriba, el nombre de [operador] con **Cambiar de persona** y **Fichar**; lo que
 * [permisos] no le deja hacer no se le ofrece (Gestión, Informe X, Cerrar caja) y lo que pide el PIN del encargado
 * lo pide. **Cobrar fiado** ([saldar]) sirve a cualquiera que pueda cobrar: se elige el cliente y se salda su deuda.
 * **Avisos (N)** ([avisosStock]) sale solo cuando algún producto de stock se acaba, baja del mínimo o vuelve a haber.
 * Con la caja abierta y la tablet sin enchufar, una banda encima de las demás dice cuánta [bateria] queda.
 */
@Composable
fun SalaPantalla(
    vm: SalaViewModel,
    caja: CajaViewModel,
    impresion: AvisosImpresionViewModel,
    avisosStock: AvisosStockViewModel,
    servidor: StateFlow<EstadoServidor>,
    reloj: Clock,
    bateria: Flow<EstadoBateria?>,
    operador: Operador,
    permisos: PermisosOperador,
    alAbrirCuenta: (String) -> Unit,
    alTickets: () -> Unit,
    alGestion: () -> Unit,
    alDatosFiscales: () -> Unit,
    alExportarCopia: () -> Unit,
    alCambiarPersona: () -> Unit,
    alFichar: () -> Unit,
    alSalir: () -> Unit,
    saldar: SaldarViewModel? = null,
) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    val emisor by vm.emisor.collectAsStateWithLifecycle()
    val estadoServidor by servidor.collectAsStateWithLifecycle()
    val clientes by vm.clientes.collectAsStateWithLifecycle()
    // Lo que debe cada cliente solo lo ve el encargado.
    val conSaldos = permisos.rol == RolEmpleado.ENCARGADO
    val ahora by ahoraCada(reloj)
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(impresion, avisos)
    MostrarMensaje(caja, avisos)
    MostrarMensaje(avisosStock, avisos)
    saldar?.let { MostrarMensaje(it, avisos) }

    val zonaElegida by vm.zonaElegida.collectAsStateWithLifecycle()
    var pidiendoComensales by remember { mutableStateOf<Mesa?>(null) }
    var pidiendoNombre by rememberSaveable { mutableStateOf(false) }
    var confirmandoSalir by rememberSaveable { mutableStateOf(false) }
    var pidiendoCajon by rememberSaveable { mutableStateOf(false) }
    val errorPin by vm.errorPin.collectAsStateWithLifecycle()
    val abriendo by vm.abriendo.collectAsStateWithLifecycle()
    val estadoCaja by caja.estado.collectAsStateWithLifecycle()
    val errorPinCaja by caja.errorPin.collectAsStateWithLifecycle()
    val ocupadoCaja by caja.ocupado.collectAsStateWithLifecycle()
    val pasoCierre by caja.pasoCierre.collectAsStateWithLifecycle()
    val pideAbrirCaja by vm.pideAbrirCaja.collectAsStateWithLifecycle()
    val cajaDeOtraJornada by vm.cajaDeOtraJornada.collectAsStateWithLifecycle()
    var mostrandoCaja by rememberSaveable { mutableStateOf(false) }
    var pidiendoMovimiento by rememberSaveable { mutableStateOf(false) }
    var pidiendoInformeX by rememberSaveable { mutableStateOf(false) }
    // Si la batería no se puede leer no hay banda y la Sala sigue. Recordado: sin esto, cada recomposición
    // crearía otro flujo y volvería a escuchar desde cero.
    val estadoBateria by remember(bateria) {
        bateria.catch { e ->
            Log.e("SalaPantalla", "No se ha podido leer la batería", e)
            emit(null)
        }
    }.collectAsStateWithLifecycle(initialValue = null)

    val gestion = permisos.ofrece(Permiso.ENTRAR_GESTION)
    Scaffold(topBar = { BarraSuperior("Sala", acciones = {
            ChipsImpresoras(impresion)
            AccionBarra("Caja") { mostrandoCaja = true }
            if (permisos.ofrece(Permiso.CAJON_SIN_COBRO)) AccionBarra("Abrir cajón") { pidiendoCajon = true }
            if (saldar != null && permisos.ofrece(Permiso.COBRAR)) AccionBarra("Cobrar fiado") { saldar.abrirEnSala(conSaldos) }
            InsigniaAvisosStock(avisosStock)
            AccionBarra("Tickets", onClick = alTickets)
            if (gestion) AccionBarra("Gestión", onClick = alGestion)
            MenuOperador(operador.nombre, alCambiarPersona, alFichar)
            AccionBarra("Salir", onClick = { confirmandoSalir = true })
        }) }, snackbarHost = { SnackbarHost(avisos) }) { relleno ->
        Column(Modifier.padding(relleno).fillMaxSize()) {
            // La primera: sin corriente, la caja entera tiene las horas contadas.
            avisoBateria(estadoBateria, cajaAbierta = estadoCaja.turno != null)?.let { texto ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        texto,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            if (emisor.cargado && emisor.emisor == null) {
                // Solo quien entra en Gestión puede ir a rellenarlos; los demás ven el aviso.
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().then(if (gestion) Modifier.clickable(onClick = alDatosFiscales) else Modifier),
                ) {
                    Text(
                        "Faltan los datos fiscales del bar",
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            BandaCaidas(impresion)
            if (estadoServidor is EstadoServidor.Fallo) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Las comanderas no pueden conectarse",
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            when {
                !estado.cargada -> Cargando()
                estado.zonas.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No hay zonas ni mesas dadas de alta.")
                }
                else -> {
                    val indice = estado.zonas.indexOfFirst { it.zona.id == zonaElegida }.coerceAtLeast(0)
                    val zona = estado.zonas[indice]
                    TabRow(selectedTabIndex = indice) {
                        estado.zonas.forEachIndexed { i, z ->
                            Tab(selected = i == indice, onClick = { vm.elegirZona(z.zona.id) }, text = { Text(z.zona.nombre) })
                        }
                    }
                    if (zona.zona.tieneMesas) {
                        RejillaMesas(zona.mesas, estado.pases, ahora) { m ->
                            val cuenta = m.cuenta
                            if (cuenta != null) alAbrirCuenta(cuenta.id) else pidiendoComensales = m.mesa
                        }
                    } else {
                        ListaBarra(
                            zona.cuentas, estado.pases, ahora, alAbrir = alAbrirCuenta, alNueva = { pidiendoNombre = true },
                            fiadoDe = { c -> textoFiado(c, clientes, conSaldos) },
                        )
                    }
                }
            }
        }
    }

    pidiendoComensales?.let { mesa ->
        DialogoComensales(
            mesa = mesa.nombre,
            alElegir = { n ->
                pidiendoComensales = null
                vm.abrirMesa(mesa.id, n, alAbrirCuenta)
            },
            alCancelar = { pidiendoComensales = null },
        )
    }
    if (pidiendoCajon) {
        DialogoAbrirCajon(
            cajaCerrada = estadoCaja.turno == null,
            pidePin = permisos.pidePin(Permiso.CAJON_SIN_COBRO),
            errorPin = errorPin,
            abriendo = abriendo,
            alAbrirCaja = vm::pedirAbrirCaja,
            alAbrir = { motivo, nota, pin -> vm.abrirCajon(motivo, nota, pin) { pidiendoCajon = false } },
            alCancelar = {
                pidiendoCajon = false
                vm.descartarErrorPin()
            },
        )
    }
    if (mostrandoCaja) {
        DialogoCaja(
            estado = estadoCaja,
            alAbrirCaja = {
                mostrandoCaja = false
                vm.pedirAbrirCaja()
            },
            alMovimiento = {
                mostrandoCaja = false
                pidiendoMovimiento = true
            },
            alInformeX = {
                mostrandoCaja = false
                pidiendoInformeX = true
            },
            alCerrarCaja = {
                mostrandoCaja = false
                caja.prepararCierre(puedeAnadir = permisos.sinPin(Permiso.COBRAR))
            },
            alCerrar = { mostrandoCaja = false },
            ofreceInformeX = permisos.ofrece(Permiso.INFORME_X),
            ofreceCerrar = permisos.ofrece(Permiso.CERRAR_CAJA),
        )
    }
    cajaDeOtraJornada?.let { texto ->
        DialogoCajaDeOtraJornada(
            texto, permisos.ofrece(Permiso.CERRAR_CAJA),
            alCerrarCaja = {
                vm.descartarCajaDeOtraJornada()
                caja.prepararCierre(puedeAnadir = permisos.sinPin(Permiso.COBRAR))
            },
            alEntendido = vm::descartarCajaDeOtraJornada,
        )
    }
    if (pideAbrirCaja) {
        DialogoAbrirCaja(
            fondoFijo = estadoCaja.fondoFijo,
            ocupado = ocupadoCaja,
            alAbrir = { contado, motivo -> caja.abrir(contado, motivo) { vm.descartarPeticionCaja() } },
            alCancelar = vm::descartarPeticionCaja,
        )
    }
    saldar?.let { DialogoSaldar(it, caja) }
    if (pidiendoMovimiento) {
        DialogoMovimiento(
            errorPin = errorPinCaja,
            ocupado = ocupadoCaja,
            alRegistrar = { motivo, importe, nota, pin -> caja.movimiento(motivo, importe, nota, pin) { pidiendoMovimiento = false } },
            alCancelar = {
                pidiendoMovimiento = false
                caja.descartarErrorPin()
            },
            pinEnSalida = permisos.pidePin(Permiso.SALIDA_CAJA),
        )
    }
    if (pidiendoInformeX) {
        DialogoInformeX(
            errorPin = errorPinCaja,
            ocupado = ocupadoCaja,
            alPedir = { pin -> caja.informeX(pin) { pidiendoInformeX = false } },
            alCancelar = {
                pidiendoInformeX = false
                caja.descartarErrorPin()
            },
            pidePin = permisos.pidePin(Permiso.INFORME_X),
        )
    }
    if (pasoCierre != PasoCierre.Ninguno) {
        val errorNumero by caja.errorNumero.collectAsStateWithLifecycle()
        CierreCaja(
            paso = pasoCierre,
            errorPin = errorPinCaja,
            ocupado = ocupadoCaja,
            alCerrarIgualmente = caja::cerrarIgualmente,
            alSeguirAlRecuento = caja::seguirAlRecuento,
            errorNumero = errorNumero,
            alAnadirNumero = caja::anadirNumero,
            alDescartarErrorNumero = caja::descartarErrorNumero,
            alContar = caja::contar,
            alCerrarCaja = caja::cerrar,
            alVolver = caja::volver,
            alTerminar = caja::terminarCierre,
            pidePin = permisos.pidePin(Permiso.CERRAR_CAJA),
            alResolverTarjeta = caja::resolverTarjeta,
            pidePinResolver = permisos.pidePin(Permiso.RESOLVER_COBRO_TARJETA),
            alRefrescarTarjeta = caja::refrescarSinResolver,
            alExportarCopia = {
                caja.terminarCierre()
                alExportarCopia()
            },
        )
    }
    if (confirmandoSalir) {
        AlertDialog(
            onDismissRequest = { confirmandoSalir = false },
            title = { Text("¿Cerrar el TPV?") },
            text = { Text("Las cuentas abiertas quedan guardadas y siguen ahí al volver a abrirlo.") },
            confirmButton = {
                Button(onClick = {
                    confirmandoSalir = false
                    alSalir()
                }) { Text("Cerrar") }
            },
            dismissButton = { TextButton(onClick = { confirmandoSalir = false }) { Text("Seguir") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    if (pidiendoNombre) {
        DialogoNombre(
            alAceptar = { nombre ->
                pidiendoNombre = false
                vm.abrirBarra(nombre, alAbrirCuenta)
            },
            alCancelar = { pidiendoNombre = false },
            clientes = clientes,
            conSaldos = conSaldos,
        )
    }
}

/** «PACO ▾»: al tocarlo, **Cambiar de persona** y **Fichar** (spec §3; fichar no cambia quién está). */
@Composable
private fun MenuOperador(nombre: String, alCambiarPersona: () -> Unit, alFichar: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        AccionBarra("${nombre.uppercase()} ▾") { abierto = true }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }, modifier = Modifier.dialogoDeTablet()) {
            DropdownMenuItem(
                text = { Text("Cambiar de persona") },
                onClick = {
                    abierto = false
                    alCambiarPersona()
                },
            )
            DropdownMenuItem(
                text = { Text("Fichar") },
                onClick = {
                    abierto = false
                    alFichar()
                },
            )
        }
    }
}

@Composable
private fun RejillaMesas(mesas: List<MesaEnSala>, pases: Map<String, Pase>, ahora: Long, alTocar: (MesaEnSala) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(mesas, key = { it.mesa.id }) { m -> TarjetaMesa(m, m.cuenta?.avisoEspera(pases, ahora), ahora) { alTocar(m) } }
    }
}

@Composable
internal fun TarjetaMesa(m: MesaEnSala, aviso: AvisoEspera?, ahora: Long, alTocar: () -> Unit) {
    // El aviso manda sobre la precuenta: hay algo esperando a que se marche.
    val color = when {
        aviso != null -> ColoresSala.espera
        m.estado == EstadoMesa.LIBRE -> ColoresSala.libre
        m.estado == EstadoMesa.ABIERTA -> ColoresSala.abierta
        else -> ColoresSala.precuenta
    }
    Surface(
        onClick = alTocar,
        color = color,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.medium,
        // Alto mínimo y no fijo: con letra grande la línea de comensales y minutos quedaba cortada.
        modifier = Modifier.padding(6.dp).fillMaxWidth().heightIn(min = 112.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(m.mesa.nombre, style = MaterialTheme.typography.headlineSmall)
            m.cuenta?.let { c ->
                Text(c.total().format(), style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(c.comensales?.let { "$it pers." }, textoTiempoAbierta(minutosDesde(c.abiertaTs, ahora)))
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            aviso?.let { Text(it.texto, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
internal fun ListaBarra(
    cuentas: List<Cuenta>,
    pases: Map<String, Pase>,
    ahora: Long,
    alAbrir: (String) -> Unit,
    alNueva: () -> Unit,
    nuevaActiva: Boolean = true,
    /** Bajo el nombre, si la cuenta es de un cliente de fiado. */
    fiadoDe: (Cuenta) -> String? = { null },
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Button(onClick = alNueva, enabled = nuevaActiva, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("+ Nueva cuenta") }
        }
        items(cuentas, key = { it.id }) { c ->
            val aviso = c.avisoEspera(pases, ahora)
            val color = when {
                aviso != null -> ColoresSala.espera
                c.estado == EstadoCuenta.PRECUENTA -> ColoresSala.precuenta
                else -> ColoresSala.abierta
            }
            Surface(
                onClick = { alAbrir(c.id) },
                color = color,
                contentColor = Color.White,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.nombre.orEmpty(), style = MaterialTheme.typography.titleLarge)
                        fiadoDe(c)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text(textoTiempoAbierta(minutosDesde(c.abiertaTs, ahora)), style = MaterialTheme.typography.bodyMedium)
                        aviso?.let { Text(it.texto, style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text(c.total().format(), style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

/** Botones del 1 al 8, «Más» para teclear otro número y «Saltar» (especificación, §5.1). */
@Composable
internal fun DialogoComensales(mesa: String, alElegir: (Int?) -> Unit, alCancelar: () -> Unit) {
    var otro by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Mesa $mesa: ¿cuántos comensales?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (fila in listOf(1..4, 5..8)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in fila) {
                            Button(onClick = { alElegir(n) }, modifier = Modifier.weight(1f)) { Text("$n") }
                        }
                    }
                }
                val texto = otro
                if (texto == null) {
                    OutlinedButton(onClick = { otro = "" }, modifier = Modifier.fillMaxWidth()) { Text("Más") }
                } else {
                    OutlinedTextField(
                        value = texto,
                        onValueChange = { v -> otro = v.filter(Char::isDigit).take(2) },
                        label = { Text("Comensales") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { texto.toIntOrNull()?.takeIf { it > 0 }?.let(alElegir) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val n = otro?.toIntOrNull()?.takeIf { it > 0 }
            if (n != null) {
                TextButton(onClick = { alElegir(n) }) { Text("Abrir con $n") }
            } else {
                TextButton(onClick = { alElegir(null) }) { Text("Saltar") }
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** «Cliente de fiado · debe 4,20 €» bajo una cuenta de barra; sin [conSaldos], solo que es cliente. Null si no lo es. */
internal fun textoFiado(cuenta: Cuenta, clientes: List<ClienteConSaldo>, conSaldos: Boolean): String? {
    val cliente = clienteDeBarra(cuenta.nombre, clientes.map { it.cliente }) ?: return null
    val saldo = clientes.first { it.cliente.id == cliente.id }.saldo
    return if (conSaldos) "Cliente de fiado · ${textoDeuda(saldo)}" else "Cliente de fiado"
}

/** El nombre de una cuenta de barra: escrito, o el de un cliente de fiado de la lista, que se filtra al escribir. */
@Composable
internal fun DialogoNombre(
    alAceptar: (String) -> Unit,
    alCancelar: () -> Unit,
    clientes: List<ClienteConSaldo> = emptyList(),
    conSaldos: Boolean = false,
) {
    var nombre by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Nueva cuenta de barra") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it.take(Cuenta.LIMITE_NOMBRE) },
                    label = { Text("Nombre o apodo") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { alAceptar(nombre) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                val escrito = nombre.trim()
                val ofrecidos = clientes.filter { (c, _) ->
                    c.nombre.contains(escrito, ignoreCase = true) || c.apodo?.contains(escrito, ignoreCase = true) == true
                }
                if (ofrecidos.isNotEmpty()) Text("Clientes de fiado", style = MaterialTheme.typography.labelLarge)
                ofrecidos.forEach { (c, saldo) ->
                    OutlinedButton(onClick = { alAceptar(c.nombre) }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            buildString {
                                append(c.nombre)
                                c.apodo?.let { append(" · «$it»") }
                                if (conSaldos) append(" · ${textoDeuda(saldo)}")
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { alAceptar(nombre) }) { Text("Abrir") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
