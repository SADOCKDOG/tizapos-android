package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.sala.Puesto

enum class TipoTrabajo { COMANDA, ANULACION, PRECUENTA, TICKET, PRUEBA, CAJON }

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

        /** Ticket, precuenta o cajón: salen siempre por la impresora de caja, sin puesto. */
        fun deCaja(id: String, tipo: TipoTrabajo, origenId: String, ts: Long, creadoPor: String, esCopia: Boolean = false) =
            TrabajoImpresion(
                id = id, tipo = tipo, origenId = origenId, puestoId = null, esCopia = esCopia,
                siguienteIntentoTs = ts, creadoTs = ts, creadoPor = creadoPor,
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

/**
 * La impresora a la que va el trabajo, solo entre las activas (§4.4).
 * Comanda y anulación: la principal del puesto o, si no hay, la de caja.
 * El respaldo aún no se usa: llega con la entrega 4.
 */
fun destino(t: TrabajoImpresion, impresoras: List<Impresora>, puestos: Map<String, Puesto>, cajaId: String?): Impresora? {
    val activas = impresoras.filter { it.activa }.associateBy { it.id }
    val caja = cajaId?.let { activas[it] }
    return when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> t.puestoId?.let { puestos[it] }?.impresoraId?.let { activas[it] } ?: caja
        TipoTrabajo.TICKET, TipoTrabajo.PRECUENTA, TipoTrabajo.CAJON -> caja
        TipoTrabajo.PRUEBA -> activas[t.origenId]
    }
}
