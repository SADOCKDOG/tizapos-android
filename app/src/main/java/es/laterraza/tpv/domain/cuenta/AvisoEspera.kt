package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.sala.Pase

/** «Segundos en espera desde hace 25 min». */
data class AvisoEspera(val pase: String, val minutos: Long) {
    val texto: String get() = "$pase en espera desde hace $minutos min"
}

/**
 * El pase que lleva más rato EN_ESPERA pasado su aviso, o null. Solo avisan los
 * pases con [Pase.avisoMinutos]; se cuenta desde que se envió la línea.
 */
fun Cuenta.avisoEspera(pases: Map<String, Pase>, ahora: Long): AvisoEspera? =
    lineas.asSequence()
        .filter { it.estado == EstadoLinea.EN_ESPERA }
        .mapNotNull { l ->
            val pase = pases[l.paseId] ?: return@mapNotNull null
            val limite = pase.avisoMinutos ?: return@mapNotNull null
            val desde = l.enviadaTs ?: return@mapNotNull null
            val minutos = ((ahora - desde) / 60_000L).coerceAtLeast(0)
            AvisoEspera(pase.nombre, minutos).takeIf { minutos >= limite }
        }
        .maxByOrNull { it.minutos }
