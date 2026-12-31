package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.FakeCuentas
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TODO_EL_DIA
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.sala.PlanoSala
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EventosLanTest {
    @Test fun `dos fotos iguales no dan eventos`() =
        assertEquals(emptyList<EventoLan>(), eventosDeCuentas(mapOf("a" to 1), mapOf("a" to 1)))

    @Test fun `una cuenta nueva da sala`() =
        assertEquals(listOf(EventoLan(EventoLan.SALA)), eventosDeCuentas(emptyMap(), mapOf("a" to 1)))

    @Test fun `una versión distinta da la cuenta y sala`() = assertEquals(
        setOf(EventoLan(EventoLan.CUENTA, "a"), EventoLan(EventoLan.SALA)),
        eventosDeCuentas(mapOf("a" to 1), mapOf("a" to 2)).toSet(),
    )

    @Test fun `una cuenta que se cierra da la cuenta y sala`() = assertEquals(
        setOf(EventoLan(EventoLan.CUENTA, "a"), EventoLan(EventoLan.SALA)),
        eventosDeCuentas(mapOf("a" to 1), emptyMap()).toSet(),
    )

    @Test fun `sala sale una sola vez aunque cambien varias cuentas`() {
        val eventos = eventosDeCuentas(mapOf("a" to 1, "b" to 1), mapOf("a" to 2, "c" to 1))
        assertEquals(1, eventos.count { it.tipo == EventoLan.SALA })
        assertEquals(
            setOf(EventoLan(EventoLan.CUENTA, "a"), EventoLan(EventoLan.CUENTA, "b"), EventoLan(EventoLan.SALA)),
            eventos.toSet(),
        )
    }

    @Test fun `el canal escribe el latido y, sin sesión vigente, sesion y cierra`() = runTest {
        val escrito = mutableListOf<String>()
        var vale = true
        val job = launch {
            canalEventos(emptyFlow(), latidoMs = 15_000, vigente = { vale }) { escrito += it }
        }
        runCurrent()
        assertEquals(": latido\n\n", escrito.single())
        vale = false
        advanceTimeBy(15_001); runCurrent()
        assertTrue(escrito.last().contains("\"tipo\":\"sesion\""))
        assertTrue(job.isCompleted)
    }

    @Test fun `con la sesión vigente el canal sigue con un latido cada vez`() = runTest {
        val escrito = mutableListOf<String>()
        val job = launch { canalEventos(emptyFlow(), latidoMs = 15_000, vigente = { true }) { escrito += it } }
        advanceTimeBy(30_001); runCurrent()
        assertEquals(List(3) { ": latido\n\n" }, escrito)
        job.cancel()
    }

    @Test fun `el evento solo lleva tipo e id`() = runTest {
        val escrito = mutableListOf<String>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            canalEventos(flowOf(EventoLan(EventoLan.CUENTA, "c1")), vigente = { true }) { escrito += it }
        }
        assertEquals("data: {\"tipo\":\"cuenta\",\"id\":\"c1\"}\n\n", escrito[1])
        job.cancel()
    }

    @Test fun `un evento sin id no lleva el campo`() = runTest {
        val escrito = mutableListOf<String>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            canalEventos(flowOf(EventoLan(EventoLan.SALA)), vigente = { true }) { escrito += it }
        }
        assertEquals("data: {\"tipo\":\"sala\"}\n\n", escrito[1])
        job.cancel()
    }

    @Test fun `una excepción al observar se reintenta a los 5 s`() = runTest {
        var intentos = 0
        val origen = flow {
            intentos++
            if (intentos == 1) error("la base no responde")
            emit("bien")
        }
        val recibido = mutableListOf<String>()
        val job = launch { origen.reintentando().toList(recibido) }
        runCurrent()
        assertEquals(1, intentos)
        advanceTimeBy(4_999); runCurrent()
        assertEquals(1, intentos)
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("bien"), recibido)
        job.join()
    }

    @Test fun `un canal nuevo del mismo dispositivo cancela el anterior, y solo ese`() {
        val eventos = eventosDe(Escenario())
        val primero = Job()
        val otro = Job()
        val segundo = Job()
        eventos.abrirCanal("dev-1", primero)
        eventos.abrirCanal("dev-2", otro)
        assertTrue(primero.isActive)
        eventos.abrirCanal("dev-1", segundo)
        assertTrue(primero.isCancelled)
        assertTrue(otro.isActive)
        assertTrue(segundo.isActive)
        otro.cancel()
        segundo.cancel()
    }

    // --- Lo que observa la caja, con su ámbito real: se espera en tiempo real. ---

    private class Observacion(val e: Escenario, val recibidos: MutableList<EventoLan>) {
        /** Da tiempo a que llegue lo que no debería llegar. */
        suspend fun sinEventos() {
            delay(NADA_MS)
            assertEquals(emptyList<EventoLan>(), recibidos.toList())
        }

        suspend fun esperarEvento(evento: EventoLan) = withTimeout(ESPERA_MS) {
            while (evento !in recibidos) delay(5)
        }
    }

    private fun observando(
        e: Escenario = Escenario(),
        catalogo: CatalogRepository = e.catalogo,
        cuentas: OrderRepository = e.cuentas,
        bloque: suspend Observacion.() -> Unit,
    ) = runBlocking {
        val recibidos = CopyOnWriteArrayList<EventoLan>()
        val eventos = eventosDe(e, comandaDe(e, catalogo, cuentas))
        val job = launch(Dispatchers.Default) { eventos.observar().collect { recibidos += it } }
        esperarFotos(e)
        try {
            Observacion(e, recibidos).bloque()
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun agotado(hasta: Long = Long.MAX_VALUE, quitadoTs: Long? = null) =
        Agotado("ag-$hasta-$quitadoTs", Ejemplos.CANA.id, Ejemplos.T0, hasta, "emp", quitadoTs)

    @Test
    fun `al empezar a observar no sale nada`() = observando { sinEventos() }

    @Test
    fun `abrir una mesa da sala y no da carta`() = observando {
        e.abrirMesa(Ejemplos.I1.id, 2)
        esperarEvento(EventoLan(EventoLan.SALA))
        delay(NADA_MS)
        assertEquals(listOf(EventoLan(EventoLan.SALA)), recibidos.toList())
    }

    @Test
    fun `un agotado da carta y no da sala`() = observando {
        e.agotados.marcar(agotado())
        esperarEvento(EventoLan(EventoLan.CARTA))
        delay(NADA_MS)
        assertEquals(listOf(EventoLan(EventoLan.CARTA)), recibidos.toList())
    }

    @Test
    fun `un cambio de los agotados sin efecto en la carta no lanza nada`() = observando {
        e.agotados.marcar(agotado(quitadoTs = Ejemplos.T0))
        sinEventos()
    }

    @Test
    fun `un cambio en el calendario que altera la carta da carta`() = observando {
        e.calendario.cambiarNoDisponible(TODO_EL_DIA.id, Ejemplos.CANA.id, true)
        esperarEvento(EventoLan(EventoLan.CARTA))
    }

    @Test
    fun `un agotado que caduca solo avisa`() {
        val e = Escenario()
        // A 2 s de cambiar de minuto, `cadaMinuto` vuelve a dar la hora a los 2 s de observar.
        val minuto = (Ejemplos.T0 / 60_000L + 1) * 60_000L
        e.reloj.ts = minuto - 2_000
        runBlocking { e.agotados.marcar(agotado(hasta = minuto)) }
        observando(e) {
            sinEventos()
            e.reloj.ts = minuto + 5
            esperarEvento(EventoLan(EventoLan.CARTA))
        }
    }

    @Test
    fun `ofrecer un plato fuera de carta avisa, y al caducar vuelve a avisar solo`() {
        val e = Escenario()
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.catalogo.carta.value = e.catalogo.carta.value.let { c -> c.copy(productos = c.productos.map { if (it.id == plato.id) plato else it }) }
        val minuto = (Ejemplos.T0 / 60_000L + 1) * 60_000L
        e.reloj.ts = minuto - 2_000
        observando(e) {
            e.ofertas.marcar(OfertaDelDia("of-1", plato.id, e.reloj.ts, minuto, "emp-encargado"))
            esperarEvento(EventoLan(EventoLan.CARTA))
            recibidos.clear()
            e.reloj.ts = minuto + 5
            esperarEvento(EventoLan(EventoLan.CARTA))
        }
    }

    private class CatalogoConSala(base: FakeCatalogo) : CatalogRepository by base {
        val plano = MutableSharedFlow<PlanoSala>(replay = 1)
        override fun observarSala(): Flow<PlanoSala> = plano
    }

    @Test
    fun `cambiar el plano da sala, y repetir el mismo plano no da nada`() {
        val e = Escenario()
        val catalogo = CatalogoConSala(e.catalogo)
        val inicial = PlanoSala(listOf(Ejemplos.INTERIOR), listOf(Ejemplos.I1))
        catalogo.plano.tryEmit(inicial)
        observando(e, catalogo = catalogo) {
            catalogo.plano.emit(inicial)
            sinEventos()
            catalogo.plano.emit(inicial.copy(mesas = emptyList()))
            esperarEvento(EventoLan(EventoLan.SALA))
        }
    }

    private class CuentasQueFallan(base: FakeCuentas) : OrderRepository by base {
        override fun observarAbiertas(): Flow<List<Cuenta>> = flow { error("la base no responde") }
    }

    @Test
    fun `si falla observar las cuentas, lo demás sigue avisando`() {
        val e = Escenario()
        observando(e, cuentas = CuentasQueFallan(e.cuentas)) {
            e.agotados.marcar(agotado())
            esperarEvento(EventoLan(EventoLan.CARTA))
        }
    }

    @Test
    fun `sin nadie conectado no se observa nada`() {
        val e = Escenario()
        val eventos = eventosDe(e)
        assertEquals(0, e.cuentas.cuentas.subscriptionCount.value)
        runBlocking {
            val job = launch(Dispatchers.Default) { eventos.observar().collect {} }
            withTimeout(ESPERA_MS) { while (e.cuentas.cuentas.subscriptionCount.value == 0) delay(5) }
            job.cancelAndJoin()
            withTimeout(ESPERA_MS) { while (e.cuentas.cuentas.subscriptionCount.value != 0) delay(5) }
        }
    }

    private companion object {
        const val NADA_MS = 300L
        const val ESPERA_MS = 5_000L
    }
}
