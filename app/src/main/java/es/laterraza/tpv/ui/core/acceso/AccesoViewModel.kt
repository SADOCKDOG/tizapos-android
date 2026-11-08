package es.laterraza.tpv.ui.core.acceso

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.ConsultarEmpleados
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
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Lo que la pantalla ofrece a quien está en la tablet: la tabla del §5 con los interruptores. Sin nadie
 * identificado ([rol] null) no se ofrece nada. Lo «No» no se enseña; lo «Con PIN» pide el del encargado.
 */
data class PermisosOperador(val rol: RolEmpleado?, val ajustes: AjustesPermisos = AjustesPermisos(true, true)) {
    fun decision(permiso: Permiso): Decision = rol?.let { decidir(it, permiso, ajustes) } ?: Decision.NO
    fun ofrece(permiso: Permiso): Boolean = decision(permiso) != Decision.NO
    fun pidePin(permiso: Permiso): Boolean = decision(permiso) == Decision.CON_PIN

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
 * La sesión de la tablet en pantalla (spec §3): quién eres, cambiar de persona, los toques que la alargan y
 * la caducidad. Con nadie identificado se vuelve a pedir; lo abierto sigue en la base.
 */
class AccesoViewModel(
    private val sesion: SesionTablet,
    private val empleados: ConsultarEmpleados,
    ajustes: AjustesRepository,
    private val almacen: AlmacenPin,
    private val crearPin: CrearPin,
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(EstadoAcceso())
    val estado: StateFlow<EstadoAcceso> = _estado.asStateFlow()

    private val _erroresPin = MutableStateFlow<List<ErrorCampo>>(emptyList())

    /** Los errores al crear el PIN del encargado, por campo. */
    val erroresPin: StateFlow<List<ErrorCampo>> = _erroresPin.asStateFlow()

    /** Quien está; null pide «¿Quién eres?». */
    val operador: StateFlow<Operador?> = sesion.operador

    val permisos: StateFlow<PermisosOperador> = combine(sesion.operador, ajustes.observarAjustesPermisos()) { op, interruptores ->
        PermisosOperador(op?.rol, interruptores)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PermisosOperador.NADIE)

    init {
        // Cada vez que no queda nadie (al arrancar, al salir, al caducar) se vuelve a leer la lista.
        viewModelScope.launch {
            sesion.operador.collect { if (it == null) cargar() }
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
            try {
                sesion.entrar(id, v.pin)
            } catch (e: ErrorCuenta) {
                _estado.value = _estado.value.copy(error = e.message)
                return@lanzar
            } finally {
                _estado.value = _estado.value.copy(entrando = false)
            }
            alEntrar()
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
