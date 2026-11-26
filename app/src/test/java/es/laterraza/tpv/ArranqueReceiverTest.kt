package es.laterraza.tpv

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.sistema.AlmacenRol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ArranqueReceiverTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alEncender = Intent(Intent.ACTION_BOOT_COMPLETED)

    private fun guardarRol(r: Rol) = AlmacenRol(app.getSharedPreferences(AlmacenRol.PREFERENCIAS, Context.MODE_PRIVATE)).guardar(r)

    private fun crearBase() {
        val base = app.getDatabasePath(PosDatabase.NOMBRE_BASE)
        checkNotNull(base.parentFile).mkdirs()
        base.writeBytes(byteArrayOf(1))
    }

    private fun servicioArrancado(): Intent? = shadowOf(app).nextStartedService

    private fun comprobarArranqueAlEncender() {
        val servicio = servicioArrancado()
        assertNotNull(servicio)
        assertEquals(ServicioCore::class.java.name, servicio!!.component?.className)
        assertTrue(servicio.getBooleanExtra(ServicioCore.EXTRA_AL_ENCENDER, false))
        assertNull(servicioArrancado())
    }

    // --- Regla ---

    @Test
    fun `solo arranca con el aviso de encendido y rol de caja`() {
        assertTrue(arrancaAlEncender(Intent.ACTION_BOOT_COMPLETED, Rol.CORE))
    }

    @Test
    fun `una comandera no arranca al encender`() {
        assertFalse(arrancaAlEncender(Intent.ACTION_BOOT_COMPLETED, Rol.COMANDERA))
    }

    @Test
    fun `sin rol elegido no arranca al encender`() {
        assertFalse(arrancaAlEncender(Intent.ACTION_BOOT_COMPLETED, null))
    }

    @Test
    fun `otro aviso no arranca nada`() {
        assertFalse(arrancaAlEncender(Intent.ACTION_MY_PACKAGE_REPLACED, Rol.CORE))
        assertFalse(arrancaAlEncender(Intent.ACTION_LOCKED_BOOT_COMPLETED, Rol.CORE))
    }

    @Test
    fun `sin acción no arranca nada`() {
        assertFalse(arrancaAlEncender(null, Rol.CORE))
    }

    // --- Receptor ---

    @Test
    fun `al encender, la caja arranca el servicio avisando de que es el encendido`() {
        guardarRol(Rol.CORE)

        ArranqueReceiver().onReceive(app, alEncender)

        comprobarArranqueAlEncender()
    }

    @Test
    fun `sin rol guardado pero con base, es la caja y arranca`() {
        crearBase()

        ArranqueReceiver().onReceive(app, alEncender)

        comprobarArranqueAlEncender()
    }

    @Test
    fun `una comandera no arranca ningún servicio, aunque tenga una base`() {
        guardarRol(Rol.COMANDERA)
        crearBase()

        ArranqueReceiver().onReceive(app, alEncender)

        assertNull(servicioArrancado())
    }

    @Test
    fun `sin rol y sin base no arranca ningún servicio ni crea la base ni guarda el rol`() {
        ArranqueReceiver().onReceive(app, alEncender)

        assertNull(servicioArrancado())
        assertFalse(app.getDatabasePath(PosDatabase.NOMBRE_BASE).exists())
        assertNull(AlmacenRol(app.getSharedPreferences(AlmacenRol.PREFERENCIAS, Context.MODE_PRIVATE)).leer())
    }

    @Test
    fun `con otro aviso la caja no arranca nada`() {
        guardarRol(Rol.CORE)

        ArranqueReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        ArranqueReceiver().onReceive(app, Intent())

        assertNull(servicioArrancado())
    }

    // --- Fallos: al registro del sistema, nunca tiran la app ---

    @Test
    fun `si no se puede leer el rol, queda en el registro y no pasa nada más`() {
        val roto = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                throw IllegalStateException("sin preferencias")
        }

        ArranqueReceiver().onReceive(roto, alEncender)

        assertNull(servicioArrancado())
        assertTrue(ShadowLog.getLogsForTag("ArranqueReceiver").any { it.throwable?.message == "sin preferencias" })
    }

    @Test
    fun `si Android no deja arrancar el servicio, queda en el registro y no pasa nada más`() {
        guardarRol(Rol.CORE)
        val sinServicio = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent?): ComponentName? =
                throw IllegalStateException("desde el fondo no")
        }

        ArranqueReceiver().onReceive(sinServicio, alEncender)

        assertNull(servicioArrancado())
        assertTrue(ShadowLog.getLogsForTag("ServicioCore").any { it.throwable?.message == "desde el fondo no" })
    }
}
