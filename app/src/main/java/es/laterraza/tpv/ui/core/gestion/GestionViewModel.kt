package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.copias.ConsultarCopias
import es.laterraza.tpv.application.copias.DescartarCopia
import es.laterraza.tpv.application.copias.ExportarCopia
import es.laterraza.tpv.application.copias.FijarContrasenaCopias
import es.laterraza.tpv.application.copias.ImportarCopia
import es.laterraza.tpv.application.copias.LeerCopia
import es.laterraza.tpv.application.copias.PuedeImportar
import es.laterraza.tpv.application.copias.TomarResultadoImportar
import es.laterraza.tpv.application.fiscal.ComprobarCadenaFiscal
import es.laterraza.tpv.application.fiscal.ConsultarCadenaFiscal
import es.laterraza.tpv.application.gestion.CambiarAjustesCaja
import es.laterraza.tpv.application.gestion.CambiarAjustesPermisos
import es.laterraza.tpv.application.gestion.CambiarCierreGestion
import es.laterraza.tpv.application.gestion.CambiarNoDisponibles
import es.laterraza.tpv.application.gestion.CambiarPermisoAgotado
import es.laterraza.tpv.application.gestion.CambiarPin
import es.laterraza.tpv.application.gestion.ComprobarPin
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.DarDeBajaFamilia
import es.laterraza.tpv.application.gestion.DarDeBajaPlato
import es.laterraza.tpv.application.gestion.DejarDeOfrecer
import es.laterraza.tpv.application.gestion.ExportarCarta
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.application.gestion.GuardarFamilia
import es.laterraza.tpv.application.gestion.GuardarFranja
import es.laterraza.tpv.application.gestion.GuardarPlato
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.OfrecerHoy
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.gestion.RecuperarFamilia
import es.laterraza.tpv.application.gestion.GuardarNombreFormato
import es.laterraza.tpv.application.gestion.MoverNombreFormato
import es.laterraza.tpv.application.gestion.DarDeBajaNombreFormato
import es.laterraza.tpv.application.gestion.RecuperarNombreFormato
import es.laterraza.tpv.application.gestion.GuardarPase
import es.laterraza.tpv.application.gestion.MoverPase
import es.laterraza.tpv.application.gestion.DarDeBajaPase
import es.laterraza.tpv.application.gestion.RecuperarPase
import es.laterraza.tpv.application.gestion.RecuperarPlato
import es.laterraza.tpv.application.gestion.BajaMesa
import es.laterraza.tpv.application.gestion.BajaZona
import es.laterraza.tpv.application.gestion.CrearSerieMesas
import es.laterraza.tpv.application.gestion.GuardarMesa
import es.laterraza.tpv.application.gestion.GuardarZona
import es.laterraza.tpv.application.gestion.OrdenarMesa
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.application.caja.VentasPorCamarero
import es.laterraza.tpv.application.personal.observarAjustesPermisos
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.AnadirTramo
import es.laterraza.tpv.application.personal.AnularTramo
import es.laterraza.tpv.application.personal.ConsultarTramos
import es.laterraza.tpv.application.personal.CorregirTramo
import es.laterraza.tpv.application.personal.ExportarFichajes
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.MARGEN_RELOJ_MS
import es.laterraza.tpv.application.gestion.OrdenarZona
import es.laterraza.tpv.application.gestion.RecuperarMesa
import es.laterraza.tpv.application.gestion.RecuperarZona
import es.laterraza.tpv.application.cuenta.AltaCliente
import es.laterraza.tpv.application.cuenta.BajaCliente
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.RecuperarCliente
import es.laterraza.tpv.application.cuenta.RenombrarCliente
import es.laterraza.tpv.application.cuenta.AnonimizarCliente
import es.laterraza.tpv.application.cuenta.ReimprimirJustificante
import es.laterraza.tpv.application.cuenta.SaldarCliente
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.impresion.BajaImpresora
import es.laterraza.tpv.application.impresion.ConsultarImpresoras
import es.laterraza.tpv.application.impresion.ElegirImpresoraCaja
import es.laterraza.tpv.application.impresion.ElegirImpresorasPuesto
import es.laterraza.tpv.application.impresion.GuardarImpresora
import es.laterraza.tpv.application.impresion.ImprimirPrueba
import es.laterraza.tpv.application.impresion.RecuperarImpresora
import es.laterraza.tpv.application.inventario.AbrirRecuento
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.inventario.AnotarRecuento
import es.laterraza.tpv.application.inventario.ConfirmarRecuento
import es.laterraza.tpv.application.inventario.ConsultarRecuentos
import es.laterraza.tpv.application.inventario.DescartarRecuento
import es.laterraza.tpv.application.inventario.DiferenciasRecuento
import es.laterraza.tpv.application.inventario.InformeDeMermas
import es.laterraza.tpv.application.inventario.MermaDeStock
import es.laterraza.tpv.application.inventario.BajaProductoStock
import es.laterraza.tpv.application.inventario.AltaMaestroStock
import es.laterraza.tpv.application.inventario.BajaMaestroStock
import es.laterraza.tpv.application.inventario.CambiarProductoStock
import es.laterraza.tpv.application.inventario.ConsultarEscandallos
import es.laterraza.tpv.application.inventario.ConsultarStock
import es.laterraza.tpv.application.inventario.ConsultarElaboracion
import es.laterraza.tpv.application.inventario.CorregirStock
import es.laterraza.tpv.application.inventario.DeshacerLote
import es.laterraza.tpv.application.inventario.Elaborar
import es.laterraza.tpv.application.inventario.EntradaDeMercancia
import es.laterraza.tpv.application.inventario.ImportarGeneros
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.inventario.OrdenarMaestroStock
import es.laterraza.tpv.application.inventario.PrevisualizarGeneros
import es.laterraza.tpv.application.inventario.RecuperarMaestroStock
import es.laterraza.tpv.application.inventario.RecuperarProductoStock
import es.laterraza.tpv.application.inventario.RenombrarMaestroStock
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Todo lo que necesita Gestión. Hilt lo construye; las pruebas, a mano. */
class CasosGestion @Inject constructor(
    val almacen: AlmacenPin,
    val sesion: SesionEncargado,
    val crearPin: CrearPin,
    val comprobarPin: ComprobarPin,
    val cambiarPin: CambiarPin,
    val gestionCarta: GestionCartaRepository,
    val guardarPlato: GuardarPlato,
    val darDeBajaPlato: DarDeBajaPlato,
    val recuperarPlato: RecuperarPlato,
    val guardarFamilia: GuardarFamilia,
    val darDeBajaFamilia: DarDeBajaFamilia,
    val recuperarFamilia: RecuperarFamilia,
    val guardarNombreFormato: GuardarNombreFormato,
    val moverNombreFormato: MoverNombreFormato,
    val darDeBajaNombreFormato: DarDeBajaNombreFormato,
    val recuperarNombreFormato: RecuperarNombreFormato,
    val guardarPase: GuardarPase,
    val moverPase: MoverPase,
    val darDeBajaPase: DarDeBajaPase,
    val recuperarPase: RecuperarPase,
    val gestionSala: GestionSalaRepository,
    val guardarZona: GuardarZona,
    val ordenarZona: OrdenarZona,
    val bajaZona: BajaZona,
    val recuperarZona: RecuperarZona,
    val guardarMesa: GuardarMesa,
    val crearSerieMesas: CrearSerieMesas,
    val ordenarMesa: OrdenarMesa,
    val bajaMesa: BajaMesa,
    val recuperarMesa: RecuperarMesa,
    val calendario: CalendarioRepository,
    val ajustes: AjustesRepository,
    val guardarFranja: GuardarFranja,
    val cambiarNoDisponibles: CambiarNoDisponibles,
    val cambiarPermisoAgotado: CambiarPermisoAgotado,
    val cambiarCierreGestion: CambiarCierreGestion,
    val agotados: AgotadosRepository,
    val marcarAgotado: MarcarAgotado,
    val quitarAgotado: QuitarAgotado,
    val ofertas: OfertasRepository,
    val ofrecerHoy: OfrecerHoy,
    val dejarDeOfrecer: DejarDeOfrecer,
    val ventas: SaleRepository,
    val reloj: Clock,
    val auditoria: AuditLog,
    val zona: ZoneId,
    val consultarEmisor: ConsultarEmisor,
    val guardarEmisor: GuardarEmisor,
    val consultarImpresoras: ConsultarImpresoras,
    val guardarImpresora: GuardarImpresora,
    val bajaImpresora: BajaImpresora,
    val recuperarImpresora: RecuperarImpresora,
    val elegirImpresoraCaja: ElegirImpresoraCaja,
    val imprimirPrueba: ImprimirPrueba,
    val elegirImpresorasPuesto: ElegirImpresorasPuesto,
    val empleados: EmpleadosRepository,
    val dispositivos: DispositivosRepository,
    val cambiarAjustesCaja: CambiarAjustesCaja,
    val cambiarAjustesPermisos: CambiarAjustesPermisos,
    val ventasPorCamarero: VentasPorCamarero,
    val jornada: JornadaDeNegocio,
    val consultarTramos: ConsultarTramos,
    val corregirTramo: CorregirTramo,
    val anularTramo: AnularTramo,
    val anadirTramo: AnadirTramo,
    val exportarFichajes: ExportarFichajes,
    val exportarCarta: ExportarCarta,
    val altaCliente: AltaCliente,
    val consultarClientes: ConsultarClientes,
    val saldarCliente: SaldarCliente,
    val bajaCliente: BajaCliente,
    val recuperarCliente: RecuperarCliente,
    val renombrarCliente: RenombrarCliente,
    val anonimizarCliente: AnonimizarCliente,
    val reimprimirJustificante: ReimprimirJustificante,
    val cuentasCliente: CuentasClienteRepository,
    val stock: StockRepository,
    val maestrosStock: MaestrosStockRepository,
    val altaMaestroStock: AltaMaestroStock,
    val renombrarMaestroStock: RenombrarMaestroStock,
    val bajaMaestroStock: BajaMaestroStock,
    val recuperarMaestroStock: RecuperarMaestroStock,
    val ordenarMaestroStock: OrdenarMaestroStock,
    val altaProductoStock: AltaProductoStock,
    val cambiarProductoStock: CambiarProductoStock,
    val bajaProductoStock: BajaProductoStock,
    val recuperarProductoStock: RecuperarProductoStock,
    val entradaDeMercancia: EntradaDeMercancia,
    val corregirStock: CorregirStock,
    val elaborar: Elaborar,
    val deshacerLote: DeshacerLote,
    val consultarElaboracion: ConsultarElaboracion,
    val consultarStock: ConsultarStock,
    val consultarEscandallos: ConsultarEscandallos,
    val mermaDeStock: MermaDeStock,
    val abrirRecuento: AbrirRecuento,
    val anotarRecuento: AnotarRecuento,
    val descartarRecuento: DescartarRecuento,
    val diferenciasRecuento: DiferenciasRecuento,
    val confirmarRecuento: ConfirmarRecuento,
    val consultarRecuentos: ConsultarRecuentos,
    val informeDeMermas: InformeDeMermas,
    val previsualizarGeneros: PrevisualizarGeneros,
    val importarGeneros: ImportarGeneros,
    val consultarCadenaFiscal: ConsultarCadenaFiscal,
    val comprobarCadenaFiscal: ComprobarCadenaFiscal,
    val consultarCopias: ConsultarCopias,
    val fijarContrasenaCopias: FijarContrasenaCopias,
    val exportarCopia: ExportarCopia,
    val puedeImportar: PuedeImportar,
    val leerCopia: LeerCopia,
    val importarCopia: ImportarCopia,
    val descartarCopia: DescartarCopia,
    val tomarResultadoImportar: TomarResultadoImportar,
)

