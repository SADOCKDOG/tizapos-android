package es.laterraza.tpv.ui.comandera

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.lan.VIGENCIA_EMPAREJAMIENTO_MS
import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PasoComandera {
    data object Cargando : PasoComandera
    data object Emparejar : PasoComandera

    /** El QR y la IP de la caja no salen en el texto del estado (registros, depuración). */
    data class Esperando(val qr: DatosQr, val solicitudId: String, val reintentando: Boolean = false) : PasoComandera {
        override fun toString() = "Esperando(qr=***, solicitudId=$solicitudId, reintentando=$reintentando)"
    }

    /** El PIN no sale en el texto del estado. */
    data class QuienEres(
        val empleados: List<EmpleadoDto>,
        val elegido: String?,
        val pin: String = "",
        val error: String? = null,
        val entrando: Boolean = false,
    ) : PasoComandera {
        override fun toString() = "QuienEres(empleados=${empleados.size}, elegido=$elegido, pin=***, error=$error, entrando=$entrando)"
    }

    data class Inicio(val sesion: SesionDto, val conectado: Boolean = true) : PasoComandera
}

/**
 * La comandera de la entrega 1: emparejar, identificarse y saber si hay conexión (spec §7.3).
 * [io] es donde se hace la E/S del almacén (disco y Keystore); en las pruebas es el mismo dispositivo de pruebas.
 */
