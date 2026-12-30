package es.laterraza.tpv.application.inicio

import es.laterraza.tpv.application.FakeAlmacenPin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EstrenoTest {

    private fun con(pin: String?, sinDatos: Boolean) = SinEstrenar(FakeAlmacenPin().also { it.pin = pin }, CajaSinDatos { sinDatos })

    @Test
    fun `sin PIN y sin datos está sin estrenar`() = runTest { assertTrue(con(null, true)()) }

    @Test
    fun `con PIN ya no`() = runTest { assertFalse(con("1234", true)()) }

    @Test
    fun `con datos y el PIN borrado, tampoco`() = runTest { assertFalse(con(null, false)()) }
}
