package es.laterraza.tpv.data.apagado

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.domain.apagado.EstadoBateria
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BateriaAndroidTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val vistos = mutableListOf<EstadoBateria?>()

    /** Sin cambiar de hilo: lo que entrega el receptor llega a [vistos] en cuanto se vacía el hilo principal. */
    private val alcance = CoroutineScope(Dispatchers.Unconfined)

    @After
    fun parar() {
        alcance.coroutineContext[Job]?.cancel()
    }

    private fun observar(): Job {
        val trabajo = alcance.launch { BateriaAndroid(app).observar().collect { vistos += it } }
        shadowOf(Looper.getMainLooper()).idle()
        return trabajo
    }

    private fun aviso(nivel: Int? = null, escala: Int? = null, enchufada: Int? = null) =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            nivel?.let { putExtra(BatteryManager.EXTRA_LEVEL, it) }
            escala?.let { putExtra(BatteryManager.EXTRA_SCALE, it) }
            enchufada?.let { putExtra(BatteryManager.EXTRA_PLUGGED, it) }
        }

    private fun llega(aviso: Intent) {
        app.sendBroadcast(aviso)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun receptores() = shadowOf(app).registeredReceivers
        .filter { it.intentFilter.hasAction(Intent.ACTION_BATTERY_CHANGED) }

    @Test
    fun `da el porcentaje y que no está enchufada`() {
        observar()
        llega(aviso(nivel = 41, escala = 100, enchufada = 0))
        assertEquals(listOf<EstadoBateria?>(EstadoBateria(41, false)), vistos)
    }

    @Test
    fun `el porcentaje se calcula sobre la escala y cualquier fuente cuenta como enchufada`() {
        observar()
        llega(aviso(nivel = 50, escala = 200, enchufada = BatteryManager.BATTERY_PLUGGED_AC))
        llega(aviso(nivel = 50, escala = 200, enchufada = 0))
        llega(aviso(nivel = 50, escala = 200, enchufada = BatteryManager.BATTERY_PLUGGED_USB))
        llega(aviso(nivel = 60, escala = 200, enchufada = BatteryManager.BATTERY_PLUGGED_WIRELESS))
        assertEquals(
            listOf<EstadoBateria?>(
                EstadoBateria(25, true), EstadoBateria(25, false), EstadoBateria(25, true), EstadoBateria(30, true),
            ),
            vistos,
        )
    }

    @Test
    fun `con la batería a cero da el cero`() {
        observar()
        llega(aviso(nivel = 0, escala = 100, enchufada = 0))
        assertEquals(listOf<EstadoBateria?>(EstadoBateria(0, false)), vistos)
    }

    @Test
    fun `sin nivel, sin escala, con escala 0 o sin saber si está enchufada no hay dato`() {
        val incompletos = listOf(
            aviso(escala = 100, enchufada = 0),
            aviso(nivel = 41, enchufada = 0),
            aviso(nivel = 41, escala = 0, enchufada = 0),
            aviso(nivel = 41, escala = -1, enchufada = 0),
            aviso(nivel = 41, escala = 100),
        )
        observar()
        for (incompleto in incompletos) {
            // Un aviso bueno antes: así se ve que el incompleto borra el dato.
            llega(aviso(nivel = 80, escala = 100, enchufada = 0))
            vistos.clear()
            llega(incompleto)
            assertEquals(incompleto.extras.toString(), listOf<EstadoBateria?>(null), vistos)
        }
    }

    @Test
    fun `dos avisos iguales se emiten una vez`() {
        observar()
        llega(aviso(nivel = 41, escala = 100, enchufada = 0))
        llega(aviso(nivel = 41, escala = 100, enchufada = 0))
        // Otro aviso con el mismo porcentaje: cambian cosas que no se miran.
        llega(aviso(nivel = 82, escala = 200, enchufada = 0))
        assertEquals(listOf<EstadoBateria?>(EstadoBateria(41, false)), vistos)
    }

    @Test
    @Suppress("DEPRECATION") // Android deja el último aviso de batería pegado, y así se imita.
    fun `quien empieza a mirar recibe el último aviso que dejó Android`() {
        app.sendStickyBroadcast(aviso(nivel = 63, escala = 100, enchufada = 0))
        shadowOf(Looper.getMainLooper()).idle()
        observar()
        assertEquals(listOf<EstadoBateria?>(EstadoBateria(63, false)), vistos)
    }

    @Test
    fun `al cancelar no queda ningún receptor registrado`() {
        assertEquals(0, receptores().size)
        val trabajo = observar()
        assertEquals(1, receptores().size)
        trabajo.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, receptores().size)
        llega(aviso(nivel = 41, escala = 100, enchufada = 0))
        assertEquals(emptyList<EstadoBateria?>(), vistos)
    }
}
