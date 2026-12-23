package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.impresion.VistaAvisos
import kotlinx.serialization.Serializable

// Lo que viaja entre el Core y la comandera para la Sala y la Cuenta (spec de la entrega 2, §4).
// Los importes van en céntimos y el IVA en porcentaje entero, como en el dominio.

@Serializable data class ZonaDto(val id: String, val nombre: String, val tieneMesas: Boolean, val orden: Int)

@Serializable data class MesaDto(val id: String, val zonaId: String, val nombre: String, val plazas: Int, val orden: Int)

@Serializable data class PaseDto(val id: String, val nombre: String, val orden: Int, val marchaAlEnviar: Boolean, val avisoMinutos: Int? = null)

/** Motivo de anulación; `gastado` viaja como el nombre del enum (SI, NO o SEGUN_ESTADO). */
@Serializable data class MotivoDto(val id: String, val texto: String, val gastado: String, val exigeNota: Boolean, val orden: Int)

@Serializable data class LineaDto(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioCents: Long,
    val iva: Int,
    val nota: String? = null,
    val paseId: String,
    val puestoId: String,
    val creadaTs: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val estado: String,
    val esInvitacion: Boolean = false,
    val motivoInvitacion: String? = null,
    val enviadaTs: Long? = null,
    val marchadaTs: Long? = null,
    val familiaId: String? = null,
)

@Serializable data class CuentaDto(
    val id: String,
    val tipo: String,
    val mesaId: String? = null,
    val zonaId: String,
    val nombre: String? = null,
    val comensales: Int? = null,
    val estado: String,
    val version: Long,
    val abiertaTs: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val primerEnvioTs: Long? = null,
    val precuentaTs: Long? = null,
    val mesaNombre: String? = null,
    val lineas: List<LineaDto> = emptyList(),
)

@Serializable data class SalaDto(val zonas: List<ZonaDto>, val mesas: List<MesaDto>, val abiertas: List<CuentaDto>, val pases: List<PaseDto>, val motivos: List<MotivoDto> = emptyList())

@Serializable data class FamiliaDto(val id: String, val nombre: String, val orden: Int)

@Serializable data class FormatoDto(val id: String, val nombre: String, val precioCents: Long, val orden: Int, val nombreId: String = "")

@Serializable data class ProductoDto(
    val id: String,
    val familiaId: String,
    val nombre: String,
    val iva: Int,
    val puestoId: String,
    val paseId: String,
    val formatos: List<FormatoDto>,
    val alergenos: List<String> = emptyList(),
    val orden: Int = 0,
)

@Serializable data class NotaDto(val id: String, val familiaId: String? = null, val texto: String, val orden: Int)

/** [productos] es la carta completa; [visibles], los que se pueden pedir en la franja en curso. */
@Serializable data class CartaVigenteDto(
    val familias: List<FamiliaDto>,
    val productos: List<ProductoDto>,
    val notas: List<NotaDto>,
    val visibles: List<String>,
    val agotados: List<String>,
    val cabecera: String,
)

@Serializable data class AbrirMesaDto(val comensales: Int? = null)

@Serializable data class LineaBorradorDto(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String? = null)

@Serializable data class EnviarDto(val lineas: List<LineaBorradorDto>)

// Las órdenes del móvil sobre la cuenta (spec de la entrega 3). El PIN va solo en el cuerpo y nunca en `toString()`.

@Serializable data class AbrirBarraDto(val nombre: String, val id: String? = null)

@Serializable data class VersionDto(val version: Long)

@Serializable data class VersionAppDto(val versionCode: Int, val versionName: String, val protocolo: Int, val tamano: Long, val sha256: String)

@Serializable data class MarcharDto(val version: Long, val paseId: String)

@Serializable data class AnularDto(val version: Long, val motivoId: String, val nota: String? = null, val pin: String? = null) {
    override fun toString() = "AnularDto(version=$version, motivoId=$motivoId, nota=$nota, pin=***)"
}

@Serializable data class InvitarDto(val version: Long, val motivo: String, val pin: String? = null) {
    override fun toString() = "InvitarDto(version=$version, motivo=$motivo, pin=***)"
}

/**
 * Lo que el móvil sabe de una impresora (spec de la entrega 4, §5): ni la IP ni el último error técnico.
 * `tono` viaja como el nombre del enum. `texto` es el del chip de la tablet; `averia`, si la hay, un estado fijo («Sin papel»).
 */
@Serializable data class ImpresoraLanDto(val nombre: String, val texto: String, val tono: String, val pendientes: Int, val fallidos: Int, val averia: String? = null)

@Serializable data class ImpresorasDto(val impresoras: List<ImpresoraLanDto>)

fun VistaAvisos.aImpresorasDto() = ImpresorasDto(impresoras.map { ImpresoraLanDto(it.nombre, it.texto, it.tono.name, it.pendientes, it.fallidos, it.averia) })

/** Una fila de los tickets de hoy en el móvil; [pago] es el nombre de `MetodoPago`. Importes en céntimos. */
@Serializable data class TicketResumenDto(val ventaId: String, val ticket: String, val ts: Long, val donde: String, val pago: String, val total: Long)

@Serializable data class TicketsHoyDto(val tickets: List<TicketResumenDto>, val total: Long)

@Serializable data class LineaTicketDto(val cantidad: Int, val nombre: String, val formato: String, val importe: Long, val invitacion: Boolean)

/** Un ticket de hoy, solo para consultar en el móvil. [aCuentaDe], el cliente si se cobró «a cuenta». */
@Serializable data class TicketDetalleDto(
    val ventaId: String,
    val ticket: String,
    val ts: Long,
    val donde: String,
    val pago: String,
    val total: Long,
    val cobradoPor: String,
    val lineas: List<LineaTicketDto>,
    val aCuentaDe: String? = null,
)
