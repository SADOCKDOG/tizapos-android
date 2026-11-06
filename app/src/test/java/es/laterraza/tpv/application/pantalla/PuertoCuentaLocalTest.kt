package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuertoCuentaLocalTest {

    private val e = Escenario()
    private val puerto = PuertoCuentaLocal(
        e.catalogo, e.cuentas,
        CasosCuenta(e.anadir, e.anotar, e.enviar, e.marchar, e.servir, e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad),
        GestionCuenta(e.calendario, e.agotados, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
        MutableStateFlow(e.reloj.ts),
        quien = e.quien,
        operador = MutableStateFlow(Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)),
    )

    @Test
    fun `añadir y enviar pasan por los casos de uso de siempre`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val con = puerto.anadir(c, Ejemplos.CANA.id, "fmt-cana", 2)
        assertEquals(1, con.lineas.size)
        val enviada = puerto.enviar(con)
        assertTrue(enviada.lineas.none { it.estado.name == "PENDIENTE" })
    }

    @Test
    fun `la carta vigente trae la cabecera de la franja y los platos visibles`() = runTest {
        val v = puerto.observarCarta().first()
        assertTrue(v.cabecera.isNotEmpty())
        assertEquals(v.completa.productos.size, e.catalogo.observarCarta().first().productos.size)
    }

    @Test(expected = ErrorCuenta.TransicionInvalida::class)
    fun `en la tablet quitar una línea sin enviar se hace anulándola`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val con = puerto.anadir(c, Ejemplos.CANA.id, "fmt-cana", 1)
        puerto.quitar(con, con.lineas.single().id)
    }

    @Test
    fun `sin rechazos en la tablet`() = runTest {
        assertEquals(emptyMap<String, String>(), puerto.observarRechazos().first())
    }
}
