package es.laterraza.tpv.application.pantalla

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EstadoConexionTest {

    @Test
    fun `espera 3 s, busca y a los 15 s dice sin conexión`() = runTest {
        val hay = MutableStateFlow(true)
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { estadoConexion(hay).collect { vistos += it } }
        assertEquals(listOf(EstadoConexion.CONECTADO), vistos)
        hay.value = false
        advanceTimeBy(2_999); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, vistos.last())
        advanceTimeBy(2); runCurrent()
        assertEquals(EstadoConexion.BUSCANDO, vistos.last())
        advanceTimeBy(12_000); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, vistos.last())
    }

    @Test
    fun `un corte de 2 s no enseña nada`() = runTest {
        val hay = MutableStateFlow(true)
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { estadoConexion(hay).collect { vistos += it } }
        hay.value = false; advanceTimeBy(2_000); hay.value = true; advanceTimeBy(20_000); runCurrent()
        assertTrue(vistos.all { it == EstadoConexion.CONECTADO })
    }

    @Test
    fun `al volver la conexión se quita la banda y la cuenta empieza de cero`() = runTest {
        val hay = MutableStateFlow(true)
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { estadoConexion(hay).collect { vistos += it } }
        hay.value = false
        advanceTimeBy(15_001); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, vistos.last())
        hay.value = true
        runCurrent()
        assertEquals(EstadoConexion.CONECTADO, vistos.last())
        hay.value = false
        advanceTimeBy(2_999); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, vistos.last())
    }
}
