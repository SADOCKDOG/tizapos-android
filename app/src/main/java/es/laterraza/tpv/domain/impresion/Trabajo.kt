package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.sala.Puesto

/** Se guarda por nombre: uno nuevo va siempre al final. */
enum class TipoTrabajo { COMANDA, ANULACION, PRECUENTA, TICKET, PRUEBA, CAJON, INFORME_X, CIERRE, FICHAJES, JUSTIFICANTE, DETALLE_FIADO }

enum class EstadoTrabajo { PENDIENTE, IMPRESO, FALLIDO }

/** §4.4: el trabajo queda fallido y no se reintenta solo. */
const val SIN_IMPRESORA = "Sin impresora configurada"

/** §6.3: un cajón que se abre medio minuto tarde ya no sirve. */
const val CADUCIDAD_CAJON_MS = 30_000L

/** Un papel que hay que sacar (§5.1). El destino se resuelve al enviarlo, no al crearlo. */
data class TrabajoImpresion(
    val id: String,
    val tipo: TipoTrabajo,
    val origenId: String,
    val puestoId: String?,
    val esCopia: Boolean = false,
    val estado: EstadoTrabajo = EstadoTrabajo.PENDIENTE,
    val intentos: Int = 0,
    val siguienteIntentoTs: Long,
    val ultimoError: String? = null,
    val desviado: Boolean = false,
    val impresoEnId: String? = null,
    val creadoTs: Long,
    val impresoTs: Long? = null,
    val creadoPor: String,
    /**
     * Texto que el papel saca de fuera del origen, fijado al crear el original, para que la copia salga igual
     * aunque después cambien las fichas: el nombre del cliente de un ticket «a cuenta» o los datos de un
     * justificante de pago ([DatosJustificante.comoTexto]) o del detalle de una deuda ([DatosDetalleFiado.comoTexto]). Null en el resto.
     */
    val textoExtra: String? = null,
) {
    fun impreso(impresoraId: String, ts: Long) =
        copy(estado = EstadoTrabajo.IMPRESO, impresoEnId = impresoraId, impresoTs = ts, ultimoError = null)

    fun fallido(error: String) = copy(estado = EstadoTrabajo.FALLIDO, ultimoError = error)

    /** Con avería se espera sin gastar intentos (§6.4). */
    fun aplazar(error: String, hasta: Long) = copy(siguienteIntentoTs = hasta, ultimoError = error)

    /** No conecta, tiempo agotado o conexión cortada: cuenta un intento (§5.2). */
    fun trasFallo(error: String, ahora: Long): TrabajoImpresion {
        val n = intentos + 1
        return when (val d = decidirTrasFallo(n)) {
            is TrasFallo.Reintentar -> copy(intentos = n, siguienteIntentoTs = ahora + d.esperaMs, ultimoError = error)
            TrasFallo.Fallido -> copy(intentos = n, estado = EstadoTrabajo.FALLIDO, ultimoError = error)
        }
    }

    /** §6.4: la principal no responde; sale por el respaldo con los intentos a cero. */
    fun desviar(ahora: Long) = copy(estado = EstadoTrabajo.PENDIENTE, desviado = true, intentos = 0, siguienteIntentoTs = ahora)

    /** Reimprimir un fallido: vuelve a empezar por la principal, como si fuera nuevo. */
    fun reencolar(ahora: Long) =
        copy(estado = EstadoTrabajo.PENDIENTE, intentos = 0, desviado = false, ultimoError = null, siguienteIntentoTs = ahora)

    companion object {
        fun deComanda(c: ComandaPuesto, id: String) = TrabajoImpresion(
            id = id,
            tipo = if (c.tipo == TipoComanda.ANULACION) TipoTrabajo.ANULACION else TipoTrabajo.COMANDA,
            origenId = c.id,
            puestoId = c.puestoId,
            siguienteIntentoTs = c.ts,
            creadoTs = c.ts,
            creadoPor = c.empleadoId,
        )

        /** Ticket, precuenta, cajón, informe X, cierre, fichajes o justificante: salen siempre por la impresora de caja, sin puesto. */
        fun deCaja(
            id: String,
            tipo: TipoTrabajo,
            origenId: String,
            ts: Long,
            creadoPor: String,
            esCopia: Boolean = false,
            textoExtra: String? = null,
        ) =
            TrabajoImpresion(
                id = id, tipo = tipo, origenId = origenId, puestoId = null, esCopia = esCopia,
                siguienteIntentoTs = ts, creadoTs = ts, creadoPor = creadoPor, textoExtra = textoExtra,
            )
    }
}

/** Intentos a 0, 2 y 5 s (§5.2). */
const val MAX_INTENTOS = 3
val ESPERAS_MS = listOf(2_000L, 3_000L)

sealed interface TrasFallo {
    data class Reintentar(val esperaMs: Long) : TrasFallo
    data object Fallido : TrasFallo
}

/** [intentos] son los ya hechos, contando el que acaba de fallar. */
fun decidirTrasFallo(intentos: Int): TrasFallo =
    if (intentos >= MAX_INTENTOS) TrasFallo.Fallido else TrasFallo.Reintentar(ESPERAS_MS[intentos - 1])

/** Con avería se vuelve a mirar cada 5 s, hasta 2 minutos (§6.4). */
const val ESPERA_AVERIA_MS = 5_000L
const val LIMITE_AVERIA_MS = 120_000L

/** Cada cuánto se mira si una impresora caída, o que no estaba lista la última vez, vuelve a estarlo (§6.4). */
const val SONDEO_CAIDAS_MS = 30_000L

/** Por dónde sale un trabajo y si va desviado al respaldo de su puesto. */
data class Ruta(val impresora: Impresora, val desviado: Boolean)

/**
 * La impresora a la que va el trabajo, solo entre las activas (§4.4).
 * Comanda y anulación: la principal del puesto o, si no hay, la de caja; si esa está
 * en [caidas] (o de baja) y el puesto tiene un respaldo activo distinto, el respaldo (§6.4).
 * Un trabajo ya desviado sale por el respaldo; si el respaldo ya no sirve, vuelve a la principal. Ticket, precuenta, cajón, informe X,
 * cierre, fichajes y justificante no se desvían.
 */
fun ruta(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?, caidas: Set<String>): Ruta? {
    val activas = impresoras.filter { it.activa }.associateBy { it.id }
    val caja = cajaId?.let { activas[it] }
    return when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
            val puesto = t.puestoId?.let { puestos[it] }
            val principal = puesto?.impresoraId?.let { activas[it] } ?: caja
            val respaldo = puesto?.respaldoId?.let { activas[it] }?.takeIf { it.id != principal?.id }
            when {
                t.desviado -> respaldo?.let { Ruta(it, true) } ?: principal?.let { Ruta(it, false) }
                (principal == null || principal.id in caidas) && respaldo != null -> Ruta(respaldo, true)
                else -> principal?.let { Ruta(it, false) }
            }
        }
        TipoTrabajo.TICKET, TipoTrabajo.PRECUENTA, TipoTrabajo.CAJON, TipoTrabajo.INFORME_X, TipoTrabajo.CIERRE, TipoTrabajo.FICHAJES,
        TipoTrabajo.JUSTIFICANTE, TipoTrabajo.DETALLE_FIADO -> caja?.let { Ruta(it, false) }
        TipoTrabajo.PRUEBA -> activas[t.origenId]?.let { Ruta(it, false) }
    }
}