class ComanderaViewModel(
    private val servicio: ServicioComandera,
    private val modelo: String,
    private val esperaMs: Long = 2_000L,
    private val comprobarMs: Long = 30_000L,
    private val vigenciaMs: Long = VIGENCIA_EMPAREJAMIENTO_MS,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /**
     * Borra lo que el móvil guarda de esa caja además del emparejamiento: los borradores.
     * Se llama en [io], justo después de olvidar el emparejamiento.
     */
    private val alOlvidar: suspend () -> Unit = {},
) : VistaModeloBase() {

    private val _paso = MutableStateFlow<PasoComandera>(PasoComandera.Cargando)
    val paso: StateFlow<PasoComandera> = _paso.asStateFlow()

    private var trabajo: Job? = null

    init {
        arrancar()
    }

    private fun arrancar() {
        _paso.value = PasoComandera.Cargando
        relanzar {
            if (withContext(io) { servicio.emparejada() }) cargarEmpleadosYa() else _paso.value = PasoComandera.Emparejar
        }
    }

    /** Lo que trae el escáner. */
    fun leido(texto: String?) {
        val qr = texto?.let { DatosQr.leer(it) }
        if (qr == null) {
            avisar("Ese QR no es el de la caja")
            return
        }
        relanzar {
            val id = servicio.pedirEmparejamiento(qr, modelo)
            _paso.value = PasoComandera.Esperando(qr, id)
            var esperado = 0L
            while (true) {
                delay(esperaMs)
                esperado += esperaMs
                val estado = try {
                    servicio.estadoEmparejamiento(qr, id)
                } catch (e: ErrorComandera) {
                    // Un corte de red no tira la espera: la solicitud sigue viva en la caja hasta que caduque.
                    if (e.tipo != TipoErrorComandera.SIN_CONEXION) throw e
                    if (esperado >= vigenciaMs) {
                        return@relanzar volverAEmparejar("No ha habido conexión con la caja: escanea el QR de nuevo")
                    }
                    _paso.value = PasoComandera.Esperando(qr, id, reintentando = true)
                    continue
                }
                _paso.value = PasoComandera.Esperando(qr, id)
                when (estado) {
                    "aceptado" -> return@relanzar cargarEmpleadosYa()
                    "rechazado" -> return@relanzar volverAEmparejar("La caja ha rechazado el emparejamiento")
                    "caducado" -> return@relanzar volverAEmparejar("El código ha caducado: genera otro en la caja")
                }
            }
        }
    }

    fun falloEscaner() = avisar("No se ha podido abrir el escáner")

    /** Atrás en la espera: se deja de preguntar a la caja y se vuelve a escanear. */
    fun cancelarEspera() {
        if (_paso.value !is PasoComandera.Esperando) return
        trabajo?.cancel()
        _paso.value = PasoComandera.Emparejar
    }

    /** Desde la pantalla de espera, si al arrancar no había conexión con la caja. */
    fun reintentar() = arrancar()

    fun elegir(id: String) {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        _paso.value = q.copy(elegido = id, error = null)
    }

    fun teclear(cifra: Char) {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        if (q.entrando || !cifra.isDigit() || q.pin.length >= ReglasPin.MAXIMO) return
        _paso.value = q.copy(pin = q.pin + cifra, error = null)
    }

    fun borrar() {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        _paso.value = q.copy(pin = q.pin.dropLast(1))
    }

    /** Atrás con el PIN a medias: lo vacía entero. */
    fun limpiarPin() {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        if (q.pin.isNotEmpty()) _paso.value = q.copy(pin = "")
    }

    /** Desde el fallo de conexión: olvida el emparejamiento guardado y vuelve a pedir el QR (spec §7.4). */
    fun emparejarDeNuevo() {
        relanzar {
            withContext(io) {
                servicio.olvidar()
                alOlvidar()
            }
            _paso.value = PasoComandera.Emparejar
        }
    }

    /**
     * La Sala o la Cuenta remotas han visto la sesión caducada o el móvil revocado. Se sale de
     * Inicio en el acto (la Cuenta deja de observar) y después se recarga la lista o se olvida
     * todo. El borrador no se toca salvo si el móvil ya no es de la caja. Si ya se ha salido de
     * Inicio (el otro sondeo avisó antes), no hace nada.
     */
    fun sesionPerdida(e: ErrorComandera) {
        val actual = _paso.value
        if (actual !is PasoComandera.Inicio || !_paso.compareAndSet(actual, PasoComandera.Cargando)) return
        viewModelScope.launch {
            relanzar {
                when (e.tipo) {
                    TipoErrorComandera.REVOCADO -> volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    else -> {
                        avisar(e.message.orEmpty())
                        cargarEmpleadosYa()
                    }
                }
            }
        }
    }

    fun entrar() {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        val id = q.elegido ?: return
        val pin = q.pin
        if (q.entrando || pin.length < ReglasPin.MINIMO) return
        // El PIN sale del estado en cuanto se envía, salga bien o mal.
        _paso.value = q.copy(pin = "", error = null, entrando = true)
        relanzar(
            alFallar = { e ->
                if (e.tipo == TipoErrorComandera.REVOCADO) {
                    volverAEmparejar(e.message.orEmpty(), olvidar = true)
                } else {
                    _paso.value = q.copy(pin = "", error = e.message, entrando = false)
                }
            },
        ) {
            val s = servicio.abrirSesion(id, pin)
            _paso.value = PasoComandera.Inicio(s)
            vigilar(s)
        }
    }

    fun cerrarSesion() {
        val i = _paso.value as? PasoComandera.Inicio ?: return
        viewModelScope.launch { runCatching { servicio.cerrarSesion(i.sesion) } }
        _paso.value = PasoComandera.Cargando
        relanzar { cargarEmpleadosYa() }
    }

    /** Comprueba la conexión cada [comprobarMs]: sin red, banda; revocado o sesión caducada, fuera. */
    private suspend fun vigilar(s: SesionDto) {
        while (true) {
            delay(comprobarMs)
            try {
                servicio.comprobar(s)
                _paso.value = PasoComandera.Inicio(s, conectado = true)
            } catch (e: ErrorComandera) {
                when (e.tipo) {
                    TipoErrorComandera.REVOCADO -> return volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    TipoErrorComandera.SESION -> {
                        avisar(e.message.orEmpty())
                        _paso.value = PasoComandera.Cargando
                        return cargarEmpleadosYa()
                    }
                    else -> _paso.value = PasoComandera.Inicio(s, conectado = false)
                }
            }
        }
    }

    private suspend fun cargarEmpleadosYa() {
        _paso.value = PasoComandera.Cargando
        val lista = servicio.empleados()
        _paso.value = PasoComandera.QuienEres(lista.empleados, lista.porDefectoId.takeIf { id -> lista.empleados.any { it.id == id } })
    }

    private suspend fun volverAEmparejar(mensaje: String, olvidar: Boolean = false) {
        if (olvidar) {
            withContext(io) {
                servicio.olvidar()
                alOlvidar()
            }
        }
        _paso.value = PasoComandera.Emparejar
        avisar(mensaje)
    }

    /**
     * Cancela lo que estuviera en marcha y lanza [bloque]. Los errores de red se
     * enseñan con su texto; revocado vuelve al QR.
     */
    private fun relanzar(alFallar: (suspend (ErrorComandera) -> Unit)? = null, bloque: suspend () -> Unit) {
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            try {
                bloque()
            } catch (e: ErrorComandera) {
                when {
                    alFallar != null -> alFallar(e)
                    e.tipo == TipoErrorComandera.REVOCADO -> volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    else -> {
                        // Sin conexión esperando la aceptación: se vuelve a escanear. Cargando se queda con «Reintentar».
                        if (_paso.value is PasoComandera.Esperando) _paso.value = PasoComandera.Emparejar
                        avisar(e.message.orEmpty())
                    }
                }
            }
        }
    }
}
