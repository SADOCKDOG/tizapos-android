package es.laterraza.tpv.ui.core.acceso

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.EstadoFichaje
import es.laterraza.tpv.application.personal.Fichar
import es.laterraza.tpv.application.personal.MotivoSalidaTablet
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.application.personal.observarAjustesPermisos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.Decision
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.decidir
import es.laterraza.tpv.domain.personal.esEncargado
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lo que la pantalla ofrece a quien está en la tablet: la tabla del §5 con los interruptores. Sin nadie
 * identificado ([rol] null) no se ofrece nada. Lo «No» no se enseña; lo «Con PIN» pide el del encargado.
 */
data class PermisosOperador(val rol: RolEmpleado?, val ajustes: AjustesPermisos = AjustesPermisos(true, true)) {
    fun decision(permiso: Permiso): Decision = rol?.let { decidir(it, permiso, ajustes) } ?: Decision.NO
    fun ofrece(permiso: Permiso): Boolean = decision(permiso) != Decision.NO
    fun pidePin(permiso: Permiso): Boolean = decision(permiso) == Decision.CON_PIN

    /** Lo puede hacer sin el PIN del encargado (lo que no se pide a mitad de otro paso, como el cierre). */
    fun sinPin(permiso: Permiso): Boolean = decision(permiso) == Decision.SI

    companion object {
        val NADIE = PermisosOperador(null)
        val ENCARGADO = PermisosOperador(RolEmpleado.ENCARGADO)
        val CAMARERO = PermisosOperador(RolEmpleado.CAMARERO)
    }
}

/** «¿Quién eres?»: los empleados activos (id y nombre), el elegido y el PIN a medias. */
data class EstadoAcceso(
    val empleados: List<Pair<String, String>> = emptyList(),
    val elegido: String? = null,
    val pin: String = "",
    val error: String? = null,
    val entrando: Boolean = false,
    /** Aún no hay PIN del encargado: al elegirle, se crea en vez de pedirlo. */
    val faltaPinEncargado: Boolean = false,
) {
    override fun toString() = "EstadoAcceso(empleados=${empleados.size}, elegido=$elegido, pin=***, error=$error, entrando=$entrando)"
}

/**
 * «Fichar» (spec §3): quien puede fichar (id y nombre), el elegido, su PIN a medias y, al terminar, el mensaje
 * ([hecho]) con el aviso de una salida de otra jornada sin fichar ([salidaPendiente]).
 */
data class EstadoFicharUi(
    val empleados: List<Pair<String, String>> = emptyList(),
    val elegido: String? = null,
    val pin: String = "",
    val error: String? = null,
    val fichando: Boolean = false,
    /** La hora («12:03») de la entrada del tramo abierto del elegido, o null si no tiene ninguno. */
    val abiertoDesde: String? = null,
    val hecho: String? = null,
    val salidaPendiente: String? = null,
) {
    /** «Fichar entrada» o, con un tramo abierto, «Fichar salida · desde las 12:03». */
    fun textoBoton(): String = abiertoDesde?.let { "Fichar salida · desde las $it" } ?: "Fichar entrada"

    override fun toString() =
        "EstadoFicharUi(empleados=${empleados.size}, elegido=$elegido, pin=***, error=$error, fichando=$fichando, hecho=$hecho)"
}

private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val DIA = DateTimeFormatter.ofPattern("dd/MM")

/**
 * La sesión de la tablet en pantalla (spec §3): quién eres, cambiar de persona, los toques que la alargan y
 * la caducidad. Con nadie identificado se vuelve a pedir; lo abierto sigue en la base.
 */
