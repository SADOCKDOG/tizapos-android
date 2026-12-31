package es.laterraza.tpv.ui.core

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.EntryPointAccessors
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.LaTerrazaApp
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.application.cadaMinuto
import es.laterraza.tpv.data.gestion.CifradorKeystore
import es.laterraza.tpv.data.lan.cliente.AlmacenBorradores
import es.laterraza.tpv.data.lan.cliente.AlmacenComandera
import es.laterraza.tpv.data.lan.cliente.BuscadorNsd
import es.laterraza.tpv.data.lan.cliente.CanalEventos
import es.laterraza.tpv.data.lan.cliente.ImpresorasRemotas
import es.laterraza.tpv.data.lan.cliente.PuertoCuentaRemoto
import es.laterraza.tpv.data.lan.cliente.PuertoSalaRemoto
import es.laterraza.tpv.data.lan.cliente.SesionRemota
import es.laterraza.tpv.data.lan.cliente.ServicioComanderaLan
import es.laterraza.tpv.data.lan.cliente.buscarCaja
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.ui.comandera.ActualizacionViewModel
import es.laterraza.tpv.ui.comandera.ComanderaRaiz
import es.laterraza.tpv.ui.comandera.ComanderaViewModel
import es.laterraza.tpv.ui.comandera.InstaladorAndroid
import es.laterraza.tpv.ui.comandera.PasoComandera
import es.laterraza.tpv.ui.core.acceso.AccesoViewModel
import es.laterraza.tpv.ui.core.acceso.TabletIdentificada
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.AvisosStockViewModel
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.cobro.CobroPantalla
import es.laterraza.tpv.ui.core.cobro.CobroViewModel
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoCuentaLocal
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.ui.core.cuenta.CobroACuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.CuentaPantalla
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel
import es.laterraza.tpv.ui.core.gestion.CajaGestionViewModel
import es.laterraza.tpv.ui.core.gestion.VentasCamareroViewModel
import es.laterraza.tpv.ui.core.gestion.FichajesViewModel
import es.laterraza.tpv.ui.core.gestion.ClientesViewModel
import es.laterraza.tpv.ui.core.gestion.StockViewModel
import es.laterraza.tpv.ui.core.gestion.RecuentoViewModel
import es.laterraza.tpv.ui.core.gestion.MermasViewModel
import es.laterraza.tpv.ui.core.gestion.CopiasViewModel
import es.laterraza.tpv.ui.core.gestion.TarjetaGestionViewModel
import es.laterraza.tpv.ui.core.gestion.WebGestionViewModel
import es.laterraza.tpv.ui.core.cobro.DatafonoSimuladoDialogo
import es.laterraza.tpv.ui.core.gestion.FiscalViewModel
import es.laterraza.tpv.ui.core.gestion.CalendarioViewModel
import es.laterraza.tpv.ui.core.gestion.CartaGestionViewModel
import es.laterraza.tpv.ui.core.gestion.DispositivosGestionViewModel
import es.laterraza.tpv.ui.core.gestion.EmisorGestionViewModel
import es.laterraza.tpv.ui.core.gestion.ImpresorasGestionViewModel
import es.laterraza.tpv.ui.core.gestion.PersonalGestionViewModel
import es.laterraza.tpv.ui.core.gestion.GestionPantalla
import es.laterraza.tpv.ui.core.gestion.GestionViewModel
import es.laterraza.tpv.ui.core.gestion.Pestana
import es.laterraza.tpv.ui.core.inicio.InicioViewModel
import es.laterraza.tpv.ui.core.inicio.InicioPantalla
import es.laterraza.tpv.ui.core.inicio.BandaDemo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.ui.core.gestion.RegistroViewModel
import es.laterraza.tpv.ui.core.gestion.SalaGestionViewModel
import es.laterraza.tpv.ServicioCore
import es.laterraza.tpv.ui.core.sala.SalaPantalla
import es.laterraza.tpv.ui.core.sala.SalaViewModel
import es.laterraza.tpv.ui.core.ticket.TicketPantalla
import es.laterraza.tpv.ui.core.ticket.TicketViewModel
import es.laterraza.tpv.ui.core.tickets.TicketsPantalla
import es.laterraza.tpv.ui.core.tickets.TicketsViewModel
import es.laterraza.tpv.ui.rol.ElegirRolPantalla
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** Lo que la actividad sabe de la base: todavía abriéndose, lista o fallida. */
private sealed interface Arranque {
    data object Esperando : Arranque
    data class Listo(val casos: CasosCore) : Arranque
    data class Fallo(val motivo: String) : Arranque
}

