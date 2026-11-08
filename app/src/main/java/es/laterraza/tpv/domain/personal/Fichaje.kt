package es.laterraza.tpv.domain.personal

import java.time.LocalDate

enum class EstadoTramo { VIGENTE, ANULADO }

enum class OrigenTramo { FICHADO, ANADIDO }

/** Por qué el encargado corrige, anula o añade un tramo (lista fija). */
enum class MotivoCorreccion(val texto: String, val pideNota: Boolean = false) {
    OLVIDO("Olvidó fichar"),
    OTRA_HORA("Fichó a otra hora"),
    ERROR("Fichaje por error"),
    OTRO("Otro", pideNota = true),
}

/** Una versión de un tramo. La vigente es la que no está [sustituido]. */
data class Tramo(
    val id: String,
    val empleadoId: String,
    val jornada: LocalDate,
    val entrada: Long,
    val salida: Long?, // null = abierto («Sin salida» si no es de la jornada en curso)
    val origen: OrigenTramo,
    val relojSospechoso: Boolean,
    val sustituyeA: String?, // id de la versión anterior
    val sustituido: Boolean,
    val estado: EstadoTramo,
    val motivo: MotivoCorreccion?,
    val nota: String?,
    val corregidoPor: String?,
    val corregidoTs: Long?,
) {
    val abierto: Boolean get() = salida == null && estado == EstadoTramo.VIGENTE

    /** Una salida anterior a la entrada (reloj atrasado al fichar) cuenta 0, no resta. */
    fun minutos(): Long = if (estado == EstadoTramo.ANULADO || salida == null) 0 else ((salida - entrada) / 60_000).coerceAtLeast(0)
}

sealed interface ErrorTramo {
    val mensaje: String

    data object SalidaAntesDeEntrada : ErrorTramo {
        override val mensaje = "La salida tiene que ser posterior a la entrada"
    }

    data object HoraFutura : ErrorTramo {
        override val mensaje = "No puede haber horas futuras"
    }

    data class Solape(val conId: String) : ErrorTramo {
        override val mensaje = "Se solapa con otro tramo de la misma persona"
    }

    data object MotivoSinNota : ErrorTramo {
        override val mensaje = "Con «Otro» hay que escribir una nota"
    }
}

/**
 * Errores de un tramo nuevo o corregido frente a los demás vigentes del mismo empleado (excluido [ignorarId]).
 * Un tramo abierto ocupa hasta [ahora]. Dos tramos que solo se tocan en un extremo no se solapan.
 */
fun erroresTramo(entrada: Long, salida: Long?, ahora: Long, otros: List<Tramo>, ignorarId: String?): List<ErrorTramo> {
    val errores = mutableListOf<ErrorTramo>()
    if (salida != null && salida <= entrada) errores += ErrorTramo.SalidaAntesDeEntrada
    if (entrada > ahora || (salida != null && salida > ahora)) errores += ErrorTramo.HoraFutura
    if (errores.isEmpty()) {
        val fin = salida ?: ahora
        otros.firstOrNull {
            it.estado == EstadoTramo.VIGENTE && !it.sustituido && it.id != ignorarId &&
                entrada < (it.salida ?: ahora) && it.entrada < fin
        }?.let { errores += ErrorTramo.Solape(it.id) }
    }
    return errores
}

/** Suma de minutos por jornada de los tramos vigentes y no anulados. */
fun minutosPorJornada(tramos: List<Tramo>): Map<LocalDate, Long> =
    tramos.filter { !it.sustituido && it.estado == EstadoTramo.VIGENTE }
        .groupBy { it.jornada }
        .mapValues { (_, v) -> v.sumOf { it.minutos() } }
