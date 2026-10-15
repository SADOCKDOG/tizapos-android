package es.laterraza.tpv.application.carta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DisponiblesTest {

    private val e = Escenario()

    @Test
    fun `un plato agotado no se añade y lo ya pedido no cambia`() = runTest {
        val cuenta = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val conLinea = e.anadir(cuenta.id, cuenta.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)

        val err = esperaError<ErrorCuenta.NoDisponible> {
            e.anadir(cuenta.id, conLinea.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        }
        assertEquals(MotivoNoDisponible.AGOTADO, err.motivo)
        assertEquals(1, e.cuenta(cuenta.id).lineas.size)
    }

    @Test
    fun `fuera de franja no se puede pedir un plato no disponible`() = runTest {
        val franja = Franja("f", "Comidas", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, noDisponibles = setOf(Ejemplos.SECRETO.id))
        e.calendario.flujo.value = Calendario(listOf(franja, Franja.FUERA_DE_SERVICIO))
        val cuenta = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val err = esperaError<ErrorCuenta.NoDisponible> {
            e.anadir(cuenta.id, cuenta.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos.first().id)
        }
        assertEquals(MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA, err.motivo)
    }
}
