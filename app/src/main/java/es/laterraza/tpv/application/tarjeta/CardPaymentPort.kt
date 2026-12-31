package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** La referencia que da el proveedor a un cobro. */
@JvmInline
value class ProviderRef(val valor: String)

data class ChargeRequest(val referenciaCliente: String, val importe: Cents, val descripcion: String)

/** Resultado de un cobro. Sin datos de tarjeta (ni los últimos dígitos). */
sealed interface ChargeResult {
    /** [importe], si el proveedor lo dice: con otro distinto del pedido no se da por cobrado. */
    data class Approved(val ref: ProviderRef, val codigoTransaccion: String, val importe: Cents? = null) : ChargeResult
    data class Declined(val ref: ProviderRef?, val motivo: String?) : ChargeResult
    data class Cancelled(val ref: ProviderRef?) : ChargeResult
    data class Unknown(val ref: ProviderRef?) : ChargeResult
}

/**
 * Cómo empieza el motivo de un [ChargeResult.Declined] que no llegó a pedir la tarjeta (el datáfono no responde, la
 * clave no vale…): la pantalla no lo llama «Tarjeta denegada».
 */
const val COBRO_NO_ENVIADO = "No se ha enviado el cobro: "

/** El datáfono, sin Android. */
interface CardPaymentPort {
    val proveedor: ProveedorTarjeta

    /** Llama a [alReferencia] en cuanto el proveedor da su referencia, antes del resultado. */
    suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult

    suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult

    suspend fun cancel(ref: ProviderRef?): Boolean
}

/** null = sin datáfono: la pantalla de cobro no enseña «Tarjeta». */
fun interface ProveedorDatafono {
    /** El de ahora mismo: se pide en cada cobro, porque Gestión lo puede cambiar. */
    suspend fun datafono(): CardPaymentPort?

    fun observarDisponible(): Flow<Boolean> = flow { emit(datafono() != null) }
}

interface IntentosCobroRepository {
    suspend fun insertar(i: IntentoCobroTarjeta)
    suspend fun actualizar(i: IntentoCobroTarjeta)
    suspend fun intento(id: String): IntentoCobroTarjeta?

    /** El intento IN_PROGRESS o UNKNOWN de la cuenta, si lo hay. */
    suspend fun pendienteDeCuenta(cuentaId: String): IntentoCobroTarjeta?

    suspend fun pendientes(): List<IntentoCobroTarjeta>

    /** El más reciente de la cuenta. */
    fun observarDeCuenta(cuentaId: String): Flow<IntentoCobroTarjeta?>

    /** Aprobados sin venta, actualizados desde [desdeTs]. */
    suspend fun aprobadosSinVenta(desdeTs: Long): List<IntentoCobroTarjeta>

    /** Resueltos a mano como «No se cobró» (FAILED/MANUAL), actualizados desde [desdeTs]. */
    suspend fun noCobradosAMano(desdeTs: Long): List<IntentoCobroTarjeta>

    suspend fun deVentas(ventaIds: Collection<String>): Map<String, IntentoCobroTarjeta>
}
