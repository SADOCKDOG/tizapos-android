package es.laterraza.tpv

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El manifiesto fusionado de la app de pruebas: no recibe el aviso de arranque. Si Android creara su proceso, levantaría
 * el servidor y le quitaría el puerto a la app real de la misma tablet (spec §5.3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ManifiestoArranqueTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun receptoresDe(accion: String): List<String> =
        app.packageManager.queryBroadcastReceivers(Intent(accion), 0)
            .map { it.activityInfo }
            .filter { it.packageName == app.packageName }
            .map { it.name }

    @Test
    fun `la app de pruebas no recibe el aviso de arranque`() {
        // Control: la consulta sí encuentra los receptores del manifiesto.
        assertEquals(listOf("es.laterraza.tpv.data.gestion.BorrarPinReceiver"), receptoresDe("es.laterraza.tpv.BORRAR_PIN"))

        assertEquals(emptyList<String>(), receptoresDe(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(emptyList<String>(), receptoresDe(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        val declarados = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_RECEIVERS)
            .receivers.orEmpty().map { it.name }
        assertTrue(declarados.toString(), "es.laterraza.tpv.ArranqueReceiver" !in declarados)
    }

    @Test
    fun `el manifiesto declara los permisos de arranque y de notificaciones`() {
        val permisos = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()

        assertTrue(permisos.toString(), Manifest.permission.RECEIVE_BOOT_COMPLETED in permisos)
        assertTrue(permisos.toString(), Manifest.permission.POST_NOTIFICATIONS in permisos)
    }
}
