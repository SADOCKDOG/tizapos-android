package es.laterraza.tpv.ui.core.cobro

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Billetes rápidos del cobro, en euros. */
val BILLETES = listOf(5, 10, 20, 50)

/**
 * Lee lo que teclea el camarero: euros con hasta dos decimales, con coma o
 * punto. Devuelve null si no es un importe.
 */
fun leerImporte(texto: String): Cents? {
    val m = Regex("""(\d{1,6})(?:(?:,|\.)(\d{0,2}))?""").matchEntire(texto.trim()) ?: return null
    val euros = m.groupValues[1].toLong()
    val centimos = m.groupValues[2].padEnd(2, '0').toLong()
    return Cents.of(euros, centimos)
}

/** Un importe tal como se teclearía: «25» o «21,50». */
private fun editable(c: Cents): String =
    if (c.value % 100 == 0L) "${c.value / 100}" else "${c.value / 100},${(c.value % 100).toString().padStart(2, '0')}"

data class VistaCobro(
    val cuentaId: String? = null,
    val cuenta: Cuenta? = null,
    val texto: String = "",
    val cargada: Boolean = false,
    val cobrando: Boolean = false,
    /** El cobro ha chocado con la caja cerrada: la pantalla ofrece abrirla. */
    val pideCaja: Boolean = false,
) {
    val total: Cents get() = cuenta?.total() ?: Cents.ZERO
    val desglose: List<DesgloseIva> get() = cuenta?.desgloseIva().orEmpty()
    val entregado: Cents? get() = leerImporte(texto)
    val cambio: Cents? get() = entregado?.let { Pago.cambio(total, it) }
    val superaLimite: Boolean get() = Venta.superaLimite(total)
    val puedeCobrar: Boolean get() = cuenta?.estado?.viva == true && cambio != null && !cobrando

    /** «A cuenta» y «Tarjeta (manual)» no piden entregado: basta con que la cuenta se pueda cobrar. */
    val puedeCobrarSinEntregado: Boolean get() = cuenta?.estado?.viva == true && !cobrando
}

