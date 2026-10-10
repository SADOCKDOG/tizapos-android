package es.laterraza.tpv.domain.cuenta

/** Motivo de la lista cerrada `void_reasons`. */
data class MotivoAnulacion(
    val id: String,
    val texto: String,
    val gastado: Gastado,
    val exigeNota: Boolean,
    val orden: Int = 0,
) {
    /**
     * Si el producto se gastó. Con SEGUN_ESTADO, se gastó si la cocina o la
     * barra ya lo estaban preparando o lo habían servido.
     */
    fun seGasto(estado: EstadoLinea): Boolean = when (gastado) {
        Gastado.SI -> true
        Gastado.NO -> false
        Gastado.SEGUN_ESTADO -> estado == EstadoLinea.MARCHADA || estado == EstadoLinea.SERVIDA
    }

    /** Devuelve la nota limpia, o null; falla si el motivo la exige y no la hay. */
    fun validarNota(nota: String?): String? {
        val limpia = nota?.trim()?.takeIf { it.isNotEmpty() }
        if (exigeNota && limpia == null) {
            throw ErrorCuenta.MotivoObligatorio("El motivo «$texto» exige una nota")
        }
        return limpia
    }
}
