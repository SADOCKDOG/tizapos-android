package es.laterraza.tpv.ui.core.caja

import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.EstadoCaja
import es.laterraza.tpv.application.caja.ObservarCaja
import es.laterraza.tpv.application.caja.PedirInformeX
import es.laterraza.tpv.application.caja.RegistrarMovimiento
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import androidx.lifecycle.viewModelScope
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/** Los casos de la caja que usa la tablet; el cierre (tarea 6) se añadirá aquí. */
class CasosDeCaja @Inject constructor(
    val observar: ObservarCaja,
    val abrirTurno: AbrirTurno,
    val registrarMovimiento: RegistrarMovimiento,
    val pedirInformeX: PedirInformeX,
)

/**
 * Lo que la tablet hace con la caja desde la Sala y el cobro: ver su estado, abrirla, apuntar
 * movimientos y pedir el informe X. Cerrar la caja es la tarea 6: aquí solo queda el punto de entrada
 * ([pedirCierre] / [cierrePedido]), que no cierra nada.
 */
class CajaViewModel(private val casos: CasosDeCaja) : VistaModeloBase() {

    /** Sin turno hasta que llega la primera lectura de la base. */
    val estado: StateFlow<EstadoCaja> = casos.observar()
        .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoCaja(null, false, null))

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** Hay una acción en curso: un doble toque no apunta dos veces el mismo movimiento. */
    private val _ocupado = MutableStateFlow(false)
    val ocupado: StateFlow<Boolean> = _ocupado.asStateFlow()

    private val _cierrePedido = MutableStateFlow(false)

    /** El encargado ha tocado «Cerrar caja». La tarea 6 sustituye lo que se enseña con esto. */
    val cierrePedido: StateFlow<Boolean> = _cierrePedido.asStateFlow()

    fun pedirCierre() {
        _cierrePedido.value = true
    }

    fun descartarCierre() {
        _cierrePedido.value = false
    }

    /**
     * Abre la caja con lo [contado]; si hay fondo fijo y no coincide, hace falta [motivo].
     * [alTerminar] se llama cuando queda abierta (también si ya lo estaba) y no si falla por otra causa.
     */
    fun abrir(contado: Cents, motivo: String?, alTerminar: () -> Unit = {}) = accion {
        try {
            casos.abrirTurno(contado, motivo)
        } catch (e: ErrorCaja.YaAbierta) {
            // Otro la abrió entretanto: el diálogo sobra y el cobro puede seguir. El aviso sale igualmente.
            alTerminar()
            throw e
        }
        alTerminar()
    }

    /** [pin] solo se usa en las salidas. [alTerminar] cierra el diálogo: tras apuntarlo o con cualquier error que no sea del PIN. */
    fun movimiento(motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?, alTerminar: () -> Unit = {}) =
        accion(alTerminar) {
            casos.registrarMovimiento(motivo, importe, nota, pin)
            alTerminar()
        }

    fun informeX(pin: String, alTerminar: () -> Unit = {}) = accion(alTerminar) {
        casos.pedirInformeX(pin)
        alTerminar()
    }

    /**
     * Un fallo del PIN se queda bajo su campo con el diálogo abierto; cualquier otro error cierra el
     * diálogo con [alFallar] y acaba en `mensaje`.
     */
    private fun accion(alFallar: (() -> Unit)? = null, bloque: suspend () -> Unit) {
        if (!_ocupado.compareAndSet(false, true)) return
        lanzar {
            _errorPin.value = null
            try {
                bloque()
            } catch (e: ErrorCuenta) {
                if (e.esDelPin()) {
                    _errorPin.value = e.message
                    return@lanzar
                }
                alFallar?.invoke()
                throw e
            } catch (e: ErrorCaja) {
                alFallar?.invoke()
                throw e
            } finally {
                _ocupado.value = false
            }
        }
    }
}
