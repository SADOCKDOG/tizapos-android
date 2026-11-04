package es.laterraza.tpv.ui.comandera

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.lan.VIGENCIA_EMPAREJAMIENTO_MS
import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.PUERTO_LAN
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.lan.CodigoEmparejamiento
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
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

    /** Pide la dirección y el código. */
    data class Codigo(val error: String? = null) : PasoComandera

    /** El camarero compara la huella corta con la de la tablet. El código no sale en el texto del estado. */
    data class ConfirmarHuella(val host: String, val puerto: Int, val huella: String, val codigo: String) : PasoComandera {
        override fun toString() = "ConfirmarHuella(host=$host, puerto=$puerto, huella=$huella, codigo=***)"
    }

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

    data class Inicio(val sesion: SesionDto) : PasoComandera
}

/**
 * La comandera de la entrega 1: emparejar, identificarse y saber si la sesión sigue valiendo (spec §7.3).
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
    /** Busca la caja en otra dirección; true si la dirección ha cambiado (spec de la entrega 4, §4.2). */
    private val buscar: (suspend () -> Boolean)? = null,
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
        emparejar(qr)
    }

    private fun emparejar(qr: DatosQr, alFallar: (suspend (ErrorComandera) -> Unit)? = null) {
        relanzar(alFallar) {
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

    fun abrirCodigo() {
        if (_paso.value == PasoComandera.Emparejar) _paso.value = PasoComandera.Codigo()
    }

    /** Atrás desde el código o la huella: vuelve a la pantalla de emparejar. */
    fun volverDeCodigo() {
        if (_paso.value is PasoComandera.Codigo || _paso.value is PasoComandera.ConfirmarHuella) {
            trabajo?.cancel()
            _paso.value = PasoComandera.Emparejar
        }
    }

    fun comprobarCodigo(direccion: String, codigo: String) {
        val d = direccion.trim()
        val host = d.substringBefore(':')
        val puerto = if (':' in d) d.substringAfter(':').toIntOrNull() else PUERTO_LAN
        val valida = host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) && puerto != null && puerto in 1..65_535
        if (!valida) {
            _paso.value = PasoComandera.Codigo("Revisa la dirección: 192.168.1.20 o 192.168.1.20:8443")
            return
        }
        val limpio = CodigoEmparejamiento.normalizar(codigo)
        if (limpio.length != CodigoEmparejamiento.LONGITUD || limpio.any { it !in CodigoEmparejamiento.ALFABETO }) {
            _paso.value = PasoComandera.Codigo("El código son 8 letras y números")
            return
        }
        relanzar(alFallar = { e -> _paso.value = PasoComandera.Codigo(e.message) }) {
            val huella = servicio.huellaDe(host, puerto!!)
            _paso.value = PasoComandera.ConfirmarHuella(host, puerto, huella, limpio)
        }
    }

    fun confirmarHuella() {
        val p = _paso.value as? PasoComandera.ConfirmarHuella ?: return
        // Un código rechazado (caducado, anulado, mal tecleado) vuelve a pedirlo: nada se reenvía solo.
        emparejar(DatosQr(p.host, p.puerto, p.huella, p.codigo)) { e -> _paso.value = PasoComandera.Codigo(e.message) }
    }

    fun huellaNoCoincide() {
        if (_paso.value !is PasoComandera.ConfirmarHuella) return
        _paso.value = PasoComandera.Emparejar
        avisar("No es la caja: no se conecta")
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

    /**
     * La caja dijo que este móvil ya no es suyo fuera de la Sala (p. ej. la pantalla de actualizar, sin
     * canal ni sesión). Igual que [sesionPerdida] con REVOCADO, pero vale en cualquier paso ya emparejado.
     */
    fun movilRevocado(e: ErrorComandera) {
        val actual = _paso.value
        val sinEmparejar = actual is PasoComandera.Emparejar || actual is PasoComandera.Codigo ||
            actual is PasoComandera.ConfirmarHuella || actual is PasoComandera.Esperando
        if (sinEmparejar || !_paso.compareAndSet(actual, PasoComandera.Cargando)) return
        relanzar { volverAEmparejar(e.message.orEmpty(), olvidar = true) }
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
                    if (e.tipo == TipoErrorComandera.SIN_CONEXION && buscarEnSilencio()) cajaEncontrada(e.message)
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

    /**
     * Comprueba la sesión cada [comprobarMs]: revocado o sesión caducada, fuera. Lo que la conexión
     * enseña no sale de aquí: es `EstadoConexion`, la misma para la Sala y la Cuenta.
     */
    private suspend fun vigilar(s: SesionDto) {
        while (true) {
            delay(comprobarMs)
            try {
                servicio.comprobar(s)
            } catch (e: ErrorComandera) {
                when (e.tipo) {
                    TipoErrorComandera.REVOCADO -> return volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    TipoErrorComandera.SESION -> {
                        avisar(e.message.orEmpty())
                        _paso.value = PasoComandera.Cargando
                        return cargarEmpleadosYa()
                    }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun cargarEmpleadosYa() {
        _paso.value = PasoComandera.Cargando
        val lista = try {
            servicio.empleados()
        } catch (e: ErrorComandera) {
            // Al arrancar no hay canal que busque: se busca aquí. «Reintentar» sigue a mano y cancela esta búsqueda.
            if (e.tipo == TipoErrorComandera.SIN_CONEXION && buscarEnSilencio()) servicio.empleados() else throw e
        }
        _paso.value = PasoComandera.QuienEres(lista.empleados, lista.porDefectoId.takeIf { id -> lista.empleados.any { it.id == id } })
    }

    /** Busca la caja; un fallo cuenta como no encontrarla y no se avisa. Corre en [trabajo]: una a la vez. */
    private suspend fun buscarEnSilencio(): Boolean = try {
        buscar?.invoke() == true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /**
     * El PIN no se reenvía solo: el camarero lo vuelve a escribir y va a la dirección nueva.
     * Si ya ha empezado a teclear, el error que había ya no está y no se le interrumpe.
     */
    private fun cajaEncontrada(errorQueHabia: String?) {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        if (q.error == errorQueHabia) _paso.value = q.copy(error = "Caja encontrada: vuelve a escribir el PIN")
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
