package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.SesionDto
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Todo lo que el canal no usa: si alguien lo llama, la prueba falla. */
private val sinUsar = Proxy.newProxyInstance(
    ServicioComandera::class.java.classLoader,
    arrayOf(ServicioComandera::class.java),
) { _, metodo, _ -> error("no usado: ${metodo.name}") } as ServicioComandera

private class Falso(val flujo: () -> Flow<EventoLan>) : ServicioComandera by sinUsar {
    override fun eventos(s: SesionDto): Flow<EventoLan> = flujo()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CanalEventosTest {

    private val sesion = SesionDto("tok-s", "emp-paco", "Paco", Long.MAX_VALUE)
    private val perdidas = mutableListOf<ErrorComandera>()
    private val esperas = mutableListOf<Long>()
    private val sinConexion = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
    private val abierto = EventoLan("abierto")

    private fun sr(flujo: () -> Flow<EventoLan>) = SesionRemota(Falso(flujo), { sesion }) { perdidas += it }

    /** Un canal cuyas esperas se anotan al momento; la espera número [cancelarEn] cancela el bucle. */
    private fun canal(cancelarEn: Int = Int.MAX_VALUE, flujo: () -> Flow<EventoLan>) = CanalEventos(sr(flujo)) {
        esperas += it
        if (esperas.size == cancelarEn) throw CancellationException("fin de la prueba")
    }

    private fun TestScope.escuchar(c: CanalEventos): MutableList<EventoLan> {
        val vistos = mutableListOf<EventoLan>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.cambios.collect { vistos += it } }
        return vistos
    }

    @Test
    fun `lineaSse entiende un evento e ignora el latido`() {
        assertEquals(EventoLan("cuenta", "c1"), lineaSse("data: {\"tipo\":\"cuenta\",\"id\":\"c1\"}"))
        assertEquals(EventoLan("sala"), lineaSse("data: {\"tipo\":\"sala\"}"))
        assertNull(lineaSse(": latido"))
        assertNull(lineaSse(""))
        assertNull(lineaSse("data: no es json"))
        assertNull(lineaSse("event: otra cosa"))
    }

    @Test
    fun `al abrir queda abierto y pide releer todo`() = runTest {
        val c = canal {
            flow {
                emit(abierto)
                awaitCancellation()
            }
        }
        val vistos = escuchar(c)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        assertTrue(c.abierto.value)
        assertEquals(CanalEventos.TODO, vistos.single())
    }

    @Test
    fun `los eventos de la caja llegan a quien escucha`() = runTest {
        val c = canal {
            flow {
                emit(abierto)
                emit(EventoLan("cuenta", "c1"))
                emit(EventoLan("sala"))
                awaitCancellation()
            }
        }
        val vistos = escuchar(c)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        assertEquals(listOf(CanalEventos.TODO, EventoLan("cuenta", "c1"), EventoLan("sala")), vistos)
    }

