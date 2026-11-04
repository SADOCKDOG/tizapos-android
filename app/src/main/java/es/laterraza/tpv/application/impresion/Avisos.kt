package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.sala.Puesto

enum class Tono { BIEN, AVISO, MAL }

/** El chip de una impresora y lo que enseña su diálogo. */
data class AvisoImpresora(
    val id: String,
    val nombre: String,
    val ip: String,
    val texto: String,
    val tono: Tono,
    val ultimoError: String?,
    val pendientes: Int,
    val fallidos: Int,
    /** La avería que la impresora dice tener, aunque [texto] diga otra cosa. Los chips no la usan: es para el móvil, que no ve [ultimoError]. */
    val averia: String? = null,
)

data class VistaAvisos(val impresoras: List<AvisoImpresora> = emptyList(), val bandas: List<String> = emptyList())

private val AVERIAS = setOf(EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR)

/**
 * Los chips de las impresoras activas y las bandas de las caídas (§7). [pendientes] y
 * [fallidos] llevan, por trabajo, la impresora por la que sale. Un cajón fallido no cuenta:
 * no se reimprime y dejaría el chip en rojo todo el día.
 */
fun avisos(
    impresoras: List<Impresora>,
    cajaId: String?,
    puestos: Map<String, Puesto>,
    salud: Salud,
    pendientes: List<Pair<TrabajoImpresion, String?>>,
    fallidos: List<Pair<TrabajoImpresion, String?>>,
): VistaAvisos {
    val activas = impresoras.filter { it.activa }
    val chips = activas.map { i ->
        val suyos = pendientes.filter { it.second == i.id }.map { it.first }
        val rotos = fallidos.filter { it.second == i.id && it.first.tipo != TipoTrabajo.CAJON }.map { it.first }
        val estado = salud.estados[i.id]
        val (texto, tono) = when {
            i.id in salud.caidas || estado == EstadoImpresora.SIN_RESPUESTA -> "Sin respuesta" to Tono.MAL
            rotos.isNotEmpty() -> "${rotos.size} sin imprimir" to Tono.MAL
            estado != null && estado in AVERIAS -> estado.texto to Tono.AVISO
            suyos.any { it.intentos > 0 || it.ultimoError != null } -> "Reintentando" to Tono.AVISO
            else -> "Lista" to Tono.BIEN
        }
        val ultimoError = (suyos + rotos).filter { it.ultimoError != null }.maxByOrNull { it.creadoTs }?.ultimoError
        val averia = estado?.takeIf { it in AVERIAS }?.texto
        AvisoImpresora(i.id, i.nombre, i.host, texto, tono, ultimoError, suyos.size, rotos.size, averia)
    }
    val porId = activas.associateBy { it.id }
    val bandas = activas.filter { it.id in salud.caidas }.map { c ->
        if (c.id == cajaId) {
            "Caja no responde"
        } else {
            val respaldo = puestos.values
                .filter { it.impresoraId == c.id }
                .mapNotNull { p -> p.respaldoId?.let { porId[it] } }
                .firstOrNull { it.id != c.id && it.id !in salud.caidas }
            if (respaldo != null) "${c.nombre} no responde: las comandas salen por ${respaldo.nombre}" else "${c.nombre} no responde"
        }
    }
    return VistaAvisos(chips, bandas)
}
