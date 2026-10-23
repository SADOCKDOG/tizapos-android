package es.laterraza.tpv.domain.impresion

/** Lo que contesta la impresora a `DLE EOT`. */
enum class EstadoImpresora(val texto: String) {
    LISTA("Lista"),
    SIN_PAPEL("Sin papel"),
    TAPA_ABIERTA("Tapa abierta"),
    CON_ERROR("Con error"),
    SIN_RESPUESTA("Sin respuesta"),
}

/** Cómo acabó un envío. OK quiere decir que la impresora aceptó los bytes. */
enum class ResultadoEnvio(val texto: String) {
    OK("Impreso"),
    NO_CONECTA("No conecta"),
    TIEMPO_AGOTADO("No responde a tiempo"),
    CORTADO("Conexión cortada"),
    SIN_PAPEL("Sin papel"),
    TAPA_ABIERTA("Tapa abierta"),
    CON_ERROR("Con error"),
}

/** Lo que un envío dice del estado de la impresora: si no contesta, «Sin respuesta». */
fun ResultadoEnvio.comoEstado(): EstadoImpresora = when (this) {
    ResultadoEnvio.OK -> EstadoImpresora.LISTA
    ResultadoEnvio.SIN_PAPEL -> EstadoImpresora.SIN_PAPEL
    ResultadoEnvio.TAPA_ABIERTA -> EstadoImpresora.TAPA_ABIERTA
    ResultadoEnvio.CON_ERROR -> EstadoImpresora.CON_ERROR
    ResultadoEnvio.NO_CONECTA, ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO -> EstadoImpresora.SIN_RESPUESTA
}

/** La última prueba de una impresora, para enseñarla en su ficha. */
data class ResultadoPrueba(val estado: EstadoImpresora, val envio: ResultadoEnvio) {
    val bien: Boolean get() = envio == ResultadoEnvio.OK

    /** «Tapa abierta», o «Impreso (estado: Lista)» si el estado añade algo. */
    val texto: String get() = if (envio.texto == estado.texto) envio.texto else "${envio.texto} (estado: ${estado.texto})"
}

/** Lo que enseña Gestión › Impresoras: todas, y cuál es la de caja. */
data class ImpresorasGestion(val impresoras: List<Impresora>, val cajaId: String?) {
    val caja: Impresora? get() = impresoras.firstOrNull { it.id == cajaId }
}
