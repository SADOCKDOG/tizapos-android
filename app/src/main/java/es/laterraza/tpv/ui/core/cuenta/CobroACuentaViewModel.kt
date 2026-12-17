package es.laterraza.tpv.ui.core.cuenta

import kotlinx.coroutines.flow.onEach
import es.laterraza.tpv.domain.cuenta.clienteDeBarra
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** El aviso del diálogo «A cuenta» cuando la lista de clientes no se puede leer. */
const val NO_SE_LEEN_LOS_CLIENTES = "No se han podido leer los clientes: avisa al encargado"

/**
 * Un cliente que se ofrece al cobrar «a cuenta»: solo su nombre y su apodo, nunca su saldo (spec §5, el camarero no
 * ve saldos). [porRevisar] marca a quien tiene el libro descuadrado: no se le puede fiar.
 */
data class ClienteParaFiar(val id: String, val nombre: String, val apodo: String?, val porRevisar: Boolean)

/**
 * El diálogo de «Cobrar a cuenta» de la pantalla de cobro (spec §4): se elige
 * el cliente de la lista cerrada de clientes activos, por su nombre y sin ver
 * saldos; sin ninguno, se avisa que hay que darlo de alta en Gestión y no se
 * cobra. Un cliente con el saldo por revisar sale, pero no se puede elegir.
 *
 * Los errores del dominio (sin turno, sin permiso, cliente de baja) se quedan
 * en [error], dentro del diálogo; el PIN del encargado va como en el cobro en
 * efectivo: [pidePin] abre el campo y un PIN malo deja [errorPin] bajo él.
 */
class CobroACuentaViewModel(
    consultarClientes: ConsultarClientes,
    private val cobrarAcuenta: CobrarACuenta,
) : VistaModeloBase() {

    private val _errorClientes = MutableStateFlow<String?>(null)

    /** La lista no se ha podido leer: el diálogo lo dice en lugar de pedir un alta. */
    val errorClientes: StateFlow<String?> = _errorClientes.asStateFlow()

    /** Las fichas de la última lista, para reconocer al cliente de una cuenta de barra. */
    private var fichas: List<CuentaCliente> = emptyList()

    /**
     * Los clientes activos, sin saldos; null mientras no llegan. Un fallo al leerlos (la base, un libro con un valor
     * extraño) no cierra la app: la lista queda vacía y [errorClientes] lo dice en el diálogo.
     */
    val clientes: StateFlow<List<ClienteParaFiar>?> =
        consultarClientes()
            .onEach { l -> fichas = l.map { it.cliente } }
            .map { l -> l.map { ClienteParaFiar(it.cliente.id, it.cliente.nombre, it.cliente.apodo, it.saldo == EstadoSaldo.PorRevisar) } }
            .catch { e ->
                Log.e("CobroACuentaViewModel", "No se han podido leer los clientes", e)
                _errorClientes.value = NO_SE_LEEN_LOS_CLIENTES
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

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

    /**
     * Al abrir el diálogo, la elección y los errores del intento anterior quedan olvidados. Si la cuenta es de barra y se
     * llama como un cliente ([nombreBarra]), sale ya elegido; se puede cambiar y hay que confirmar igual.
     */
    fun preparar(nombreBarra: String? = null) {
        _clienteElegido.value = null
        clienteDeBarra(nombreBarra, fichas)?.let { elegirCliente(it.id) }
        _error.value = null
        descartarPin()
    }

    /** Uno con el saldo por revisar no se elige: no se le puede fiar. */
    fun elegirCliente(id: String) {
        if (clientes.value?.firstOrNull { it.id == id }?.porRevisar == true) return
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
