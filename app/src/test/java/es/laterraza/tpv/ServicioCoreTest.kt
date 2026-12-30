package es.laterraza.tpv

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.ui.core.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ServicioCoreTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun servicio(): ServicioCore = Robolectric.buildService(ServicioCore::class.java).create().get()

    private fun intent() = Intent(app, ServicioCore::class.java)

    private fun intentAlEncender() = intent().putExtra(ServicioCore.EXTRA_AL_ENCENDER, true)

    private fun aviso(s: ServicioCore): Notification = shadowOf(s).lastForegroundNotification

    private fun texto(s: ServicioCore): String = aviso(s).extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun comprobarQueAbreLaCaja(aviso: Notification) {
        val pendiente = checkNotNull(aviso.contentIntent) { "La notificación no abre nada" }
        assertTrue(pendiente.isActivity)
        assertTrue(pendiente.isImmutable)
        val destino = shadowOf(pendiente).savedIntent
        assertEquals(MainActivity::class.java.name, destino.component?.className)
        // Como el icono de la app: trae la tarea que ya haya, sin abrir otra pantalla encima.
        assertEquals(Intent.ACTION_MAIN, destino.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), destino.categories)
        assertTrue(destino.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `al encender, la notificación invita a abrir la caja y tocarla la abre`() {
        val s = servicio()

        val resultado = s.onStartCommand(intentAlEncender(), 0, 1)

        assertEquals(Service.START_STICKY, resultado)
        assertEquals("ic_notificacion", app.resources.getResourceEntryName(aviso(s).smallIcon.resId))
        assertEquals("TizaPOS", aviso(s).extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Toca para abrir la caja", texto(s))
        comprobarQueAbreLaCaja(aviso(s))
    }

    @Test
    fun `al abrirse la pantalla, un segundo arranque sin el extra la deja atendiendo comanderas`() {
        val s = servicio()
        s.onStartCommand(intentAlEncender(), 0, 1)

        s.onStartCommand(intent(), 0, 2)

        assertEquals("Atendiendo comanderas", texto(s))
        comprobarQueAbreLaCaja(aviso(s))
        // Es la misma notificación, actualizada.
        assertEquals(1, shadowOf(s).lastForegroundNotificationId)
    }

    @Test
    fun `si Android lo reinicia sin intent, dice atendiendo comanderas`() {
        val s = servicio()

        val resultado = s.onStartCommand(null, Service.START_FLAG_REDELIVERY, 1)

        assertEquals(Service.START_STICKY, resultado)
        assertEquals("Atendiendo comanderas", texto(s))
        comprobarQueAbreLaCaja(aviso(s))
    }

    @Test
    fun `el canal es silencioso`() {
        servicio().onStartCommand(intentAlEncender(), 0, 1)

        val canal = app.getSystemService(NotificationManager::class.java).getNotificationChannel("servidor")

        assertEquals(NotificationManager.IMPORTANCE_LOW, canal.importance)
    }

    @Test
    @Config(shadows = [ServicioSinPrimerPlano::class])
    fun `si no se puede pasar a primer plano, se para sin pedir que Android lo reinicie y queda en el registro`() {
        val s = servicio()

        val resultado = s.onStartCommand(intentAlEncender(), 0, 1)

        assertEquals(Service.START_NOT_STICKY, resultado)
        assertTrue(shadowOf(s).isStoppedBySelf)
        assertNull(shadowOf(s).lastForegroundNotification)
        assertTrue(ShadowLog.getLogsForTag("ServicioCore").any { it.throwable?.message == "no en segundo plano" })
    }

    @Test
    fun `desde la pantalla se arranca sin el extra`() {
        ServicioCore.arrancar(app)

        val lanzado = shadowOf(app).nextStartedService

        assertEquals(ServicioCore::class.java.name, lanzado.component?.className)
        assertFalse(lanzado.hasExtra(ServicioCore.EXTRA_AL_ENCENDER))
    }

    @Test
    fun `al encender se arranca con el extra`() {
        ServicioCore.arrancarAlEncender(app)

        val lanzado = shadowOf(app).nextStartedService

        assertEquals(ServicioCore::class.java.name, lanzado.component?.className)
        assertTrue(lanzado.getBooleanExtra(ServicioCore.EXTRA_AL_ENCENDER, false))
    }

    /** Android no deja pasar a primer plano (`ForegroundServiceStartNotAllowedException` es un `IllegalStateException`). */
    @Implements(Service::class)
    class ServicioSinPrimerPlano : ShadowService() {
        @Implementation
        override fun startForeground(id: Int, notification: Notification?, foregroundServiceType: Int) {
            throw IllegalStateException("no en segundo plano")
        }
    }
}
