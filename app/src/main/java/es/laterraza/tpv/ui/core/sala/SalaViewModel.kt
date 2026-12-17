package es.laterraza.tpv.ui.core.sala

import kotlinx.coroutines.flow.catch
import es.laterraza.tpv.application.cuenta.ClienteConSaldo
import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.impresion.CAJON_NO_ABIERTO
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class EstadoMesa { LIBRE, ABIERTA, PRECUENTA }

data class MesaEnSala(val mesa: Mesa, val cuenta: Cuenta?) {
    val estado: EstadoMesa
        get() = when (cuenta?.estado) {
            null -> EstadoMesa.LIBRE
            EstadoCuenta.PRECUENTA -> EstadoMesa.PRECUENTA
            else -> EstadoMesa.ABIERTA
        }
}

/** Una pestaña: sus mesas o, si es la barra, sus cuentas con nombre. */
data class ZonaEnSala(val zona: Zona, val mesas: List<MesaEnSala>, val cuentas: List<Cuenta>)

/**
 * `cargada` distingue «todavía no ha llegado nada» de «no hay zonas dadas de alta».
 * Los [pases] sirven para el aviso por tiempo en espera, que se calcula con la hora de la pantalla.
 */
data class EstadoSala(
    val zonas: List<ZonaEnSala> = emptyList(),
    val cargada: Boolean = false,
    val pases: Map<String, Pase> = emptyMap(),
)

/** `cargado` evita que el aviso parpadee antes de leer la base. */
data class EmisorVigente(val emisor: Emisor? = null, val cargado: Boolean = false)

class SalaViewModel(
    private val puerto: PuertoSala,
    /** null en la comandera: no hay emisor, cajón ni cola de impresión. */
    private val extras: ExtrasCaja?,
) : VistaModeloBase() {

    /** Solo se observa mientras la pantalla lo recoge: la comandera sondea la caja únicamente con la Sala a la vista. */
    val estado: StateFlow<EstadoSala> =
        combine(puerto.observarSala(), puerto.observarAbiertas(), puerto.observarPases(), ::componer)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EstadoSala())

    val emisor: StateFlow<EmisorVigente> = (extras?.consultarEmisor?.invoke() ?: flowOf(null))
        .map { EmisorVigente(it, cargado = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EmisorVigente())

    /** Los clientes de fiado activos, para abrirles cuenta en la barra. Si no se leen, la barra funciona sin ellos. */
    val clientes: StateFlow<List<ClienteConSaldo>> = (extras?.consultarClientes?.invoke() ?: flowOf(emptyList()))
        .catch { e ->
            Log.e("SalaViewModel", "No se han podido leer los clientes de fiado", e)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * La pestaña de zona que se ve. Vive aquí y no en la pantalla para que, al volver de una
     * cuenta, la Sala abra en la zona de esa cuenta (spec §8). null = la primera.
     */
    private val _zonaElegida = MutableStateFlow<String?>(null)
    val zonaElegida: StateFlow<String?> = _zonaElegida.asStateFlow()

    fun elegirZona(id: String) {
        _zonaElegida.value = id
    }

    /** `comensales` es null si el camarero se salta la pregunta. */
    fun abrirMesa(mesaId: String, comensales: Int?, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(puerto.abrirMesa(mesaId, comensales).id)
    }

    fun abrirBarra(nombre: String, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(puerto.abrirBarra(nombre).id)
    }

    /** En el móvil, al tocar una mesa libre sin conexión: una tarjeta que no responde parecería rota. */
    fun avisarSinConexion() = avisar("Sin conexión con la caja: inténtalo cuando vuelva")

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** Hay una apertura en curso, hasta que existen el evento y el trabajo: un doble toque no abre el cajón dos veces. */
    private val _abriendo = MutableStateFlow(false)
    val abriendo: StateFlow<Boolean> = _abriendo.asStateFlow()

    private val _pideAbrirCaja = MutableStateFlow(false)

    /** La pantalla enseña el diálogo de abrir la caja: se pidió desde el cajón o el cajón chocó con la caja cerrada. */
    val pideAbrirCaja: StateFlow<Boolean> = _pideAbrirCaja.asStateFlow()

    fun pedirAbrirCaja() {
        _pideAbrirCaja.value = true
    }

    fun descartarPeticionCaja() {
        _pideAbrirCaja.value = false
    }

    private val _cajaDeOtraJornada = MutableStateFlow<String?>(null)

    /** El aviso de una caja de otra jornada sin cerrar: va en un diálogo que se queda hasta cerrarlo. */
    val cajaDeOtraJornada: StateFlow<String?> = _cajaDeOtraJornada.asStateFlow()

    fun descartarCajaDeOtraJornada() {
        _cajaDeOtraJornada.value = null
    }

    /**
     * Abre el cajón con un motivo de la lista; [pin] es null si quien lo pide no necesita el del encargado.
     * [alCerrar] cierra el diálogo: tras abrir o con cualquier error que no sea del PIN.
     * Con la caja cerrada se ofrece abrirla; con la de otra jornada, el aviso sale en un diálogo que se queda.
     */
    fun abrirCajon(motivo: MotivoCajon, nota: String?, pin: String?, alCerrar: () -> Unit) {
        if (!_abriendo.compareAndSet(false, true)) return
        lanzar {
            val ex = extras ?: return@lanzar
            _errorPin.value = null
            val id = try {
                ex.abrirCajon(motivo, nota, pin)
            } catch (e: ErrorCuenta) {
                if (e.esDelPin()) {
                    _errorPin.value = e.message
                    return@lanzar
                }
                alCerrar()
                throw e
            } catch (e: ErrorCaja) {
                alCerrar()
                if (e is ErrorCaja.CajaCerrada) {
                    _pideAbrirCaja.value = true
                    return@lanzar
                }
                if (e is ErrorCaja.CajaDeOtraJornada) {
                    _cajaDeOtraJornada.value = e.message
                    return@lanzar
                }
                throw e
            } finally {
                _abriendo.value = false
            }
            alCerrar()
            // Si la impresora no responde, el trabajo acaba FALLIDO y se avisa de la llave.
            val resultado = ex.trabajos.observarDe(id).first { l -> l.isNotEmpty() && l.all { it.estado != EstadoTrabajo.PENDIENTE } }
            if (resultado.any { it.estado == EstadoTrabajo.FALLIDO }) avisar(CAJON_NO_ABIERTO)
        }
    }

    private companion object {
        fun componer(plano: PlanoSala, abiertas: List<Cuenta>, pases: Map<String, Pase>): EstadoSala {
            val porMesa = abiertas.filter { it.mesaId != null }.associateBy { it.mesaId }
            val zonas = plano.zonas.sortedBy { it.orden }.map { zona ->
                ZonaEnSala(
                    zona = zona,
                    mesas = plano.mesasDe(zona.id).map { MesaEnSala(it, porMesa[it.id]) },
                    cuentas = if (zona.tieneMesas) {
                        emptyList()
                    } else {
                        abiertas.filter { it.zonaId == zona.id && it.mesaId == null }
                    },
                )
            }
            return EstadoSala(zonas, cargada = true, pases = pases)
        }
    }
}