    @Test
    fun `tras un corte reintenta a 1, 2, 4 y 8 s y luego cada 15 s`() = runTest {
        val c = canal(cancelarEn = 6) { flow { throw sinConexion } }
        runCatching { c.ejecutar() }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L), esperas)
        assertFalse(c.abierto.value)
    }

    @Test
    fun `al reabrir vuelve a pedir releer todo y reinicia las esperas`() = runTest {
        var intento = 0
        val c = canal {
            flow {
                when (++intento) {
                    1, 2 -> throw sinConexion
                    3 -> {
                        emit(abierto)
                        throw sinConexion
                    }
                    else -> {
                        emit(abierto)
                        awaitCancellation()
                    }
                }
            }
        }
        val vistos = escuchar(c)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        assertEquals(listOf(1_000L, 2_000L, 1_000L), esperas)
        assertEquals(listOf(CanalEventos.TODO, CanalEventos.TODO), vistos)
        assertTrue(c.abierto.value)
    }

    @Test
    fun `al cortarse deja de estar abierto mientras espera`() = runTest {
        var durante: Boolean? = null
        lateinit var c: CanalEventos
        c = CanalEventos(
            sr {
                flow {
                    emit(abierto)
                    throw sinConexion
                }
            },
        ) {
            durante = c.abierto.value
            throw CancellationException("fin de la prueba")
        }
        runCatching { c.ejecutar() }
        assertEquals(false, durante)
    }

    @Test
    fun `el fin del flujo sin error también es un corte`() = runTest {
        val c = canal(cancelarEn = 1) { emptyFlow() }
        runCatching { c.ejecutar() }
        assertEquals(listOf(1_000L), esperas)
        assertTrue(perdidas.isEmpty())
    }

    @Test
    fun `un cliente cerrado por debajo es un corte y no acaba con el canal`() = runTest {
        val c = canal(cancelarEn = 2) { flow { throw CancellationException("cliente cerrado") } }
        runCatching { c.ejecutar() }
        assertEquals(listOf(1_000L, 2_000L), esperas)
    }

    @Test
    fun `el evento sesion avisa de la sesión perdida y termina`() = runTest {
        val c = canal {
            flow {
                emit(abierto)
                emit(EventoLan(EventoLan.SESION))
                awaitCancellation()
            }
        }
        c.ejecutar()
        assertEquals(TipoErrorComandera.SESION, perdidas.single().tipo)
        assertEquals("Vuelve a entrar con tu PIN", perdidas.single().message)
        assertFalse(c.abierto.value)
        assertTrue(esperas.isEmpty())
    }

    @Test
    fun `un móvil revocado o una sesión caducada avisan una vez y termina`() = runTest {
        listOf(TipoErrorComandera.REVOCADO, TipoErrorComandera.SESION).forEach { tipo ->
            perdidas.clear()
            canal { flow { throw ErrorComandera(tipo, "no") } }.ejecutar()
            assertEquals(tipo, perdidas.single().tipo)
        }
        assertTrue(esperas.isEmpty())
    }

    @Test
    fun `sin sesión no hay nada que escuchar y termina`() = runTest {
        val c = CanalEventos(SesionRemota(Falso { error("no se pide") }, { null }) { perdidas += it }) { esperas += it }
        c.ejecutar()
        assertTrue(esperas.isEmpty())
        assertTrue(perdidas.isEmpty())
    }

    @Test
    fun `al pasar a segundo plano se cierra y queda cerrado`() = runTest {
        val c = canal {
            flow {
                emit(abierto)
                awaitCancellation()
            }
        }
        val trabajo = launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        assertTrue(c.abierto.value)
        trabajo.cancel()
        runCurrent()
        assertTrue(trabajo.isCompleted)
        assertFalse(c.abierto.value)
        assertTrue(esperas.isEmpty())
    }

    @Test
    fun `una ejecución vieja que acaba tarde no cierra el canal de la nueva`() = runTest {
        val c = canal {
            flow {
                emit(abierto)
                awaitCancellation()
            }
        }
        val vieja = launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        val nueva = launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        assertTrue(c.abierto.value)
        vieja.cancel()
        runCurrent()
        assertTrue("la nueva sigue con el canal abierto", c.abierto.value)
        nueva.cancel()
        runCurrent()
        assertFalse(c.abierto.value)
    }

    @Test
    fun `un intento fallido del canal no toca conectado`() = runTest {
        val s = sr { flow { throw sinConexion } }
        val c = CanalEventos(s) {
            esperas += it
            if (esperas.size == 2) throw CancellationException("fin de la prueba")
        }
        runCatching { c.ejecutar() }
        assertEquals(2, esperas.size)
        assertTrue("la caja puede estar respondiendo a las lecturas", s.conectado.value)
    }

    @Test
    fun `el canal tampoco devuelve conectado, que solo lo dicen las lecturas y las órdenes`() = runTest {
        val s = sr {
            flow {
                emit(abierto)
                emit(EventoLan(EventoLan.SESION))
            }
        }
        runCatching { s.llamar<Unit> { throw sinConexion } }
        assertFalse(s.conectado.value)
        CanalEventos(s) { }.ejecutar()
        assertFalse(s.conectado.value)
    }
}
