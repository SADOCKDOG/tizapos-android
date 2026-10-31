package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.cuenta.AccionCantidad
import es.laterraza.tpv.ui.core.cuenta.accionCantidad

/**
 * La línea que la ventana de cantidad corrige en el móvil: la última pendiente del borrador de
 * este móvil, de ese producto y formato, sin nota y que no sea invitación. Lo que dejó la caja
 * no se corrige desde aquí.
 */
fun lineaDelBorrador(cuenta: Cuenta?, productoId: String, formatoId: String): LineaCuenta? =
    cuenta?.lineas.orEmpty().lastOrNull {
        it.esDelBorrador() && it.productoId == productoId && it.formatoId == formatoId &&
            it.nota == null && !it.esInvitacion
    }

/** Lo que hace «Añadir» en la ventana de cantidad del móvil; quitar no pide motivo: es el borrador. */
fun aplicarCantidad(
    pendiente: LineaCuenta?,
    cantidad: Int,
    anadir: (cantidad: Int) -> Unit,
    cambiar: (lineaId: String, cantidad: Int) -> Unit,
    quitar: (lineaId: String) -> Unit,
) {
    when (accionCantidad(pendiente?.cantidad, cantidad)) {
        AccionCantidad.ANADIR -> anadir(cantidad)
        AccionCantidad.MODIFICAR -> cambiar(pendiente!!.id, cantidad)
        AccionCantidad.QUITAR -> quitar(pendiente!!.id)
        AccionCantidad.SIN_CAMBIOS -> Unit
    }
}
