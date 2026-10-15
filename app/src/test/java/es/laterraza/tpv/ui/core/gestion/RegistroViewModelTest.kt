package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.CambiarCierreGestion
import es.laterraza.tpv.application.gestion.CambiarNoDisponibles
import es.laterraza.tpv.application.TODO_EL_DIA
import org.junit.Assert.assertNotEquals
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
        assertEquals(listOf("Ajuste cambiado", "Agotado"), l.map { it.que })
        assertEquals("Encargado", l[0].quien)
        assertEquals("Camareros marcan agotados", l[0].sobre)
        assertEquals("Sí", l[0].antes)
        assertEquals("No", l[0].despues)
        assertEquals("Camarero", l[1].quien)
    }

    @Test
    fun `el cierre de Gestión sale con su nombre y en minutos`() = runTest {
        e.sesion.abrir()
        CambiarCierreGestion(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(15)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("Ajuste cambiado", l.que)
        assertEquals("Cierre de Gestión sin uso", l.sobre)
        assertEquals("5 min", l.antes)
        assertEquals("15 min", l.despues)
    }

    @Test
    fun `los no disponibles salen con el nombre de la franja y de los platos`() = runTest {
        e.sesion.abrir()
        CambiarNoDisponibles(e.tx, e.calendario, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)(
            TODO_EL_DIA.id, setOf(Ejemplos.SECRETO.id), emptySet(),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("No disponibles cambiados", l.que)
        assertEquals("Todo el día", l.sobre)
        assertEquals("", l.antes.orEmpty())
        assertEquals(Ejemplos.SECRETO.nombre, l.despues)
    }

    @Test
    fun `el agotado enseña hasta cuándo y el técnico de adb sale como tal`() = runTest {
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.auditoria.registrar(
            EventoAuditoria("x", e.reloj.ts + 1, "adb", "d", TipoEvento.PIN_BORRADO, TipoEntidad.PIN, "encargado", "adb", emptyMap()),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals("Técnico (adb)", l[0].quien)
        assertEquals(true, l[1].despues!!.startsWith("Hasta ") && l[1].despues!!.contains("/"))
    }

    @Test
    fun `todos los tipos de evento tienen texto legible`() {
        val tipos = TipoEvento::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.get(null) as String }
        assertEquals(true, tipos.size >= 33)
        tipos.forEach { assertNotEquals(it, queEs(it)) }
    }

    @Test
    fun `los eventos de formatos se leen en español`() {
        assertEquals("Formato nuevo", queEs(TipoEvento.NOMBRE_FORMATO_CREADO))
        assertEquals("Formato cambiado", queEs(TipoEvento.NOMBRE_FORMATO_CAMBIADO))
        assertEquals("Formato dado de baja", queEs(TipoEvento.NOMBRE_FORMATO_BAJA))
        assertEquals("Formato recuperado", queEs(TipoEvento.NOMBRE_FORMATO_RECUPERADO))
    }

    @Test
    fun `los eventos de la sala se leen en español`() {
        assertEquals("Zona nueva", queEs(TipoEvento.ZONA_CREADA))
        assertEquals("Zona cambiada", queEs(TipoEvento.ZONA_CAMBIADA))
        assertEquals("Zona movida", queEs(TipoEvento.ZONA_MOVIDA))
        assertEquals("Zona dada de baja", queEs(TipoEvento.ZONA_BAJA))
        assertEquals("Zona recuperada", queEs(TipoEvento.ZONA_RECUPERADA))
        assertEquals("Mesa nueva", queEs(TipoEvento.MESA_CREADA))
        assertEquals("Mesa cambiada", queEs(TipoEvento.MESA_CAMBIADA))
        assertEquals("Mesa movida", queEs(TipoEvento.MESA_MOVIDA))
        assertEquals("Mesa dada de baja", queEs(TipoEvento.MESA_BAJA))
        assertEquals("Mesa recuperada", queEs(TipoEvento.MESA_RECUPERADA))
    }
}
