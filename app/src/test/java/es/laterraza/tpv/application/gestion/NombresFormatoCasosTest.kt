package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NombresFormatoCasosTest {

    private val e = Escenario()
    private val guardar by lazy { GuardarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val mover by lazy { MoverNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val baja by lazy { DarDeBajaNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperar by lazy { RecuperarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `crear un maestro lo pone al final y lo audita`() = runTest {
        val n = guardar(null, "  Copa ")
        assertEquals("Copa", n.nombre)
        assertEquals(7, n.orden)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NOMBRE_FORMATO_CREADO, ev.tipo)
        assertEquals("Copa", ev.datos["despues"])
    }

    @Test
    fun `no se repite un nombre activo`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, "media racion") }
        assertEquals("ya hay un formato con ese nombre", err.errores.single().texto)
    }

    @Test
    fun `renombrar audita antes, después y platos afectados`() = runTest {
        guardar("fn-plato", "Ración grande")
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NOMBRE_FORMATO_CAMBIADO, ev.tipo)
        assertEquals("Plato", ev.datos["antes"])
        assertEquals("Ración grande", ev.datos["despues"])
        assertEquals("Secreto ibérico", ev.datos["platos"])
    }

    @Test
    fun `subir intercambia el orden con el de encima`() = runTest {
        mover("fn-plato", arriba = true)
        val orden = e.gestionCarta.nombresFormato().sortedBy { it.orden }.map { it.id }
        assertEquals(listOf("fn-tapa", "fn-plato", "fn-media-racion"), orden.take(3))
    }

    @Test
    fun `en el borde mover no escribe ni audita`() = runTest {
        val antes = e.gestionCarta.nombresFormato()
        mover("fn-tapa", arriba = true)
        assertEquals(antes, e.gestionCarta.nombresFormato())
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `un maestro usado por un plato activo no se da de baja`() = runTest {
        val err = esperaError<ErrorCuenta.EnUso> { baja("fn-plato") }
        assertEquals(listOf("lo usa 1 producto activo: Secreto ibérico"), err.vinculos)
        assertTrue(e.gestionCarta.nombresFormato().first { it.id == "fn-plato" }.activo)
    }

    @Test
    fun `uno sin usar se da de baja y se recupera siempre`() = runTest {
        baja("fn-tapa")
        assertFalse(e.gestionCarta.nombresFormato().first { it.id == "fn-tapa" }.activo)
        assertEquals(TipoEvento.NOMBRE_FORMATO_BAJA, e.auditoria.eventos.last().tipo)
        recuperar("fn-tapa")
        assertTrue(e.gestionCarta.nombresFormato().first { it.id == "fn-tapa" }.activo)
        assertEquals(TipoEvento.NOMBRE_FORMATO_RECUPERADO, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `no se recupera un maestro si otro activo ya tiene su nombre`() = runTest {
        baja("fn-tapa")
        guardar(null, "TAPA ")
        val err = esperaError<ErrorCuenta.EnUso> { recuperar("fn-tapa") }
        assertEquals("No se puede recuperar «Tapa»", err.titulo)
        assertEquals(listOf("ya hay otro activo con ese nombre"), err.vinculos)
        assertEquals("Cámbiale el nombre antes de recuperarlo.", err.queHacer)
        assertFalse(e.gestionCarta.nombresFormato().first { it.id == "fn-tapa" }.activo)
    }

    @Test
    fun `renombrar un maestro de baja al nombre de uno activo da nombre repetido`() = runTest {
        baja("fn-tapa")
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar("fn-tapa", "plato") }
        assertEquals("ya hay un formato con ese nombre", err.errores.single().texto)
    }

    @Test
    fun `sin sesión de encargado no se toca`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta> { guardar(null, "Copa") }
    }
}
