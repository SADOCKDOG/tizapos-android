package es.laterraza.tpv.application.apagado

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.apagado.Senal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DOS_HORAS = 7_200_000L

@OptIn(ExperimentalCoroutinesApi::class)
class VigiaApagadoTest {

    private val e = Escenario()
    private val t0 = Ejemplos.T0
    private val fallos = mutableListOf<Exception>()

    /** La tablet se apagó tras la señal de hace dos horas (arranque 1) y acaba de encenderse (arranque 2). */
    private fun reinicioTrasDosHoras(): Senal {
        val anterior = Senal(t0 - DOS_HORAS, 1)
        e.almacenSenal.senal = anterior
        e.arranque.numero = 2
        e.arranque.encendida = t0 - 20_000
        return anterior
    }

    private fun TestScope.enMarcha(vigia: VigiaApagado = e.vigia): Job {
        val trabajo = backgroundScope.launch { vigia.vigilar { fallos += it } }
        runCurrent()
        return trabajo
    }

    /** Pasan [ms]: el reloj ya marca la hora nueva cuando se ejecuta lo que vencía en ese plazo. */
    private fun TestScope.pasan(ms: Long) {
        e.reloj.ts += ms
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun datos(ultimaSenal: Long, encendida: Long) =
        mapOf("ultimaSenal" to ultimaSenal.toString(), "encendida" to encendida.toString())

    @Test
    fun `los plazos son de un minuto`() {
        assertEquals(60_000L, ESPERA_APUNTE_MS)
        assertEquals(60_000L, CADA_SENAL_MS)
        assertEquals("caja", EMPLEADO_CAJA)
        assertEquals("POWER_GAP", TipoEvento.CAJA_APAGADA)
        assertEquals("tablet", TipoEntidad.TABLET)
    }

    @Test
    fun `la primera vez guarda la señal enseguida y cada minuto, sin apuntar`() = runTest {
        e.arranque.numero = 7
        enMarcha()
        assertEquals(listOf(Senal(t0, 7)), e.almacenSenal.guardadas)

        pasan(59_999)
        assertEquals(1, e.almacenSenal.guardadas.size)
        pasan(1)
        assertEquals(listOf(Senal(t0, 7), Senal(t0 + 60_000, 7)), e.almacenSenal.guardadas)
        pasan(60_000)
        assertEquals(Senal(t0 + 120_000, 7), e.almacenSenal.guardadas.last())
        assertEquals(3, e.almacenSenal.guardadas.size)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `sin reinicio no se apunta nada, ni al ponerse en marcha ni en la hora siguiente`() = runTest {
        // La app se actualizó o Android la paró: mismo arranque, aunque la señal sea de hace dos horas.
        e.almacenSenal.senal = Senal(t0 - DOS_HORAS, 3)
        e.arranque.numero = 3
        e.arranque.encendida = t0 - 20_000
        enMarcha()
        assertEquals(listOf(Senal(t0, 3)), e.almacenSenal.guardadas)

        repeat(60) { pasan(60_000) }
        assertTrue(e.auditoria.eventos.isEmpty())
        assertEquals(61, e.almacenSenal.guardadas.size)
    }

    @Test
    fun `tras un reinicio apunta el apagado una sola vez y pasado un minuto`() = runTest {
        val anterior = reinicioTrasDosHoras()
        enMarcha()
        pasan(59_999)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        assertEquals(anterior, e.almacenSenal.senal)

        pasan(1)
        val ev = e.auditoria.eventos.single()
        assertEquals(t0 + 60_000, ev.ts)
        assertEquals("caja", ev.empleadoId)
        assertEquals("core", ev.dispositivoId)
        assertEquals(TipoEvento.CAJA_APAGADA, ev.tipo)
        assertEquals(TipoEntidad.TABLET, ev.tipoEntidad)
        assertEquals("core", ev.entidadId)
        assertEquals(null, ev.motivo)
        assertEquals(datos(anterior.ts, t0 - 20_000), ev.datos)
        assertEquals(listOf(Senal(t0 + 60_000, 2)), e.almacenSenal.guardadas)

        repeat(10) { pasan(60_000) }
        assertEquals(1, e.auditoria.eventos.size)
        assertEquals(11, e.almacenSenal.guardadas.size)
        assertEquals(Senal(t0 + 660_000, 2), e.almacenSenal.senal)
    }

    @Test
    fun `el apunte se escribe dentro de una transacción`() = runTest {
        reinicioTrasDosHoras()
        val dentro = mutableListOf<Boolean>()
        val vigilada = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) {
                dentro += e.tx.estaDentro()
                e.auditoria.registrar(evento)
            }
        }
        enMarcha(VigiaApagado(e.almacenSenal, e.arranque, e.tx, vigilada, e.reloj, e.ids))
        pasan(60_000)
        assertEquals(listOf(true), dentro)
    }

