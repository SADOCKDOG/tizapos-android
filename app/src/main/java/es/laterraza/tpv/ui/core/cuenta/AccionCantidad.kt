package es.laterraza.tpv.ui.core.cuenta

/** Lo que hace el botón principal de la ventana de cantidad. */
enum class AccionCantidad { ANADIR, SIN_CAMBIOS, MODIFICAR, QUITAR }

/**
 * @param pendiente lo que ya hay sin enviar de ese formato, o null si no hay nada.
 * @param elegida la cantidad que marca la ventana.
 */
fun accionCantidad(pendiente: Int?, elegida: Int): AccionCantidad = when {
    pendiente == null -> AccionCantidad.ANADIR
    elegida == pendiente -> AccionCantidad.SIN_CAMBIOS
    elegida <= 0 -> AccionCantidad.QUITAR
    else -> AccionCantidad.MODIFICAR
}

/** Sin nada pendiente se añade al menos 1; con algo pendiente se puede bajar a 0 para quitarlo. */
fun cantidadMinima(pendiente: Int?): Int = if (pendiente == null) 1 else 0

const val CANTIDAD_MAXIMA = 99