enum class PasoPin { CARGANDO, CREAR, PEDIR, DENTRO }

/**
 * La puerta de Gestión: crear o pedir el PIN, y vigilar que la sesión no lleve demasiado sin uso.
 * [encargadoEnTablet] abre la sesión sin PIN si el encargado está identificado en la tablet (spec §3) y dice si
 * lo ha hecho; mientras siga identificado, Gestión no le vuelve a pedir el PIN.
 */
class GestionViewModel(
    private val casos: CasosGestion,
    private val encargadoEnTablet: () -> Boolean = { false },
) : VistaModeloBase() {

    private val _paso = MutableStateFlow(PasoPin.CARGANDO)
    val paso: StateFlow<PasoPin> = _paso.asStateFlow()

    private val _erroresPin = MutableStateFlow<List<ErrorCampo>>(emptyList())
    val erroresPin: StateFlow<List<ErrorCampo>> = _erroresPin.asStateFlow()

    private val _verificando = MutableStateFlow(false)

    /** Hay un PIN en marcha de crear o comprobar: la pantalla deshabilita el botón. */
    val verificando: StateFlow<Boolean> = _verificando.asStateFlow()

    private val _avisoReloj = MutableStateFlow<String?>(null)

    /** Aviso si la hora de la tablet va por detrás de la última venta; null si todo está bien. */
    val avisoReloj: StateFlow<String?> = _avisoReloj.asStateFlow()

    /** Si la hora de la tablet va por detrás de la última venta, algo pasa con el reloj (especificación, §5). */
    fun revisarReloj() = lanzar {
        val ultima = casos.ventas.ultimaVentaTs()
        val ahora = casos.reloj.ahora()
        _avisoReloj.value = if (ultima != null && ahora < ultima - MARGEN_RELOJ_MS) {
            val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            val cuando = Instant.ofEpochMilli(ultima).atZone(casos.zona).format(formato)
            val hoy = Instant.ofEpochMilli(ahora).atZone(casos.zona).format(formato)
            "La hora de la tablet es anterior a la última venta ($cuando); la tablet marca $hoy. Revisa la fecha y la hora."
        } else null
    }

    /** «Cerrar Gestión tras … sin uso», en minutos; la sesión toma el valor guardado en cuanto se lee. */
    val minutosCierre: StateFlow<Int> = casos.ajustes.observar(Ajuste.CIERRE_GESTION_MIN)
        .map { SesionEncargado.minutosDe(it) }
        .onEach(casos.sesion::fijarMinutos)
        .stateIn(viewModelScope, SharingStarted.Eagerly, casos.sesion.minutos())

    fun cambiarCierre(minutos: Int) = lanzar { casos.cambiarCierreGestion(minutos) }

    init {
        reabrir()
        // Si la sesión deja de estar activa (salir, caducar) estando dentro, vuelve a pedir el PIN.
        viewModelScope.launch {
            casos.sesion.estaActiva.collect { activa ->
                if (!activa && _paso.value == PasoPin.DENTRO) _paso.value = pasoInicial()
            }
        }
    }

    /**
     * Sin PIN creado el paso es siempre CREAR, nunca PEDIR: `ComprobarPin` no mira si hay
     * uno, así que esta es la barrera.
     */
    private suspend fun pasoInicial(): PasoPin = when {
        casos.sesion.activa() -> PasoPin.DENTRO
        encargadoEnTablet() -> PasoPin.DENTRO
        casos.almacen.hayPin() -> PasoPin.PEDIR
        else -> PasoPin.CREAR
    }

    /** Al entrar otra vez en Gestión: el ViewModel vive tanto como la actividad. */
    fun reabrir() {
        _erroresPin.value = emptyList()
        // Sin sesión viva no se enseña nada de dentro mientras se averigua el paso.
        if (!casos.sesion.activa()) _paso.value = PasoPin.CARGANDO
        lanzar { _paso.value = pasoInicial() }
        revisarReloj()
    }

    /** Una sola verificación a la vez, siempre fuera del hilo principal (el almacén se encarga del hilo de fondo). */
    private fun conBotonOcupado(bloque: suspend () -> Unit) {
        if (!_verificando.compareAndSet(expect = false, update = true)) return
        lanzar {
            try {
                bloque()
            } finally {
                _verificando.value = false
            }
        }
    }

    fun crear(pin: String, repetido: String) = conBotonOcupado {
        if (casos.almacen.hayPin()) { // ya lo creó otra pantalla: ahora toca pedirlo
            _paso.value = PasoPin.PEDIR
            return@conBotonOcupado
        }
        try {
            casos.crearPin(pin, repetido)
            _erroresPin.value = emptyList()
            _paso.value = PasoPin.DENTRO
        } catch (e: ErrorCuenta.DatosNoValidos) {
            _erroresPin.value = e.errores
        }
    }

    fun entrar(pin: String) = conBotonOcupado {
        if (!casos.almacen.hayPin()) { // PIN borrado por adb mientras tanto: hay que crear uno
            _paso.value = PasoPin.CREAR
            return@conBotonOcupado
        }
        casos.comprobarPin(pin)
        _erroresPin.value = emptyList()
        _paso.value = PasoPin.DENTRO
    }

    /** Cada toque en Gestión alarga la sesión; si ya había caducado, pide el PIN en ese mismo momento. */
    fun tocar() {
        casos.sesion.tocar()
        comprobarSesion()
    }

    /** La pantalla lo llama cada pocos segundos: si la sesión caducó, vuelve a pedir el PIN. */
    fun comprobarSesion() {
        if (_paso.value != PasoPin.DENTRO || casos.sesion.activa()) return
        viewModelScope.launch { _paso.value = pasoInicial() }
    }

    /** «Los camareros pueden marcar agotado»; el ajuste de partida es sí; sin valor cuenta como no, igual que al marcar. */
    val camarerosMarcanAgotado: StateFlow<Boolean> = casos.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO)
        .map { it == "1" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun cambiarPermiso(permitido: Boolean) = lanzar { casos.cambiarPermisoAgotado(permitido) }

    /** «Los camareros pueden cobrar» y «… abrir el cajón sin cobrar»; sin valor guardado, los dos encendidos. */
    val ajustesPermisos: StateFlow<AjustesPermisos> = casos.ajustes.observarAjustesPermisos()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AjustesPermisos(camarerosCobran = true, camarerosAbrenCajon = true))

    fun cambiarCamarerosCobran(si: Boolean) = lanzar { casos.cambiarAjustesPermisos.camarerosCobran(si) }

    fun cambiarCamarerosAbrenCajon(si: Boolean) = lanzar { casos.cambiarAjustesPermisos.camarerosAbrenCajon(si) }

    /** «Cerrar la sesión de la tablet tras», en minutos; la sesión abierta lo usa en cuanto se cambia. */
    val minutosSesionTablet: StateFlow<Int> = casos.ajustes.observar(Ajuste.MINUTOS_SESION_TABLET)
        .map { SesionTablet.minutosDe(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SesionTablet.MINUTOS_POR_DEFECTO)

    fun cambiarMinutosSesionTablet(minutos: Int) = lanzar { casos.cambiarAjustesPermisos.minutosSesionTablet(minutos) }

    private val _pinCambiado = MutableStateFlow(0)

    /** Sube en uno cada vez que el PIN se cambia bien: la ficha de «Cambiar PIN» se cierra con ello. */
    val pinCambiado: StateFlow<Int> = _pinCambiado.asStateFlow()

    /** Los errores de formato salen en los campos; PIN incorrecto o bloqueo, por el mensaje de siempre. */
    fun cambiarPin(actual: String, nuevo: String, repetido: String) = conBotonOcupado {
        try {
            casos.cambiarPin(actual, nuevo, repetido)
            _erroresPin.value = emptyList()
            _pinCambiado.value += 1
        } catch (e: ErrorCuenta.DatosNoValidos) {
            _erroresPin.value = e.errores
        }
    }

    /** Al abrir o cerrar la ficha de «Cambiar PIN» no quedan errores de la vez anterior. */
    fun limpiarErroresPin() { _erroresPin.value = emptyList() }

    fun salir() = casos.sesion.cerrar()
}
