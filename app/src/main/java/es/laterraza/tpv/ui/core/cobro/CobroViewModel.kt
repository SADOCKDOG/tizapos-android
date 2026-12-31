package es.laterraza.tpv.ui.core.cobro

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.tarjeta.COBRO_NO_ENVIADO
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.ResolverCobroTarjeta
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

/** Un cobro con tarjeta que no salió: [titulo] dice qué pasó y [detalle], por qué, si se sabe. */
data class AvisoTarjeta(val titulo: String, val detalle: String?)

/** Dinero cobrado en el datáfono sin venta: [cuenta] es el nombre de la cuenta, si se conoce. */
data class CobroSinVenta(val intentoId: String, val importe: Cents, val codigo: String?, val cuenta: String?)

/** El datáfono no llegó a pedir la tarjeta: no es culpa de la tarjeta del cliente y no se dice «denegada». */
internal fun noLlegoAEmpezar(motivo: String?): Boolean = motivo?.startsWith(COBRO_NO_ENVIADO) == true

/** El aviso de un aprobado que no dejó venta (spec §4.2): se devuelve en el datáfono. */
internal const val COBRO_SIN_VENTA = "Cobro con tarjeta sin venta: revisa y devuelve en el datáfono"

/**
 * El cobro de una cuenta. Con [tarjeta] y su datáfono, además, el cobro con tarjeta integrado (spec §4 y §5): sin
 * datáfono (o sin [tarjeta]) la pantalla es la de siempre.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CobroViewModel(
    cuentas: OrderRepository,
    private val cobrarEnEfectivo: CobrarEnEfectivo,
    private val cobrarConTarjetaManual: CobrarConTarjetaManual,
    private val tarjeta: CobrosTarjeta? = null,
    private val resolverTarjeta: ResolverCobroTarjeta? = null,
) : VistaModeloBase() {

    /** Hay datáfono: la pantalla enseña «Tarjeta». */
    val conDatafono: StateFlow<Boolean> =
        (tarjeta?.observarDisponible() ?: flowOf(false)).stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _intento = MutableStateFlow<IntentoCobroTarjeta?>(null)

    /** El cobro con tarjeta pendiente de esta cuenta (IN_PROGRESS o UNKNOWN), o null: la pantalla enseña su espera. */
    val intento: StateFlow<IntentoCobroTarjeta?> = _intento.asStateFlow()

    private val _esperandoDatafono = MutableStateFlow(false)

    /**
     * El cobro de [intento] sigue esperando al datáfono en este proceso: la pantalla enseña la espera con «Cancelar».
     * Un IN_PROGRESS que ya no espera (se quedó colgado) se trata como desconocido: «Comprobar ahora» y «Resolver a
     * mano».
     */
    val esperandoDatafono: StateFlow<Boolean> = _esperandoDatafono.asStateFlow()

    private val _cobradaConTarjeta = MutableStateFlow<String?>(null)

    /** La venta de un cobro con tarjeta que se ha seguido aquí y ya está cobrado: la pantalla va a su ticket. */
    val cobradaConTarjeta: StateFlow<String?> = _cobradaConTarjeta.asStateFlow()

    private val _sinEmpezar = MutableStateFlow<String?>(null)

    /** Por qué el datáfono no llegó a pedir la tarjeta: va en un diálogo que se queda, no en un aviso breve. */
    val sinEmpezar: StateFlow<String?> = _sinEmpezar.asStateFlow()

    private val _avisoTarjeta = MutableStateFlow<AvisoTarjeta?>(null)

    /**
     * Cómo acabó el último cobro con tarjeta de esta cuenta, si no se cobró y nadie de la caja lo canceló. Se queda en la
     * pantalla: quien cobra puede no estar mirando cuando contesta el datáfono.
     */
    val avisoTarjeta: StateFlow<AvisoTarjeta?> = _avisoTarjeta.asStateFlow()

    fun descartarAvisoTarjeta() {
        _avisoTarjeta.value = null
    }

    private val _cobrosSinVenta = MutableStateFlow<List<CobroSinVenta>>(emptyList())

    /** Cobros aprobados que no dejaron venta: hay dinero que devolver, así que solo los quita [descartarCobroSinVenta]. */
    val cobrosSinVenta: StateFlow<List<CobroSinVenta>> = _cobrosSinVenta.asStateFlow()

    fun descartarCobroSinVenta(intentoId: String) = _cobrosSinVenta.update { l -> l.filterNot { it.intentoId == intentoId } }

    /** «Cancelar» pulsado aquí, a la espera de lo que conteste el datáfono: el final puede llegar antes que esa respuesta. */
    private var pidiendoCancelar = 0

    /** El intento que el datáfono aceptó cancelar porque se pidió aquí. */
    private var canceladoAqui: String? = null

    fun descartarSinEmpezar() {
        _sinEmpezar.value = null
    }

    fun descartarCobradaConTarjeta() {
        _cobradaConTarjeta.value = null
    }

    /** El intento que esta pantalla sigue: cuando acaba, se avisa o se va al ticket. */
    private var seguido: String? = null

    /** El último intento acabado que ya se ha tratado (aviso o ticket). */
    private var tratado: String? = null

    /** El último intento leído de la cuenta, para no perder el final si llega antes que el id de [CobrosTarjeta.empezar]. */
    private var ultimo: IntentoCobroTarjeta? = null

    private val _comprobando = MutableStateFlow(false)

    /** Hay una consulta al datáfono en curso: no se lanza otra. */
    val comprobando: StateFlow<Boolean> = _comprobando.asStateFlow()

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

    init {
        // El intento de la cuenta abierta, según cambia: así se entra en su espera al abrir el cobro de una cuenta
        // con uno pendiente, y se ve el final del que se empezó aquí.
        val tarjeta = tarjeta
        if (tarjeta != null) {
            viewModelScope.launch {
                cuentaId.flatMapLatest { id -> if (id == null) flowOf(null) else tarjeta.observar(id) }
                    .collect { i ->
                        ultimo = i?.takeIf { it.cuentaId == cuentaId.value }
                        alCambiarIntento(ultimo)
                    }
            }
            // Cobrada de otra forma o anulada: lo que pasó con la tarjeta ya no importa.
            viewModelScope.launch {
                estado.collect { if (it.cargada && it.cuenta?.estado?.viva != true) descartarAvisoTarjeta() }
            }
        }
    }

    /** Vuelve a mirar si el cobro en curso sigue esperando al datáfono (la pantalla lo pide mientras espera). */
    fun revisarEspera() {
        val i = _intento.value
        _esperandoDatafono.value = i != null && i.estado == EstadoIntento.IN_PROGRESS && tarjeta?.enCurso(i.id) == true
    }

    private fun alCambiarIntento(i: IntentoCobroTarjeta?) {
        alCambiarIntentoSinRevisar(i)
        revisarEspera()
    }

    private fun alCambiarIntentoSinRevisar(i: IntentoCobroTarjeta?) {
        when {
            i == null -> _intento.value = null
            i.pendiente -> {
                seguido = i.id
                _intento.value = i
                descartarAvisoTarjeta()
            }
            else -> {
                _intento.value = null
                // Solo el que se seguía, y una sola vez: el final puede llegar por el flujo y otra vez por [seguir].
                if (i.id != seguido || i.id == tratado) return
                seguido = null
                tratado = i.id
                when (i.estado) {
                    EstadoIntento.APPROVED -> {
                        val venta = i.ventaId
                        if (venta != null) {
                            _cobradaConTarjeta.value = venta
                        } else {
                            val cuenta = estado.value.cuenta?.takeIf { it.id == i.cuentaId }?.nombre
                            _cobrosSinVenta.update { it + CobroSinVenta(i.id, i.importe, i.codigoTransaccion, cuenta) }
                        }
                    }
                    EstadoIntento.DECLINED ->
                        if (noLlegoAEmpezar(i.motivoDenegacion)) {
                            _sinEmpezar.value = i.motivoDenegacion
                        } else {
                            _avisoTarjeta.value = AvisoTarjeta("Tarjeta denegada", i.motivoDenegacion?.takeIf { it.isNotBlank() })
                        }
                    EstadoIntento.CANCELLED ->
                        if (pidiendoCancelar > 0 || canceladoAqui == i.id) {
                            avisar("Cobro cancelado")
                        } else {
                            _avisoTarjeta.value = AvisoTarjeta("Cobro cancelado", "Se ha cancelado en el datáfono.")
                        }
                    // «No se cobró»: la cuenta queda libre, sin más.
                    else -> Unit
                }
            }
        }
    }

    /** Sigue el intento [id]; si ya acabó antes de saber su id, se trata ahora. */
    private fun seguir(id: String) {
        seguido = id
        ultimo?.takeIf { it.id == id }?.let(::alCambiarIntento)
    }

    /** Otro cobro empieza limpio: sin lo tecleado ni el diálogo del PIN que quedara abierto del anterior. */
    fun abrir(id: String) {
        if (cuentaId.value == id) return
        texto.value = ""
        descartarPin()
        descartarCajaDeOtraJornada()
        formaPendiente = FormaCobro.EFECTIVO
        numeroPendiente = null
        seguido = null
        ultimo = null
        _intento.value = null
        _esperandoDatafono.value = false
        _cobradaConTarjeta.value = null
        _sinEmpezar.value = null
        descartarAvisoTarjeta()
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

    /**
     * «Tarjeta»: empieza el cobro con el datáfono (spec §4). Mismas esperas que [cobrar]: la caja cerrada y el PIN
     * del encargado, que se comprueban antes de llamar al datáfono. Después la pantalla sigue el intento.
     */
    fun cobrarConDatafono() {
        formaPendiente = FormaCobro.TARJETA
        cobrarYa({}, puedePedirCaja = true)
    }

    /** «Cancelar» en la espera: solo pide al datáfono que cancele; si dice que no, se sigue esperando. */
    fun cancelarDatafono() {
        val i = _intento.value ?: return
        val t = tarjeta ?: return
        pidiendoCancelar++
        lanzar {
            try {
                if (t.cancelar(i.id)) canceladoAqui = i.id
            } finally {
                pidiendoCancelar--
            }
        }
    }

    /** «Comprobar ahora», y la consulta sola de cada ~10 s mientras la pantalla enseña el desconocido. */
    fun comprobarDatafono() {
        val i = _intento.value ?: return
        val t = tarjeta ?: return
        if (!_comprobando.compareAndSet(false, true)) return
        lanzar {
            try {
                t.comprobar(i.id)
            } finally {
                _comprobando.value = false
            }
        }
    }

    /**
     * «Resolver a mano» (spec §5): [cobrado] es «Sí se cobró», con el [numeroOperacion] del recibo (null es «Sin
     * recibo»); si no, «No se cobró». Mismas esperas que los cobros (la caja y el PIN del encargado). «Sí se cobró»
     * va al ticket al cerrarse la cuenta; «No se cobró» la deja libre en el cobro.
     */
    fun resolverDatafono(cobrado: Boolean, numeroOperacion: String?, alCobrar: (ventaId: String) -> Unit = {}) {
        formaPendiente = FormaCobro.RESOLVER
        cobradoPendiente = cobrado
        numeroPendiente = numeroOperacion
        cobrarYa(alCobrar, puedePedirCaja = true)
    }

    /** El botón del diálogo del PIN: resolver a mano no es cobrar. */
    val textoBotonPin: String get() = if (formaPendiente == FormaCobro.RESOLVER) "Resolver con el PIN" else "Cobrar con el PIN"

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

    private enum class FormaCobro { EFECTIVO, TARJETA_MANUAL, TARJETA, RESOLVER }

    /** «Sí se cobró» (true) o «No se cobró» al resolver a mano. */
    private var cobradoPendiente = false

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
                    FormaCobro.TARJETA -> {
                        val t = tarjeta ?: return@lanzar
                        val id = t.empezar(c.id, c.version, pin)
                        descartarPin()
                        // Un cobro muy corto puede acabar sin que se vea empezar; si ya se ha tratado, el aviso es el suyo.
                        if (tratado != id) descartarAvisoTarjeta()
                        seguir(id)
                        null
                    }
                    FormaCobro.RESOLVER -> {
                        val r = resolverTarjeta ?: return@lanzar
                        val i = _intento.value ?: return@lanzar
                        // El final lo trae el intento: «Sí se cobró» va al ticket, como un aprobado.
                        seguido = i.id
                        // Antes de darlo por no cobrado, una última pregunta: si contesta, manda el datáfono.
                        if (!cobradoPendiente) tarjeta?.comprobar(i.id)
                        r(i.id, cobradoPendiente, numeroPendiente, pin)
                        descartarPin()
                        null
                    }
                }
                if (ventaId != null) {
                    descartarPin()
                    alCobrar(ventaId)
                }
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
