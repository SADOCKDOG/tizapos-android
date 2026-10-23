package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.Flow

/** Pasa un documento a los bytes que entiende la impresora. */
fun interface CodificadorImpresion {
    fun codificar(documento: Documento, columnas: Int): ByteArray
}

/** La impresora de verdad. Nunca lanza: lo que falle vuelve como resultado o estado. */
interface PrinterPort {
    suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio
    suspend fun estado(impresora: Impresora): EstadoImpresora
}

/** Las impresoras dadas de alta. Las transacciones las abre el caso de uso. */
interface PrinterRepository {
    /** Las activas primero; dentro, por nombre. */
    fun observar(): Flow<List<Impresora>>
    suspend fun todas(): List<Impresora>
    suspend fun impresora(id: String): Impresora?
    suspend fun insertar(i: Impresora)
    suspend fun actualizar(i: Impresora)

    /** Los nombres de los puestos que la tienen como principal o de respaldo. */
    suspend fun puestosQueUsan(id: String): List<String>
}

/** La cola de trabajos (§5.1). Las transacciones las abre el caso de uso. */
interface PrintJobRepository {
    suspend fun insertar(trabajos: List<TrabajoImpresion>)

    /** Los pendientes, por hora de creación y luego por orden de inserción. */
    fun observarPendientes(): Flow<List<TrabajoImpresion>>

    /** Todos los trabajos de un origen, por hora de creación y luego por orden de inserción. */
    fun observarDe(origenId: String): Flow<List<TrabajoImpresion>>
    suspend fun pendientes(): List<TrabajoImpresion>

    /** null si no existe. */
    suspend fun trabajoPorId(id: String): TrabajoImpresion?
    suspend fun actualizar(t: TrabajoImpresion)

    /** Pone `printed_ts` en la comanda si aún no lo tiene. */
    suspend fun marcarComandaImpresa(id: String, ts: Long)

    /** null si la comanda no existe. */
    suspend fun datosComanda(id: String): DatosComanda?

    /** Los fallidos creados entre [desde] (incluido) y [hasta] (excluido), por hora de creación. */
    suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion>

    /** Los fallidos creados desde [desde], por hora de creación. */
    fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>>
}
