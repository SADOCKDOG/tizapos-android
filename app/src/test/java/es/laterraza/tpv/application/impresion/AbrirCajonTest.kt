package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoCajon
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

    /** Un camarero con «Los camareros pueden abrir el cajón sin cobrar» apagado: necesita el PIN del encargado. */
    private val e = Escenario(quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)).also { it.almacenPin.pin = "1234" }

    /** Sin caja abierta el cajón no se abre (CasosCajaTest): aquí está abierta. */
    @Before
    fun abrirLaCaja() = runBlocking<Unit> {
        e.abrirCaja()
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
    }

    @Test
    fun `con el PIN encola el cajón y deja el evento`() = runTest {
        e.configurarCaja()
        val id = e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234")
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
        esperaError<ErrorCuenta.PinIncorrecto> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "9999") }
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.CAJON_ABIERTO })
    }

    @Test
    fun `sin impresora de caja avisa de usar la llave`() = runTest {
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "9999") }
        assertEquals(CAJON_SIN_IMPRESORA, fallo.message)
        // No pidió el PIN: no se gasta intento ni queda un PIN_FALLIDO.
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con la caja sin cajón avisa antes de pedir el PIN y no crea nada`() = runTest {
        e.configurarCaja(conCajon = false)
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "9999") }
        assertEquals(CAJA_SIN_CAJON, fallo.message)
        assertEquals("La impresora de caja no tiene cajón", fallo.message)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con la caja caída avisa de usar la llave y no crea nada`() = runTest {
        e.configurarCaja()
        e.salud.caer("imp-caja")
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, "1234") }
        assertEquals(CAJA_NO_RESPONDE, err.message)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con Otro y sin nota no abre el cajón ni gasta un intento de PIN`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCaja.NotaNecesaria> { e.abrirCajon(MotivoCajon.OTRO, null, "9999") }
        esperaError<ErrorCaja.NotaNecesaria> { e.abrirCajon(MotivoCajon.OTRO, "   ", "1234") }
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }
}
