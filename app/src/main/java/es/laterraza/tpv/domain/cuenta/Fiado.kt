package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents

/**
 * Fiado de la fase 4: la cuenta de cliente del bar, sus movimientos y su saldo.
 *
 * No es la [Cuenta] de mesa del día: es una ficha persistente del cliente que
 * vive de unos días a otros, con las deudas que el bar quiera llevar. El saldo
 * no se guarda: se calcula de los movimientos (suma de altas menos pagos) y
 * nunca puede ser negativo.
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
) {
    init {
        if (!importe.isPositive()) {
            throw ErrorCuenta.TransicionInvalida("El importe del movimiento tiene que ser mayor que cero")
        }
    }
}

/** Los movimientos de un cliente, en el orden en que se dieron. */
fun movimientosDe(clienteId: String, movimientos: List<MovimientoFiado>): List<MovimientoFiado> =
    movimientos.filter { it.clienteId == clienteId }

/**
 * Saldo pendiente de unos movimientos: suma de altas menos pagos.
 *
 * Un pago mayor que el saldo pendiente se rechaza: no se regala ni genera saldo
 * a favor. Comprueba en el orden en que llegan los movimientos, así que un pago
 * no puede dejar nunca el saldo negativo.
 */
fun saldo(movimientos: List<MovimientoFiado>): Cents {
    var acumulado = Cents.ZERO
    for (m in movimientos) {
        when (m.tipo) {
            TipoMovimientoFiado.ALTA -> acumulado += m.importe
            TipoMovimientoFiado.PAGO -> {
                if (m.importe > acumulado) {
                    throw ErrorCuenta.TransicionInvalida(
                        "El pago (${m.importe.format()}) supera el saldo pendiente (${acumulado.format()})",
                    )
                }
                acumulado -= m.importe
            }
        }
    }
    return acumulado
}

/** Saldo pendiente de un cliente, calculado de sus movimientos. */
fun saldoDe(clienteId: String, movimientos: List<MovimientoFiado>): Cents =
    saldo(movimientosDe(clienteId, movimientos))
