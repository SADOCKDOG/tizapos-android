package es.laterraza.tpv.data.impresion

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Un servidor en loopback que hace de impresora ESC/POS. Atiende una conexión
 * cada vez y guarda lo recibido en cada una cuando se cierra.
 *
 * @param offline respuesta a `DLE EOT 2`; null es no contestar.
 * @param papel respuesta a `DLE EOT 4`; null es no contestar.
 * @param cortarTras si no es null, corta con RST tras recibir esos bytes.
 * @param sinLeer acepta la conexión y no lee nada, para llenar el búfer del cliente.
 */
class ImpresoraFalsa(
    private val offline: Int? = 0x12,
    private val papel: Int? = 0x12,
    private val cortarTras: Int? = null,
    private val sinLeer: Boolean = false,
) : AutoCloseable {

    private val servidor = ServerSocket().apply {
        receiveBufferSize = 1024
        bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
    }
    private val recibidos = LinkedBlockingQueue<ByteArray>()

    val host: String = InetAddress.getLoopbackAddress().hostAddress!!
    val puerto: Int = servidor.localPort

    init {
        thread(isDaemon = true, name = "impresora-falsa-$puerto") {
            while (!servidor.isClosed) {
                val s = try { servidor.accept() } catch (e: IOException) { break }
                atender(s)
            }
        }
    }

    private fun atender(s: Socket) {
        val datos = ByteArrayOutputStream()
        try {
            if (sinLeer) {
                while (!servidor.isClosed) Thread.sleep(20)
                return
            }
            val entrada = s.getInputStream()
            val salida = s.getOutputStream()
            var previo2 = -1
            var previo1 = -1
            while (true) {
                val b = entrada.read()
                if (b < 0) break
                datos.write(b)
                if (cortarTras != null && datos.size() >= cortarTras) {
                    s.setSoLinger(true, 0)
                    break
                }
                if (previo2 == 0x10 && previo1 == 0x04) {
                    val respuesta = when (b) {
                        2 -> offline
                        4 -> papel
                        else -> null
                    }
                    if (respuesta != null) {
                        salida.write(respuesta)
                        salida.flush()
                    }
                }
                previo2 = previo1
                previo1 = b
            }
        } catch (e: IOException) {
            // El cliente cortó: se guarda lo que llegó.
        } finally {
            try { s.close() } catch (e: IOException) { }
            recibidos.put(datos.toByteArray())
        }
    }

    /** Lo recibido en la siguiente conexión terminada; falla si no llega en 2 s. */
    fun siguiente(): ByteArray = recibidos.poll(2, TimeUnit.SECONDS) ?: error("la impresora falsa no recibió nada")

    override fun close() = servidor.close()
}
