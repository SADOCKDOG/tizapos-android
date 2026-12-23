package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.caja.CentsSerializer
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.money.Cents
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val TITULO = Estilo(negrita = true)
private val JSON = Json { ignoreUnknownKeys = true }

@Serializable
data class LineaFiadoImpresa(
    val cantidad: Int,
    val nombre: String,
    val formato: String,
    val invitacion: Boolean,
    @Serializable(with = CentsSerializer::class) val importe: Cents,
)

@Serializable
data class DeudaImpresa(
    val ts: Long,
    val ticket: String?,
    /** «Mesa I1 · Atendió Paco»; vacío si no se sabe. */
    val contexto: String,
    val lineas: List<LineaFiadoImpresa>,
    @Serializable(with = CentsSerializer::class) val importe: Cents,
    @Serializable(with = CentsSerializer::class) val pendiente: Cents,
)

/** El detalle de lo que debe un cliente, fijado al pedirlo: el papel dice lo que se debía en ese momento. */
@Serializable
data class DatosDetalleFiado(
    val ts: Long,
    val cliente: String,
    val deudas: List<DeudaImpresa>,
    val emisorId: String? = null,
) {
    val total: Cents get() = deudas.fold(Cents.ZERO) { a, d -> a + d.pendiente }

    fun comoTexto(): String = JSON.encodeToString(serializer(), this)

    companion object {
        /** null si no hay texto o no se puede leer: el trabajo queda fallido, sin parar la impresora. */
        fun leer(texto: String?): DatosDetalleFiado? =
            texto?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/**
 * El detalle de la deuda, para que el cliente la revise antes de pagar: cada ticket por fecha con sus productos, lo que
 * ya pagó y el total. Como la precuenta, dice «NO ES FACTURA» arriba y abajo; sin IVA, que va en los tickets.
 */
fun maquetaDetalleFiado(d: DatosDetalleFiado, emisor: Emisor?, zona: ZoneId, columnas: Int): Documento {
    val b = mutableListOf<Bloque>()
    fun par(izq: String, der: String) { b += Bloque.Texto(fila(izq, cortar(der, columnas / 2), columnas)) }
    fun fecha(ts: Long) = FECHA.format(Instant.ofEpochMilli(ts).atZone(zona))
    cabecera(b, emisor, columnas)
    b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Texto("Detalle de la deuda", TITULO)
    par("Cliente", d.cliente)
    b += Bloque.Texto(fecha(d.ts))
    b += Bloque.Raya
    d.deudas.forEach { deuda ->
        b += Bloque.Texto(fila(fecha(deuda.ts), deuda.ticket.orEmpty(), columnas), TITULO)
        if (deuda.contexto.isNotEmpty()) partir(deuda.contexto, columnas).forEach { b += Bloque.Texto(it) }
        deuda.lineas.forEach { b += filaProducto(it.cantidad, it.nombre, it.formato, it.invitacion, it.importe, columnas) }
        par("Importe", deuda.importe.format())
        if (deuda.pendiente < deuda.importe) {
            par("Ya pagado", "-${(deuda.importe - deuda.pendiente).format()}")
            par("Queda", deuda.pendiente.format())
        }
        b += Bloque.Raya
    }
    b += Bloque.Texto(fila("TOTAL PENDIENTE", d.total.format(), columnas), TITULO)
    b += Bloque.Salto
    b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}
