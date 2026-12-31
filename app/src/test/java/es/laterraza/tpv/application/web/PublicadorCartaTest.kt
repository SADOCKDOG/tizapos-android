package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEG = 1_000L
private const val MIN = 60_000L
private const val WEB = "https://www.ejemplo.es/carta/"
private const val APAGADA = """{"version":1,"apagada":true}"""

/** Todo con reloj y planificador virtuales: el reloj del publicador es el de la prueba. */
@OptIn(ExperimentalCoroutinesApi::class)
class PublicadorCartaTest {

    private class RelojVirtual(private val s: TestCoroutineScheduler, var base: Long) : Clock {
        override fun ahora(): Long = base + s.currentTime
        override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
    }

    private val e = Escenario()
    private val almacen = FakeAlmacenConfigWeb(ConfigWeb(true, WEB), CLAVE_WEB)
    private lateinit var reloj: RelojVirtual
    private lateinit var cartero: FakeCartero
    private lateinit var publicador: PublicadorCarta
    private val averias = mutableListOf<Throwable>()

    /** Cuándo salió cada envío, desde que empezó la prueba. */
    private val salidas get() = cartero.envios.map { it.ts - Ejemplos.T0 }
    private val estado get() = publicador.estado.value

    private fun prueba(base: Long = Ejemplos.T0, bloque: suspend TestScope.() -> Unit) = runTest {
        reloj = RelojVirtual(testScheduler, base)
        cartero = FakeCartero(reloj::ahora)
        publicador = PublicadorCarta(ArmarCartaPublica(e.catalogo, e.calendario, e.agotados, e.ofertas, reloj, e.zona), almacen, cartero, reloj)
        bloque()
    }

    private fun TestScope.enMarcha(): Job = backgroundScope.launch { publicador.mantener { averias += it } }.also { runCurrent() }

