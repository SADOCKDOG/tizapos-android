package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents

/** Naturaleza legal y presentación de la factura, independiente del código AEAT del registro. */
enum class TipoDocumentoFactura {
    COMPLETA_ART_6,
    SIMPLIFICADA_ORDINARIA,
    SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
}

enum class TipoFacturaAeat(val codigo: String) {
    F1("F1"),
    F2("F2"),
}

fun tipoFacturaAeat(tipoDocumento: TipoDocumentoFactura): TipoFacturaAeat =
    when (tipoDocumento) {
        TipoDocumentoFactura.COMPLETA_ART_6,
        TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
        -> TipoFacturaAeat.F1
        TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA -> TipoFacturaAeat.F2
    }

/** Serie legal: todos los documentos simplificados usan T, aunque su alta AEAT sea F1. */
fun serieDe(tipoDocumento: TipoDocumentoFactura): String =
    when (tipoDocumento) {
        TipoDocumentoFactura.COMPLETA_ART_6 -> "F"
        TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA,
        TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
        -> "T"
    }

enum class TipoIdOtroAeat(val codigo: String) {
    NIF_IVA("02"),
    PASAPORTE("03"),
    DOCUMENTO_OFICIAL_RESIDENCIA("04"),
    CERTIFICADO_RESIDENCIA("05"),
    OTRO_DOCUMENTO_PROBATORIO("06"),
    NO_CENSADO("07"),
}

data class IdentificacionDestinatario(
    val nif: String? = null,
    val codigoPais: String? = null,
    val idFiscalAlternativo: String? = null,
    val tipoIdOtro: TipoIdOtroAeat? = null,
)

data class DestinatarioFiscal(
    val nombreRazon: String,
    val domicilio: String,
    val identificacion: IdentificacionDestinatario? = null,
)

data class DatosFactura(
    val tipoDocumento: TipoDocumentoFactura,
    val destinatario: DestinatarioFiscal? = null,
    val numeroAcuerdoFacturacion: String? = null,
    val facturaSinIdentifDestinatarioArt61d: Boolean = false,
) {
    init {
        require(
            tipoDocumento != TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3 ||
                (destinatario != null && !facturaSinIdentifDestinatarioArt61d),
        ) { "La factura simplificada cualificada requiere destinatario identificado." }
        require(
            !facturaSinIdentifDestinatarioArt61d ||
                (tipoDocumento == TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA && destinatario == null),
        ) { "El indicador del artículo 6.1.d) solo se admite para F2 sin destinatario." }
    }
}

enum class OperacionFacturable {
    HOSTELERIA_RESTAURACION,
    NO_SIMPLIFICABLE,
}

sealed interface ErrorFiscal {
    data class LimiteSimplificada(val total: Cents, val limite: Cents) : ErrorFiscal
    data object OperacionNoElegible : ErrorFiscal
    data object DatosDestinatarioRequeridos : ErrorFiscal
    data object IdentificacionDestinatarioRequerida : ErrorFiscal
    data object TipoIdentificacionAlternativaRequerido : ErrorFiscal
    data object CodigoPaisRequerido : ErrorFiscal
    data object CombinacionIdentificacionInvalida : ErrorFiscal
    data object IdentificacionInconsistente : ErrorFiscal

    // Sin política fiscal aprobada (SPEC §11.6 y §11.10): se bloquean, no se interpreta la ley.
    data object ConInvitaciones : ErrorFiscal
    data object LineaACero : ErrorFiscal
    data object IvaSinClasificar : ErrorFiscal
}

/** El motivo, tal como se enseña en la caja. */
fun textoDe(e: ErrorFiscal): String = when (e) {
    is ErrorFiscal.LimiteSimplificada -> "Pasa de 3.000 €: hace falta factura completa"
    ErrorFiscal.OperacionNoElegible -> "Esta venta necesita factura completa"
    ErrorFiscal.DatosDestinatarioRequeridos -> "Faltan el nombre y el domicilio del cliente"
    ErrorFiscal.IdentificacionDestinatarioRequerida -> "Falta el NIF o el documento del cliente"
    ErrorFiscal.TipoIdentificacionAlternativaRequerido -> "Elige el tipo de documento"
    ErrorFiscal.CodigoPaisRequerido -> "Falta el país del documento"
    ErrorFiscal.CombinacionIdentificacionInvalida -> "Ese tipo de documento no vale para ese país"
    ErrorFiscal.IdentificacionInconsistente -> "Escribe el NIF o el otro documento, no los dos"
    ErrorFiscal.ConInvitaciones -> "Hay invitaciones: todavía no se pueden facturar"
    ErrorFiscal.LineaACero -> "Hay líneas a cero: todavía no se pueden facturar"
    ErrorFiscal.IvaSinClasificar -> "Hay productos al 0 % de IVA: todavía no se pueden facturar"
}

