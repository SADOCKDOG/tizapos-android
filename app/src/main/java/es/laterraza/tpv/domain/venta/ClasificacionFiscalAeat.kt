package es.laterraza.tpv.domain.venta

/**
 * Clasificación de cada detalle fiscal AEAT, independiente del porcentaje de IVA.
 *
 * En particular, el tipo impositivo 0 no determina si una operación es sujeta,
 * exenta o no sujeta. Los códigos exentos usan el elemento `OperacionExenta`;
 * los demás, `CalificacionOperacion`.
 */
enum class ClasificacionFiscalAeat(
    val codigo: String,
    val elementoXml: String,
    val requiereTipoImpositivo: Boolean,
) {
    SUJETA_NO_EXENTA_SIN_INVERSION("S1", "CalificacionOperacion", true),
    SUJETA_NO_EXENTA_CON_INVERSION("S2", "CalificacionOperacion", true),
    NO_SUJETA_OTROS_MOTIVOS("N1", "CalificacionOperacion", false),
    NO_SUJETA_LOCALIZACION("N2", "CalificacionOperacion", false),
    EXENTA_E1("E1", "OperacionExenta", false),
    EXENTA_E2("E2", "OperacionExenta", false),
    EXENTA_E3("E3", "OperacionExenta", false),
    EXENTA_E4("E4", "OperacionExenta", false),
    EXENTA_E5("E5", "OperacionExenta", false),
    EXENTA_E6("E6", "OperacionExenta", false),
    EXENTA_E7("E7", "OperacionExenta", false),
    EXENTA_E8("E8", "OperacionExenta", false),
}
