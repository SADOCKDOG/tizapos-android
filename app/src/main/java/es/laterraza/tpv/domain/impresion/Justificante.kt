package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.caja.CentsSerializer
import es.laterraza.tpv.domain.caja.textoDePago
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val TITULO = Estilo(negrita = true)

/** Lo que dice el papel arriba: no es una factura ni entra en la serie T. */
const val TITULO_JUSTIFICANTE = "Justificante de pago (no es factura)"

/** `P-000001`: la serie propia de los justificantes de pago, aparte de los tickets. */
fun numeroJustificante(numero: Long): String = String.format(Locale.ROOT, "P-%06d", numero)

private val JSON = Json { ignoreUnknownKeys = true }

/**
 * Lo que lleva un justificante de pago de un fiado (spec §4), fijado al guardar el pago: el nombre del cliente y
 * de quien cobró, y el saldo que quedó, tal como eran entonces. Va en el trabajo de impresión
 * ([TrabajoImpresion.textoExtra]) para que la copia salga igual que el original aunque después cambien las
 * fichas o el libro. [entregado] solo con efectivo.
 */
@Serializable
data class DatosJustificante(
    val numero: Long,
    val ts: Long,
    val cliente: String,
    @Serializable(with = CentsSerializer::class) val importe: Cents,
    val forma: MetodoPago,
    @Serializable(with = CentsSerializer::class) val entregado: Cents?,
    @Serializable(with = CentsSerializer::class) val saldoPendiente: Cents,
    val cobradoPor: String,
    val emisorId: String? = null,
) {
    /** El cambio que se dio, o null si no se pagó en efectivo. */
    val cambio: Cents? get() = entregado?.let { it - importe }

    fun comoTexto(): String = JSON.encodeToString(serializer(), this)

    companion object {
        /** null si no hay texto o no se puede leer: el trabajo queda fallido, sin parar la impresora. */
        fun leer(texto: String?): DatosJustificante? =
            texto?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/**
 * El justificante de pago de un fiado: datos del bar, título, número, fecha, cliente, importe, forma de pago (con
 * efectivo, entregado y cambio), saldo pendiente y quién cobró. Sin IVA: la deuda se facturó al fiar. Con [copia]
 * lleva «COPIA» arriba y por lo demás sale igual.
 */
fun maquetaJustificante(d: DatosJustificante, emisor: Emisor?, zona: ZoneId, columnas: Int, copia: Boolean = false): Documento {
    val b = mutableListOf<Bloque>()
    fun par(izq: String, der: String) { b += Bloque.Texto(fila(izq, cortar(der, columnas / 2), columnas)) }
    if (copia) {
        b += Bloque.Texto("COPIA", GRANDE)
        b += Bloque.Salto
    }
    cabecera(b, emisor, columnas)
    partir(TITULO_JUSTIFICANTE, columnas).forEach { b += Bloque.Texto(it, TITULO) }
    par("Número", numeroJustificante(d.numero))
    b += Bloque.Texto(FECHA.format(Instant.ofEpochMilli(d.ts).atZone(zona)))
    b += Bloque.Raya
    par("Cliente", d.cliente)
    par("Importe", d.importe.format())
    par("Forma de pago", textoDePago(d.forma))
    d.entregado?.let { par("Entregado", it.format()) }
    d.cambio?.let { par("Cambio", it.format()) }
    par("Saldo pendiente", d.saldoPendiente.format())
    b += Bloque.Raya
    par("Cobrado por", d.cobradoPor)
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}
