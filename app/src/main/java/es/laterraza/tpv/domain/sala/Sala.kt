package es.laterraza.tpv.domain.sala

/** Zona del bar. Barra es la única sin mesas: sus cuentas llevan el nombre del cliente. */
data class Zona(val id: String, val nombre: String, val tieneMesas: Boolean, val orden: Int)

data class Mesa(val id: String, val zonaId: String, val nombre: String, val plazas: Int, val orden: Int)

/**
 * Pase de la comanda. Si [marchaAlEnviar] es falso, lo enviado queda EN_ESPERA
 * hasta que el camarero lo marcha; con [avisoMinutos], la Sala avisa si algo
 * lleva ese rato esperando. Nunca se borra: se da de baja.
 */
data class Pase(
    val id: String,
    val nombre: String,
    val orden: Int,
    val marchaAlEnviar: Boolean,
    val activo: Boolean = true,
    val avisoMinutos: Int? = null,
)

/**
 * Puesto de preparación. [avisaPedidosBarra] falso significa que, en una cuenta
 * de barra, lo de este puesto lo sirve el barman en el momento y no genera
 * comanda. Sin cocina abierta, lo de un puesto con [esCocina] no se puede pedir.
 */
data class Puesto(
    val id: String,
    val nombre: String,
    val avisaPedidosBarra: Boolean,
    val esCocina: Boolean = false,
    /** La impresora principal; null = la de caja (§7.4). */
    val impresoraId: String? = null,
    /** La de respaldo: recibe las comandas si la principal no responde (§6.4). */
    val respaldoId: String? = null,
)

data class PlanoSala(val zonas: List<Zona>, val mesas: List<Mesa>) {

    fun mesasDe(zonaId: String): List<Mesa> = mesas.filter { it.zonaId == zonaId }.sortedBy { it.orden }

    val zonaBarra: Zona? get() = zonas.firstOrNull { !it.tieneMesas }

    companion object {
        val VACIO = PlanoSala(emptyList(), emptyList())
    }
}
