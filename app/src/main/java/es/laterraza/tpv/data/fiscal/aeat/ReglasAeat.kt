package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.domain.money.Cents

/**
 * Validación técnica AEAT 1150/§15.8. No determina si legalmente se puede emitir F2:
 * la elegibilidad del TPV mantiene su propio límite inclusivo de 3.000,00 €.
 */
internal object ReglasAeat {
    private val LIMITE_1150: Cents = Cents.of(3010)

    fun cumple1150(
        tipoFactura: String,
        sumaDesglose: Cents,
        numeroAcuerdoFacturacion: String?,
        facturaSinIdentifDestinatarioArt61d: Boolean,
    ): Boolean {
        if (tipoFactura != "F2") return true
        if (!numeroAcuerdoFacturacion.isNullOrBlank() || facturaSinIdentifDestinatarioArt61d) return true
        return sumaDesglose <= LIMITE_1150
    }
}
