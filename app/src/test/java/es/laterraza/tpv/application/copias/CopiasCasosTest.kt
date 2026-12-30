package es.laterraza.tpv.application.copias

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.copias.ErrorContrasena
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Copias de seguridad: contraseña, exportación y aviso, solo el encargado (salvo el aviso). */
class CopiasCasosTest {

    private val e = Escenario()
    private val contrasena = "mi clave ñandú 123"
    private val destino = "content://carpeta/laterraza-copia.ltcopia"
    private val dia = 24L * 60 * 60 * 1000

    private fun eventos() = e.auditoria.eventos.filter { it.tipo == TipoEvento.COPIA_EXPORTADA }

    @Test
    fun `consultar sin nada dice que no hay contraseña ni copia`() = runTest {
        assertEquals(EstadoCopias(false, null), e.comoEncargado { e.consultarCopias() })
    }

    @Test
    fun `consultar sin encargado no se puede`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.consultarCopias() }
    }

    @Test
    fun `fijar una contraseña corta no se guarda`() = runTest {
        val error = e.comoEncargado { esperaError<ErrorCopias.Contrasena> { e.fijarContrasenaCopias("1234567", "1234567") } }
        assertEquals(ErrorContrasena.CORTA, error.error)
        assertEquals("Mínimo 8 caracteres", error.message)
        assertNull(e.almacenCopias.clave)
    }

    @Test
    fun `fijar dos contraseñas distintas no se guarda`() = runTest {
        val error = e.comoEncargado { esperaError<ErrorCopias.Contrasena> { e.fijarContrasenaCopias("12345678", "12345679") } }
        assertEquals(ErrorContrasena.NO_COINCIDEN, error.error)
        assertEquals("Las dos contraseñas no coinciden", error.message)
        assertNull(e.almacenCopias.clave)
    }

    @Test
    fun `fijar la primera vez guarda y dice que no era un cambio, la segunda sí`() = runTest {
        assertFalse(e.comoEncargado { e.fijarContrasenaCopias(contrasena, contrasena) })
        assertEquals(contrasena, e.almacenCopias.clave)
        assertTrue(e.comoEncargado { e.fijarContrasenaCopias("otra clave 456", "otra clave 456") })
        assertEquals("otra clave 456", e.almacenCopias.clave)
    }

    @Test
    fun `fijar la contraseña sin encargado no se puede`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.fijarContrasenaCopias(contrasena, contrasena) }
        assertNull(e.almacenCopias.clave)
    }

    @Test
    fun `exportar sin contraseña no crea la foto`() = runTest {
        val error = e.comoEncargado { esperaError<ErrorCopias.SinContrasena> { e.exportarCopia(destino, "p.ltcopia") } }
        assertEquals("Fija la contraseña de las copias para poder exportar.", error.message)
        assertTrue(e.fotoCifrada.contrasenas.isEmpty())
        assertTrue(eventos().isEmpty())
        // El «Guardar como» ya creó el documento: sin contraseña no se deja vacío en la carpeta.
        assertEquals(listOf(destino), e.destinoCopia.borrados)
    }

    @Test
    fun `exportar sin encargado no se puede`() = runTest {
        e.almacenCopias.clave = contrasena
        esperaError<ErrorCuenta.SinPermiso> { e.exportarCopia(destino, "p.ltcopia") }
        assertTrue(e.fotoCifrada.contrasenas.isEmpty())
        assertEquals(listOf(destino), e.destinoCopia.borrados)
    }

    @Test
    fun `exportar bien apunta la ultima copia con el nombre real, deja el evento y cierra el temporal`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.nombreReal = "mi-copia.ltcopia"
        val r = e.comoEncargado { e.exportarCopia(destino, "laterraza-copia-propuesta.ltcopia") }
        assertEquals(UltimaCopia(e.reloj.ts, "mi-copia.ltcopia"), r)
        assertEquals(r, e.almacenCopias.ultimaCopia)
        assertEquals(listOf(contrasena), e.fotoCifrada.contrasenas)
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
        assertTrue(e.destinoCopia.borrados.isEmpty())
        val ev = eventos().single()
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.empleadoId)
        assertEquals(e.reloj.ts, ev.ts)
        assertEquals(TipoEntidad.COPIA, ev.tipoEntidad)
        assertEquals("mi-copia.ltcopia", ev.entidadId)
        assertEquals(mapOf("fichero" to "mi-copia.ltcopia"), ev.datos)
    }

    @Test
    fun `si el destino no sabe el nombre se apunta el propuesto`() = runTest {
        e.almacenCopias.clave = contrasena
        val r = e.comoEncargado { e.exportarCopia(destino, "propuesto.ltcopia") }
        assertEquals("propuesto.ltcopia", r.fichero)
    }

    @Test
    fun `si el destino falla al escribir no se apunta nada y se cierra el temporal`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.falloAlEscribir = IOException("disco lleno")
        val error = e.comoEncargado { esperaError<ErrorCopias.NoGuardada> { e.exportarCopia(destino, "p.ltcopia") } }
        assertEquals("No se pudo guardar la copia. Prueba otra vez o elige otra carpeta.", error.message)
        assertTrue(error.cause is IOException)
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(eventos().isEmpty())
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
        assertEquals(listOf(destino), e.destinoCopia.borrados)
    }

    @Test
    fun `si lo releido no coincide no se apunta nada, se borra el destino y se cierra el temporal`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.shaLeido = "otro-sha"
        e.comoEncargado { esperaError<ErrorCopias.NoGuardada> { e.exportarCopia(destino, "p.ltcopia") } }
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(eventos().isEmpty())
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
        assertEquals(listOf(destino), e.destinoCopia.borrados)
        assertTrue(e.destinoCopia.escritos.isEmpty())
    }

    @Test
    fun `si borrar tambien falla el error sigue siendo el de la escritura`() = runTest {
        e.almacenCopias.clave = contrasena
        val original = IOException("disco lleno")
        e.destinoCopia.falloAlEscribir = original
        e.destinoCopia.falloAlBorrar = IOException("no se puede borrar")
        val error = e.comoEncargado { esperaError<ErrorCopias.NoGuardada> { e.exportarCopia(destino, "p.ltcopia") } }
        assertTrue(error.cause === original)
        assertEquals(listOf(destino), e.destinoCopia.borrados)
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
    }

    @Test
    fun `si la foto falla no se apunta nada`() = runTest {
        e.almacenCopias.clave = contrasena
        e.fotoCifrada.fallo = IllegalStateException("base ocupada")
        e.comoEncargado { esperaError<ErrorCopias.NoGuardada> { e.exportarCopia(destino, "p.ltcopia") } }
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(eventos().isEmpty())
        assertTrue(e.destinoCopia.escritos.isEmpty())
        // El documento ya existía vacío: también aquí se borra.
        assertEquals(listOf(destino), e.destinoCopia.borrados)
    }

    @Test
    fun `si nombrar el destino falla tras verificar la escritura se apunta el propuesto y se conserva el fichero`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.falloAlNombrar = IOException("sin nombre")
        val r = e.comoEncargado { e.exportarCopia(destino, "propuesto.ltcopia") }
        assertEquals("propuesto.ltcopia", r.fichero)
        assertEquals(r, e.almacenCopias.ultimaCopia)
        assertTrue(e.destinoCopia.borrados.isEmpty())
        assertEquals(1, eventos().size)
    }

    @Test
    fun `si nombrar el destino se cancela la cancelacion se propaga`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.falloAlNombrar = CancellationException("cancelada")
        e.comoEncargado { esperaError<CancellationException> { e.exportarCopia(destino, "p.ltcopia") } }
        assertNull(e.almacenCopias.ultimaCopia)
    }

    @Test
    fun `cancelar la exportacion se propaga, borra el destino y cierra el temporal`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.falloAlEscribir = CancellationException("cancelada")
        e.comoEncargado { esperaError<CancellationException> { e.exportarCopia(destino, "p.ltcopia") } }
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
        assertEquals(listOf(destino), e.destinoCopia.borrados)
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `con la corrutina ya cancelada el borrado se hace igual y la cancelacion se propaga`() = runTest {
        e.almacenCopias.clave = contrasena
        e.destinoCopia.alEscribir = { currentCoroutineContext().cancel(); currentCoroutineContext().ensureActive() }
        e.destinoCopia.borrarCooperativo = true
        // Una corrutina aparte (con su Job) para que cancelarla no cancele la prueba.
        e.comoEncargado {
            esperaError<CancellationException> { withContext(Job()) { e.exportarCopia(destino, "p.ltcopia") } }
        }
        assertEquals(listOf(destino), e.destinoCopia.borrados)
        assertTrue(e.destinoCopia.escritos.isEmpty())
        assertNull(e.almacenCopias.ultimaCopia)
        assertTrue(e.fotoCifrada.ficheros.single().cerrado)
    }

    @Test
    fun `ni los eventos ni los errores llevan la contraseña`() = runTest {
        e.almacenCopias.clave = contrasena
        e.comoEncargado { e.exportarCopia(destino, "p.ltcopia") }
        e.destinoCopia.falloAlEscribir = IOException("fallo")
        val error = e.comoEncargado { esperaError<ErrorCopias.NoGuardada> { e.exportarCopia(destino, "p.ltcopia") } }
        val corta = e.comoEncargado { esperaError<ErrorCopias.Contrasena> { e.fijarContrasenaCopias("ñandú", "ñandú") } }
        val todo = e.auditoria.eventos.joinToString { "${it.datos} ${it.entidadId} ${it.motivo}" } + error.message + corta.message
        assertFalse(todo.contains(contrasena))
        assertFalse(todo.contains("ñandú"))
    }

    @Test
    fun `el aviso sin ninguna copia lo da, con dias null`() = runTest {
        assertEquals(AvisoCopia(null, true), e.avisoCopiaTrasCierre())
    }

    @Test
    fun `el aviso con una copia de hace 8 dias lo da`() = runTest {
        e.almacenCopias.ultimaCopia = UltimaCopia(e.reloj.ts - 8 * dia, "a.ltcopia")
        assertEquals(AvisoCopia(8, true), e.avisoCopiaTrasCierre())
    }

    @Test
    fun `el aviso con una copia de hace 7 dias no lo da`() = runTest {
        e.almacenCopias.ultimaCopia = UltimaCopia(e.reloj.ts - 7 * dia, "a.ltcopia")
        assertNull(e.avisoCopiaTrasCierre())
    }

    @Test
    fun `el aviso no exige encargado y un camarero no puede exportar`() = runTest {
        val camarero = QuienCambiable(Ejemplos.ACTOR.copy(empleadoId = SesionEncargado.CAMARERO_ID))
        val aviso = AvisoCopiaTrasCierre(e.almacenCopias, e.reloj, camarero, e.ajustes)
        assertEquals(AvisoCopia(null, false), aviso())
        camarero.actor = Ejemplos.ACTOR
        assertNotNull(aviso())
        assertEquals(AvisoCopia(null, true), aviso())
    }

    @Test
    fun `en la demostración no se hacen copias, ni se recuerda hacerlas`() = runTest {
        e.almacenCopias.guardarContrasena("una clave larga")
        e.ajustes.guardar(Ajuste.DEMO, "1")

        val error = e.comoEncargado { esperaError<ErrorCopias.EnDemo> { e.exportarCopia("content://x/copia", "copia.ltcopia") } }

        assertEquals("En la demostración no se hacen copias.", error.message)
        assertNull(e.almacenCopias.ultima())
        assertNull(e.avisoCopiaTrasCierre())
        assertTrue(e.comoEncargado { e.consultarCopias() }.demo)
    }
}
