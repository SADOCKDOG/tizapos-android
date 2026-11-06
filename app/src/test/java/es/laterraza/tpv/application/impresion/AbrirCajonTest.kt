package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AbrirCajonTest {

    private val e = Escenario().also { it.almacenPin.pin = "1234" }

    /** Sin caja abierta el cajón no se abre (CasosCajaTest): aquí está abierta. */
    @Before
    fun abrirLaCaja() = runBlocking<Unit> { e.abrirCaja() }

    @Test
    fun `con el PIN encola el cajón y deja el evento`() = runTest {
        e.configurarCaja()
        val id = e.abrirCajon("1234", "Cambio")
        val trabajo = e.trabajos.flujo.value.single()
        assertEquals(TipoTrabajo.CAJON, trabajo.tipo)
        assertEquals(id, trabajo.origenId)
        val evento = e.auditoria.eventos.single { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals(id, evento.id)
        assertEquals(TipoEntidad.CAJON, evento.tipoEntidad)
        assertEquals(SesionEncargado.ENCARGADO_ID, evento.datos["autorizadoPor"])
    }

    @Test
    fun `con un PIN malo no encola nada`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCuenta.PinIncorrecto> { e.abrirCajon("9999", "Cambio") }
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.CAJON_ABIERTO })
    }

    @Test
    fun `sin impresora de caja avisa de usar la llave`() = runTest {
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon("9999", "Cambio") }
        assertEquals(CAJON_SIN_IMPRESORA, fallo.message)
        // No pidió el PIN: no se gasta intento ni queda un PIN_FALLIDO.
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con la caja sin cajón avisa antes de pedir el PIN y no crea nada`() = runTest {
        e.configurarCaja(conCajon = false)
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon("9999", "Cambio") }
        assertEquals(CAJA_SIN_CAJON, fallo.message)
        assertEquals("La impresora de caja no tiene cajón", fallo.message)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con la caja caída avisa de usar la llave y no crea nada`() = runTest {
        e.configurarCaja()
        e.salud.caer("imp-caja")
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon("1234", "Cambio") }
        assertEquals(CAJA_NO_RESPONDE, err.message)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `sin motivo no abre el cajón ni gasta un intento de PIN`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCaja.MotivoNecesario> { e.abrirCajon("9999", "") }
        esperaError<ErrorCaja.MotivoNecesario> { e.abrirCajon("1234", "   ") }
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }
}
