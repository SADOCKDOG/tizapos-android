package es.laterraza.tpv.application

import es.laterraza.tpv.application.cuenta.anularPideEncargado
import es.laterraza.tpv.application.cuenta.pideEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** El PIN del encargado cuando anula o invita un camarero identificado en la tablet. */
class PinAnularTest {

    private val e = Escenario(quien = QuienCambiable(Ejemplos.CAMARERO_TABLET))
    private val bueno = "1234"

    @Before
    fun conPin() {
        e.almacenPin.pin = bueno
    }

    private suspend fun mesaConCana(): Cuenta {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        return e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
    }

    private suspend fun mesaEnviada(): Cuenta = mesaConCana().let { e.enviar(it.id, it.version) }

    @Test
    fun `una línea sin enviar se anula sin PIN y sin autorización en el Registro`() = runTest {
        val c = mesaConCana()
        val l = c.lineas.single()
        assertFalse(pideEncargado(l))
        e.anularLinea(c.id, c.version, l.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.LINEA_ANULADA, ev.tipo)
        assertNull(ev.datos["autorizadoPor"])
    }

    @Test
    fun `una línea enviada no se anula sin PIN`() = runTest {
        val c = mesaEnviada()
        val l = c.lineas.single()
        assertTrue(pideEncargado(l))
        esperaError<ErrorCuenta.PinNecesario> { e.anularLinea(c.id, c.version, l.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null) }
        assertEquals(EstadoLinea.MARCHADA, e.cuenta(c.id).lineas.single().estado)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `con el PIN bueno se anula, lo autoriza el encargado y Gestión sigue cerrada`() = runTest {
        val c = mesaEnviada()
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = bueno)
        assertEquals(EstadoLinea.ANULADA, e.cuenta(c.id).lineas.single().estado)
        val ev = e.auditoria.eventos.single()
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, ev.empleadoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        assertFalse(ev.datos.values.any { it == bueno })
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `con el PIN incorrecto no se anula y el fallo queda en el Registro`() = runTest {
        val c = mesaEnviada()
        esperaError<ErrorCuenta.PinIncorrecto> {
            e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = "0000")
        }
        assertEquals(EstadoLinea.MARCHADA, e.cuenta(c.id).lineas.single().estado)
        assertEquals(listOf(TipoEvento.PIN_FALLIDO), e.auditoria.eventos.map { it.tipo })
        assertEquals(1, e.almacenPin.estadoGuardado.fallosSeguidos)
    }

    @Test
    fun `con el PIN bloqueado no se anula ni con el bueno`() = runTest {
        val c = mesaEnviada()
        val l = c.lineas.single().id
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { e.anularLinea(c.id, c.version, l, Ejemplos.ERROR_AL_PEDIR.id, null, "0000") } }
        esperaError<ErrorCuenta.PinBloqueado> { e.anularLinea(c.id, c.version, l, Ejemplos.ERROR_AL_PEDIR.id, null, "0000") }
        esperaError<ErrorCuenta.PinBloqueado> { e.anularLinea(c.id, c.version, l, Ejemplos.ERROR_AL_PEDIR.id, null, bueno) }
        assertEquals(EstadoLinea.MARCHADA, e.cuenta(c.id).lineas.single().estado)
    }

    @Test
    fun `sin PIN creado se pide crearlo y no cuenta un fallo`() = runTest {
        e.almacenPin.pin = null
        val c = mesaEnviada()
        val err = esperaError<ErrorCuenta.PinSinCrear> {
            e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = "1111")
        }
        assertEquals("Crea antes el PIN del encargado en Gestión", err.message)
        assertEquals(0, e.almacenPin.estadoGuardado.fallosSeguidos)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `si la línea se envía mientras se anula sin PIN, no se anula`() = runTest {
        val c0 = mesaConCana()
        val l = c0.lineas.single()
        val c1 = e.enviar(c0.id, c0.version)
        // La pantalla aún la veía sin enviar, pero opera con la versión nueva.
        esperaError<ErrorCuenta.PinNecesario> { e.anularLinea(c1.id, c1.version, l.id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null) }
        assertEquals(EstadoLinea.MARCHADA, e.cuenta(c1.id).lineas.single().estado)
    }

    @Test
    fun `invitar pide siempre el PIN, aunque la línea esté sin enviar`() = runTest {
        val c = mesaConCana()
        val l = c.lineas.single().id
        esperaError<ErrorCuenta.PinNecesario> { e.invitar(c.id, c.version, l, "Cliente habitual", pin = null) }
        assertFalse(e.cuenta(c.id).lineas.single().esInvitacion)
        e.invitar(c.id, c.version, l, "Cliente habitual", pin = bueno)
        assertTrue(e.cuenta(c.id).lineas.single().esInvitacion)
        assertEquals(SesionEncargado.ENCARGADO_ID, e.auditoria.eventos.single().datos["autorizadoPor"])
    }

    @Test
    fun `anular la cuenta sin nada enviado no pide PIN`() = runTest {
        val c = mesaConCana()
        assertFalse(c.anularPideEncargado())
        e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null)
        assertEquals(EstadoCuenta.ANULADA, e.cuenta(c.id).estado)
        assertNull(e.auditoria.eventos.single().datos["autorizadoPor"])
    }

    @Test
    fun `anular la cuenta con algo enviado pide PIN`() = runTest {
        val c = mesaEnviada()
        assertTrue(c.anularPideEncargado())
        esperaError<ErrorCuenta.PinNecesario> { e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = null) }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        e.anularCuenta(c.id, c.version, Ejemplos.ERROR_AL_PEDIR.id, null, pin = bueno)
        assertEquals(EstadoCuenta.ANULADA, e.cuenta(c.id).estado)
        assertEquals(SesionEncargado.ENCARGADO_ID, e.auditoria.eventos.single().datos["autorizadoPor"])
    }
}
