package es.laterraza.tpv

import android.app.Application
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La app es TizaPOS: el bar es un cliente y su nombre solo sale de sus datos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MarcaTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `ningún texto del código lleva el nombre del primer cliente`() {
        val textos = Regex("\"[^\"\\n]*La Terraza[^\"\\n]*\"")
        val hallados = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> textos.findAll(f.readText()).map { "${f.name}: ${it.value}" } }.toList()
        // El CN del certificado no se ve, y cambiarlo no aporta nada.
        assertEquals(listOf("CertificadoLan.kt: \"CN=La Terraza Core\""), hallados)
    }

    @Test
    fun `el nombre visible es TizaPOS, y la app de pruebas lo dice`() {
        val esperado = if (BuildConfig.DEBUG) "TizaPOS pruebas" else "TizaPOS"
        assertEquals(esperado, app.packageManager.getApplicationLabel(app.applicationInfo).toString())
    }

    @Test
    fun `tiene icono propio, adaptativo`() {
        assertEquals("ic_launcher", app.resources.getResourceEntryName(app.applicationInfo.icon))
        assertTrue(app.getDrawable(app.applicationInfo.icon) is AdaptiveIconDrawable)
    }
}
