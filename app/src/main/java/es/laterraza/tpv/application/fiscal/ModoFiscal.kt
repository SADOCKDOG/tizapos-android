package es.laterraza.tpv.application.fiscal

/**
 * Qué hace la caja con cada factura. [ENSAYO] es lo que hay en la tablet real: cadena de ensayo, sin QR ni envío.
 * [PRUEBAS] emite contra el entorno de pruebas de la AEAT y solo existe en la app de pruebas.
 */
enum class ModoFiscal { ENSAYO, PRUEBAS }

/** El modo de ahora. La release contesta siempre [ModoFiscal.ENSAYO]. */
fun interface ModoFiscalActual {
    fun modo(): ModoFiscal
}

/** El QR y los datos de factura solo salen en [ModoFiscal.PRUEBAS]. */
val ModoFiscalActual.emiteFacturas: Boolean get() = modo() == ModoFiscal.PRUEBAS
