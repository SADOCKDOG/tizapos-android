package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Lo que no necesita pantalla de Gestión › Copias: los números escritos y las carreras de la importación. */
class CopiasViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario().also { it.sesion.abrir() }
    private val copia = Numeracion(100, 10, 3)

    @Test
    fun `ticket y justificante valen hasta 999999 y Z hasta 9999`() {
        val tope = numerosEscritos(copia, "999999", "9999", "999999", "0")
        assertEquals(Numeracion(999_999, 9_999, 999_999), tope.escrita)
        assertTrue(tope.malos.isEmpty())
    }

    @Test
    fun `por encima del tope el campo es malo y no hay números`() {
        val t = numerosEscritos(copia, "1000000", "10", "3", "0")
        assertNull(t.escrita)
        assertEquals(setOf(CampoNumeracion.TICKET), t.malos)
        val j = numerosEscritos(copia, "100", "10", "1000000", "0")
        assertEquals(setOf(CampoNumeracion.JUSTIFICANTE), j.malos)
        val z = numerosEscritos(copia, "100", "10000", "3", "0")
        assertNull(z.escrita)
        assertEquals(setOf(CampoNumeracion.Z), z.malos)
    }

    @Test
    fun `cancelar mientras se lee descarta la copia al acabar y no enseña nada`() {
        val puerta = CompletableDeferred<Unit>()
        e.restauracion.puertaLeer = puerta
        val vm = CopiasViewModel(casosGestion(e))
        vm.abrir()
        vm.elegirCopia("content://carpeta/mi-copia.ltcopia")
        vm.leerCopia("claveDeLaCopia1")
        assertEquals(PasoImportar.LEYENDO, vm.estado.value.importacion?.paso)
        vm.cancelarImportacion()
        assertNull(vm.estado.value.importacion)
        // La lectura acaba tarde: la copia ya no es de nadie.
        puerta.complete(Unit)
        assertEquals(listOf(e.restauracion.copiaLeida), e.restauracion.descartadas)
        assertNull(vm.estado.value.importacion)
        // Y no queda nada que importar.
        vm.importar("100", "10", "3", "0")
        assertTrue(e.restauracion.preparadas.isEmpty())
    }
}
