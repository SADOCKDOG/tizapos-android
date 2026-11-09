package es.laterraza.tpv.ui.core.cuenta

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.cuenta.ClienteConSaldo
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * El diálogo de «Cobrar a cuenta» de la pantalla de cobro (spec §4): se elige
 * el cliente de la lista cerrada de clientes activos; sin ninguno, se avisa
 * que hay que darlo de alta en Gestión y no se cobra.
 *
 * Los errores del dominio (sin turno, sin permiso, cliente de baja) se quedan
 * en [error], dentro del diálogo; el PIN del encargado va como en el cobro en
 * efectivo: [pidePin] abre el campo y un PIN malo deja [errorPin] bajo él.
 */
class CobroACuentaViewModel(
    consultarClientes: ConsultarClientes,
    private val cobrarAcuenta: CobrarACuenta,
) : VistaModeloBase() {

    /** Los clientes activos con su saldo; null mientras no llegan. */
    val clientes: StateFlow<List<ClienteConSaldo>?> =
        consultarClientes().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _clienteElegido = MutableStateFlow<String?>(null)
    val clienteElegido: StateFlow<String?> = _clienteElegido.asStateFlow()

    private val _cobrando = MutableStateFlow(false)
    val cobrando: StateFlow<Boolean> = _cobrando.asStateFlow()

    /** El error del dominio, como aviso dentro del diálogo: el diálogo sigue abierto. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _pidePin = MutableStateFlow(false)

    /** Quien cobra necesita el PIN del encargado (un camarero sin permiso): el diálogo lo pide. */
    val pidePin: StateFlow<Boolean> = _pidePin.asStateFlow()

    private val _errorPin = MutableStateFlow<String?>(null)

    /** El error del PIN, bajo su campo: el diálogo sigue abierto. */
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    /** Al abrir el diálogo, la elección y los errores del intento anterior quedan olvidados. */
    fun preparar() {
        _clienteElegido.value = null
        _error.value = null
        descartarPin()
    }

    fun elegirCliente(id: String) {
        _clienteElegido.value = id
        _error.value = null
    }

    fun descartarError() {
        _error.value = null
    }

    fun descartarPin() {
        _pidePin.value = false
        _errorPin.value = null
    }

    /**
     * Cobra «a cuenta» la cuenta ([cuentaId], [version]) al [clienteElegido].
     * Sin cliente elegido (o sin clientes dados de alta) no se llama al caso de
     * uso: el diálogo ya avisa que hay que dar de alta un cliente en Gestión.
     *
     * El éxito cierra el diálogo y llama [alCobrado] con el id de la venta; el
     * PIN del encargado se pide como en el cobro en efectivo.
     */
    fun cobrarACuenta(cuentaId: String, version: Long, pin: String? = null, alCobrado: (ventaId: String) -> Unit) {
        val clienteId = _clienteElegido.value ?: return
        if (_cobrando.value) return
        _cobrando.value = true
        lanzar {
            try {
                val cobro = cobrarAcuenta(cuentaId, version, clienteId, pin)
                descartarPin()
                _error.value = null
                alCobrado(cobro.venta.id)
            } catch (e: ErrorCuenta.PinNecesario) {
                _errorPin.value = null
                _pidePin.value = true
            } catch (e: ErrorCuenta) {
                if (e.esDelPin()) {
                    _errorPin.value = e.message
                    _pidePin.value = true
                } else {
                    _error.value = e.message
                }
            } catch (e: ErrorCaja) {
                // Sin turno abierto (o una caja de otra jornada): se avisa en el diálogo.
                _error.value = e.message
            } finally {
                _cobrando.value = false
            }
        }
    }
}
