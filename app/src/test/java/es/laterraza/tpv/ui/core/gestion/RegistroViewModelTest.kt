package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.CambiarPermisoAgotado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RegistroViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()

    @Test
    fun `del más reciente al más antiguo, con quién, qué, antes y después`() = runTest {
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.reloj.ts += 60_000
        e.sesion.abrir()
        CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(false)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Permiso cambiado", "Agotado"), l.map { it.que })
        assertEquals("Encargado", l[0].quien)
        assertEquals("1", l[0].antes)
        assertEquals("0", l[0].despues)
        assertEquals("Camarero", l[1].quien)
    }
}
