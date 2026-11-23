package es.laterraza.tpv.domain.caja

import es.laterraza.tpv.domain.money.Cents
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

const val HORA_INICIO_JORNADA_POR_DEFECTO = "06:00"

/** La jornada de negocio: antes de [horaInicio], cuenta como el día anterior (spec §4.1). */
fun jornadaDe(ts: Long, horaInicio: LocalTime, zona: ZoneId): LocalDate {
    val local = Instant.ofEpochMilli(ts).atZone(zona).toLocalDateTime()
    return if (local.toLocalTime() < horaInicio) local.toLocalDate().minusDays(1) else local.toLocalDate()
}

/** Lee la hora de inicio de jornada; si falta o no es válida, las 06:00. */
fun leerHora(texto: String?): LocalTime =
    runCatching { LocalTime.parse(texto ?: HORA_INICIO_JORNADA_POR_DEFECTO) }.getOrDefault(LocalTime.parse(HORA_INICIO_JORNADA_POR_DEFECTO))

/** Serializador de [Cents] para guardar el resumen como JSON. */
object CentsSerializer : KSerializer<Cents> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Cents", PrimitiveKind.LONG)
    override fun serialize(encoder: Encoder, value: Cents) = encoder.encodeLong(value.value)
    override fun deserialize(decoder: Decoder): Cents = Cents(decoder.decodeLong())
}

/** Serializador de [LocalDate] (ISO) para guardar el resumen como JSON. */
object FechaSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

enum class TipoMovimiento { ENTRADA, SALIDA }

@Serializable
enum class MotivoMovimiento(val tipo: TipoMovimiento, val texto: String, val pideNota: Boolean) {
    CAMBIO(TipoMovimiento.ENTRADA, "Cambio", false),
    REPOSICION_FONDO(TipoMovimiento.ENTRADA, "Reposición de fondo", false),
    OTRA_ENTRADA(TipoMovimiento.ENTRADA, "Otro", true),
    PAGO_PROVEEDOR(TipoMovimiento.SALIDA, "Pago a proveedor", false),
    RETIRADA_CAJA_FUERTE(TipoMovimiento.SALIDA, "Retirada a caja fuerte", false),
    OTRA_SALIDA(TipoMovimiento.SALIDA, "Otro", true),
}

@Serializable
enum class MotivoDescuadre(val texto: String, val pideNota: Boolean) {
    CAMBIO_MAL_DADO("Cambio mal dado", false),
    VENTA_SIN_COBRAR("Venta sin cobrar", false),
    MOVIMIENTO_SIN_APUNTAR("Entrada o salida sin apuntar", false),
    ERROR_AL_CONTAR("Error al contar", false),
    OTRO("Otro", true),
}

/** Motivo de abrir el cajón sin cobrar: lista fija, sin texto libre (spec §5). */
@Serializable
enum class MotivoCajon(val texto: String, val pideNota: Boolean) {
    DAR_CAMBIO("Dar cambio", false),
    ERROR_COBRO("Error en un cobro", false),
    OTRO("Otro", true),
}

/** Billetes y monedas del recuento, en céntimos, de mayor a menor. */
val DENOMINACIONES: List<Long> = listOf(50000, 20000, 10000, 5000, 2000, 1000, 500, 200, 100, 50, 20, 10, 5, 2, 1)

@Serializable
data class Recuento(
    val porDenominacion: Map<Long, Int>?,
    @Serializable(with = CentsSerializer::class) val total: Cents,
) {
    companion object {
        fun dePiezas(m: Map<Long, Int>): Recuento {
            require(m.keys.all { it in DENOMINACIONES }) { "Denominación no válida" }
            require(m.values.all { it >= 0 }) { "Cantidad negativa" }
            return Recuento(m.filterValues { it > 0 }, Cents(m.entries.sumOf { it.key * it.value }))
        }

        fun deTotal(c: Cents): Recuento {
            require(c.value >= 0) { "Total negativo" }
            return Recuento(null, c)
        }
    }
}

@Serializable
data class Cierre(
    val ts: Long,
    val porId: String,
    val recuento: Recuento,
    @Serializable(with = CentsSerializer::class) val esperado: Cents,
    @Serializable(with = CentsSerializer::class) val descuadre: Cents,
    val motivo: MotivoDescuadre?,
    val nota: String?,
    val numeroZ: Int,
)

/** Un turno de caja; uno por jornada. Una vez [cerrado], nada lo modifica. */
data class Turno(
    val id: String,
    val jornada: LocalDate,
    val abiertoTs: Long,
    val abiertoPor: String,
    val fondo: Cents,
    val fondoEsperado: Cents?,
    val motivoFondo: String?,
    val cerrado: Cierre?,
)

@Serializable
data class Movimiento(
    val id: String,
    val turnoId: String,
    val ts: Long,
    val motivo: MotivoMovimiento,
    @Serializable(with = CentsSerializer::class) val importe: Cents,
    val nota: String?,
    val porId: String,
)

@Serializable
data class Arqueo(
    @Serializable(with = CentsSerializer::class) val fondo: Cents,
    @Serializable(with = CentsSerializer::class) val ventasEfectivo: Cents,
    @Serializable(with = CentsSerializer::class) val entradas: Cents,
    @Serializable(with = CentsSerializer::class) val salidas: Cents,
    /** Lo cobrado en efectivo de deudas de fiado en el turno: no es venta, pero entra en el cajón. 0 en los Z de antes. */
    @Serializable(with = CentsSerializer::class) val efectivoFiado: Cents = Cents.ZERO,
) {
    /** Fondo + ventas en efectivo + cobros de fiado en efectivo + entradas − salidas. */
    val esperado: Cents get() = fondo + ventasEfectivo + efectivoFiado + entradas - salidas

    /** Contado − esperado: positivo sobra, negativo falta. */
    fun descuadre(contado: Cents): Cents = contado - esperado

    /** Lo que se retira de la caja dejando [fondoFijo]; nunca negativo. */
    fun retirada(contado: Cents, fondoFijo: Cents): Cents = Cents(maxOf(0L, (contado - fondoFijo).value))
}

sealed class ErrorCaja(mensaje: String) : Exception(mensaje) {
    class CajaCerrada : ErrorCaja("La caja está cerrada: ábrela para cobrar")

    class CajaDeOtraJornada(val jornada: LocalDate) :
        ErrorCaja("Hay una caja sin cerrar del día ${jornada.dayOfMonth}: ciérrala antes")

    class YaAbierta : ErrorCaja("La caja ya está abierta")

    class MotivoNecesario : ErrorCaja("Elige un motivo")

    class NotaNecesaria : ErrorCaja("Escribe una nota")

    class ImporteNoValido : ErrorCaja("Escribe un importe mayor que cero")

    /** El cierre espera: [mesa] tiene un cobro con tarjeta del que no se sabe si se cobró. */
    class CobroTarjetaSinResolver(val mesa: String) :
        ErrorCaja("Hay un cobro con tarjeta sin resolver en la mesa $mesa")
}

fun numeroZ(n: Int): String = String.format(Locale.ROOT, "Z-%04d", n)
