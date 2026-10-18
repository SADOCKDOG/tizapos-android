package es.laterraza.tpv.application

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrabajosDeComandaTest {

    private val e = Escenario().apply { almacenPin.pin = "1234" }

    @Test
    fun `enviar deja un trabajo por puesto`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        e.enviar(c.id, c.version)

        val trabajos = e.trabajos.flujo.value
        assertEquals(2, trabajos.size)
        assertTrue(trabajos.all { it.tipo == TipoTrabajo.COMANDA && it.estado == EstadoTrabajo.PENDIENTE })
        assertEquals(e.cuentas.comandas.map { it.id }.toSet(), trabajos.map { it.origenId }.toSet())
        assertEquals(setOf(Ejemplos.COCINA.id, Ejemplos.PUESTO_BARRA.id), trabajos.map { it.puestoId }.toSet())
        assertTrue(trabajos.all { it.id.startsWith("pj-") })
    }

    @Test
    fun `marchar un pase deja un trabajo de comanda`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)
        val antes = e.trabajos.flujo.value.size
        e.marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)

        val nuevo = e.trabajos.flujo.value.drop(antes).single()
        assertEquals(TipoTrabajo.COMANDA, nuevo.tipo)
        assertEquals(e.cuentas.comandas.last().id, nuevo.origenId)
    }

    @Test
    fun `anular una línea enviada deja un trabajo de anulación`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        c = e.enviar(c.id, c.version)
        val ensalada = c.lineas.single()
        e.anularLinea(c.id, c.version, ensalada.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = "1234")

        val ultimo = e.trabajos.flujo.value.last()
        assertEquals(TipoTrabajo.ANULACION, ultimo.tipo)
        assertEquals(Ejemplos.COCINA.id, ultimo.puestoId)
    }
}
