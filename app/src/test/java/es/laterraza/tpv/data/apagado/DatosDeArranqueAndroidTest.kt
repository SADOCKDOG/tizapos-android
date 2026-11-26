package es.laterraza.tpv.data.apagado

import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DatosDeArranqueAndroidTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val datos = DatosDeArranqueAndroid(app)

    @Test
    fun `da el número de arranque que lleva Android`() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        assertEquals(7, datos.numero())
    }

    @Test
    fun `sin número de arranque da null`() {
        Settings.Global.putString(app.contentResolver, Settings.Global.BOOT_COUNT, null)
        assertNull(datos.numero())
    }

    @Test
    fun `la hora de encendido es la de ahora menos el tiempo encendida`() {
        ShadowSystemClock.advanceBy(Duration.ofHours(3))
        val encendidaDesde = SystemClock.elapsedRealtime()
        assertTrue(encendidaDesde >= Duration.ofHours(3).toMillis())

        val antes = System.currentTimeMillis() - encendidaDesde
        val encendida = datos.encendida()
        val despues = System.currentTimeMillis() - SystemClock.elapsedRealtime()

        assertTrue("$encendida no está entre $antes y $despues", encendida in antes..despues)
    }
}