    private fun TestScope.pasan(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun renombrar(nombre: String) {
        e.catalogo.carta.value = e.catalogo.carta.value.let { c ->
            c.copy(productos = c.productos.map { if (it.id == Ejemplos.CANA.id) it.copy(nombre = nombre) else it })
        }
    }

    @Test
    fun `apagada de fábrica no envía nada`() = prueba {
        almacen.flujo.value = ConfigWeb()
        enMarcha()
        pasan(20 * MIN)
        assertTrue(cartero.envios.isEmpty())
        assertEquals(EstadoWeb(), estado)
    }

    @Test
    fun `al activarla sale la carta enseguida y queda la hora`() = prueba {
        enMarcha()
        assertEquals(listOf(0L), salidas)
        assertTrue("\"Caña\"" in cartero.envios.single().cuerpo)
        assertTrue("\"generada\":${Ejemplos.T0}" in cartero.envios.single().cuerpo)
        assertEquals(EstadoWeb(SituacionWeb.ENVIANDO, ultimoEnvio = Ejemplos.T0), estado)
        assertEquals(Ejemplos.T0, almacen.ultimo)
    }

    @Test
    fun `tres cambios en 3 segundos dan un envío, con lo último`() = prueba {
        enMarcha()
        pasan(10 * SEG)
        renombrar("Uno")
        pasan(SEG)
        renombrar("Dos")
        pasan(SEG)
        renombrar("Tres")
        pasan(999)
        assertEquals(1, salidas.size)
        pasan(1)
        assertEquals(listOf(0L, 13 * SEG), salidas)
        assertTrue("\"Tres\"" in cartero.envios.last().cuerpo)
        pasan(MIN)
        assertEquals(2, salidas.size)
    }

    @Test
    fun `sin cambios, uno cada 5 minutos, aunque pasen los minutos`() = prueba {
        enMarcha()
        pasan(15 * MIN)
        assertEquals(listOf(0L, 5 * MIN, 10 * MIN, 15 * MIN), salidas)
        assertTrue("\"generada\":${Ejemplos.T0 + 15 * MIN}" in cartero.envios.last().cuerpo)
    }

    @Test
    fun `tras fallar espera 10 s, 30 s, 1 min y 5 min, y al volver envía solo la última`() = prueba {
        cartero.siempre = ResultadoEnvio.SinConexion
        enMarcha()
        pasan(SEG)
        renombrar("Uno")
        pasan(20 * SEG)
        renombrar("Dos")
        pasan(12 * MIN)
        val esperados = listOf(0L, 10 * SEG, 40 * SEG, 100 * SEG, 100 * SEG + 5 * MIN, 100 * SEG + 10 * MIN)
        assertEquals(esperados, salidas)
        assertEquals(EstadoWeb(SituacionWeb.ENVIANDO, fallo = FalloWeb(MotivoFalloWeb.SIN_CONEXION, Ejemplos.T0)), estado)

        renombrar("Tres")
        cartero.siempre = ResultadoEnvio.Ok
        val antes = salidas.size
        pasan(5 * MIN)
        assertEquals(antes + 1, salidas.size)
        assertTrue("\"Tres\"" in cartero.envios.last().cuerpo)
        assertNull(estado.fallo)
        assertEquals(cartero.envios.last().ts, estado.ultimoEnvio)
        // Y las esperas vuelven a empezar por la primera.
        cartero.siempre = ResultadoEnvio.WebAveriada
        renombrar("Cuatro")
        pasan(3 * SEG)
        val fallido = salidas.last()
        pasan(10 * SEG)
        assertEquals(fallido + 10 * SEG, salidas.last())
        assertEquals(FalloWeb(MotivoFalloWeb.WEB_AVERIADA, Ejemplos.T0 + fallido), estado.fallo)
    }

    @Test
    fun `el fallo dice desde cuándo, aunque cambie el motivo`() = prueba {
        enMarcha()
        cartero.respuestas += listOf(ResultadoEnvio.WebAveriada, ResultadoEnvio.SinConexion, ResultadoEnvio.NoEsLaWeb)
        pasan(5 * MIN)
        val desde = Ejemplos.T0 + 5 * MIN
        assertEquals(FalloWeb(MotivoFalloWeb.WEB_AVERIADA, desde), estado.fallo)
        pasan(10 * SEG)
        assertEquals(FalloWeb(MotivoFalloWeb.SIN_CONEXION, desde), estado.fallo)
        pasan(30 * SEG)
        assertEquals(FalloWeb(MotivoFalloWeb.NO_ES_LA_WEB, desde), estado.fallo)
        assertEquals(Ejemplos.T0, estado.ultimoEnvio)
        pasan(MIN)
        assertNull(estado.fallo)
    }

    @Test
    fun `con el número atrasado reenvía una vez por encima del de la web`() = prueba {
        val n = Ejemplos.T0 + 1_000_000
        cartero.respuestas += ResultadoEnvio.Atrasado(n)
        enMarcha()
        assertEquals(listOf(Ejemplos.T0, n + 1), cartero.envios.map { it.numero })
        assertEquals(cartero.envios[0].cuerpo, cartero.envios[1].cuerpo)
        assertNull(estado.fallo)
        pasan(5 * MIN)
        assertEquals(n + 2, cartero.envios.last().numero)
    }

    @Test
    fun `si la web dice un número menor que el propio, manda el propio más uno`() = prueba {
        cartero.respuestas += ResultadoEnvio.Atrasado(5)
        enMarcha()
        assertEquals(listOf(Ejemplos.T0, Ejemplos.T0 + 1), cartero.envios.map { it.numero })
    }

    @Test
    fun `atrasado dos veces seguidas no insiste sin esperar`() = prueba {
        cartero.siempre = ResultadoEnvio.Atrasado(Ejemplos.T0 + 50)
        enMarcha()
        assertEquals(2, cartero.envios.size)
        assertEquals(MotivoFalloWeb.OTRA_CAJA, estado.fallo?.motivo)
        pasan(10 * SEG)
        assertEquals(4, cartero.envios.size)
    }

    @Test
    fun `el número crece aunque el reloj se atrase`() = prueba {
        enMarcha()
        reloj.base -= 3 * 60 * MIN
        pasan(5 * MIN)
        assertEquals(listOf(Ejemplos.T0, Ejemplos.T0 + 1), cartero.envios.map { it.numero })
    }

    @Test
    fun `con la clave mala se para y lo dice, hasta que la cambian`() = prueba {
        cartero.siempre = ResultadoEnvio.ClaveMala
        enMarcha()
        assertEquals(FalloWeb(MotivoFalloWeb.CLAVE_MALA, Ejemplos.T0), estado.fallo)
        renombrar("Uno")
        pasan(60 * MIN)
        assertEquals(1, cartero.envios.size)

        cartero.siempre = ResultadoEnvio.Ok
        almacen.claveGuardada = OTRA_CLAVE_WEB
        publicador.avisar()
        pasan(0)
        assertEquals(2, cartero.envios.size)
        assertNull(estado.fallo)
    }

    @Test
    fun `una carta rechazada no se repite hasta que cambia`() = prueba {
        cartero.siempre = ResultadoEnvio.CartaRechazada
        enMarcha()
        pasan(60 * MIN)
        assertEquals(1, cartero.envios.size)
        assertEquals(MotivoFalloWeb.CARTA_RECHAZADA, estado.fallo?.motivo)
        cartero.siempre = ResultadoEnvio.Ok
        renombrar("Uno")
        pasan(3 * SEG)
        assertEquals(2, cartero.envios.size)
        assertNull(estado.fallo)
    }

    private fun hora(h: Int, m: Int, s: Int = 0) = LocalDate.of(2026, 3, 11).atTime(LocalTime.of(h, m, s)).atZone(e.zona).toInstant().toEpochMilli()

    @Test
    fun `al dar las 6 deja de estar agotado sin que nadie toque nada`() = prueba(base = hora(5, 58, 30)) {
        e.agotados.marcar(Agotado("a-1", Ejemplos.CANA.id, hora(1, 0), hora(6, 0), "emp-encargado"))
        enMarcha()
        assertTrue("AGOTADO" in cartero.envios.single().cuerpo)
        pasan(90 * SEG)
        assertEquals(1, cartero.envios.size)
        pasan(3 * SEG)
        assertEquals(hora(6, 0, 3), cartero.envios.last().ts)
        assertEquals(2, cartero.envios.size)
        assertFalse("AGOTADO" in cartero.envios.last().cuerpo)
    }

    @Test
    fun `al cambiar de franja se envía sin que nadie toque nada`() = prueba(base = hora(15, 59, 10)) {
        e.calendario.flujo.value = Calendario(
            listOf(Franja("f-1", "Comidas", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60, conCocina = true), Franja.FUERA_DE_SERVICIO),
        )
        enMarcha()
        assertTrue("\"bar\":\"ABIERTO\"" in cartero.envios.single().cuerpo)
        pasan(53 * SEG)
        assertEquals(2, cartero.envios.size)
        assertTrue("\"bar\":\"CERRADO\"" in cartero.envios.last().cuerpo)
    }

    @Test
    fun `dejar de enviar manda la carta apagada y la reintenta hasta que llega`() = prueba {
        enMarcha()
        cartero.siempre = ResultadoEnvio.SinConexion
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        pasan(0)
        assertEquals(APAGADA, cartero.envios.last().cuerpo)
        assertTrue(cartero.envios[1].numero > cartero.envios[0].numero)
        assertEquals(EstadoWeb(SituacionWeb.APAGANDO, Ejemplos.T0, FalloWeb(MotivoFalloWeb.SIN_CONEXION, Ejemplos.T0)), estado)
        renombrar("Uno")
        cartero.siempre = ResultadoEnvio.Ok
        pasan(10 * SEG)
        assertEquals(3, cartero.envios.size)
        assertEquals(APAGADA, cartero.envios.last().cuerpo)
        assertEquals(ConfigWeb(false, WEB), almacen.flujo.value)
        assertEquals(EstadoWeb(SituacionWeb.APAGADA, Ejemplos.T0), estado)
        pasan(60 * MIN)
        assertEquals(3, cartero.envios.size)
    }

    @Test
    fun `una carta apagada pendiente sale también tras reiniciar`() = prueba {
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        enMarcha()
        assertEquals(listOf(APAGADA), cartero.envios.map { it.cuerpo })
        assertFalse(almacen.flujo.value.apagadaPendiente)
    }

    @Test
    fun `dejar de enviar con un envío a medias lo abandona y manda la apagada`() = prueba {
        cartero.colgado = CompletableDeferred()
        enMarcha()
        cartero.colgado = null
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        pasan(0)
        assertEquals(APAGADA, cartero.envios.last().cuerpo)
        assertEquals(SituacionWeb.APAGADA, estado.situacion)
    }

    @Test
    fun `enviar ahora no espera y devuelve cómo ha ido`() = prueba {
        cartero.siempre = ResultadoEnvio.SinConexion
        enMarcha()
        pasan(2 * MIN)
        val antes = cartero.envios.size
        cartero.siempre = ResultadoEnvio.Ok
        val r = async { publicador.enviarAhora() }
        pasan(0)
        assertEquals(antes + 1, cartero.envios.size)
        assertTrue(r.isCompleted)
        assertEquals(RespuestaEnvio.Contestada(EstadoWeb(SituacionWeb.ENVIANDO, reloj.ahora())), r.await())
    }

    @Test
    fun `enviar ahora con un envío a medias espera al suyo`() = prueba {
        val puerta = CompletableDeferred<Unit>()
        cartero.colgado = puerta
        enMarcha()
        val r = async { publicador.enviarAhora() }
        pasan(SEG)
        assertFalse(r.isCompleted)
        puerta.complete(Unit)
        pasan(0)
        assertTrue(r.isCompleted)
        assertEquals(2, cartero.envios.size)
    }

    @Test
    fun `enviar ahora sin respuesta a tiempo no devuelve lo de antes`() = prueba {
        enMarcha()
        cartero.colgado = CompletableDeferred()
        val r = async { publicador.enviarAhora() }
        pasan(44 * SEG)
        assertFalse(r.isCompleted)
        pasan(2 * SEG)
        assertTrue(r.isCompleted)
        assertEquals(RespuestaEnvio.SinRespuesta, r.await())
    }

    @Test
    fun `pedir enviar mientras se entrega la apagada acaba en cuanto la web lo sabe`() = prueba {
        val puerta = CompletableDeferred<Unit>()
        cartero.colgado = puerta
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        enMarcha()
        val r = async { publicador.enviarAhora() }
        pasan(SEG)
        puerta.complete(Unit)
        pasan(0)
        assertTrue(r.isCompleted)
        assertEquals(SituacionWeb.APAGADA, (r.await() as RespuestaEnvio.Contestada).estado.situacion)
        assertEquals(1, cartero.envios.size)
    }

    @Test
    fun `si no se puede armar la carta, enviar ahora dice que es cosa de la caja`() = prueba {
        val roto = object : CalendarioRepository by e.calendario {
            override fun observar() = flow<Calendario> { throw IllegalStateException("no se lee") }
        }
        publicador = PublicadorCarta(ArmarCartaPublica(e.catalogo, roto, e.agotados, e.ofertas, reloj, e.zona), almacen, cartero, reloj)
        enMarcha()
        val r = async { publicador.enviarAhora() }
        pasan(6 * SEG)
        assertTrue(r.isCompleted)
        assertEquals(MotivoFalloWeb.FALLO_DE_LA_CAJA, (r.await() as RespuestaEnvio.Contestada).estado.fallo?.motivo)
        assertTrue(cartero.envios.isEmpty())
    }

    @Test
    fun `si el servicio no corre o se para, enviar ahora lo dice sin esperar`() = prueba {
        val antes = async { publicador.enviarAhora() }
        pasan(0)
        assertTrue(antes.isCompleted)
        assertEquals(RespuestaEnvio.Parado, antes.await())
        cartero.colgado = CompletableDeferred()
        val servicio = enMarcha()
        val r = async { publicador.enviarAhora() }
        pasan(SEG)
        assertFalse(r.isCompleted)
        servicio.cancel()
        pasan(0)
        assertTrue(r.isCompleted)
        assertEquals(RespuestaEnvio.Parado, r.await())
    }

    @Test
    fun `un fallo de la caja no lo para - lo dice y vuelve a empezar`() = prueba {
        almacen.fallo = IllegalStateException("sin sitio")
        enMarcha()
        assertEquals(1, averias.size)
        assertEquals(FalloWeb(MotivoFalloWeb.FALLO_DE_LA_CAJA, Ejemplos.T0), estado.fallo)
        almacen.fallo = OutOfMemoryError("simulado")
        pasan(5 * SEG)
        assertEquals(2, averias.size)
        almacen.fallo = null
        pasan(5 * SEG)
        assertNull(estado.fallo)
        assertEquals(1, cartero.envios.size)
    }

    @Test
    fun `puesto en marcha dos veces no envía doble`() = prueba {
        val primero = enMarcha()
        enMarcha()
        assertEquals(1, cartero.envios.size)
        // Al parar el primero, sigue el segundo.
        primero.cancel()
        pasan(0)
        assertEquals(2, cartero.envios.size)
    }

    @Test
    fun `si ahora no se puede leer la clave, espera y reintenta sin culpar a la clave`() = prueba {
        cartero.respuestas += listOf(ResultadoEnvio.ClaveNoLeida, ResultadoEnvio.ClaveNoLeida)
        enMarcha()
        assertEquals(FalloWeb(MotivoFalloWeb.CLAVE_NO_LEIDA, Ejemplos.T0), estado.fallo)
        pasan(10 * SEG)
        assertEquals(FalloWeb(MotivoFalloWeb.CLAVE_NO_LEIDA, Ejemplos.T0), estado.fallo)
        pasan(30 * SEG)
        assertEquals(listOf(0L, 10 * SEG, 40 * SEG), salidas)
        assertNull(estado.fallo)
    }

    @Test
    fun `una cancelación ajena al enviar es un fallo pasajero`() = prueba {
        cartero.fallo = CancellationException("de otro")
        enMarcha()
        assertEquals(FalloWeb(MotivoFalloWeb.SIN_CONEXION, Ejemplos.T0), estado.fallo)
        pasan(10 * SEG)
        assertEquals(listOf(0L, 10 * SEG), salidas)
        assertNull(estado.fallo)
    }

    @Test
    fun `una cancelación ajena al guardar no lo para en silencio`() = prueba {
        almacen.fallo = CancellationException("de otro")
        enMarcha()
        assertEquals(1, averias.size)
        assertEquals(MotivoFalloWeb.FALLO_DE_LA_CAJA, estado.fallo?.motivo)
        almacen.fallo = null
        pasan(5 * SEG)
        assertEquals(1, cartero.envios.size)
    }

    @Test
    fun `una cancelación ajena al leer la carta no la deja congelada`() = prueba {
        var falla = true
        val calendario = object : CalendarioRepository by e.calendario {
            override fun observar() = e.calendario.observar().onStart {
                if (falla) {
                    falla = false
                    throw CancellationException("de otro")
                }
            }
        }
        publicador = PublicadorCarta(ArmarCartaPublica(e.catalogo, calendario, e.agotados, e.ofertas, reloj, e.zona), almacen, cartero, reloj)
        enMarcha()
        assertEquals(1, averias.size)
        pasan(5 * SEG)
        assertEquals(1, cartero.envios.size)
    }

    @Test
    fun unaWebColgadaNoRetrasaElCobro() = prueba {
        e.abrirTurno(Cents.ZERO, null)
        e.configurarCaja()
        cartero.colgado = CompletableDeferred()
        enMarcha()
        backgroundScope.launch {
            ColaImpresion(
                e.tx, e.trabajos, e.impresoras, e.catalogo, e.ajustes, e.cuentas, e.ventas, e.turnos, e.auditoria, e.emisores, e.empleados, e.clientes,
                e.numerosOperacion, e.intentos, e.codificador, e.impresion, e.salud, reloj, e.zona, tramos = e.tramos, jornada = e.jornada,
            ).arrancar()
        }
        // Aparte: si algo hiciera esperar al cobro, la prueba tiene que poder decirlo.
        val cobro = backgroundScope.async {
            val c = e.abrirBarra("Ana")
            e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
            e.enviar(c.id, e.cuenta(c.id).version)
            e.cobrar(c.id, e.cuenta(c.id).version, Cents(500))
        }
        runCurrent()

        assertEquals("la web sigue colgada", 1, cartero.envios.size)
        assertTrue("el cobro espera a la web", cobro.isCompleted)
        assertEquals(Cents(300), cobro.await().venta.total)
        assertTrue("el ticket espera a la web", e.trabajos.flujo.value.any { it.tipo == TipoTrabajo.TICKET && it.estado == EstadoTrabajo.IMPRESO })
        assertEquals(0L, testScheduler.currentTime)
    }
}