@OptIn(ExperimentalCoroutinesApi::class)
class CobroViewModel(
    cuentas: OrderRepository,
    private val cobrarEnEfectivo: CobrarEnEfectivo,
    private val cobrarConTarjetaManual: CobrarConTarjetaManual,
) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)
    private val texto = MutableStateFlow("")
    private val cobrando = MutableStateFlow(false)
    private val pideCaja = MutableStateFlow(false)

    private val _pidePin = MutableStateFlow(false)

    /** Quien cobra necesita el PIN del encargado (un camarero sin permiso): la pantalla lo pide. */
    val pidePin: StateFlow<Boolean> = _pidePin.asStateFlow()

    private val _errorPin = MutableStateFlow<String?>(null)

    /** El error del PIN, bajo su campo: el diálogo sigue abierto. */
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarPin() {
        _pidePin.value = false
        _errorPin.value = null
    }

    private val _cajaDeOtraJornada = MutableStateFlow<String?>(null)

    /** El aviso de una caja de otra jornada sin cerrar: va en un diálogo que se queda hasta cerrarlo. */
    val cajaDeOtraJornada: StateFlow<String?> = _cajaDeOtraJornada.asStateFlow()

    fun descartarCajaDeOtraJornada() {
        _cajaDeOtraJornada.value = null
    }

    private val cuenta = cuentaId.flatMapLatest { id ->
        if (id == null) flowOf(null to false) else cuentas.observarCuenta(id).map { it to true }
    }

    val estado: StateFlow<VistaCobro> = combine(cuentaId, cuenta, texto, cobrando, pideCaja) { id, (c, cargada), t, enCurso, caja ->
        VistaCobro(id, c?.takeIf { it.id == id }, t, cargada, enCurso, caja)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCobro())

    /** Otro cobro empieza limpio: sin lo tecleado ni el diálogo del PIN que quedara abierto del anterior. */
    fun abrir(id: String) {
        if (cuentaId.value == id) return
        texto.value = ""
        descartarPin()
        descartarCajaDeOtraJornada()
        formaPendiente = FormaCobro.EFECTIVO
        numeroPendiente = null
        cuentaId.value = id
    }

    /** Solo cifras, coma y punto; lo demás se ignora. */
    fun teclear(nuevo: String) {
        texto.value = nuevo.filter { it.isDigit() || it == ',' || it == '.' }.take(10)
    }

    fun billete(euros: Int) {
        val hasta = (leerImporte(texto.value) ?: Cents.ZERO) + Cents.of(euros.toLong())
        texto.value = editable(hasta)
    }

    fun exacto() {
        texto.value = editable(estado.value.total)
    }

    fun borrar() {
        texto.value = ""
    }

    /**
     * Sin caja abierta no se cobra: se ofrece abrirla (`pideCaja`) y el cobro espera a [cobrarTrasAbrirCaja].
     * Si hace falta el PIN del encargado y no llega [pin], se pide (`pidePin`) sin gastar un intento.
     */
    fun cobrar(pin: String? = null, alCobrar: (ventaId: String) -> Unit) {
        formaPendiente = FormaCobro.EFECTIVO
        cobrarYa(alCobrar, puedePedirCaja = true, pin)
    }

    /**
     * Cobra con «Tarjeta (manual)»: la pantalla ya ha pedido el [numeroOperacion] del recibo (null es «Sin
     * recibo»). No usa lo entregado. Mismas esperas que [cobrar], la caja cerrada y el PIN del encargado, y el
     * número se guarda para cuando se repite.
     */
    fun cobrarConTarjeta(numeroOperacion: String? = null, pin: String? = null, alCobrar: (ventaId: String) -> Unit) {
        formaPendiente = FormaCobro.TARJETA_MANUAL
        numeroPendiente = numeroOperacion
        cobrarYa(alCobrar, puedePedirCaja = true, pin)
    }

    /** Repite con el PIN del encargado el cobro que lo pidió, sea efectivo o tarjeta. */
    fun cobrarConPin(pin: String, alCobrar: (ventaId: String) -> Unit) = cobrarYa(alCobrar, puedePedirCaja = true, pin)

    /**
     * Repite el cobro una vez abierta la caja desde el diálogo. Si la caja sigue sin estar disponible
     * avisa y no vuelve a pedirla: así no hay bucle ni se cobra dos veces.
     */
    fun cobrarTrasAbrirCaja(alCobrar: (ventaId: String) -> Unit) {
        pideCaja.value = false
        cobrarYa(alCobrar, puedePedirCaja = false)
    }

    fun descartarPeticionCaja() {
        pideCaja.value = false
    }

    private enum class FormaCobro { EFECTIVO, TARJETA_MANUAL }

    /** La forma de cobro en curso: la que se repite tras abrir la caja o escribir el PIN. */
    private var formaPendiente = FormaCobro.EFECTIVO

    /** El número de operación del cobro con tarjeta en curso; null es «Sin recibo». */
    private var numeroPendiente: String? = null

    private fun cobrarYa(alCobrar: (ventaId: String) -> Unit, puedePedirCaja: Boolean, pin: String? = null) {
        val v = estado.value
        val c = v.cuenta ?: return
        if (cobrando.value) return
        cobrando.value = true
        lanzar {
            try {
                val ventaId = when (formaPendiente) {
                    FormaCobro.EFECTIVO -> cobrarEnEfectivo(c.id, c.version, v.entregado ?: Cents.ZERO, pin).venta.id
                    FormaCobro.TARJETA_MANUAL -> cobrarConTarjetaManual(c.id, c.version, numeroPendiente, pin).id
                }
                descartarPin()
                alCobrar(ventaId)
            } catch (e: ErrorCuenta.PinNecesario) {
                _errorPin.value = null
                _pidePin.value = true
            } catch (e: ErrorCuenta) {
                if (!e.esDelPin()) throw e
                _errorPin.value = e.message
                _pidePin.value = true
            } catch (e: ErrorCaja.CajaDeOtraJornada) {
                _cajaDeOtraJornada.value = e.message
            } catch (e: ErrorCaja.CajaCerrada) {
                if (!puedePedirCaja) throw e
                pideCaja.value = true
            } finally {
                cobrando.value = false
            }
        }
    }
}
