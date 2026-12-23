package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.caja.CentsSerializer
import kotlinx.serialization.Serializable
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago

/**
 * Fiado de la fase 4: la cuenta de cliente del bar, sus movimientos y su saldo.
 *
 * No es la [Cuenta] de mesa del día: es una ficha persistente del cliente que
 * vive de unos días a otros, con las deudas que el bar quiera llevar. El saldo
 * no se guarda: se calcula de los movimientos (suma de altas menos pagos). Al
 * escribir, un pago nunca puede dejarlo negativo; al leer, un libro que dé
 * negativo queda «por revisar» en lugar de romper la app.
 */
enum class TipoMovimientoFiado { ALTA, PAGO }

/**
 * Ficha de un cliente «a cuenta». Es inmutable: la baja lógica es una copia con
 * `activa = false`, nunca un borrado.
 */
data class CuentaCliente(
    val id: String,
    val nombre: String,
    val activa: Boolean = true,
    val apodo: String? = null,
) {
    init {
        if (nombre.trim().isEmpty()) {
            throw ErrorCuenta.TransicionInvalida("La cuenta de cliente necesita un nombre")
        }
    }
}

/**
 * Un movimiento de la cuenta de cliente: el alta de una deuda (cobro «a cuenta»)
 * o un pago posterior que la liquida. Es inmutable: un error se corrige con otro
 * movimiento, no editando. El importe es siempre mayor que cero.
 *
 * Solo los pagos llevan [formaPago] (efectivo o tarjeta manual), [turnoId] (el
 * turno de caja en que entró el dinero) y [justificante] (su número
 * correlativo, `P-000001`…). Los pagos guardados antes del esquema 12 no tienen
 * ninguno de los tres y se siguen leyendo.
 */
data class MovimientoFiado(
    val id: String,
    val clienteId: String,
    val tipo: TipoMovimientoFiado,
    val importe: Cents,
    val ventaId: String?,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String? = null,
    val formaPago: MetodoPago? = null,
    val turnoId: String? = null,
    val justificante: Long? = null,
) {
    init {
        if (!importe.isPositive()) {
            throw ErrorCuenta.TransicionInvalida("El importe del movimiento tiene que ser mayor que cero")
        }
        if (tipo == TipoMovimientoFiado.ALTA && (formaPago != null || turnoId != null || justificante != null)) {
            throw ErrorCuenta.TransicionInvalida("Solo los pagos llevan forma de pago, turno y justificante")
        }
        if (formaPago == MetodoPago.A_CUENTA) {
            throw ErrorCuenta.TransicionInvalida("Una deuda no se paga «a cuenta»")
        }
        if (justificante != null && justificante <= 0) {
            throw ErrorCuenta.TransicionInvalida("El número de justificante tiene que ser mayor que cero")
        }
    }
}

/** Los movimientos de un cliente, en el orden en que se dieron. */
fun movimientosDe(clienteId: String, movimientos: List<MovimientoFiado>): List<MovimientoFiado> =
    movimientos.filter { it.clienteId == clienteId }

/** El saldo leído de un libro: correcto, o «por revisar» si los movimientos no cuadran. */
sealed interface EstadoSaldo {
    data class Correcto(val saldo: Cents) : EstadoSaldo
    data object PorRevisar : EstadoSaldo
}

/** El saldo pendiente si el libro cuadra; null si está por revisar. */
val EstadoSaldo.pendiente: Cents?
    get() = (this as? EstadoSaldo.Correcto)?.saldo

/** Para la pantalla: el importe («1,50 €») o «por revisar». */
fun EstadoSaldo.texto(): String = pendiente?.format() ?: "por revisar"

/**
 * Suma de altas menos pagos, sin depender del orden por hora: el reloj de la
 * tablet puede retroceder y dejar un pago con hora anterior a su alta.
 * [EstadoSaldo.PorRevisar] si da negativo. Nunca lanza: se usa al leer un libro
 * guardado, y un libro incoherente no puede cerrar la app.
 */
