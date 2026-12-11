package es.laterraza.tpv.domain.fiscal

import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.venta.Venta

/** Identidad declarada del sistema informático fijada junto a cada alta fiscal. */
data class IdentidadSif(
    val nombreRazonProductor: String,
    val nifProductor: String,
    val nombreSistemaInformatico: String,
    val idSistemaInformatico: String,
    val version: String,
    val numeroInstalacion: String,
    val tipoUsoSoloVerifactu: Boolean,
    val tipoUsoMultiOT: Boolean,
    val indicadorMultiplesOT: Boolean,
)

data class DatosObligadoAeat(val nombreRazon: String, val nif: String)

enum class TipoRemision {
    VOLUNTARIA,
    REQUERIMIENTO,
}

data class CabeceraRemision(
    val obligado: DatosObligadoAeat,
    val tipo: TipoRemision,
    val incidencia: Boolean? = null,
)

data class ReferenciaFacturaAnterior(
    val idEmisor: String,
    val numSerie: String,
    val fechaExpedicion: String,
    val huella: String,
)

/** null representa el primer registro de la cadena configurada, no el inicio de una serie. */
data class EncadenamientoFiscal(val anterior: ReferenciaFacturaAnterior?)

/**
 * Valores congelados para construir y volver a imprimir el registro sin reconstruirlos
 * desde la configuración actual del bar.
 */
data class InstantaneaFiscal(
    val venta: Venta,
    val emisor: Emisor,
    val sistema: IdentidadSif,
    val cabeceraRemision: CabeceraRemision,
    val encadenamiento: EncadenamientoFiscal,
    val registroAlta: RegistroAlta,
    val generadoTs: Long,
)