/** Todo lo que impide facturar [cuenta] con [datos]: los datos del documento y lo que lleva la cuenta. */
fun motivosNoFacturable(cuenta: Cuenta, datos: DatosFactura): List<ErrorFiscal> =
    validarDatosFactura(datos, cuenta.total(), OperacionFacturable.HOSTELERIA_RESTAURACION) + buildList {
        val lineas = cuenta.lineasVivas
        if (lineas.any { it.esInvitacion }) add(ErrorFiscal.ConInvitaciones)
        if (lineas.any { !it.esInvitacion && it.importe == Cents.ZERO }) add(ErrorFiscal.LineaACero)
        if (lineas.any { !it.esInvitacion && it.iva.percent == 0 }) add(ErrorFiscal.IvaSinClasificar)
    }

/**
 * Comprueba la elegibilidad legal del documento y los datos mínimos de su destinatario.
 * La tolerancia técnica de validación AEAT no amplía el límite operativo del TPV.
 */
fun validarDatosFactura(
    datos: DatosFactura,
    total: Cents,
    operacion: OperacionFacturable,
): List<ErrorFiscal> = buildList {
    val simplificada = datos.tipoDocumento != TipoDocumentoFactura.COMPLETA_ART_6
    if (simplificada && operacion != OperacionFacturable.HOSTELERIA_RESTAURACION) {
        add(ErrorFiscal.OperacionNoElegible)
    }
    if (simplificada && total > Venta.LIMITE_SIMPLIFICADA) {
        add(ErrorFiscal.LimiteSimplificada(total, Venta.LIMITE_SIMPLIFICADA))
    }

    if (datos.tipoDocumento == TipoDocumentoFactura.COMPLETA_ART_6) {
        if (datos.destinatario == null) {
            add(ErrorFiscal.DatosDestinatarioRequeridos)
        } else {
            validarDestinatario(datos.destinatario)
        }
    } else if (datos.tipoDocumento == TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3) {
        // La invariante de DatosFactura garantiza que el destinatario existe.
        validarDestinatario(requireNotNull(datos.destinatario))
    }
}

private fun MutableList<ErrorFiscal>.validarDestinatario(destinatario: DestinatarioFiscal) {
    val identificacion = destinatario.identificacion
    if (destinatario.nombreRazon.isBlank() || destinatario.domicilio.isBlank()) {
        add(ErrorFiscal.DatosDestinatarioRequeridos)
    }
    if (identificacion == null) {
        add(ErrorFiscal.IdentificacionDestinatarioRequerida)
        return
    }

    val tieneNif = !identificacion.nif.isNullOrBlank()
    val tieneIdOtro = !identificacion.idFiscalAlternativo.isNullOrBlank()
    when {
        tieneNif && tieneIdOtro -> add(ErrorFiscal.IdentificacionInconsistente)
        !tieneNif && !tieneIdOtro -> add(ErrorFiscal.IdentificacionDestinatarioRequerida)
        tieneIdOtro && identificacion.tipoIdOtro == null ->
            add(ErrorFiscal.TipoIdentificacionAlternativaRequerido)
        tieneNif &&
            (identificacion.codigoPais != null || identificacion.tipoIdOtro != null) ->
            add(ErrorFiscal.IdentificacionInconsistente)
    }

    if (tieneIdOtro) {
        val tipoIdOtro = identificacion.tipoIdOtro ?: return
        val codigoPais = identificacion.codigoPais
        if (tipoIdOtro != TipoIdOtroAeat.NIF_IVA && codigoPais.isNullOrBlank()) {
            add(ErrorFiscal.CodigoPaisRequerido)
        }

        val esEspana = codigoPais.equals("ES", ignoreCase = true)
        if ((esEspana && tipoIdOtro !in setOf(TipoIdOtroAeat.PASAPORTE, TipoIdOtroAeat.NO_CENSADO)) ||
            (tipoIdOtro == TipoIdOtroAeat.NO_CENSADO && !esEspana)
        ) {
            add(ErrorFiscal.CombinacionIdentificacionInvalida)
        }
    }
}