    @Test
    fun `si se para durante la espera, el siguiente arranque apunta una vez desde la señal antigua`() = runTest {
        val anterior = reinicioTrasDosHoras()
        val primero = enMarcha()
        pasan(30_000)
        primero.cancel()
        runCurrent()
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())

        // La app murió: otra instancia, con lo que hay guardado.
        val otra = VigiaApagado(e.almacenSenal, e.arranque, e.tx, e.auditoria, e.reloj, e.ids)
        enMarcha(otra)
        pasan(59_999)
        assertTrue(e.auditoria.eventos.isEmpty())
        pasan(1)
        repeat(5) { pasan(60_000) }
        assertEquals(datos(anterior.ts, t0 - 20_000), e.auditoria.eventos.single().datos)
    }

    @Test
    fun `la misma vigilancia, parada durante la espera, vuelve a esperar y apunta una vez`() = runTest {
        reinicioTrasDosHoras()
        val primero = enMarcha()
        pasan(30_000)
        primero.cancel()
        runCurrent()

        enMarcha()
        e.vigia.senalar { fallos += it }
        pasan(59_999)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        pasan(1)
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `la señal del aviso de apagado no se guarda hasta resolver el apunte pendiente`() = runTest {
        val anterior = reinicioTrasDosHoras()
        e.vigia.senalar { fallos += it }
        enMarcha()
        pasan(30_000)
        e.vigia.senalar { fallos += it }
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        assertEquals(anterior, e.almacenSenal.senal)

        pasan(30_000)
        pasan(5_000)
        e.vigia.senalar { fallos += it }
        assertEquals(listOf(Senal(t0 + 60_000, 2), Senal(t0 + 65_000, 2)), e.almacenSenal.guardadas)
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `la hora de encendido es la de después de la espera`() = runTest {
        val anterior = reinicioTrasDosHoras()
        enMarcha()
        pasan(30_000)
        // La tablet ajusta su hora por la red durante la espera.
        e.arranque.encendida = t0 + 3_600_000
        pasan(30_000)
        assertEquals(datos(anterior.ts, t0 + 3_600_000), e.auditoria.eventos.single().datos)
    }

    @Test
    fun `un encendido anterior a la última señal se apunta tal cual`() = runTest {
        val anterior = reinicioTrasDosHoras()
        e.arranque.encendida = anterior.ts - 1
        enMarcha()
        pasan(60_000)
        assertEquals(datos(anterior.ts, anterior.ts - 1), e.auditoria.eventos.single().datos)
    }

    @Test
    fun `un reinicio de menos de cinco minutos no se apunta y la vigilancia sigue`() = runTest {
        e.almacenSenal.senal = Senal(t0 - 200_000, 1)
        e.arranque.numero = 2
        e.arranque.encendida = t0 - 10_000
        enMarcha()
        pasan(59_999)
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        pasan(1)
        assertEquals(listOf(Senal(t0 + 60_000, 2)), e.almacenSenal.guardadas)
        pasan(60_000)
        assertEquals(2, e.almacenSenal.guardadas.size)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `si apuntar falla no guarda la señal y lo reintenta en el siguiente ciclo`() = runTest {
        val anterior = reinicioTrasDosHoras()
        val fallo = IllegalStateException("la base no responde")
        e.tx.antesDeEntrar = {
            e.tx.antesDeEntrar = null
            throw fallo
        }
        enMarcha()
        pasan(60_000)
        assertSame(fallo, fallos.single())
        assertTrue(e.auditoria.eventos.isEmpty())
        e.vigia.senalar { fallos += it }
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        assertEquals(anterior, e.almacenSenal.senal)

        pasan(59_999)
        assertTrue(e.auditoria.eventos.isEmpty())
        pasan(1)
        assertEquals(datos(anterior.ts, t0 - 20_000), e.auditoria.eventos.single().datos)
        assertEquals(listOf(Senal(t0 + 120_000, 2)), e.almacenSenal.guardadas)
        repeat(3) { pasan(60_000) }
        assertEquals(1, e.auditoria.eventos.size)
        assertEquals(1, fallos.size)
    }

    @Test
    fun `si no se puede leer la señal anterior no guarda otra y lo reintenta`() = runTest {
        val anterior = reinicioTrasDosHoras()
        e.almacenSenal.falloAlLeer = IllegalStateException("preferencias rotas")
        enMarcha()
        assertEquals(1, fallos.size)
        assertTrue(e.almacenSenal.guardadas.isEmpty())

        e.almacenSenal.falloAlLeer = null
        pasan(60_000)
        pasan(60_000)
        assertEquals(datos(anterior.ts, t0 - 20_000), e.auditoria.eventos.single().datos)
        assertEquals(1, e.almacenSenal.guardadas.size)
    }

    @Test
    fun `un fallo al guardar una señal no detiene la vigilancia`() = runTest {
        e.almacenSenal.falloAlGuardar = IllegalStateException("sin sitio")
        val trabajo = enMarcha()
        assertEquals(1, fallos.size)
        pasan(60_000)
        assertEquals(2, fallos.size)
        assertTrue(trabajo.isActive)

        e.almacenSenal.falloAlGuardar = null
        pasan(60_000)
        assertEquals(listOf(Senal(t0 + 120_000, 1)), e.almacenSenal.guardadas)
    }

    @Test
    fun `si falla la señal tras el apunte, relanzar la vigilancia no lo repite`() = runTest {
        reinicioTrasDosHoras()
        e.almacenSenal.falloAlGuardar = IllegalStateException("sin sitio")
        val primero = enMarcha()
        pasan(60_000)
        assertEquals(1, e.auditoria.eventos.size)
        primero.cancel()

        enMarcha()
        repeat(3) { pasan(60_000) }
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `la señal del aviso de apagado no lanza si no se puede guardar`() = runTest {
        enMarcha()
        val fallo = IllegalStateException("sin sitio")
        e.almacenSenal.falloAlGuardar = fallo
        e.vigia.senalar { fallos += it }
        assertSame(fallo, fallos.single())
    }

    @Test
    fun `sin número de arranque no guarda señales ni apunta`() = runTest {
        val anterior = Senal(t0 - DOS_HORAS, 1)
        e.almacenSenal.senal = anterior
        e.arranque.numero = null
        val trabajo = enMarcha()
        repeat(5) { pasan(60_000) }
        e.vigia.senalar { fallos += it }
        assertTrue(trabajo.isActive)
        assertTrue(e.almacenSenal.guardadas.isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())
        assertEquals(anterior, e.almacenSenal.senal)
    }

    @Test
    fun `cancelar la vigilancia la termina`() = runTest {
        val trabajo = enMarcha()
        trabajo.cancel()
        runCurrent()
        assertTrue(trabajo.isCompleted)
        pasan(180_000)
        assertEquals(1, e.almacenSenal.guardadas.size)
        assertTrue(fallos.isEmpty())
    }

    @Test
    fun `una cancelación que llega de un puerto no se traga`() = runTest {
        e.almacenSenal.falloAlGuardar = CancellationException("parar")
        val trabajo = enMarcha()
        assertTrue(trabajo.isCancelled)
        assertTrue(fallos.isEmpty())
    }
}
