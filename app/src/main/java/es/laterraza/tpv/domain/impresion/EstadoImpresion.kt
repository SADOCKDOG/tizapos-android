package es.laterraza.tpv.domain.impresion

/** Lo que el ticket en pantalla cuenta de su papel. */
enum class EstadoImpresion(val texto: String) {
    IMPRIMIENDO("Imprimiendo…"),
    IMPRESO("Impreso"),
    NO_IMPRESO("No se ha impreso"),
}

/** Mira solo los TICKET (el cajón no cuenta): manda el último creado; a igual instante, el último de la lista. Sin ticket, null. */
fun estadoImpresion(trabajos: List<TrabajoImpresion>): EstadoImpresion? =
    trabajos.filter { it.tipo == TipoTrabajo.TICKET }.sortedBy { it.creadoTs }.lastOrNull()?.let {
        when (it.estado) {
            EstadoTrabajo.PENDIENTE -> EstadoImpresion.IMPRIMIENDO
            EstadoTrabajo.IMPRESO -> EstadoImpresion.IMPRESO
            EstadoTrabajo.FALLIDO -> EstadoImpresion.NO_IMPRESO
        }
    }
