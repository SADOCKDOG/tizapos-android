package es.laterraza.tpv.ui.core.caja

import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.CerrarTurno
import es.laterraza.tpv.application.caja.EstadoCaja
import es.laterraza.tpv.application.caja.ObservarCaja
import es.laterraza.tpv.application.caja.PedirInformeX
import es.laterraza.tpv.application.caja.PrepararCierre
import es.laterraza.tpv.application.caja.RegistrarMovimiento
import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import androidx.lifecycle.viewModelScope
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/** Los casos de la caja que usa la tablet. */
class CasosDeCaja @Inject constructor(
    val observar: ObservarCaja,
    val abrirTurno: AbrirTurno,
    val registrarMovimiento: RegistrarMovimiento,
    val pedirInformeX: PedirInformeX,
    val prepararCierre: PrepararCierre,
    val cerrarTurno: CerrarTurno,
)

/**
 * Los pasos del cierre de caja. Ningún paso anterior a [Resultado] lleva el importe esperado: el
 * recuento es ciego de verdad, y el esperado solo llega con lo contado ya confirmado.
 */
sealed interface PasoCierre {
    data object Ninguno : PasoCierre

    /** Hay cuentas sin cobrar: se enumeran y se puede cerrar igualmente. */
    data class CuentasAbiertas(val nombres: List<String>) : PasoCierre

    /** Se cuenta sin ver lo esperado. */
    data object Recuento : PasoCierre

    /** [retirada] es lo que sale de la caja; sin [fondoFijo] es todo lo contado. */
    data class Resultado(val arqueo: Arqueo, val contado: Cents, val retirada: Cents, val fondoFijo: Cents?) : PasoCierre {
        val descuadre: Cents get() = arqueo.descuadre(contado)
    }

    data class Hecho(val numeroZ: Int) : PasoCierre
}

/**
 * Lo que la tablet hace con la caja desde la Sala y el cobro: ver su estado, abrirla, apuntar
 * movimientos, pedir el informe X y cerrarla por pasos ([pasoCierre]).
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

    private val _paso = MutableStateFlow<PasoCierre>(PasoCierre.Ninguno)

    /** El paso del cierre en curso; [PasoCierre.Ninguno] si nadie está cerrando la caja. */
    val pasoCierre: StateFlow<PasoCierre> = _paso.asStateFlow()

    /** Las cuentas abiertas con las que se empezó, para poder volver a ellas. */
    private var cuentasPrevias: List<String> = emptyList()

    /** Lo contado, ya confirmado; no es el esperado, pero tampoco se pinta hasta el resultado. */
    private var contado: Recuento? = null

    /** Empieza el cierre: con cuentas abiertas las enseña antes; sin ellas pasa al recuento. */
    fun prepararCierre() {
        if (_paso.value != PasoCierre.Ninguno) return
        accion {
            // El esperado que trae se descarta: se vuelve a calcular al confirmar el recuento.
            val preparacion = casos.prepararCierre()
            cuentasPrevias = preparacion.cuentasAbiertas
            contado = null
            _paso.value = if (cuentasPrevias.isEmpty()) PasoCierre.Recuento else PasoCierre.CuentasAbiertas(cuentasPrevias)
        }
    }

    /** **Cerrar igualmente**: esas cuentas se cobrarán en el turno siguiente. */
    fun cerrarIgualmente() {
        if (_paso.value is PasoCierre.CuentasAbiertas) _paso.value = PasoCierre.Recuento
    }

    /** Confirma lo contado y enseña el resultado. Aquí, y no antes, se lee el esperado. */
    fun contar(recuento: Recuento) {
        if (_paso.value != PasoCierre.Recuento) return
        accion(alFallar = ::terminarCierre) {
            val arqueo = casos.prepararCierre().arqueo
            val fondoFijo = casos.observar().first().fondoFijo
            val total = recuento.total
            val retirada = if (fondoFijo == null) total else arqueo.retirada(total, fondoFijo)
            contado = recuento
            _paso.value = PasoCierre.Resultado(arqueo, total, retirada, fondoFijo)
        }
    }

    /** Un paso atrás, sin guardar nada. Lo contado se olvida al salir del resultado: el recuento es ciego. */
    fun volver() {
        _errorPin.value = null
        when (_paso.value) {
            is PasoCierre.CuentasAbiertas -> _paso.value = PasoCierre.Ninguno
            PasoCierre.Recuento ->
                _paso.value = if (cuentasPrevias.isEmpty()) PasoCierre.Ninguno else PasoCierre.CuentasAbiertas(cuentasPrevias)
            is PasoCierre.Resultado -> {
                contado = null
                _paso.value = PasoCierre.Recuento
            }
            else -> Unit
        }
    }

    /** Sale del cierre (tras el Z, o cuando falla); no deshace nada ya guardado. */
    fun terminarCierre() {
        contado = null
        cuentasPrevias = emptyList()
        _errorPin.value = null
        _paso.value = PasoCierre.Ninguno
    }

    /**
     * Cierra la caja; [pin] es null si quien cierra es el encargado identificado. Un PIN malo deja reintentar con el mismo recuento;
     * cualquier otro fallo (por ejemplo, la caja ya cerrada desde otra tablet) avisa y vuelve al estado de la caja.
     */
    fun cerrar(pin: String?, motivo: MotivoDescuadre?, nota: String?) {
        if (_paso.value !is PasoCierre.Resultado) return
        val recuento = contado ?: return
        accion(alFallar = ::terminarCierre) {
            try {
                val turno = casos.cerrarTurno(pin, recuento, motivo, nota)
                contado = null
                _paso.value = PasoCierre.Hecho(turno.cerrado!!.numeroZ)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorCuenta) {
                throw e
            } catch (e: ErrorCaja) {
                throw e
            } catch (e: Exception) {
                // Un fallo inesperado no deja la pantalla colgada: se sale al estado de la caja.
                terminarCierre()
                throw e
            }
        }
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

    fun informeX(pin: String?, alTerminar: () -> Unit = {}) = accion(alTerminar) {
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
