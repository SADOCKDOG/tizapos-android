package es.laterraza.tpv.data.fiscal

import es.laterraza.tpv.application.fiscal.TareaFiscal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Los esquemas de la AEAT se compilan antes de la primera factura, para que no lo pague quien está cobrando. */
@OptIn(ExperimentalCoroutinesApi::class)
class TareaFiscalDePruebasTest {
    private val factura = MutableStateFlow(false)
    private var preparaciones = 0
    private var enviando = false
    private val fallos = mutableListOf<Exception>()

    private fun TestScope.arrancar(preparar: () -> Unit = { preparaciones++ }) {
        val envios = TareaFiscal {
            enviando = true
            awaitCancellation()
        }
        val tarea = TareaFiscalDePruebas(factura, preparar, envios, StandardTestDispatcher(testScheduler))
        backgroundScope.launch { tarea.atender { fallos += it } }
        advanceUntilIdle()
        testScheduler.runCurrent()
    }

    @Test
    fun `en ensayo no se compila nada y los envios estan atendidos`() = runTest {
        arrancar()
        assertEquals(0, preparaciones)
        assertEquals(true, enviando)
    }

    @Test
    fun `si ya se facturaba se compila al arrancar la app`() = runTest {
        factura.value = true
        arrancar()
        assertEquals(1, preparaciones)
    }

    @Test
    fun `si se activa despues se compila al activarlo, y una sola vez`() = runTest {
        arrancar()
        factura.value = true
        testScheduler.runCurrent()
        testScheduler.runCurrent()
        assertEquals(1, preparaciones)
        factura.value = false
        testScheduler.runCurrent()
        factura.value = true
        testScheduler.runCurrent()
        assertEquals(1, preparaciones)
    }

    @Test
    fun `si compilar falla se avisa y los envios siguen`() = runTest {
        factura.value = true
        arrancar { error("esquemas rotos") }
        testScheduler.runCurrent()
        assertEquals(listOf("esquemas rotos"), fallos.map { it.message })
        assertEquals(true, enviando)
    }
}
