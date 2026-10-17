package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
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
