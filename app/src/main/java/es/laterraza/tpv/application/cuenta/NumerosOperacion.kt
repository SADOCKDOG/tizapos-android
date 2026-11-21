package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion

/** Los números de operación de los cobros con tarjeta manual. Solo se añaden filas: nunca se cambian ni se borran. */
interface NumerosOperacionRepository {
    suspend fun insertar(r: ReferenciaOperacion)

    /** Las filas de un cobro, de la más antigua a la más reciente. */
    suspend fun de(origen: OrigenCobroTarjeta, origenId: String): List<ReferenciaOperacion>

    /** Las filas de varios cobros del mismo origen, agrupadas por id; los que no tienen filas no salen. */
    suspend fun deVarios(origen: OrigenCobroTarjeta, ids: Collection<String>): Map<String, List<ReferenciaOperacion>>
}
