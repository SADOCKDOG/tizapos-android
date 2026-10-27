package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.data.sistema.AlmacenRol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenRolTest {

    @Test
    fun `guarda y lee el rol`() {
        val prefs = ApplicationProvider.getApplicationContext<Application>().getSharedPreferences(AlmacenRol.PREFERENCIAS, Context.MODE_PRIVATE)
        val almacen = AlmacenRol(prefs)
        assertNull(almacen.leer())
        almacen.guardar(Rol.COMANDERA)
        assertEquals(Rol.COMANDERA, AlmacenRol(prefs).leer())
    }
}