/**
 * Sobrevive a los giros, como los ViewModel que tienen los puertos: la pantalla debe
 * ejecutar el mismo canal que esos puertos escuchan.
 */
private class CanalRetenido(val canal: CanalEventos) : ViewModel()

/** Las impresoras sobreviven a los giros como el canal: la última lista no se pierde. */
private class ImpresorasRetenidas(val impresoras: ImpresorasRemotas) : ViewModel()

/** Lo que la pantalla de la comandera necesita. */
private class PiezasComandera(
    val vm: ComanderaViewModel,
    val sala: SalaViewModel,
    val cuenta: CuentaViewModel,
    val canal: CanalEventos,
    val impresoras: ImpresorasRemotas,
    val actualizacion: ActualizacionViewModel,
    val tickets: es.laterraza.tpv.ui.comandera.TicketsMovilViewModel,
)

/**
 * Única actividad del Core. Espera a que la aplicación termine de abrir la base
 * (`datosListos`, en un hilo de fondo) y solo entonces saca los casos de uso del
 * grafo de Hilt y crea los ViewModel a mano (ver `vistaModelo`): así ni la base
 * ni el Keystore se tocan en el hilo principal. La navegación es el `when` de abajo.
 */
class MainActivity : ComponentActivity() {

    /** El actualizador de la comandera, para soltarle la Activity al destruirse (el ViewModel sobrevive al giro). */
    private var actualizacion: ActualizacionViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La barra de navegación lleva una franja oscura propia (BarraNavegacionOpaca): iconos blancos.
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(ColorBarraNavegacion.toArgb()))

        setContent {
            TemaTerraza {
                val app = application as LaTerrazaApp
                val rol by app.rol.collectAsStateWithLifecycle()
                // Con edge-to-edge, adjustResize ya no encoge la ventana: el teclado taparía
                // los campos. Se encoge aquí, para toda la app; los Scaffold de dentro ven el
                // teclado como consumido y no suman otra vez la barra de navegación.
                Box(Modifier.fillMaxSize().imePadding()) {
                    // El contenido reserva la barra de navegación (y la consume: los Scaffold de dentro
                    // no la suman otra vez) y la franja opaca se pinta debajo. Tras imePadding, con el
                    // teclado abierto la barra ya está consumida: no queda hueco ni franja sobre él.
                    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                        when (rol) {
                            null -> ElegirRolPantalla(app::elegirRol)
                            Rol.CORE -> ArranqueCore(app)
                            Rol.COMANDERA -> Comandera()
                        }
                    }
                    BarraNavegacionOpaca(Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }

    @Composable
    private fun ArranqueCore(app: LaTerrazaApp) {
        val arranque by produceState<Arranque>(Arranque.Esperando) {
            value = try {
                app.datosListos.await()
                val casos = EntryPointAccessors.fromApplication(applicationContext, DependenciasCore::class.java).casos()
                casos.sesionTablet.fijarMinutos(SesionTablet.minutosDe(casos.ajustes.valor(Ajuste.MINUTOS_SESION_TABLET)))
                Arranque.Listo(casos)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Arranque.Fallo(e.message ?: e.javaClass.simpleName)
            }
        }
        when (val a = arranque) {
            Arranque.Esperando -> Cargando()
            is Arranque.Fallo -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No se ha podido arrancar. ${a.motivo}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            is Arranque.Listo -> Core(a.casos)
        }
    }

    /** La comandera no abre la base ni usa el grafo del Core: sus ViewModel se arman aquí. */
    @Composable
    private fun Comandera() {
        val piezas = remember {
            val prefs = applicationContext.getSharedPreferences(AlmacenComandera.PREFERENCIAS, Context.MODE_PRIVATE)
            val cifrador = CifradorKeystore()
            val servicio = ServicioComanderaLan(AlmacenComandera(prefs, cifrador))
            val borradores = AlmacenBorradores(File(filesDir, "borradores"), cifrador) { System.currentTimeMillis() }
            // El puerto de la cuenta necesita el ámbito del ViewModel de la comandera y este, el puerto
            // para olvidar los borradores (memoria y disco) al revocar: se cierra el círculo aquí.
            lateinit var puertoCuenta: PuertoCuentaRemoto
            // El ViewModel y el canal sobreviven a los giros: lo que retienen no puede agarrar la Activity.
            val buscador = BuscadorNsd(applicationContext)
            val comandera = vistaModelo {
                ComanderaViewModel(
                    servicio,
                    "${Build.MANUFACTURER} ${Build.MODEL}",
                    alOlvidar = { puertoCuenta.olvidarBorradores() },
                    buscar = { buscarCaja(buscador, servicio) },
                )
            }
            val sesion = SesionRemota(
                servicio,
                sesion = { (comandera.paso.value as? PasoComandera.Inicio)?.sesion },
                alPerder = comandera::sesionPerdida,
            )
            val canal = vistaModelo { CanalRetenido(CanalEventos(sesion, buscar = { buscarCaja(buscador, servicio) })) }.canal
            puertoCuenta = PuertoCuentaRemoto(
                sesion, borradores, comandera.viewModelScope,
                reloj = System::currentTimeMillis, nuevoId = { UUID.randomUUID().toString() }, io = Dispatchers.IO,
                canal = canal,
            )
            val sala = vistaModelo {
                SalaViewModel(PuertoSalaRemoto(sesion, comandera.viewModelScope, canal = canal, alLeerAbiertas = puertoCuenta::conciliarBorradores), extras = null)
            }
            val cuenta = vistaModelo { CuentaViewModel(puertoCuenta) }
            val impresoras = vistaModelo { ImpresorasRetenidas(ImpresorasRemotas(sesion, canal, comandera.viewModelScope)) }.impresoras
            val actualizacion = vistaModelo { ActualizacionViewModel(servicio, cacheDir, alRevocado = comandera::movilRevocado) }
            val tickets = vistaModelo { es.laterraza.tpv.ui.comandera.TicketsMovilViewModel(es.laterraza.tpv.ui.comandera.TicketsRemotos(sesion)) }
            PiezasComandera(comandera, sala, cuenta, canal, impresoras, actualizacion, tickets)
        }
        // Tras un giro la Activity es otra: se vuelve a asignar; se suelta en onDestroy.
        remember(piezas) {
            actualizacion = piezas.actualizacion
            piezas.actualizacion.instalador = InstaladorAndroid(this)
        }
        ComanderaRaiz(piezas.vm, piezas.sala, piezas.cuenta, piezas.canal, piezas.impresoras, piezas.actualizacion, piezas.tickets)
    }

    override fun onDestroy() {
        actualizacion?.instalador = null
        actualizacion = null
        super.onDestroy()
    }

    /** Se compone cuando la base ya está abierta; los ViewModel sobreviven a los giros. */
    @Composable
    private fun Core(casos: CasosCore) {
        LaunchedEffect(Unit) { ServicioCore.arrancar(applicationContext) }
        PedirPermisoNotificaciones()
        val navegacion = remember { vistaModelo { Navegacion() } }
        val sala = remember {
            vistaModelo {
                SalaViewModel(
                    PuertoSalaLocal(casos.catalogo, casos.cuentas, casos.abrirMesa, casos.abrirBarra),
                    ExtrasCaja(casos.gestion.consultarEmisor, casos.abrirCajon, casos.trabajos, casos.consultarClientes),
                )
            }
        }
        // Uno para la cuenta y los avisos de stock: marcan agotados con el mismo autor y el mismo permiso. Tras un giro,
        // los ViewModel retenidos siguen con el primero y este nuevo no se usa (no agarra la Activity).
        val puertoCuenta = remember {
            PuertoCuentaLocal(
                casos.catalogo, casos.cuentas,
                CasosCuenta(
                    casos.anadir, casos.anotar, casos.enviar, casos.marchar, casos.servir,
                    casos.precuenta, casos.anularLinea, casos.invitar, casos.anularCuenta,
                    casos.cambiarCantidad,
                ),
                casos.gestionCuenta,
                cadaMinuto(casos.reloj),
                quien = casos.sesionTablet,
                operador = casos.sesionTablet.operador,
            )
        }
        val cuenta = remember { vistaModelo { CuentaViewModel(puertoCuenta) } }
        val avisosStock = remember {
            vistaModelo {
                AvisosStockViewModel(
                    casos.gestion.consultarStock.observar(),
                    casos.gestion.consultarEscandallos.observar(),
                    puertoCuenta.observarCarta(),
                    puertoCuenta,
                )
            }
        }
        val caja = remember { vistaModelo { CajaViewModel(casos.caja) } }
        val cobro = remember { vistaModelo { CobroViewModel(casos.cuentas, casos.cobrar, casos.cobrarConTarjetaManual, casos.cobrosTarjeta, casos.resolverCobroTarjeta) } }
        val aCuenta = remember { vistaModelo { CobroACuentaViewModel(casos.consultarClientes, casos.cobrarACuenta, casos.altaClienteAlFiar) } }
        val ticket = remember { vistaModelo { TicketViewModel(casos.ventas, casos.emisores, casos.trabajos, casos.reimprimir, casos.numerosOperacion, casos.intentos) } }
        val tickets = remember { vistaModelo { TicketsViewModel(casos.tickets, RelojDelSistema.ZONA_BAR, casos.reimprimir, casos.sinImprimir, casos.reimprimirFallido, casos.turnos, casos.reimprimirCierre) } }
        val impresion = remember {
            vistaModelo {
                AvisosImpresionViewModel(
                    casos.salud, casos.impresoras, casos.ajustes, casos.catalogo, casos.trabajos, casos.sinImprimir,
                    casos.cola::reintentarAhora, casos.reimprimirFallido, cadaMinuto(casos.reloj), casos.reloj,
                )
            }
        }
        // El encargado identificado en la tablet entra en Gestión sin volver a escribir el PIN (spec §3).
        val gestion = remember { vistaModelo { GestionViewModel(casos.gestion, casos.sesionTablet::abrirGestion) } }
        val cartaGestion = remember {
            vistaModelo { CartaGestionViewModel(casos.gestion, cadaMinuto(casos.reloj), casos.webGestion.almacen.observar().map { it.activa }) }
        }
        val salaGestion = remember { vistaModelo { SalaGestionViewModel(casos.gestion) } }
        val calendarioGestion = remember { vistaModelo { CalendarioViewModel(casos.gestion) } }
        val registroGestion = remember { vistaModelo { RegistroViewModel(casos.gestion) } }
        val emisorGestion = remember { vistaModelo { EmisorGestionViewModel(casos.gestion) } }
        val impresorasGestion = remember { vistaModelo { ImpresorasGestionViewModel(casos.gestion) } }
        val personalGestion = remember { vistaModelo { PersonalGestionViewModel(casos.personal) } }
        val dispositivosGestion = remember { vistaModelo { DispositivosGestionViewModel(casos.dispositivos) } }
        val cajaGestion = remember { vistaModelo { CajaGestionViewModel(casos.gestion) } }
        val ventasCamarero = remember { vistaModelo { VentasCamareroViewModel(casos.gestion) } }
        val fichajes = remember { vistaModelo { FichajesViewModel(casos.gestion) } }
        val clientes = remember { vistaModelo { ClientesViewModel(casos.gestion) } }
        val stock = remember { vistaModelo { StockViewModel(casos.gestion) } }
        // El recuento y las mermas salen de la lista de stock, en la misma pestaña.
        val recuentoStock = remember { vistaModelo { RecuentoViewModel(casos.gestion) } }
        val mermasStock = remember { vistaModelo { MermasViewModel(casos.gestion) } }
        val fiscal = remember { vistaModelo { FiscalViewModel(casos.gestion) } }
        val copias = remember { vistaModelo { CopiasViewModel(casos.gestion) } }
        val tarjetaGestion = remember { vistaModelo { TarjetaGestionViewModel(casos.tarjetaGestion) } }
        val webGestion = remember { vistaModelo { WebGestionViewModel(casos.webGestion) } }
        // El diálogo de saldar es el mismo en la Sala («Cobrar fiado») y en Gestión › Clientes.
        val saldar = remember { vistaModelo { SaldarViewModel(casos.gestion.cuentasCliente, casos.gestion.saldarCliente, casos.detalleFiado, casos.imprimirDetalleFiado, RelojDelSistema.ZONA_BAR) } }
        val acceso = remember {
            vistaModelo {
                AccesoViewModel(
                    casos.sesionTablet, casos.personal.consultar, casos.ajustes, casos.gestion.almacen, casos.gestion.crearPin,
                    casos.personal.fichar, casos.personal.estadoFichaje, RelojDelSistema.ZONA_BAR,
                )
            }
        }
        // Una sola vez: la Sala escucha este flujo solo mientras se ve.
        val bateria = remember { casos.bateria.observar() }
        val zona = RelojDelSistema.ZONA_BAR

        val inicio = remember { vistaModelo { InicioViewModel(casos.inicio) } }
        val vistaInicio by inicio.estado.collectAsStateWithLifecycle()
        val esDemo by inicio.esDemo.collectAsStateWithLifecycle()
        val identificado by acceso.operador.collectAsStateWithLifecycle()
        val pinRepuesto by inicio.pinRepuesto.collectAsStateWithLifecycle()
        LaunchedEffect(pinRepuesto) { if (pinRepuesto) acceso.cargar() }
        // «Empezar de cero» acaba en los datos del bar, lo primero que hace falta; lo demás, en la Sala.
        val alEntrar = {
            navegacion.aLaSala()
            if (inicio.tocanDatosDelBar()) navegacion.ir(Destino.Gestion(Pestana.DATOS_BAR))
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (vistaInicio.preguntar) {
                    null -> Cargando()
                    // Una caja sin estrenar pregunta cómo empezar antes que nada.
                    true -> InicioPantalla(
                        inicio, copias,
                        alEmpezar = { acceso.elegir(SesionEncargado.ENCARGADO_ID) },
                        alCargarEjemplo = { acceso.cargar() },
                    )
                    // Sin nadie identificado (al arrancar, al cambiar de persona o tras el tiempo sin uso), «¿Quién eres?».
                    // Lo abierto sigue en la base; quien entra empieza en la Sala.
                    false -> TabletIdentificada(acceso, alEntrar = alEntrar) { operador ->
                        val permisos by acceso.permisos.collectAsStateWithLifecycle()
                        val destino by navegacion.actual.collectAsStateWithLifecycle()
                        val emisorVigente by sala.emisor.collectAsStateWithLifecycle()
                        var confirmandoVolver by rememberSaveable { mutableStateOf(false) }
                        // En la Sala atrás no hace nada: la caja no se cierra por un toque sin querer (para salir, «Salir»).
                        BackHandler {
                            when {
                                destino == Destino.Sala -> Unit
                                navegacion.enCuenta -> confirmandoVolver = true
                                else -> navegacion.volver()
                            }
                        }
                        if (confirmandoVolver) {
                            val v by cuenta.estado.collectAsStateWithLifecycle()
                            AlertDialog(
                                onDismissRequest = { confirmandoVolver = false },
                                title = { Text("¿Volver a la sala?") },
                                text = { if (v.pendientes > 0) Text("Hay ${v.pendientes} líneas sin enviar: se quedan guardadas en la cuenta.") },
                                confirmButton = {
                                    Button(onClick = {
                                        confirmandoVolver = false
                                        v.cuenta?.let { sala.elegirZona(it.zonaId) }
                                        navegacion.volver()
                                    }) { Text("Volver") }
                                },
                                dismissButton = { TextButton(onClick = { confirmandoVolver = false }) { Text("Seguir aquí") } },
                                modifier = Modifier.dialogoDeTablet(),
                            )
                        }

                        when (val d = destino) {
                            Destino.Sala -> SalaPantalla(
                                sala, caja, impresion, avisosStock, casos.infoServidor.estado, casos.reloj,
                                bateria = bateria,
                                operador = operador,
                                permisos = permisos,
                                alAbrirCuenta = { navegacion.ir(Destino.Cuenta(it)) },
                                alTickets = {
                                    tickets.entrar()
                                    navegacion.ir(Destino.Tickets)
                                },
                                alGestion = { navegacion.ir(Destino.Gestion()) },
                                alDatosFiscales = { navegacion.ir(Destino.Gestion(Pestana.DATOS_BAR)) },
                                alExportarCopia = { navegacion.ir(Destino.Gestion(Pestana.COPIAS, exportarCopia = true)) },
                                alCambiarPersona = acceso::cambiarPersona,
                                alFichar = { acceso.abrirFichar() },
                                // Todo está ya en la base: cerrar es como salir con «Atrás», sin forzar la detención. La sesión
                                // de la tablet se cierra antes: el servicio sigue vivo y al volver hay que decir quién eres.
                                alSalir = { acceso.cerrarApp(::finishAndRemoveTask) },
                                saldar = saldar,
                            )
                            Destino.Tickets -> TicketsPantalla(
                                tickets,
                                alVolver = navegacion::volver,
                                alAbrirTicket = { navegacion.ir(Destino.Ticket(it, deLaLista = true)) },
                                reimprimirCierres = permisos.ofrece(Permiso.REIMPRIMIR_Z),
                            )
                            is Destino.Gestion -> GestionPantalla(gestion, cartaGestion, salaGestion, calendarioGestion, registroGestion, emisorGestion, impresorasGestion, personalGestion, dispositivosGestion, cajaGestion, ventasCamarero, fichajes, clientes, stock, saldar, caja, recuentoStock, mermasStock, fiscal, copias, tarjetaGestion, webGestion, pestanaInicial = d.pestana ?: Pestana.CARTA, exportarCopia = d.exportarCopia, alVolver = navegacion::volver)
                            is Destino.Cuenta -> CuentaPantalla(
                                vm = cuenta,
                                impresion = impresion,
                                cuentaId = d.cuentaId,
                                alVolver = { confirmandoVolver = true },
                                alCobrar = { navegacion.ir(Destino.Cobro(it)) },
                                alAnulada = {
                                    cuenta.estado.value.cuenta?.let { sala.elegirZona(it.zonaId) }
                                    navegacion.aLaSala()
                                },
                            )
                            is Destino.Cobro -> CobroPantalla(
                                vm = cobro,
                                caja = caja,
                                aCuenta = aCuenta,
                                cuentaId = d.cuentaId,
                                alVolver = navegacion::volver,
                                alCobrado = { navegacion.desdeLaSala(Destino.Ticket(it)) },
                                ofreceCerrarCaja = permisos.ofrece(Permiso.CERRAR_CAJA),
                                // El cierre por pasos lo enseña la Sala, que comparte la caja.
                                alCerrarCaja = {
                                    caja.prepararCierre(puedeAnadir = permisos.sinPin(Permiso.COBRAR))
                                    navegacion.aLaSala()
                                },
                            )
                            is Destino.Ticket -> TicketPantalla(
                                vm = ticket,
                                ventaId = d.ventaId,
                                zona = zona,
                                alTerminar = if (d.deLaLista) navegacion::volver else navegacion::aLaSala,
                                textoTerminar = if (d.deLaLista) "Volver a los tickets" else "Volver a la sala",
                            )
                        }
                    }
                }
            }
            if (esDemo) BandaDemo(inicio, esEncargado = identificado?.rol == RolEmpleado.ENCARGADO)
            // Sale también desde el asistente, así que no va en la pantalla de cobro.
            val cobroSimulado by casos.simulador.pendiente.collectAsStateWithLifecycle()
            DatafonoSimuladoDialogo(cobroSimulado, casos.simulador::responder)
        }
    }
}
