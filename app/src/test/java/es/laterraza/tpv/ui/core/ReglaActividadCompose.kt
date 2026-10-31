package es.laterraza.tpv.ui.core

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.Shadows.shadowOf

/**
 * `createComposeRule()` lanza `ComponentActivity`, que solo está en el manifiesto de `ui-test-manifest`
 * (una dependencia de debug). Como estas pruebas corren también en release, se registra aquí.
 * Debe ir con `order` menor que la regla de Compose.
 */
class ReglaActividadCompose : TestWatcher() {
    override fun starting(description: Description) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }
}
