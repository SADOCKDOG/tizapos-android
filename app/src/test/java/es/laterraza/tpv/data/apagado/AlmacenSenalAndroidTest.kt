package es.laterraza.tpv.data.apagado

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.domain.apagado.Senal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenSenalAndroidTest {

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenSenalAndroid.PREFERENCIAS, Context.MODE_PRIVATE)

    @Test
    fun `las preferencias se llaman apagado`() {
        assertEquals("apagado", AlmacenSenalAndroid.PREFERENCIAS)
    }

    @Test
    fun `sin nada guardado no hay señal`() {
        assertNull(AlmacenSenalAndroid(prefs).leer())
    }

    @Test
    fun `guarda la señal y la lee, y la nueva sustituye a la anterior`() {
        val almacen = AlmacenSenalAndroid(prefs)
        almacen.guardar(Senal(1_700_000_000_000L, 7))
        assertEquals(Senal(1_700_000_000_000L, 7), almacen.leer())
        almacen.guardar(Senal(1_700_000_060_000L, 8))
        assertEquals(Senal(1_700_000_060_000L, 8), almacen.leer())
    }

    @Test
    fun `la señal sobrevive a otro almacén sobre las mismas preferencias`() {
        AlmacenSenalAndroid(prefs).guardar(Senal(123_456L, 3))
        assertEquals(Senal(123_456L, 3), AlmacenSenalAndroid(prefs).leer())
    }

    @Test
    fun `sin una de las dos claves no hay señal`() {
        AlmacenSenalAndroid(prefs).guardar(Senal(123_456L, 3))
        val claves = prefs.all.keys.toList()
        assertEquals(2, claves.size)
        for (clave in claves) {
            AlmacenSenalAndroid(prefs).guardar(Senal(123_456L, 3))
            prefs.edit().remove(clave).commit()
            assertNull("sin $clave", AlmacenSenalAndroid(prefs).leer())
        }
    }

    @Test
    fun `si las preferencias no se escriben, guardar lanza`() {
        val almacen = AlmacenSenalAndroid(queNoEscriben(prefs))
        assertThrows(IllegalStateException::class.java) { almacen.guardar(Senal(123_456L, 3)) }
    }

    /** Preferencias cuyo `commit()` devuelve `false` sin lanzar, como cuando falla el disco. */
    private fun queNoEscriben(reales: SharedPreferences): SharedPreferences = object : SharedPreferences by reales {
        override fun edit(): SharedPreferences.Editor {
            val editor = reales.edit()
            return object : SharedPreferences.Editor by editor {
                override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
                override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
                override fun commit(): Boolean = false
            }
        }
    }
}
