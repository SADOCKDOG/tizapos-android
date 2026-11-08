package es.laterraza.tpv.data.descargas

import es.laterraza.tpv.application.personal.NECESITA_ANDROID_10
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * El camino feliz (guardar en MediaStore) solo se puede comprobar en la tablet, con la prueba 5 del bar; aquí solo
 * el error anterior a Android 10, que sale antes de tocar MediaStore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GuardarDescargaMediaStoreTest {

    @Test
    fun `antes de Android 10 dice que el CSV necesita Android 10`() = runTest {
        val descargas = GuardarDescargaMediaStore(RuntimeEnvironment.getApplication())
        val error = runCatching { descargas.guardar("fichajes_2026-11.csv", "text/csv", "a".toByteArray()) }.exceptionOrNull()
        assertTrue(error is ErrorCuenta.TransicionInvalida)
        assertEquals(NECESITA_ANDROID_10, error?.message)
    }
}
