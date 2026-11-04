package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorPorLlamadaTest {

    private val e = Escenario()
    private val movil = Actor("emp-paco", "dev-1")

    private suspend fun mesaEnviada(): String {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val v1 = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", 1)
        val v2 = e.anadir(c.id, v1.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
        e.enviar(c.id, v2.version)
        return c.id
    }

    @Test
    fun `anular desde el móvil con PIN apunta al empleado del móvil`() = runTest {
        e.almacenPin.pin = "0000"
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val linea = c.lineas.first()
        e.anularLinea(id, c.version, linea.id, Ejemplos.MOTIVOS.first().id, null, "0000", por = movil)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.LINEA_ANULADA }
        assertEquals("emp-paco", ev.empleadoId)
        assertEquals("dev-1", ev.dispositivoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        assertTrue(ev.datos.values.none { it.contains("0000") })
    }

    @Test
    fun `un encargado de la sesión autoriza sin PIN`() = runTest {
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val linea = c.lineas.first()
        e.invitar(id, c.version, linea.id, "Cliente habitual", pin = null, por = movil, encargado = "emp-jefa")
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.INVITACION }
        assertEquals("emp-jefa", ev.datos["autorizadoPor"])
        assertEquals("emp-paco", ev.empleadoId)
    }

    @Test
    fun `sin PIN ni encargado sigue haciendo falta el PIN`() = runTest {
        val id = mesaEnviada()
        val c = e.cuenta(id)
        assertThrows(ErrorCuenta.PinNecesario::class.java) {
            runBlocking { e.anularCuenta(id, c.version, Ejemplos.MOTIVOS.first().id, null, null, por = movil) }
        }
    }

    @Test
    fun `un PIN fallido desde el móvil queda a nombre del empleado del móvil`() = runTest {
        e.almacenPin.pin = "0000"
        runCatching { e.autorizar("9999", por = movil) }
        assertEquals("emp-paco", e.auditoria.eventos.single { it.tipo == TipoEvento.PIN_FALLIDO }.empleadoId)
    }

    @Test
    fun `marchar, precuenta y barra apuntan al empleado del móvil`() = runTest {
        e.configurarCaja()
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val marchada = e.marchar(id, c.version, Ejemplos.SEGUNDOS.id, por = movil)
        assertTrue(marchada.lineas.any { it.estado == EstadoLinea.MARCHADA })
        val p = e.precuenta(id, marchada.version, por = movil)
        assertEquals("emp-paco", e.trabajos.flujo.value.last().creadoPor)
        assertEquals(id, p.cuenta.id)
        val barra = e.abrirBarra("Luis", por = movil)
        assertEquals("emp-paco", barra.abiertaPor.empleadoId)
    }

    @Test
    fun `abrir barra dos veces con el mismo id devuelve la misma cuenta`() = runTest {
        val a = e.abrirBarra("Luis", id = "barra-1")
        val b = e.abrirBarra("Luis", id = "barra-1")
        assertEquals(a.id, b.id)
        assertEquals(1, e.cuentas.cuentas.value.size)
    }

    @Test
    fun `desde la LAN, un camarero no marca agotados aunque la tablet tenga abierta la sesión de encargado`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        e.sesion.abrir()
        assertThrows(ErrorCuenta.SinPermiso::class.java) {
            runBlocking { e.marcarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = false) }
        }
        e.marcarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = true)
        assertEquals("emp-paco", e.agotados.todos.value.single().marcadoPor)
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "1")
        e.quitarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = false)
        assertEquals("emp-paco", e.agotados.todos.value.single().quitadoPor)
    }
}
