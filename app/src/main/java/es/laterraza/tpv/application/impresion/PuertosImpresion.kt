package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio

/** Pasa un documento a los bytes que entiende la impresora. */
fun interface CodificadorImpresion {
    fun codificar(documento: Documento, columnas: Int): ByteArray
}

/** La impresora de verdad. Nunca lanza: lo que falle vuelve como resultado o estado. */
interface PrinterPort {
    suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio
    suspend fun estado(impresora: Impresora): EstadoImpresora
}
