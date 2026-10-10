package es.laterraza.tpv.application

import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow

// Puertos de la aplicación. Los declara este paquete y los implementa data/:
// así application/ no sabe nada de Room y se puede llevar tal cual al Core de
// Windows. Flow es de kotlinx.coroutines, que también existe fuera de Android.

/**
 * Todo lo que se escribe dentro de [ejecutar] se guarda junto o no se guarda.
 * Una excepción dentro del bloque lo deshace todo.
 */
interface Transaccion {
    suspend fun <T> ejecutar(bloque: suspend () -> T): T
}

interface Clock {
    /** Epoch millis UTC. */
    fun ahora(): Long

    /** Comienzo del día natural de [ts] en la zona del bar. */
    fun inicioDelDia(ts: Long): Long
}

interface IdGenerator {
    fun nuevo(): String
}

interface CatalogRepository {
    fun observarCarta(): Flow<Carta>
    fun observarSala(): Flow<PlanoSala>
    suspend fun mesa(id: String): Mesa?
    suspend fun producto(id: String): Producto?
    suspend fun pases(): Map<String, Pase>
    suspend fun puestos(): Map<String, Puesto>
    suspend fun motivoAnulacion(id: String): MotivoAnulacion?
    suspend fun motivosAnulacion(): List<MotivoAnulacion>
    suspend fun zonaBarra(): Zona?
}

interface OrderRepository {
    /** Cuentas ABIERTA o PRECUENTA, con sus líneas. */
    fun observarAbiertas(): Flow<List<Cuenta>>
    fun observarCuenta(id: String): Flow<Cuenta?>
    suspend fun cuenta(id: String): Cuenta?
    suspend fun abiertaDeMesa(mesaId: String): Cuenta?

    /** Falla con `ErrorCuenta.MesaOcupada` si la mesa ya tiene una cuenta viva. */
    suspend fun insertar(cuenta: Cuenta)

    /**
     * Guarda la cuenta y sus líneas si en la base sigue en [versionEsperada].
     * Si no, falla con `ErrorCuenta.CuentaModificada`.
     */
    suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long)

    /** Guarda las comandas; el número del día por puesto lo pone el repositorio. */
    suspend fun insertarComandas(comandas: List<ComandaPuesto>)
}

interface SaleRepository {
    /**
     * Reserva el siguiente número de la serie. Solo tiene sentido dentro de una
     * [Transaccion]: si la venta no llega a guardarse, el número vuelve atrás y
     * la serie no tiene huecos.
     */
    suspend fun siguienteNumero(serieId: String): Long
    suspend fun registrar(venta: Venta)
    suspend fun venta(id: String): Venta?
}

interface AuditLog {
    suspend fun registrar(evento: EventoAuditoria)
    suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria>
}

/** Evento de auditoría. Solo se añaden; nunca se cambian ni se borran. */
data class EventoAuditoria(
    val id: String,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val tipo: String,
    val tipoEntidad: String,
    val entidadId: String,
    val motivo: String?,
    val datos: Map<String, String>,
)

object TipoEvento {
    const val LINEA_ANULADA = "LINEA_ANULADA"
    const val CUENTA_ANULADA = "CUENTA_ANULADA"
    const val INVITACION = "INVITACION"
    const val PRECUENTA_REABIERTA = "PRECUENTA_REABIERTA"
    const val CANTIDAD_CAMBIADA = "CANTIDAD_CAMBIADA"
}

object TipoEntidad {
    const val CUENTA = "order"
}
