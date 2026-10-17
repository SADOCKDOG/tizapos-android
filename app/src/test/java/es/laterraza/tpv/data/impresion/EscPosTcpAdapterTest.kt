package es.laterraza.tpv.data.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket

class EscPosTcpAdapterTest {

    private val falsas = mutableListOf<ImpresoraFalsa>()
    private val rapido = EscPosTcpAdapter(EscPosTcpAdapter.Tiempos(conectarMs = 1000, escribirMs = 5000, leerMs = 800))

    private fun falsa(f: ImpresoraFalsa) = f.also { falsas += it }
    private fun impresora(f: ImpresoraFalsa) = Impresora("imp-${f.puerto}", "Falsa", f.host, f.puerto, 48, tieneCajon = false, creadaTs = 0L)

    @After
    fun cerrar() = falsas.forEach { it.close() }

    @Test
    fun `manda los bytes tal cual`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa())
        val bytes = byteArrayOf(0x1B, 0x40, 0x41, 0x0A, 0x1D, 0x56, 0x42, 0x00)
        assertEquals(ResultadoEnvio.OK, rapido.enviar(impresora(f), bytes))
        assertArrayEquals(bytes, f.siguiente())
    }

    @Test
    fun `el estado lee DLE EOT 2 y 4`() = runBlocking<Unit> {
        assertEquals(EstadoImpresora.LISTA, rapido.estado(impresora(falsa(ImpresoraFalsa()))))
        assertEquals(EstadoImpresora.SIN_PAPEL, rapido.estado(impresora(falsa(ImpresoraFalsa(papel = 0x12 or 0x60)))))
        assertEquals(EstadoImpresora.SIN_PAPEL, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x20)))))
        assertEquals(EstadoImpresora.TAPA_ABIERTA, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x04)))))
        val f = falsa(ImpresoraFalsa())
        rapido.estado(impresora(f))
        assertArrayEquals(byteArrayOf(0x10, 0x04, 0x02, 0x10, 0x04, 0x04), f.siguiente())
    }

    @Test
    fun `una impresora que no contesta queda sin respuesta`() = runBlocking<Unit> {
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = null)))))
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(impresora(falsa(ImpresoraFalsa(papel = null)))))
    }

    @Test
    fun `si DLE EOT 2 ya dice el fallo no pide DLE EOT 4`() = runBlocking<Unit> {
        assertEquals(EstadoImpresora.TAPA_ABIERTA, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x04, papel = null)))))
        assertEquals(EstadoImpresora.SIN_PAPEL, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x20, papel = null)))))
        assertEquals(EstadoImpresora.CON_ERROR, rapido.estado(impresora(falsa(ImpresoraFalsa(offline = 0x12 or 0x40, papel = null)))))
        val f = falsa(ImpresoraFalsa(offline = 0x12 or 0x04))
        rapido.estado(impresora(f))
        assertArrayEquals(byteArrayOf(0x10, 0x04, 0x02), f.siguiente())
    }

    @Test
    fun `sin nadie escuchando no conecta`() = runBlocking<Unit> {
        val libre = ServerSocket(0).use { it.localPort }
        val i = Impresora("imp-x", "Nadie", "127.0.0.1", libre, 48, tieneCajon = false, creadaTs = 0L)
        assertEquals(ResultadoEnvio.NO_CONECTA, rapido.enviar(i, byteArrayOf(1)))
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(i))
    }

    @Test
    fun `si no recibe a tiempo se agota`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa(sinLeer = true))
        val lento = EscPosTcpAdapter(EscPosTcpAdapter.Tiempos(conectarMs = 1000, escribirMs = 500, leerMs = 300))
        assertEquals(ResultadoEnvio.TIEMPO_AGOTADO, lento.enviar(impresora(f), ByteArray(32 * 1024 * 1024)))
    }

    @Test
    fun `si corta a mitad la conexión queda cortada`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa(cortarTras = 1000))
        assertEquals(ResultadoEnvio.CORTADO, rapido.enviar(impresora(f), ByteArray(32 * 1024 * 1024)))
    }

    @Test
    fun `un puerto fuera de rango no lanza`() = runBlocking<Unit> {
        val i = Impresora("imp-x", "Mala", "127.0.0.1", 70000, 48, tieneCajon = false, creadaTs = 0L)
        assertEquals(ResultadoEnvio.NO_CONECTA, rapido.enviar(i, byteArrayOf(1)))
        assertEquals(EstadoImpresora.SIN_RESPUESTA, rapido.estado(i))
    }

    @Test
    fun `cancelar el envío no quita el límite de escritura`() = runBlocking<Unit> {
        val f = falsa(ImpresoraFalsa(sinLeer = true))
        val lento = EscPosTcpAdapter(EscPosTcpAdapter.Tiempos(conectarMs = 1000, escribirMs = 500, leerMs = 300))
        val job = launch(Dispatchers.Default) { lento.enviar(impresora(f), ByteArray(32 * 1024 * 1024)) }
        delay(200)
        job.cancel()
        // Sin el vigilante, el `write` bloqueado no acabaría nunca.
        withTimeout(3000) { job.join() }
    }

    @Test
    fun `dos impresoras reciben cada una lo suyo`() = runBlocking<Unit> {
        val a = falsa(ImpresoraFalsa())
        val b = falsa(ImpresoraFalsa())
        assertEquals(ResultadoEnvio.OK, rapido.enviar(impresora(a), byteArrayOf(0x41)))
        assertEquals(ResultadoEnvio.OK, rapido.enviar(impresora(b), byteArrayOf(0x42)))
        assertArrayEquals(byteArrayOf(0x41), a.siguiente())
        assertArrayEquals(byteArrayOf(0x42), b.siguiente())
    }

    @Test
    fun `los bits de estado`() {
        assertEquals(EstadoImpresora.LISTA, estadoDe(0x12, 0x12))
        assertEquals(EstadoImpresora.LISTA, estadoDe(0x12, 0x12 or 0x0C))
        assertEquals(EstadoImpresora.TAPA_ABIERTA, estadoDe(0x12 or 0x04 or 0x20, 0x12 or 0x60))
        assertEquals(EstadoImpresora.SIN_PAPEL, estadoDe(0x12 or 0x20, 0x12))
        assertEquals(EstadoImpresora.SIN_PAPEL, estadoDe(0x12, 0x12 or 0x60))
        assertEquals(EstadoImpresora.CON_ERROR, estadoDe(0x12 or 0x40, 0x12))
        assertEquals(EstadoImpresora.TAPA_ABIERTA, estadoDe(0x12 or 0x04 or 0x40, 0x12))
        assertEquals(EstadoImpresora.SIN_PAPEL, estadoDe(0x12 or 0x20 or 0x40, 0x12))
    }
}
