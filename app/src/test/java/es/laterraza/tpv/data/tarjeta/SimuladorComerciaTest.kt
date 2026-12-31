package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.domain.money.Cents
import java.io.InputStream
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** El adaptador y el simulador, hablando por HTTPS de verdad. */
class SimuladorComerciaTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private lateinit var simulador: SimuladorComercia
    private var puerto = 0
    private val peticion = ChargeRequest("ref-1", Cents(1250), "Bar Ejemplo")

    @Before
    fun preparar() {
        simulador = SimuladorComercia(carpeta.root)
        puerto = simulador.arrancar()
    }

    @After
    fun parar() = simulador.parar()

    private fun adaptador(huella: String = simulador.huella, clave: String = simulador.clave, esperaMs: Long = 10_000) =
        ComerciaRestAdapter(clienteComercia(huella), "https://127.0.0.1:$puerto", clave, "dummy", esperaMs, 5_000)

    private fun cobrando(
        a: ComerciaRestAdapter = adaptador(),
        refs: MutableList<ProviderRef> = mutableListOf(),
        bloque: suspend (Deferred<ChargeResult>) -> Unit,
    ) = runBlocking {
        withTimeout(20_000) {
            val cobro = async(Dispatchers.IO) { a.charge(peticion) { refs += it } }
            assertEquals(Cents(1250), simulador.pendiente.filterNotNull().first().importe)
            bloque(cobro)
        }
    }

    @Test
    fun `aprobar denegar y cancelar`() {
        cobrando { simulador.responder(RespuestaSimulada.APROBAR); assertTrue("${it.await()}", it.await() is ChargeResult.Approved) }
        assertNull(simulador.pendiente.value)
        cobrando { simulador.responder(RespuestaSimulada.DENEGAR); assertTrue("${it.await()}", it.await() is ChargeResult.Declined) }
        cobrando { simulador.responder(RespuestaSimulada.CANCELAR); assertTrue("${it.await()}", it.await() is ChargeResult.Cancelled) }
    }

    @Test
    fun `cortar despues de leer la tarjeta queda desconocido y al consultar esta cobrado, tambien tras reiniciar`() {
        val refs = mutableListOf<ProviderRef>()
        cobrando(refs = refs) { simulador.responder(RespuestaSimulada.CORTAR); assertEquals(ChargeResult.Unknown(refs.single()), it.await()) }
        val antes = runBlocking { adaptador().queryStatus("ref-1", refs.single()) }
        assertTrue("$antes", antes is ChargeResult.Approved && antes.importe == Cents(1250))
        simulador.parar()
        simulador = SimuladorComercia(carpeta.root)
        puerto = simulador.arrancar()
        assertEquals(antes, runBlocking { adaptador().queryStatus("ref-1", refs.single()) })
    }

    @Test
    fun `cancelar desde la caja solo vale mientras espera la tarjeta`() {
        assertFalse(runBlocking { adaptador().cancel(null) })
        cobrando { assertTrue(adaptador().cancel(null)); assertTrue("${it.await()}", it.await() is ChargeResult.Cancelled) }
    }

    @Test
    fun `un segundo cobro a la vez se rechaza por ocupado`() = cobrando {
        val otro = adaptador().charge(peticion) { }
        assertTrue("$otro", otro is ChargeResult.Declined && "ocupado" in otro.motivo!!)
        simulador.responder(RespuestaSimulada.APROBAR)
        assertTrue(it.await() is ChargeResult.Approved)
    }

    @Test
    fun `si nadie pasa la tarjeta se cancela solo`() {
        simulador.parar()
        simulador = SimuladorComercia(carpeta.root, esperaTarjetaMs = 200)
        puerto = simulador.arrancar()
        val r = runBlocking { adaptador().charge(peticion) { } }
        assertTrue("$r", r is ChargeResult.Cancelled)
        assertNull(simulador.pendiente.value)
    }

    @Test
    fun `la prueba de conexion`() = runBlocking {
        assertTrue(adaptador().version() is PruebaConexion.Ok)
        assertNotNull(adaptador().modelo())
        assertEquals(PruebaConexion.ClaveMala, adaptador(clave = "otra").version())
        val mala = adaptador(clave = "otra").charge(peticion) { }
        assertTrue("$mala", mala is ChargeResult.Declined && "clave" in mala.motivo!!)
        assertEquals(PruebaConexion.CertificadoDistinto, adaptador(huella = "0".repeat(64)).version())
        val a = adaptador()
        simulador.parar()
        assertEquals(PruebaConexion.SinRespuesta, a.version())
    }

    @Test
    fun `con otro certificado no se manda el cobro`() = runBlocking {
        val r = adaptador(huella = "0".repeat(64)).charge(peticion) { error("no debe llegar") }
        assertTrue("$r", r is ChargeResult.Declined && r.ref == null)
        assertNull(simulador.pendiente.value)
    }

    @Test
    fun `leer la huella`() = runBlocking {
        assertEquals(64, simulador.huella.length)
        assertEquals(simulador.huella, leerHuella("127.0.0.1", puerto))
        simulador.parar()
        assertNull(leerHuella("127.0.0.1", puerto))
    }

    /** Con el cobro ya mandado, si se corta no se repite solo: repetirlo podría cobrar dos veces. */
    @Test
    fun `un cobro cortado no se manda dos veces`() {
        val pagos = AtomicInteger()
        ServerSocket(0).use { s ->
            thread(isDaemon = true) {
                runCatching {
                    while (true) s.accept().use { c ->
                        val primera = c.getInputStream().cabecera()
                        if ("createTransaction" in primera) {
                            val json = """{"transactionId":"t-1"}"""
                            c.getOutputStream().write(
                                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.length}\r\n\r\n$json".toByteArray(),
                            )
                            c.getOutputStream().flush()
                        } else if ("payment" in primera) {
                            pagos.incrementAndGet()
                        }
                    }
                }
            }
            val a = ComerciaRestAdapter(clienteComercia("0".repeat(64)), "http://127.0.0.1:${s.localPort}", "k", "dummy", 5_000, 5_000)
            assertEquals(ChargeResult.Unknown(ProviderRef("t-1")), runBlocking { a.charge(peticion) { } })
            assertEquals(1, pagos.get())
        }
    }

    /** Lee la petición entera (cabeceras y cuerpo) y devuelve su primera línea. */
    private fun InputStream.cabecera(): String {
        val sb = StringBuilder()
        while (!sb.endsWith("\r\n\r\n")) { val b = read(); if (b < 0) break; sb.append(b.toChar()) }
        val largo = Regex("(?i)content-length: (\\d+)").find(sb)?.groupValues?.get(1)?.toInt() ?: 0
        repeat(largo) { read() }
        return sb.lines().first()
    }
}
