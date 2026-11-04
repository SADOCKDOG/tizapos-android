package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.SesionDto
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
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
    fun `un intento fallido del canal no toca la última llamada`() = runTest {
        val s = sr { flow { throw sinConexion } }
        val c = CanalEventos(s) {
            esperas += it
            if (esperas.size == 2) throw CancellationException("fin de la prueba")
        }
        runCatching { c.ejecutar() }
        assertEquals(2, esperas.size)
        assertTrue("la caja puede estar respondiendo a las lecturas", s.ultimaLlamadaBien.value)
    }

    @Test
    fun `el canal tampoco arregla la última llamada, que solo la dicen las lecturas y las órdenes`() = runTest {
        val s = sr {
            flow {
                emit(abierto)
                emit(EventoLan(EventoLan.SESION))
            }
        }
        runCatching { s.llamar<Unit> { throw sinConexion } }
        assertFalse(s.ultimaLlamadaBien.value)
        CanalEventos(s) { }.ejecutar()
        assertFalse(s.ultimaLlamadaBien.value)
    }

    /** Cuenta las veces que se conecta; cada conexión abre y se queda escuchando. */
    private fun abreYEscucha(conexiones: () -> Unit) = flow {
        conexiones()
        emit(abierto)
        awaitCancellation()
    }

    @Test
    fun `una llamada que falla por la red corta el canal abierto y se reconecta`() = runTest {
        var conexiones = 0
        val s = sr { abreYEscucha { conexiones++ } }
        val c = CanalEventos(s, esperar = { delay(it) })
        val vistos = escuchar(c)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        runCurrent()
        assertTrue(c.abierto.value)
        assertEquals(1, conexiones)

        runCatching { s.llamar<Unit> { throw sinConexion } }
        runCurrent()
        assertFalse("el canal no sigue diciendo que hay caja", c.abierto.value)

        advanceTimeBy(1_001); runCurrent()
        assertEquals("reconecta con la primera espera", 2, conexiones)
        assertTrue(c.abierto.value)
        assertEquals("y al reabrir pide releer", listOf(CanalEventos.TODO, CanalEventos.TODO), vistos)
    }

    @Test
    fun `una respuesta de la caja, aunque sea un error, no corta el canal`() = runTest {
        var conexiones = 0
        val s = sr { abreYEscucha { conexiones++ } }
        val c = CanalEventos(s, esperar = { delay(it) })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        runCurrent()
        runCatching { s.llamar<Unit> { throw ErrorComandera(TipoErrorComandera.RECHAZO, "Error en la caja") } }
        advanceTimeBy(5_000); runCurrent()
        assertTrue(c.abierto.value)
        assertEquals(1, conexiones)
    }

    @Test
    fun `si las lecturas siguen fallando con el canal sano no se reconecta en bucle`() = runTest {
        var conexiones = 0
        val s = sr { abreYEscucha { conexiones++ } }
        val c = CanalEventos(s, esperar = { delay(it) })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.ejecutar() }
        runCurrent()
        runCatching { s.llamar<Unit> { throw sinConexion } }
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, conexiones)
        repeat(3) {
            runCatching { s.llamar<Unit> { throw sinConexion } }
            advanceTimeBy(5_000); runCurrent()
        }
        assertEquals("solo corta el paso de bien a mal", 2, conexiones)
        assertTrue(c.abierto.value)
    }

    /** Un canal que siempre falla, con búsqueda; la espera número [cancelarEn] cancela el bucle. */
    private fun canalQueFalla(cancelarEn: Int, buscar: suspend () -> Boolean) =
        CanalEventos(sr { flow { throw sinConexion } }, buscar) {
            esperas += it
            if (esperas.size == cancelarEn) throw CancellationException("fin de la prueba")
        }

    @Test
    fun `no busca con un solo fallo`() = runTest {
        var busquedas = 0
        val c = canalQueFalla(cancelarEn = 1) {
            busquedas++
            false
        }
        runCatching { c.ejecutar() }
        assertEquals(0, busquedas)
    }

    @Test
    fun `tras dos fallos busca, una sola vez aunque siga fallando mientras busca`() = runTest {
        var busquedas = 0
        val c = canalQueFalla(cancelarEn = 6) {
            busquedas++
            awaitCancellation()
        }
        runCatching { c.ejecutar() }
        assertEquals(1, busquedas)
        assertEquals("los reintentos siguen a su ritmo", listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L), esperas)
    }

    @Test
    fun `una búsqueda que no encuentra se repite con el siguiente fallo`() = runTest {
        var busquedas = 0
        val c = canalQueFalla(cancelarEn = 4) {
            busquedas++
            false
        }
        runCatching { c.ejecutar() }
        assertEquals(3, busquedas)
    }

    @Test
    fun `si encuentra, reconecta sin esperar`() = runTest {
        val intentos = mutableListOf<Long>()
        val c = CanalEventos(
            sr {
                flow {
                    intentos += currentTime
                    if (intentos.size < 3) throw sinConexion
                    emit(abierto)
                    awaitCancellation()
                }
            },
            buscar = {
                delay(100)
                true
            },
        )
        val vistos = escuchar(c)
        backgroundScope.launch { c.ejecutar() }
        advanceTimeBy(1_101)
        runCurrent()
        // El segundo fallo es a t=1000 y esperaría hasta t=3000; la búsqueda acaba en t=1100.
        assertEquals(listOf(0L, 1_000L, 1_100L), intentos)
        assertTrue(c.abierto.value)
        assertEquals(CanalEventos.TODO, vistos.single())
    }

    @Test
    fun `si encuentra durante un intento, al acabar este reconecta sin esperar y con las esperas a cero`() = runTest {
        var intento = 0
        val c = CanalEventos(
            sr {
                flow {
                    intento++
                    if (intento == 3) delay(500)
                    throw sinConexion
                }
            },
            buscar = {
                delay(100)
                true
            },
        ) {
            esperas += it
            if (esperas.size == 3) throw CancellationException("fin de la prueba")
            // La espera del fallo 2 no llega a acabar: la búsqueda encuentra antes.
            delay(if (esperas.size == 2) 50 else it)
        }
        runCatching { c.ejecutar() }
        // El intento 3 empieza a t=1050 y falla a t=1550; la búsqueda ha encontrado a t=1100, durante él.
        // Sin esperar y con la cuenta a cero: el intento 4 falla enseguida y su espera vuelve a ser 1 s.
        assertEquals(4, intento)
        assertEquals(listOf(1_000L, 2_000L, 1_000L), esperas)
    }

    @Test
    fun `si la dirección guardada vuelve, deja de buscar`() = runTest {
        var intento = 0
        var buscando = false
        val c = CanalEventos(
            sr {
                flow {
                    if (++intento < 3) throw sinConexion
                    emit(abierto)
                    awaitCancellation()
                }
            },
            buscar = {
                buscando = true
                try {
                    awaitCancellation()
                } finally {
                    buscando = false
                }
            },
        )
        backgroundScope.launch { c.ejecutar() }
        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(buscando)
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(c.abierto.value)
        assertFalse(buscando)
    }

    @Test
    fun `al cancelar el canal se cancela la búsqueda y no se la espera`() = runTest {
        var buscando = false
        val c = CanalEventos(
            sr { flow { throw sinConexion } },
            buscar = {
                buscando = true
                try {
                    awaitCancellation()
                } finally {
                    buscando = false
                }
            },
        )
        val trabajo = launch { c.ejecutar() }
        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(buscando)
        trabajo.cancel()
        runCurrent()
        assertTrue(trabajo.isCompleted)
        assertFalse(buscando)
    }

    @Test
    fun `el fin de la sesión no se queda esperando a la búsqueda`() = runTest {
        var intento = 0
        val c = CanalEventos(
            sr {
                flow {
                    if (++intento < 3) throw sinConexion
                    throw ErrorComandera(TipoErrorComandera.REVOCADO, "no")
                }
            },
            buscar = { awaitCancellation() },
        )
        c.ejecutar()
        assertEquals(TipoErrorComandera.REVOCADO, perdidas.single().tipo)
    }

    @Test
    fun `un fallo de la búsqueda no tumba el canal`() = runTest {
        val c = canalQueFalla(cancelarEn = 4) { error("Keystore") }
        runCatching { c.ejecutar() }
        assertEquals(4, esperas.size)
    }

    @Test
    fun `CAJA_DISTINTA en la dirección guardada cuenta como fallo, busca y no pierde la sesión`() = runTest {
        var busquedas = 0
        val distinta = ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR")
        val c = CanalEventos(
            sr { flow { throw distinta } },
            {
                busquedas++
                false
            },
        ) {
            esperas += it
            if (esperas.size == 2) throw CancellationException("fin de la prueba")
        }
        runCatching { c.ejecutar() }
        assertEquals(1, busquedas)
        assertTrue(perdidas.isEmpty())
    }

    @Test
    fun `un canal que abre y se corta no cuenta como intento fallido`() = runTest {
        var intento = 0
        var busquedas = 0
        val c = CanalEventos(
            sr {
                flow {
                    if (++intento == 1) emit(abierto)
                    throw sinConexion
                }
            },
            {
                busquedas++
                false
            },
        ) {
            esperas += it
            if (esperas.size == 3) throw CancellationException("fin de la prueba")
        }
        runCatching { c.ejecutar() }
        assertEquals("abre y corta; falla; falla: solo el tercer intento busca", 1, busquedas)
    }
}
