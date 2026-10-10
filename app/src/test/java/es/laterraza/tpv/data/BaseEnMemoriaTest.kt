package es.laterraza.tpv.data

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `application = Application::class`: la app real lleva @HiltAndroidApp y aquí
// no hace falta Hilt, solo un Context.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BaseEnMemoriaTest {

    @Test
    fun `la base en memoria abre y está vacía`() = runBlocking<Unit> {
        val db = baseEnMemoria()
        assertEquals(0, db.outbox().count())
        db.close()
    }
}
