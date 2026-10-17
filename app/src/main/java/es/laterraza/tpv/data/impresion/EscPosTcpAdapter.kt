package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * ESC/POS en crudo por TCP (puerto 9100), una conexión por envío (§5.2).
 * Nunca lanza: lo que falla vuelve como [ResultadoEnvio] o [EstadoImpresora].
 * OK quiere decir que la impresora aceptó los bytes; el papel lo confirma la
 * consulta de estado.
 */
class EscPosTcpAdapter(private val tiempos: Tiempos) : PrinterPort {

    @Inject constructor() : this(Tiempos())

    /** Los de producción son los del §5.2; las pruebas los acortan. */
    data class Tiempos(val conectarMs: Int = 3000, val escribirMs: Long = 5000, val leerMs: Int = 1500)

    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            try {
                socket.connect(InetSocketAddress(impresora.host, impresora.puerto), tiempos.conectarMs)
            } catch (e: IOException) {
                return@withContext ResultadoEnvio.NO_CONECTA
            } catch (e: IllegalArgumentException) {
                return@withContext ResultadoEnvio.NO_CONECTA
            }
            // `write` no tiene tiempo límite: si la impresora deja de leer, se cierra el socket desde fuera.
            val agotado = AtomicBoolean(false)
            // Fuera de la cancelación del llamador: si no, cancelarlo dejaría el `write` sin límite.
            val vigilante = launch(NonCancellable) {
                delay(tiempos.escribirMs)
                agotado.set(true)
                try { socket.close() } catch (e: IOException) { }
            }
            try {
                socket.getOutputStream().apply {
                    write(bytes)
                    flush()
                }
                ResultadoEnvio.OK
            } catch (e: IOException) {
                if (agotado.get()) ResultadoEnvio.TIEMPO_AGOTADO else ResultadoEnvio.CORTADO
            } finally {
                vigilante.cancel()
            }
        } finally {
            try { socket.close() } catch (e: IOException) { }
        }
    }

    override suspend fun estado(impresora: Impresora): EstadoImpresora = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(impresora.host, impresora.puerto), tiempos.conectarMs)
                s.soTimeout = tiempos.leerMs
                val salida = s.getOutputStream()
                val entrada = s.getInputStream()
                salida.write(byteArrayOf(0x10, 0x04, 0x02))
                salida.flush()
                val offline = entrada.read()
                if (offline < 0) return@use EstadoImpresora.SIN_RESPUESTA
                fallo(offline)?.let { return@use it }
                salida.write(byteArrayOf(0x10, 0x04, 0x04))
                salida.flush()
                val papel = entrada.read()
                if (papel < 0) EstadoImpresora.SIN_RESPUESTA else estadoDe(offline, papel)
            }
        } catch (e: IOException) {
            EstadoImpresora.SIN_RESPUESTA
        } catch (e: IllegalArgumentException) {
            EstadoImpresora.SIN_RESPUESTA
        }
    }
}

/**
 * `DLE EOT 2` (offline): bit 2 tapa abierta, bit 5 parada por fin de papel, bit 6 error
 * (cortador u otro). `DLE EOT 4` (rollo): bits 5 y 6 fin de papel. Casi sin papel
 * (bits 2 y 3) aún imprime.
 */
internal fun estadoDe(offline: Int, papel: Int): EstadoImpresora = fallo(offline) ?: when {
    papel and 0x60 != 0 -> EstadoImpresora.SIN_PAPEL
    else -> EstadoImpresora.LISTA
}

/** El fallo que ya dice `DLE EOT 2`, sin necesitar `DLE EOT 4`. Lo más concreto, primero. */
private fun fallo(offline: Int): EstadoImpresora? = when {
    offline and 0x04 != 0 -> EstadoImpresora.TAPA_ABIERTA
    offline and 0x20 != 0 -> EstadoImpresora.SIN_PAPEL
    offline and 0x40 != 0 -> EstadoImpresora.CON_ERROR
    else -> null
}
