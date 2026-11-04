package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.lan.BuscadorCaja
import es.laterraza.tpv.application.lan.CandidatoCaja
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Todo lo que la búsqueda no usa: si alguien lo llama, la prueba falla. */
private val sinUsar = Proxy.newProxyInstance(
    ServicioComandera::class.java.classLoader,
    arrayOf(ServicioComandera::class.java),
) { _, metodo, _ -> error("no usado: ${metodo.name}") } as ServicioComandera

private class ServicioFalso(
    val huella: String?,
    val responde: Set<String>,
    val actual: Pair<String, Int>? = null,
) : ServicioComandera by sinUsar {
    val probadas = mutableListOf<String>()
    var guardada: Pair<String, Int>? = null
    override fun huellaGuardada() = huella
    override fun direccionGuardada() = actual
    override suspend fun probarDireccion(host: String, puerto: Int): Boolean {
        probadas += host
        return host in responde
    }
    override suspend fun cambiarDireccion(host: String, puerto: Int) {
        guardada = host to puerto
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BusquedaCajaTest {
    private fun buscador(vararg c: CandidatoCaja) = object : BuscadorCaja { override fun buscar() = flowOf(*c) }

    @Test fun `ignora otra huella y se queda con la que responde`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"))
        val ok = buscarCaja(buscador(
            CandidatoCaja("192.168.1.10", 8443, "0000000000000000"),
            CandidatoCaja("192.168.1.20", 8443, "AABBCCDD11223344"),
        ), s)
        assertTrue(ok)
        assertEquals("192.168.1.20" to 8443, s.guardada)
        assertEquals(listOf("192.168.1.20"), s.probadas)
    }

    @Test fun `un impostor con la huella copiada no pasa la fijación y no se guarda ni avisa`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = emptySet())
        assertFalse(buscarCaja(buscador(CandidatoCaja("192.168.1.66", 8443, "AABBCCDD11223344")), s))
        assertNull(s.guardada)
    }

    @Test fun `sin anuncios termina al plazo`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = emptySet())
        val nunca = object : BuscadorCaja { override fun buscar() = flow<CandidatoCaja> { awaitCancellation() } }
        assertFalse(buscarCaja(nunca, s, plazoMs = 15_000))
        assertEquals(15_000L, testScheduler.currentTime)
    }

    @Test fun `tras un impostor sigue con los demás candidatos`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"))
        assertTrue(buscarCaja(buscador(
            CandidatoCaja("192.168.1.66", 8443, "AABBCCDD11223344"),
            CandidatoCaja("192.168.1.20", 9000, "AABBCCDD11223344"),
        ), s))
        assertEquals("192.168.1.20" to 9000, s.guardada)
        assertEquals(listOf("192.168.1.66", "192.168.1.20"), s.probadas)
    }

    @Test fun `no distingue mayúsculas y entiende la huella con separadores`() = runTest {
        val s = ServicioFalso(huella = "aa:bb:cc:dd:11:22:33:44:ff:ff", responde = setOf("192.168.1.20"))
        assertTrue(buscarCaja(buscador(CandidatoCaja("192.168.1.20", 8443, "AABBCCDD11223344")), s))
    }

    @Test fun `un anuncio sin huella no se prueba`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"))
        assertFalse(buscarCaja(buscador(CandidatoCaja("192.168.1.20", 8443, "")), s))
        assertTrue(s.probadas.isEmpty())
    }

    @Test fun `sin emparejamiento no se prueba nada`() = runTest {
        val s = ServicioFalso(huella = null, responde = setOf("192.168.1.20"))
        assertFalse(buscarCaja(buscador(CandidatoCaja("192.168.1.20", 8443, "AABBCCDD11223344")), s))
        assertTrue(s.probadas.isEmpty())
    }

    @Test fun `la dirección que ya está guardada no cuenta como cambio`() = runTest {
        // Si contara, una caja que responde a /ping y no al canal daría un bucle de reconexión sin esperas.
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"), actual = "192.168.1.20" to 8443)
        assertFalse(buscarCaja(buscador(CandidatoCaja("192.168.1.20", 8443, "AABBCCDD11223344")), s))
        assertTrue(s.probadas.isEmpty())
        assertNull(s.guardada)
    }

    @Test fun `la misma IP en otro puerto sí es un cambio`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"), actual = "192.168.1.20" to 8443)
        assertTrue(buscarCaja(buscador(CandidatoCaja("192.168.1.20", 9000, "AABBCCDD11223344")), s))
        assertEquals("192.168.1.20" to 9000, s.guardada)
    }
}
