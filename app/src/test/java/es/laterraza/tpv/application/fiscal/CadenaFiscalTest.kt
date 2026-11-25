package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.fiscal.MotivoRotura
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gestión › Fiscal (spec §5.3): consultar el resumen de la cadena de ensayo y comprobarla, solo el encargado. */
class CadenaFiscalTest {

    private val e = Escenario()
    private val consultar = ConsultarCadenaFiscal(e.cadenaFiscal, e.sesion)
    private val comprobar = ComprobarCadenaFiscal(e.tx, e.cadenaFiscal, e.sesion, e.auditoria, e.reloj, e.ids)

    private fun eventos() = e.auditoria.eventos.filter { it.tipo == TipoEvento.CADENA_FISCAL_COMPROBADA }

    @Test
    fun `consultar devuelve el resumen de la cadena`() = runTest {
        e.cadenaFiscal.encadenar(3, ts = Ejemplos.T0)
        assertEquals(ResumenCadena(3, "T-000001", "T-000003", Ejemplos.T0), e.comoEncargado { consultar() })
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `consultar sin encargado no se puede`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { consultar() }
    }

    @Test
    fun `comprobar una cadena bien deja un evento con el resultado`() = runTest {
        e.cadenaFiscal.encadenar(3)
        e.cadenaFiscal.sinRegistro = 1
        assertEquals(ResultadoCadena.Bien(3, 1), e.comoEncargado { comprobar() })
        val ev = eventos().single()
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals(e.reloj.ts, ev.ts)
        assertEquals(TipoEntidad.CADENA_FISCAL, ev.tipoEntidad)
        assertEquals(mapOf("resultado" to "bien", "registros" to "3", "ventasSinRegistro" to "1"), ev.datos)
        assertEquals(ResultadoCadena.Bien(3, 1), resultadoDeDatos(ev.datos))
    }

    @Test
    fun `comprobar una cadena rota dice el ticket y el motivo`() = runTest {
        e.cadenaFiscal.encadenar(3)
        e.cadenaFiscal.lista = e.cadenaFiscal.lista.toMutableList().also { it[1] = it[1].copy(huellaGuardada = "0".repeat(64)) }
        val r = e.comoEncargado { comprobar() }
        assertEquals(ResultadoCadena.Rota("T-000002", MotivoRotura.HUELLA_NO_CUADRA, 0), r)
        val ev = eventos().single()
        assertEquals(
            mapOf("resultado" to "rota", "ticket" to "T-000002", "motivo" to "HUELLA_NO_CUADRA", "ventasSinRegistro" to "0"),
            ev.datos,
        )
        assertEquals(r, resultadoDeDatos(ev.datos))
    }

    @Test
    fun `comprobar una cadena vacía también se apunta`() = runTest {
        assertEquals(ResultadoCadena.Vacia, e.comoEncargado { comprobar() })
        assertEquals(mapOf("resultado" to "vacia"), eventos().single().datos)
        assertEquals(ResultadoCadena.Vacia, resultadoDeDatos(eventos().single().datos))
    }

    @Test
    fun `comprobar sin encargado no se puede y no deja evento`() = runTest {
        e.cadenaFiscal.encadenar(2)
        esperaError<ErrorCuenta.SinPermiso> { comprobar() }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `unos datos que no se entienden no dan resultado`() {
        assertEquals(null, resultadoDeDatos(emptyMap()))
        assertEquals(null, resultadoDeDatos(mapOf("resultado" to "rota", "ticket" to "T-000001", "motivo" to "OTRO")))
    }
}
