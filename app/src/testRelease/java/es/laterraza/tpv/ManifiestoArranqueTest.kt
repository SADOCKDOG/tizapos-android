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

/** El manifiesto fusionado de la app real: es la única que arranca sola al encender la tablet (spec §5.3). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ManifiestoArranqueTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `la app real recibe el aviso de arranque`() {
        val receptores = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0)
            .map { it.activityInfo }
            .filter { it.packageName == app.packageName }

        assertEquals(listOf("es.laterraza.tpv.ArranqueReceiver"), receptores.map { it.name })
        // Lo envía el sistema: el receptor tiene que estar exportado.
        assertTrue(receptores.single().exported)
    }

    @Test
    fun `el manifiesto declara los permisos de arranque y de notificaciones`() {
        val permisos = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()

        assertTrue(permisos.toString(), Manifest.permission.RECEIVE_BOOT_COMPLETED in permisos)
        assertTrue(permisos.toString(), Manifest.permission.POST_NOTIFICATIONS in permisos)
    }
}
