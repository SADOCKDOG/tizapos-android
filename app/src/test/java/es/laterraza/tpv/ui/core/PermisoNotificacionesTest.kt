package es.laterraza.tpv.ui.core

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.ServicioCore
import es.laterraza.tpv.data.apagado.AlmacenSenalAndroid
import es.laterraza.tpv.domain.apagado.Senal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PermisoNotificacionesTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences(AlmacenSenalAndroid.PREFERENCIAS, Context.MODE_PRIVATE)

    /** Cada petición: el permiso pedido y si en ese momento ya estaba apuntado. */
    private val peticiones = mutableListOf<Pair<Any?, Boolean>>()

    /** El código de cada petición, para contestar a su diálogo. */
    private val codigos = mutableListOf<Int>()

    private val registro = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                peticiones += input to prefs.getBoolean("notificaciones_pedidas", false)
                codigos += requestCode
            }
        }
    }

    private var vez by mutableIntStateOf(0)

    private fun componer() {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registro) {
                // Cambiar `vez` desecha la pantalla y la compone de nuevo, como al volver a abrir la caja.
                key(vez) { PedirPermisoNotificaciones() }
            }
        }
        compose.waitForIdle()
    }

    private fun contestar(concedido: Boolean) {
        compose.runOnUiThread {
            assertTrue(registro.activityResultRegistry.dispatchResult(codigos.single(), concedido))
        }
        compose.waitForIdle()
    }

    // --- Regla ---

    @Test
    fun `antes de Android 13 no se pide`() {
        assertFalse(hayQuePedirNotificaciones(sdk = 32, concedido = false, yaPedido = false))
    }

    @Test
    fun `si ya está concedido no se pide`() {
        assertFalse(hayQuePedirNotificaciones(sdk = 33, concedido = true, yaPedido = false))
    }

    @Test
    fun `si ya se pidió no se vuelve a pedir`() {
        assertFalse(hayQuePedirNotificaciones(sdk = 33, concedido = false, yaPedido = true))
    }

    @Test
    fun `desde Android 13, sin conceder y sin haberlo pedido, se pide`() {
        assertTrue(hayQuePedirNotificaciones(sdk = 33, concedido = false, yaPedido = false))
        assertTrue(hayQuePedirNotificaciones(sdk = 36, concedido = false, yaPedido = false))
    }

    // --- Pantalla ---

    @Test
    fun `pide el permiso una sola vez y lo apunta antes de abrir el diálogo`() {
        componer()
        vez++
        compose.waitForIdle()

        assertEquals(listOf<Pair<Any?, Boolean>>(Manifest.permission.POST_NOTIFICATIONS to true), peticiones)
        assertTrue(prefs.getBoolean("notificaciones_pedidas", false))
    }

    @Test
    fun `apuntarlo no toca la señal de la caja`() {
        AlmacenSenalAndroid(prefs).guardar(Senal(123_456L, 3))

        componer()

        assertEquals(1, peticiones.size)
        assertEquals(Senal(123_456L, 3), AlmacenSenalAndroid(prefs).leer())
    }

    @Test
    fun `con el permiso concedido no se pide ni se apunta`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        componer()

        assertTrue(peticiones.isEmpty())
        assertFalse(prefs.contains("notificaciones_pedidas"))
    }

    /** Android no enseña después la notificación que se puso estando bloqueada: hay que ponerla otra vez. */
    @Test
    fun `al conceder el permiso se arranca el servicio sin el extra de encendido`() {
        componer()
        assertNull(shadowOf(app).nextStartedService)

        contestar(concedido = true)

        val lanzado = checkNotNull(shadowOf(app).nextStartedService) { "No se ha arrancado el servicio" }
        assertEquals(ServicioCore::class.java.name, lanzado.component?.className)
        assertFalse(lanzado.hasExtra(ServicioCore.EXTRA_AL_ENCENDER))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `al negar el permiso no se arranca nada`() {
        componer()

        contestar(concedido = false)

        assertNull(shadowOf(app).nextStartedService)
    }

    /** 28: una versión anterior a la 13 que Robolectric ya tiene descargada. */
    @Test
    @Config(sdk = [28])
    fun `antes de Android 13 la pantalla no pide ni apunta nada`() {
        componer()

        assertTrue(peticiones.isEmpty())
        assertFalse(prefs.contains("notificaciones_pedidas"))
    }
}