fun estadoSaldo(movimientos: List<MovimientoFiado>): EstadoSaldo {
    val total = movimientos.fold(0L) { acc, m ->
        when (m.tipo) {
            TipoMovimientoFiado.ALTA -> acc + m.importe.value
            TipoMovimientoFiado.PAGO -> acc - m.importe.value
        }
    }
    return if (total < 0) EstadoSaldo.PorRevisar else EstadoSaldo.Correcto(Cents(total))
}

/** Saldo pendiente de un cliente, calculado de sus movimientos. Nunca lanza. */
fun saldoDe(clienteId: String, movimientos: List<MovimientoFiado>): EstadoSaldo =
    estadoSaldo(movimientosDe(clienteId, movimientos))

/**
 * Lo que queda por pagar de cada deuda, por el id de su movimiento. Un pago no dice qué deuda salda, así que se
 * descuenta de la más antigua a la más reciente, en el orden del libro. La suma es el saldo.
 */
fun pendientePorDeuda(movimientos: List<MovimientoFiado>): Map<String, Cents> {
    var pagado = movimientos.filter { it.tipo == TipoMovimientoFiado.PAGO }.sumOf { it.importe.value }
    return movimientos.filter { it.tipo == TipoMovimientoFiado.ALTA }.associate { deuda ->
        val cubierto = minOf(pagado, deuda.importe.value)
        pagado -= cubierto
        deuda.id to Cents(deuda.importe.value - cubierto)
    }
}

/** Lo que un pago de [importe] descontaría de cada deuda del libro: solo las que toca, de la más antigua a la más reciente. */
fun repartoDelPago(movimientos: List<MovimientoFiado>, importe: Cents): Map<String, Cents> {
    var queda = importe.value
    return pendientePorDeuda(movimientos).mapValues { (_, pendiente) ->
        minOf(queda, pendiente.value).also { queda -= it }.let(::Cents)
    }.filterValues { it.isPositive() }
}

/**
 * El cliente de fiado al que corresponde una cuenta de barra: el activo que se llama igual. Los nombres de cliente no se
 * repiten, pero los de barra se recortan: si dos quedan iguales no se elige ninguno. Null también en las mesas.
 */
fun clienteDeBarra(nombreCuenta: String?, clientes: List<CuentaCliente>): CuentaCliente? {
    val nombre = nombreCuenta?.let(Cuenta::nombreEnBarra)?.takeIf { it.isNotEmpty() } ?: return null
    return clientes.filter { it.activa && Cuenta.nombreEnBarra(it.nombre).equals(nombre, ignoreCase = true) }.singleOrNull()
}

/** Lo que deben todos los clientes juntos: el total, a cuántos y cuántos tienen el saldo por revisar (esos no suman). */
@Serializable
data class TotalFiado(
    @Serializable(with = CentsSerializer::class) val pendiente: Cents,
    val clientesConDeuda: Int,
    val porRevisar: Int = 0,
)

/** El total pendiente de todo el [libro], incluidos los clientes dados de baja: la baja solo impide fiarles más. */
fun totalFiado(libro: List<MovimientoFiado>): TotalFiado {
    var pendiente = Cents.ZERO
    var conDeuda = 0
    var porRevisar = 0
    libro.groupBy { it.clienteId }.values.forEach { movimientos ->
        when (val estado = estadoSaldo(movimientos)) {
            is EstadoSaldo.Correcto -> if (estado.saldo.isPositive()) {
                pendiente += estado.saldo
                conDeuda++
            }
            EstadoSaldo.PorRevisar -> porRevisar++
        }
    }
    return TotalFiado(pendiente, conDeuda, porRevisar)
}

/** «Ningún cliente con deuda», «1 cliente con deuda» o «N clientes con deuda». */
fun TotalFiado.textoClientes(): String = when (clientesConDeuda) {
    0 -> "Ningún cliente con deuda"
    1 -> "1 cliente con deuda"
    else -> "$clientesConDeuda clientes con deuda"
}
