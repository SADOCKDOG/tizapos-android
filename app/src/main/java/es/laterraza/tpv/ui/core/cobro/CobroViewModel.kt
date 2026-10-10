package es.laterraza.tpv.ui.core.cobro

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
) {
    val total: Cents get() = cuenta?.total() ?: Cents.ZERO
    val desglose: List<DesgloseIva> get() = cuenta?.desgloseIva().orEmpty()
    val entregado: Cents? get() = leerImporte(texto)
    val cambio: Cents? get() = entregado?.let { Pago.cambio(total, it) }
    val superaLimite: Boolean get() = Venta.superaLimite(total)
    val puedeCobrar: Boolean get() = cuenta?.estado?.viva == true && cambio != null && !cobrando
}

@OptIn(ExperimentalCoroutinesApi::class)
class CobroViewModel(
    cuentas: OrderRepository,
    private val cobrarEnEfectivo: CobrarEnEfectivo,
) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)
    private val texto = MutableStateFlow("")
    private val cobrando = MutableStateFlow(false)

    private val cuenta = cuentaId.flatMapLatest { id ->
        if (id == null) flowOf(null to false) else cuentas.observarCuenta(id).map { it to true }
    }

    val estado: StateFlow<VistaCobro> = combine(cuentaId, cuenta, texto, cobrando) { id, (c, cargada), t, enCurso ->
        VistaCobro(id, c?.takeIf { it.id == id }, t, cargada, enCurso)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCobro())

    fun abrir(id: String) {
        if (cuentaId.value == id) return
        texto.value = ""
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

    fun cobrar(alCobrar: (ventaId: String) -> Unit) {
        val v = estado.value
        val c = v.cuenta ?: return
        if (cobrando.value) return
        cobrando.value = true
        lanzar {
            try {
                val cobro = cobrarEnEfectivo(c.id, c.version, v.entregado ?: Cents.ZERO)
                alCobrar(cobro.venta.id)
            } finally {
                cobrando.value = false
            }
        }
    }
}
