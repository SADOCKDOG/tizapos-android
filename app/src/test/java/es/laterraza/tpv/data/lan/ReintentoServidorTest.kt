package es.laterraza.tpv.data.lan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReintentoServidorTest {

    @Test
    fun `reintenta con espera creciente hasta que arranca`() = runTest {
        var intentos = 0
        var fallos = 0
        arrancarConReintentos(alFallar = { fallos++ }) {
            if (++intentos <= 5) error("ocupado")
        }
        assertEquals(6, intentos)
        assertEquals(5, fallos)
        // 5 s + 15 s + 30 s + 60 s + 60 s en tiempo virtual.
        assertEquals(170_000L, currentTime)
    }

    @Test
    fun `si arranca a la primera no espera`() = runTest {
        arrancarConReintentos(alFallar = { error("no debía fallar") }) {}
        assertEquals(0L, currentTime)
    }

    @Test
    fun `las esperas son las pactadas`() = runTest {
        val esperas = mutableListOf<Long>()
        var intentos = 0
        arrancarConReintentos(esperar = { esperas += it }, alFallar = {}) {
            if (++intentos <= 5) error("ocupado")
        }
        assertEquals(listOf(5_000L, 15_000L, 30_000L, 60_000L, 60_000L), esperas)
    }

    @Test
    fun `una cancelación corta el bucle`() = runTest {
        var intentos = 0
        val trabajo = launch {
            arrancarConReintentos(alFallar = {}) {
                intentos++
                error("ocupado")
            }
        }
        testScheduler.advanceTimeBy(6_000)
        testScheduler.runCurrent()
        assertEquals(2, intentos)
        trabajo.cancel()
        testScheduler.advanceUntilIdle()
        assertTrue(trabajo.isCancelled)
        assertEquals(2, intentos)
    }

    @Test
    fun `una CancellationException del arranque se relanza`() = runTest {
        var fallos = 0
        try {
            arrancarConReintentos(alFallar = { fallos++ }) { throw CancellationException("fuera") }
            org.junit.Assert.fail("Debía relanzar")
        } catch (e: CancellationException) {
            assertEquals(0, fallos)
        }
    }
}
