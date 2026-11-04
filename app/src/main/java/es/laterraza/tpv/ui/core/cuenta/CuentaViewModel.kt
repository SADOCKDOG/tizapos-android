package es.laterraza.tpv.ui.core.cuenta

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject

/** Lo que enseña la ventana de progreso al enviar desde el móvil. */
sealed interface EstadoEnvio {
    data object Nada : EstadoEnvio
    data object Enviando : EstadoEnvio
    data object Enviada : EstadoEnvio
    data class Fallo(val mensaje: String) : EstadoEnvio
}

data class VistaCuenta(
    val cuentaId: String? = null,
    /** null si la cuenta no existe. */
    val cuenta: Cuenta? = null,
    val titulo: String = "",
    val carta: Carta = Carta.VACIA,
    val motivos: List<MotivoAnulacion> = emptyList(),
    val pases: Map<String, Pase> = emptyMap(),
    val cargada: Boolean = false,
    /** Platos agotados ahora: salen en la carta, tachados. */
    val agotados: Set<String> = emptySet(),
    val cabeceraFranja: String = "",
    val puedeMarcarAgotado: Boolean = false,
    /** La carta entera, sin filtrar: las líneas ya pedidas buscan aquí su plato, formato y alérgenos. */
    val cartaCompleta: Carta = Carta.VACIA,
    /** Líneas que el Core rechazó al enviar desde el móvil, con el motivo (en rojo en la hoja). */
    val rechazos: Map<String, String> = emptyMap(),
) {
    val pendientes: Int get() = cuenta?.lineas?.count { it.estado == EstadoLinea.PENDIENTE } ?: 0

    /** Sin líneas vivas no hay precuenta ni cobro: el dominio los rechaza. */
    val hayQueCobrar: Boolean get() = cuenta?.lineasVivas?.isNotEmpty() == true

    /** Pases con algo en espera, en el orden de la carta, para «Marchar pase». */
    val pasesEnEspera: List<Pase>
        get() = cuenta?.pasesEnEspera().orEmpty().mapNotNull { pases[it] }.sortedBy { it.orden }

    /** Unidades sin enviar de cada producto, para la marca de la carta. */
    val pendientePorProducto: Map<String, Int>
        get() = cuenta?.lineas.orEmpty()
            .filter { it.estado == EstadoLinea.PENDIENTE }
            .groupBy { it.productoId }
            .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }

    /**
     * La línea sin enviar que corrige la ventana de cantidad al tocar un
     * producto. Las que llevan nota o son invitación se corrigen desde su fila.
     */
    fun lineaPendiente(productoId: String, formatoId: String): LineaCuenta? =
        cuenta?.lineas.orEmpty().lastOrNull {
            it.estado == EstadoLinea.PENDIENTE && it.productoId == productoId &&
                it.formatoId == formatoId && it.nota == null && !it.esInvitacion
        }

    fun producto(linea: LineaCuenta): Producto? = cartaCompleta.productos.firstOrNull { it.id == linea.productoId }

    fun alergenosDe(linea: LineaCuenta): Set<Alergeno> = producto(linea)?.alergenos.orEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CuentaViewModel(private val puerto: PuertoCuenta) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)

    /**
     * Motivos y pases se guardan aquí: volver a suscribirse (la pantalla se reanuda) no espera a la red.
     * Se refrescan sin bloquear cada vez que se abre una cuenta, porque en la tablet este ViewModel dura
     * todo el servicio y en Gestión se pueden crear o editar pases. En la comandera el primer `abrir`
     * llega ya con sesión. Mientras no llegan, la cuenta se enseña sin ellos: ni un fallo ni una espera
     * de esta fuente pueden dejar la cuenta en «Cargando».
     */
    private val referencia = MutableStateFlow<Referencia?>(null)
    private var pidiendoReferencia: Job? = null

    private fun refrescarReferencia() {
        if (pidiendoReferencia?.isActive == true) return
        pidiendoReferencia = viewModelScope.launch {
            try {
                referencia.value = puerto.referencia()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Se queda con la anterior (o sin ninguna) y se vuelve a pedir en el siguiente `abrir`.
            }
        }
    }

    /** Solo se observa mientras la pantalla lo recoge (la comandera sondea la caja con la Cuenta a la vista). */
    val estado: StateFlow<VistaCuenta> = cuentaId.flatMapLatest { id ->
        if (id == null) {
            flowOf(VistaCuenta())
        } else {
            combine(
                puerto.observarCuenta(id),
                puerto.observarCarta(),
                puerto.observarSala(),
                referencia.map { it ?: SIN_REFERENCIA },
                puerto.observarRechazos(),
            ) { cuenta, v, sala, ref, rechazos ->
                VistaCuenta(
                    id, cuenta, tituloDe(cuenta, sala), v.carta,
                    ref.motivos, ref.pases,
                    cargada = true,
                    agotados = v.agotados,
                    cabeceraFranja = v.cabecera,
                    puedeMarcarAgotado = v.puedeMarcarAgotado,
                    cartaCompleta = v.completa,
                    rechazos = rechazos,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VistaCuenta())

    private val enFila = Mutex()

    /** Hay una orden en camino: la pantalla del móvil enseña la espera y no deja lanzar otra. */
    private val enCurso = MutableStateFlow(0)
    val ocupado: StateFlow<Boolean> = enCurso.map { it > 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch { puerto.avisos.collect { avisar(it) } }
    }

    val conexion: StateFlow<EstadoConexion> get() = puerto.conexion

    fun autorizaSinPin(): Boolean = puerto.autorizaSinPin()

    /** Lo que devolvió la última operación; puede ir por delante del `Flow` de la base. */
    private var ultima: Cuenta? = null

    fun abrir(id: String) {
        if (cuentaId.value != id) {
            ultima = null
            // El fallo de una cuenta no se enseña en otra; un envío en curso sí sigue su ventana.
            if (_envio.value != EstadoEnvio.Enviando) _envio.value = EstadoEnvio.Nada
        }
        cuentaId.value = id
        refrescarReferencia()
    }

    fun anadir(productoId: String, formatoId: String, cantidad: Int = 1) {
        val v = estado.value
        if (productoId in v.agotados) {
            val nombre = v.carta.productos.firstOrNull { it.id == productoId }?.nombre ?: productoId
            lanzar { throw ErrorCuenta.NoDisponible(nombre, MotivoNoDisponible.AGOTADO) }
            return
        }
        operar { puerto.anadir(it, productoId, formatoId, cantidad) }
    }

    fun marcarAgotado(p: Producto) = lanzar { puerto.marcarAgotado(p) }

    fun quitarAgotado(p: Producto) = lanzar { puerto.quitarAgotado(p) }

    fun cambiarCantidad(lineaId: String, cantidad: Int) = operar { puerto.cambiarCantidad(it, lineaId, cantidad) }

    fun anotar(lineaId: String, nota: String?) = operar { puerto.anotar(it, lineaId, nota) }

    /** Solo en la comandera: quita una línea del borrador. */
    fun quitar(lineaId: String) = operar { puerto.quitar(it, lineaId) }

    fun enviar() = operar { puerto.enviar(it) }

    private val _envio = MutableStateFlow<EstadoEnvio>(EstadoEnvio.Nada)
    val envio: StateFlow<EstadoEnvio> = _envio.asStateFlow()

    /**
     * Envía dejando el progreso en [envio]: el fallo se queda ahí (no va además a `mensaje`).
     * Mientras se envía, otra llamada se ignora.
     */
    fun enviarConEstado() {
        if (_envio.value == EstadoEnvio.Enviando) return
        _envio.value = EstadoEnvio.Enviando
        viewModelScope.launch {
            _envio.value = try {
                if (enCola { puerto.enviar(it) }) EstadoEnvio.Enviada
                else EstadoEnvio.Fallo("Esta cuenta ya no está abierta")
            } catch (e: ErrorCuenta) {
                EstadoEnvio.Fallo(e.message ?: MENSAJE_FALLO_INESPERADO)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CuentaViewModel", "Fallo inesperado al enviar", e)
                EstadoEnvio.Fallo(MENSAJE_FALLO_INESPERADO)
            }
        }
    }

    fun cerrarEnvio() {
        if (_envio.value != EstadoEnvio.Enviando) _envio.value = EstadoEnvio.Nada
    }

    fun marchar(paseId: String) = operar { puerto.marchar(it, paseId) }

    fun servir(lineaId: String) = operar { puerto.servir(it, lineaId) }

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** [alCerrar] cierra el diálogo: tras anular o con cualquier error que no sea del PIN. */
    fun anularLinea(lineaId: String, motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { puerto.anularLinea(it, lineaId, motivoId, nota, pin) }

    fun invitar(lineaId: String, motivo: String, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { puerto.invitar(it, lineaId, motivo, pin) }

    fun pedirPrecuenta() = operar { puerto.precuenta(it).also { avisar("Precuenta enviada a la impresora") } }

    /** [alAnular] vuelve a la sala tras anular; [alCerrar] cierra el diálogo, como en [anularLinea]. */
    fun anularCuenta(motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit, alAnular: () -> Unit) =
        operarConPin(alCerrar) { puerto.anularCuenta(it, motivoId, nota, pin).also { alAnular() } }

    /** Lo pendiente se envía o se anula antes de cobrar; se avisa sin salir de la cuenta. */
    fun irACobro(alIr: (String) -> Unit) = operar {
        val pendientes = it.lineas.count { l -> l.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        if (it.lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        alIr(it.id)
        it
    }

    private fun operar(accion: suspend (Cuenta) -> Cuenta) = lanzar { ocupadoMientras { enCola(accion) } }

    private suspend fun <T> ocupadoMientras(bloque: suspend () -> T): T {
        enCurso.update { it + 1 }
        try {
            return bloque()
        } finally {
            enCurso.update { it - 1 }
        }
    }

    /** Devuelve si la acción llegó a ejecutarse (sin cuenta delante no se ejecuta). */
    private suspend fun enCola(accion: suspend (Cuenta) -> Cuenta): Boolean = enFila.withLock {
        val actual = masReciente() ?: return@withLock false
        ultima = accion(actual)
        true
    }

    /** Un error del PIN se queda en [errorPin] con el diálogo abierto; el resto va a `mensaje`. */
    private fun operarConPin(alCerrar: () -> Unit, accion: suspend (Cuenta) -> Cuenta) = lanzar {
        _errorPin.value = null
        try {
            ocupadoMientras { enCola(accion) }
        } catch (e: ErrorCuenta) {
            if (e.esDelPin()) {
                _errorPin.value = e.message
                return@lanzar
            }
            alCerrar()
            throw e
        }
        alCerrar()
    }

    private fun masReciente(): Cuenta? {
        val deLaBase = estado.value.cuenta?.takeIf { it.id == cuentaId.value }
        val propia = ultima?.takeIf { it.id == cuentaId.value }
        return listOfNotNull(deLaBase, propia).maxByOrNull { it.version }
    }

    private companion object {
        val SIN_REFERENCIA = Referencia(emptyList(), emptyMap())

        fun tituloDe(cuenta: Cuenta?, sala: PlanoSala): String = when {
            cuenta == null -> "Cuenta"
            cuenta.tipo == TipoCuenta.MESA ->
                "Mesa " + (cuenta.mesaNombre ?: sala.mesas.firstOrNull { it.id == cuenta.mesaId }?.nombre ?: "")
            else -> cuenta.nombre ?: "Barra"
        }
    }
}
