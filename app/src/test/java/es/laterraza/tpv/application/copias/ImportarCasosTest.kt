package es.laterraza.tpv.application.copias

import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Importar una copia: solo el encargado, solo con la caja vacía, sin tocar nada si los números no valen. */
class ImportarCasosTest {

    private val e = Escenario()
    private val contrasena = "mi clave ñandú 123"
    private val origen = "content://carpeta/laterraza-copia.ltcopia"
    private val copia get() = e.restauracion.copiaLeida

    @Test
    fun `puede importar y leer sin encargado no se puede`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.puedeImportar() }
        esperaError<ErrorCuenta.SinPermiso> { e.leerCopia(origen, contrasena) }
        esperaError<ErrorCuenta.SinPermiso> { e.importarCopia(copia, copia.numeracion, contrasena) }
        assertTrue(e.restauracion.llamadas.isEmpty())
    }

    @Test
    fun `en una caja sin estrenar se importa sin PIN, y lo firma el encargado`() = runTest {
        e.sinDatos = true

        assertTrue(e.puedeImportar())
        assertNull(e.tomarResultadoImportar())
        assertEquals(copia, e.leerCopia(origen, contrasena))
        e.importarCopia(copia, copia.numeracion, contrasena)

        assertEquals(1, e.restauracion.reinicios)
        assertTrue(e.restauracion.preparadas.single().third.all { it.empleadoId == SesionEncargado.ENCARGADO_ID })
    }

    @Test
    fun `sin datos pero con PIN hace falta el encargado`() = runTest {
        e.sinDatos = true
        e.almacenPin.pin = "1234"
        esperaError<ErrorCuenta.SinPermiso> { e.leerCopia(origen, contrasena) }
        esperaError<ErrorCuenta.SinPermiso> { e.importarCopia(copia, copia.numeracion, contrasena) }
    }

    @Test
    fun `en la demostración no se importa, ni el encargado`() = runTest {
        e.ajustes.guardar(Ajuste.DEMO, "1")
        assertFalse(e.comoEncargado { e.puedeImportar() })
        e.comoEncargado { esperaError<ErrorImportar.EnDemo> { e.leerCopia(origen, contrasena) } }
        e.comoEncargado { esperaError<ErrorImportar.EnDemo> { e.importarCopia(copia, copia.numeracion, contrasena) } }
        assertTrue(e.restauracion.llamadas.isEmpty())
    }

    @Test
    fun `con la caja vacia se puede importar y se lee la copia`() = runTest {
        assertTrue(e.comoEncargado { e.puedeImportar() })
        assertEquals(copia, e.comoEncargado { e.leerCopia(origen, contrasena) })
        assertEquals(listOf(origen to contrasena), e.restauracion.leidas)
    }

    @Test
    fun `con ventas no se puede importar ni se lee la copia`() = runTest {
        e.restauracion.vacia = false
        assertFalse(e.comoEncargado { e.puedeImportar() })
        val error = e.comoEncargado { esperaError<ErrorImportar.CajaConVentas> { e.leerCopia(origen, contrasena) } }
        assertEquals("Solo se puede importar en una caja sin ventas.", error.message)
        assertTrue(e.restauracion.leidas.isEmpty())
    }

    @Test
    fun `los errores de leer salen con el texto de la pantalla`() = runTest {
        assertEquals("Este fichero no es una copia de TizaPOS.", ErrorImportar.NoEsCopia().message)
        assertEquals("La copia es de una versión más nueva de la app: actualiza la app primero.", ErrorImportar.MasNueva().message)
        assertEquals("La contraseña no abre la copia.", ErrorImportar.ContrasenaMala().message)
        val causa = IOException("x")
        val danada = ErrorImportar.Danada(causa)
        assertEquals("La copia está dañada.", danada.message)
        assertEquals(causa, danada.cause)
        e.restauracion.fallo = ErrorImportar.ContrasenaMala()
        e.comoEncargado { esperaError<ErrorImportar.ContrasenaMala> { e.leerCopia(origen, contrasena) } }
    }

    @Test
    fun `importar con numeros validos prepara, guarda la contraseña, vacia la ultima y reinicia`() = runTest {
        e.almacenCopias.ultimaCopia = es.laterraza.tpv.application.copias.UltimaCopia(5L, "vieja.ltcopia")
        val escrita = Numeracion(180, 14, 3)
        e.comoEncargado { e.importarCopia(copia, escrita, contrasena) }

        val (c, n, eventos) = e.restauracion.preparadas.single()
        assertEquals(copia, c)
        assertEquals(escrita, n)
        assertEquals(contrasena, e.almacenCopias.clave)
        assertNull(e.almacenCopias.ultimaCopia)
        assertEquals(1, e.restauracion.reinicios)
        assertEquals(listOf("preparar", "reiniciar"), e.restauracion.llamadas)

        val importada = eventos[0]
        assertEquals(TipoEvento.COPIA_IMPORTADA, importada.tipo)
        assertEquals(TipoEntidad.COPIA, importada.tipoEntidad)
        assertEquals("mi-copia.ltcopia", importada.entidadId)
        assertEquals(e.reloj.ts, importada.ts)
        assertEquals(mapOf("fichero" to "mi-copia.ltcopia", "datosHasta" to "1000"), importada.datos)
        val perdidos = eventos[1]
        assertEquals(TipoEvento.NUMEROS_PERDIDOS, perdidos.tipo)
        assertEquals(TipoEntidad.COPIA, perdidos.tipoEntidad)
        assertEquals(mapOf("rangos" to "T-000101 a T-000180 · Z-0011 a Z-0014"), perdidos.datos)
        assertEquals(2, eventos.size)
    }

    @Test
    fun `sin hueco el evento de perdidos lleva los rangos vacios`() = runTest {
        e.comoEncargado { e.importarCopia(copia, copia.numeracion, contrasena) }
        val perdidos = e.restauracion.preparadas.single().third[1]
        assertEquals(mapOf("rangos" to ""), perdidos.datos)
    }

    @Test
    fun `una copia sin nada acepta ceros y no deja hueco`() = runTest {
        e.restauracion.copiaLeida = copia.copy(fichero = null, datosHasta = null, numeracion = Numeracion(0, 0, 0))
        e.comoEncargado { e.importarCopia(copia, Numeracion(0, 0, 0), contrasena) }
        val eventos = e.restauracion.preparadas.single().third
        assertEquals("copia", eventos[0].entidadId)
        assertEquals("", eventos[1].datos.getValue("rangos"))
    }

    @Test
    fun `un numero menor no prepara, no reinicia ni cambia la contraseña ni descarta`() = runTest {
        e.almacenCopias.clave = "la de antes 123"
        val error = e.comoEncargado {
            esperaError<ErrorImportar.NumerosMenores> { e.importarCopia(copia, Numeracion(99, 10, 3), contrasena) }
        }
        assertEquals(setOf(CampoNumeracion.TICKET), error.campos)
        assertEquals("No puede ser menor que el de la copia.", error.message)
        assertTrue(e.restauracion.llamadas.isEmpty())
        assertEquals("la de antes 123", e.almacenCopias.clave)
    }

    @Test
    fun `con ventas importar no prepara`() = runTest {
        e.restauracion.vacia = false
        e.comoEncargado { esperaError<ErrorImportar.CajaConVentas> { e.importarCopia(copia, copia.numeracion, contrasena) } }
        assertTrue(e.restauracion.llamadas.isEmpty())
    }

    @Test
    fun `si preparar falla se descarta, no se reinicia, la contraseña no cambia y el error sale`() = runTest {
        e.almacenCopias.clave = "la de antes 123"
        val fallo = IOException("disco lleno")
        e.restauracion.falloAlPreparar = fallo
        val error = e.comoEncargado { esperaError<IOException> { e.importarCopia(copia, copia.numeracion, contrasena) } }
        assertEquals(fallo, error)
        assertEquals(listOf("preparar", "descartar"), e.restauracion.llamadas)
        assertEquals(listOf(copia), e.restauracion.descartadas)
        assertEquals(0, e.restauracion.reinicios)
        assertEquals("la de antes 123", e.almacenCopias.clave)
    }

    @Test
    fun `si guardar la contraseña falla se descarta, no se reinicia y el error sale`() = runTest {
        val fallo = IOException("prefs")
        val roto = object : AlmacenCopias by e.almacenCopias {
            override suspend fun guardarContrasena(contrasena: String) = throw fallo
        }
        val importar = ImportarCopia(e.restauracion, roto, e.permisoImportar, e.reloj, e.ids)
        val error = e.comoEncargado { esperaError<IOException> { importar(copia, copia.numeracion, contrasena) } }
        assertEquals(fallo, error)
        assertEquals(listOf("preparar", "descartar"), e.restauracion.llamadas)
        assertEquals(0, e.restauracion.reinicios)
    }

    @Test
    fun `si preparar se cancela se descarta y la cancelacion sale`() = runTest {
        val cancelacion = kotlinx.coroutines.CancellationException("cancelada")
        e.restauracion.falloAlPreparar = cancelacion
        val error = e.comoEncargado {
            esperaError<kotlinx.coroutines.CancellationException> { e.importarCopia(copia, copia.numeracion, contrasena) }
        }
        assertEquals(cancelacion, error)
        assertEquals(listOf("preparar", "descartar"), e.restauracion.llamadas)
        assertEquals(0, e.restauracion.reinicios)
    }

    @Test
    fun `ningun evento lleva la contraseña`() = runTest {
        e.comoEncargado { e.importarCopia(copia, Numeracion(180, 14, 9), contrasena) }
        e.restauracion.preparadas.single().third.forEach { ev ->
            assertFalse(ev.toString().contains(contrasena))
        }
    }

    @Test
    fun `descartar borra los temporales`() = runTest {
        e.descartarCopia(copia)
        assertEquals(listOf(copia), e.restauracion.descartadas)
    }
}