class AccesoViewModel(
    private val sesion: SesionTablet,
    private val empleados: ConsultarEmpleados,
    ajustes: AjustesRepository,
    private val almacen: AlmacenPin,
    private val crearPin: CrearPin,
    private val ficharCon: Fichar,
    private val estadoFichaje: EstadoFichaje,
    private val zona: ZoneId,
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(EstadoAcceso())
    val estado: StateFlow<EstadoAcceso> = _estado.asStateFlow()

    private val _erroresPin = MutableStateFlow<List<ErrorCampo>>(emptyList())

    /** Los errores al crear el PIN del encargado, por campo. */
    val erroresPin: StateFlow<List<ErrorCampo>> = _erroresPin.asStateFlow()

    private val _fichar = MutableStateFlow<EstadoFicharUi?>(null)

    /** El diálogo de «Fichar», o null si está cerrado. */
    val fichar: StateFlow<EstadoFicharUi?> = _fichar.asStateFlow()

    private val _avisoSinFichar = MutableStateFlow(false)

    /** Un camarero acaba de entrar sin un tramo abierto: «No has fichado la entrada». Nunca para el encargado. */
    val avisoSinFichar: StateFlow<Boolean> = _avisoSinFichar.asStateFlow()

    /** Quien está; null pide «¿Quién eres?». */
    val operador: StateFlow<Operador?> = sesion.operador

    val permisos: StateFlow<PermisosOperador> = combine(sesion.operador, ajustes.observarAjustesPermisos()) { op, interruptores ->
        PermisosOperador(op?.rol, interruptores)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PermisosOperador.NADIE)

    init {
        // Cada vez que no queda nadie (al arrancar, al salir, al caducar) se vuelve a leer la lista.
        viewModelScope.launch {
            sesion.operador.collect {
                if (it == null) {
                    _avisoSinFichar.value = false
                    cargar()
                }
            }
        }
    }

    /** Lee los empleados activos y si ya hay PIN del encargado; empieza sin nadie elegido. */
    fun cargar() = lanzar {
        val lista = empleados.activos().map { it.id to it.nombre }
        _erroresPin.value = emptyList()
        _estado.value = EstadoAcceso(lista, faltaPinEncargado = !almacen.hayPin())
    }

    fun elegir(id: String) {
        _estado.value = _estado.value.copy(elegido = id, pin = "", error = null)
        _erroresPin.value = emptyList()
    }

    fun teclear(cifra: Char) {
        val v = _estado.value
        if (v.entrando || !cifra.isDigit() || v.pin.length >= ReglasPin.MAXIMO) return
        _estado.value = v.copy(pin = v.pin + cifra, error = null)
    }

    fun borrar() {
        val v = _estado.value
        _estado.value = v.copy(pin = v.pin.dropLast(1))
    }

    /** Comprueba el PIN y entra; [alEntrar] lleva a la Sala. Un fallo queda en pantalla con el PIN vacío. */
    fun entrar(alEntrar: () -> Unit) {
        val v = _estado.value
        val id = v.elegido ?: return
        if (v.entrando || v.pin.length < ReglasPin.MINIMO) return
        // El PIN sale del estado en cuanto se envía, salga bien o mal.
        _estado.value = v.copy(pin = "", error = null, entrando = true)
        lanzar {
            val op = try {
                sesion.entrar(id, v.pin)
            } catch (e: ErrorCuenta) {
                _estado.value = _estado.value.copy(error = e.message)
                return@lanzar
            } finally {
                _estado.value = _estado.value.copy(entrando = false)
            }
            alEntrar()
            // Fichar y trabajar son independientes: el aviso no impide entrar (spec §3).
            if (!esEncargado(op.empleadoId)) _avisoSinFichar.value = estadoFichaje(op.empleadoId) == null
        }
    }

    /**
     * La primera vez, sin PIN del encargado: lo crea (como hacía Gestión) y entra con él. Los errores de
     * formato quedan en [erroresPin].
     */
    fun crearPinEncargado(pin: String, repetido: String, alEntrar: () -> Unit) {
        val v = _estado.value
        if (v.entrando) return
        _estado.value = v.copy(entrando = true, error = null)
        lanzar {
            try {
                crearPin(pin, repetido)
                _erroresPin.value = emptyList()
                _estado.value = _estado.value.copy(faltaPinEncargado = false)
                sesion.entrar(SesionEncargado.ENCARGADO_ID, pin)
            } catch (e: ErrorCuenta.DatosNoValidos) {
                _erroresPin.value = e.errores
                return@lanzar
            } catch (e: ErrorCuenta) {
                _estado.value = _estado.value.copy(error = e.message)
                return@lanzar
            } finally {
                _estado.value = _estado.value.copy(entrando = false)
            }
            alEntrar()
        }
    }

    /** «Fichar», desde «¿Quién eres?» o desde la Sala: la lista de quien puede fichar, con [elegido] ya marcado. */
    fun abrirFichar(elegido: String? = null) = lanzar {
        val lista = empleados.puedenFichar().map { it.id to it.nombre }
        _fichar.value = EstadoFicharUi(lista)
        elegido?.takeIf { id -> lista.any { it.first == id } }?.let(::elegirFichar)
    }

    /** Elige quién ficha y mira si tiene un tramo abierto, para el texto del botón. */
    fun elegirFichar(id: String) {
        val f = _fichar.value ?: return
        if (f.fichando || f.hecho != null) return
        _fichar.value = f.copy(elegido = id, pin = "", error = null, abiertoDesde = null)
        lanzar {
            val desde = estadoFichaje(id)?.let { hora(it.entrada) }
            // Si entretanto se eligió a otro, su estado no se pisa.
            _fichar.update { it?.takeIf { a -> a.elegido == id && a.hecho == null }?.copy(abiertoDesde = desde) ?: it }
        }
    }

    fun teclearFichar(cifra: Char) {
        val f = _fichar.value ?: return
        if (f.fichando || f.hecho != null || !cifra.isDigit() || f.pin.length >= ReglasPin.MAXIMO) return
        _fichar.value = f.copy(pin = f.pin + cifra, error = null)
    }

    fun borrarFichar() {
        val f = _fichar.value ?: return
        if (f.fichando || f.hecho != null) return
        _fichar.value = f.copy(pin = f.pin.dropLast(1))
    }

    /**
     * Ficha la entrada o la salida con el PIN, sin abrir la sesión. Bien, deja el mensaje en [EstadoFicharUi.hecho];
     * mal, el error en pantalla con el PIN vacío (el PIN incorrecto y el bloqueo, como al entrar). Quien ha quedado
     * fuera de su vigencia con la lista abierta sale de ella con el motivo.
     */
    fun confirmarFichar() {
        val f = _fichar.value ?: return
        val id = f.elegido ?: return
        if (f.fichando || f.hecho != null || f.pin.length < ReglasPin.MINIMO) return
        val nombre = f.empleados.firstOrNull { it.first == id }?.second.orEmpty().uppercase()
        // El PIN sale del estado en cuanto se envía, salga bien o mal.
        _fichar.value = f.copy(pin = "", error = null, fichando = true)
        lanzar {
            try {
                val r = ficharCon(id, f.pin)
                val hora = hora(if (r.esEntrada) r.tramo.entrada else r.tramo.salida ?: r.tramo.entrada)
                val texto = (if (r.esEntrada) "Entrada" else "Salida") + " fichada a las $hora · $nombre"
                val pendiente = r.salidaPendiente?.let { "Tu salida del ${it.format(DIA)} quedó sin fichar: díselo al encargado" }
                _fichar.update { it?.copy(hecho = texto, salidaPendiente = pendiente) }
            } catch (e: ErrorCuenta.NoEncontrado) {
                // Fichar da lo mismo para una baja que para una vigencia vencida; la lista solo tenía gente vigente.
                val lista = empleados.puedenFichar().map { it.id to it.nombre }
                _fichar.update {
                    it?.copy(empleados = lista, elegido = null, abiertoDesde = null, error = "$nombre no está en sus fechas de trabajo")
                }
            } catch (e: ErrorCuenta) {
                _fichar.update { it?.copy(error = e.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La pantalla de acceso no enseña `mensaje`: el fallo se ve en el diálogo y [lanzar] lo registra.
                _fichar.update { it?.copy(error = MENSAJE_FALLO_INESPERADO) }
                throw e
            } finally {
                _fichar.update { it?.copy(fichando = false) }
            }
        }
    }

    /** Cierra «Fichar» (al cancelar o pasados unos segundos del mensaje): se vuelve a donde se estaba. */
    fun cerrarFichar() {
        _fichar.value = null
    }

    /** «Fichar ahora» desde el aviso: abre Fichar con quien acaba de entrar ya elegido. */
    fun ficharAhora() {
        _avisoSinFichar.value = false
        abrirFichar(sesion.operador.value?.empleadoId)
    }

    fun seguirSinFichar() {
        _avisoSinFichar.value = false
    }

    private fun hora(ts: Long): String = Instant.ofEpochMilli(ts).atZone(zona).format(HORA)

    /** «Cambiar de persona»: cierra la sesión y vuelve a «¿Quién eres?». */
    fun cambiarPersona() = lanzar { sesion.salir(MotivoSalidaTablet.CAMBIO) }

    /**
     * «Salir» del TPV: cierra la sesión y luego la app ([alCerrar]). El servicio sigue en marcha y la sesión vive
     * en memoria: sin cerrarla, al volver a abrir la app se entraría a nombre del anterior. Se cierra la app
     * aunque fallara anotar la salida.
     */
    fun cerrarApp(alCerrar: () -> Unit) = lanzar {
        try {
            sesion.salir(MotivoSalidaTablet.SALIDA)
        } finally {
            alCerrar()
        }
    }

    /**
     * Cada toque en la tablet alarga la sesión. Con el tiempo ya pasado no la alarga: la cierra al momento
     * (vuelve «¿Quién eres?») y devuelve false para que el toque no llegue a lo de debajo.
     */
    fun tocar(): Boolean = sesion.tocar().also { if (!it) comprobar() }

    /** Si ha caducado, la cierra: la pantalla vuelve a «¿Quién eres?». */
    fun comprobar() = lanzar { sesion.comprobar() }

    fun retener() = sesion.retener()

    /** Al cerrar un diálogo o salir del cobro con el tiempo ya pasado, la sesión se cierra al momento. */
    fun soltar() {
        sesion.soltar()
        comprobar()
    }
}
