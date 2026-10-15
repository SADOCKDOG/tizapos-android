package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EmisorCasosTest {

    private val e = Escenario()
    private val guardar by lazy { GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val consultar by lazy { ConsultarEmisor(e.emisores) }
    private val ana = BorradorEmisor(nombreComercial = "Bar de Prueba", titular = "Ana Pérez Gómez", nif = "12345678z", telefono = "600 000 000")

    private fun cambios() = e.auditoria.eventos.filter { it.tipo == TipoEvento.EMISOR_CAMBIADO }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin la sesión del encargado no se pueden cambiar los datos del bar`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardar(ana) }
        assertTrue(e.emisores.flujo.value.isEmpty())
        assertTrue(cambios().isEmpty())
    }

    @Test
    fun `una ficha con errores no guarda nada y dice qué campos fallan`() = runTest {
        val error = esperaError<ErrorCuenta.DatosNoValidos> { guardar(BorradorEmisor(nif = "12345678A")) }
        assertEquals(listOf("titular", "nif"), error.errores.map { it.campo })
        assertTrue(e.emisores.flujo.value.isEmpty())
        assertTrue(cambios().isEmpty())
    }

    @Test
    fun `la primera vez guarda una versión normalizada y lo registra`() = runTest {
        assertTrue(guardar(ana))

        val v = consultar().first()!!
        assertEquals("12345678Z", v.nif)
        assertEquals("Ana Pérez Gómez", v.titular)
        assertEquals(Ejemplos.T0, v.ts)
        assertEquals("emp-encargado", v.empleadoId)
        val evento = cambios().single()
        assertEquals(TipoEntidad.EMISOR, evento.tipoEntidad)
        assertEquals(v.id, evento.entidadId)
        assertEquals(mapOf("nombre" to "Ana Pérez Gómez", "antes" to "", "despues" to v.resumen()), evento.datos)
    }

    @Test
    fun `guardar lo mismo, aunque se escriba distinto, no crea versión ni evento`() = runTest {
        guardar(ana)
        assertFalse(guardar(ana.copy(titular = "  Ana Pérez Gómez ", nif = "12.345.678-Z", telefono = "600  000 000")))
        assertEquals(1, e.emisores.flujo.value.size)
        assertEquals(1, cambios().size)
    }

    @Test
    fun `un cambio guarda otra versión, deja la anterior y registra antes y después`() = runTest {
        guardar(ana)
        val antes = consultar().first()!!
        e.reloj.ts = Ejemplos.T0 + 60_000
        assertTrue(guardar(ana.copy(direccion1 = "Calle Mayor 1")))

        val despues = consultar().first()!!
        assertEquals("Calle Mayor 1", despues.direccion1)
        assertEquals(antes, e.emisores.emisor(antes.id))
        assertEquals(2, e.emisores.flujo.value.size)
        assertEquals(mapOf("nombre" to "Ana Pérez Gómez", "antes" to antes.resumen(), "despues" to despues.resumen()), cambios().last().datos)
    }

    @Test
    fun `si el reloj se atrasa la versión nueva sigue siendo la vigente`() = runTest {
        guardar(ana)
        e.reloj.ts = Ejemplos.T0 - 3_600_000
        guardar(ana.copy(titular = "Ana Pérez"))
        assertEquals("Ana Pérez", consultar().first()!!.titular)
        assertEquals(Ejemplos.T0 + 1, consultar().first()!!.ts)
    }

    @Test
    fun `sin versiones no hay emisor`() = runTest {
        assertNull(consultar().first())
    }
}
