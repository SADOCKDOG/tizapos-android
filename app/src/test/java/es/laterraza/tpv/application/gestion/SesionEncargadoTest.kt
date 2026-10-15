package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class SesionEncargadoTest {

    private val reloj = FakeReloj()
    private val sesion = SesionEncargado(reloj, Ejemplos.ACTOR)

    @Test
    fun `sin abrir firma el camarero`() {
        assertFalse(sesion.activa())
        assertEquals("emp-camarero", sesion.actor().empleadoId)
    }

    @Test
    fun `abierta firma el encargado y caduca a los 5 minutos sin tocar`() {
        sesion.abrir()
        assertEquals("emp-encargado", sesion.actor().empleadoId)
        reloj.ts += 4 * 60_000
        sesion.tocar()
        reloj.ts += 4 * 60_000
        assertTrue(sesion.activa())
        reloj.ts += 60_000
        assertFalse(sesion.activa())
        sesion.tocar() // tocar no reabre una sesión caducada
        assertFalse(sesion.activa())
    }

    @Test
    fun `con el cierre a 2 minutos caduca a los 2 y con 30 aguanta 29`() {
        sesion.fijarMinutos(2)
        sesion.abrir()
        reloj.ts += 2 * 60_000 - 1
        assertTrue(sesion.activa())
        reloj.ts += 1
        assertFalse(sesion.activa())
        sesion.fijarMinutos(30)
        sesion.abrir()
        reloj.ts += 29 * 60_000
        assertTrue(sesion.activa())
    }

    @Test
    fun `solo se aceptan los minutos de la lista`() {
        assertEquals(listOf(2, 5, 10, 15, 30), SesionEncargado.MINUTOS_POSIBLES)
        listOf(0, 1, 3, 60, -5).forEach { m ->
            assertThrows(IllegalArgumentException::class.java) { sesion.fijarMinutos(m) }
        }
        assertEquals(5, sesion.minutos())
    }

    @Test
    fun `el ajuste guardado se lee como minutos y lo raro cuenta como 5`() {
        assertEquals(10, SesionEncargado.minutosDe("10"))
        assertEquals(2, SesionEncargado.minutosDe("2"))
        listOf(null, "", "abc", "7", "0", "-1").forEach { assertEquals(5, SesionEncargado.minutosDe(it)) }
    }

    @Test
    fun `al salir de Gestión se cierra`() {
        sesion.abrir()
        sesion.cerrar()
        assertFalse(sesion.activa())
    }

    @Test
    fun `estaActiva sigue a abrir, cerrar y la caducidad al preguntar`() {
        assertFalse(sesion.estaActiva.value)
        sesion.abrir()
        assertTrue(sesion.estaActiva.value)
        sesion.cerrar()
        assertFalse(sesion.estaActiva.value)
        sesion.abrir()
        reloj.ts += 5 * 60_000
        assertTrue(sesion.estaActiva.value) // aún no se ha preguntado
        assertFalse(sesion.activa())
        assertFalse(sesion.estaActiva.value)
    }

    @Test
    fun `un toque que lee el reloj mientras otro hilo cierra no resucita la sesión`() {
        val dentro = CountDownLatch(1)
        val suelta = CountDownLatch(1)
        var lento = false
        val relojLento = object : Clock by reloj {
            override fun ahora(): Long {
                if (lento && Thread.currentThread().name == "toca") {
                    dentro.countDown()
                    suelta.await(2, TimeUnit.SECONDS)
                }
                return reloj.ahora()
            }
        }
        val s = SesionEncargado(relojLento, Ejemplos.ACTOR)
        s.abrir()
        lento = true
        val toca = thread(name = "toca") { s.tocar() }
        assertTrue(dentro.await(2, TimeUnit.SECONDS))
        // `cerrar` espera al cerrojo: se lanza aparte y se suelta al toque.
        val cierra = thread { s.cerrar() }
        suelta.countDown()
        toca.join(3000)
        cierra.join(3000)
        lento = false
        assertFalse(s.activa())
        assertFalse(s.estaActiva.value)
    }
}
