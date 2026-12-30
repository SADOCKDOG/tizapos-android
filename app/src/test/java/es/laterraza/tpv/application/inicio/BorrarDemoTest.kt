package es.laterraza.tpv.application.inicio

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BorrarDemoTest {

    private val e = Escenario().also { it.almacenPin.pin = PIN_DEMO }
    private val pasos = mutableListOf<String>()
    private val base = object : BaseDemo {
        override suspend fun borrarYReiniciar() { pasos += "base con PIN ${e.almacenPin.pin}" }
    }

    private fun borrar(empleado: String = ENCARGADO_ID) =
        BorrarDemo(e.ajustes, QuienOpera { Ejemplos.ACTOR.copy(empleadoId = empleado) }, e.almacenPin, base)

    @Test
    fun `el encargado borra el ejemplo, y el PIN se olvida antes que la base`() = runTest {
        e.ajustes.guardar(Ajuste.DEMO, "1")

        borrar()()

        assertEquals(listOf("base con PIN null"), pasos)
        assertNull(e.almacenPin.pin)
    }

    @Test
    fun `sin la marca exacta no se toca nada`() = runTest {
        for (valor in listOf(null, "", "0", "true", "11", " 1")) {
            valor?.let { e.ajustes.guardar(Ajuste.DEMO, it) }
            assertThrows("«$valor»", ErrorCuenta.TransicionInvalida::class.java) { runBlocking { borrar()() } }
        }
        assertEquals(emptyList<String>(), pasos)
        assertEquals(PIN_DEMO, e.almacenPin.pin)
    }

    @Test
    fun `un camarero no puede`() = runTest {
        e.ajustes.guardar(Ajuste.DEMO, "1")
        assertThrows(ErrorCuenta.SinPermiso::class.java) { runBlocking { borrar(Ejemplos.CAMARERO_TABLET.empleadoId)() } }
        assertEquals(emptyList<String>(), pasos)
        assertEquals(PIN_DEMO, e.almacenPin.pin)
    }
}
