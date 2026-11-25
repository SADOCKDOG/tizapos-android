package es.laterraza.tpv.data.copias

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.data.gestion.Cifrador
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenCopiasAndroidTest {

    /** En las pruebas no hay Keystore: invertir los bytes basta para ver que se cifra y se descifra. */
    private val falso = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray()
        override fun descifrar(datos: ByteArray) = datos.reversedArray()
    }

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenCopiasAndroid.PREFERENCIAS, Context.MODE_PRIVATE)

    @Test
    fun `sin nada guardado no hay contraseña ni última copia`() = runBlocking<Unit> {
        val almacen = AlmacenCopiasAndroid(prefs, falso)
        assertFalse(almacen.hayContrasena())
        assertNull(almacen.contrasena())
        assertNull(almacen.ultima())
    }

    @Test
    fun `guarda la contraseña tal cual, con espacios y eñes`() = runBlocking<Unit> {
        AlmacenCopiasAndroid(prefs, falso).guardarContrasena("año pañuelo")
        val otro = AlmacenCopiasAndroid(prefs, falso)
        assertTrue(otro.hayContrasena())
        assertEquals("año pañuelo", otro.contrasena())
    }

    @Test
    fun `la contraseña no queda en claro en las preferencias`() = runBlocking<Unit> {
        AlmacenCopiasAndroid(prefs, falso).guardarContrasena("año pañuelo")
        assertTrue(prefs.all.isNotEmpty())
        assertTrue(prefs.all.values.none { it.toString().contains("año pañuelo") })
        assertTrue(prefs.all.values.none { it.toString().contains("pañuelo") })
    }

    @Test
    fun `cambiar la contraseña deja solo la nueva`() = runBlocking<Unit> {
        val almacen = AlmacenCopiasAndroid(prefs, falso)
        almacen.guardarContrasena("primera contraseña")
        almacen.guardarContrasena("segunda contraseña")
        assertEquals("segunda contraseña", almacen.contrasena())
    }

    @Test
    fun `la última copia sobrevive a otra instancia`() = runBlocking<Unit> {
        val copia = UltimaCopia(1_764_000_000_000L, "laterraza-copia-2025-11-24-1600.ltcopia")
        AlmacenCopiasAndroid(prefs, falso).apuntarUltima(copia)
        assertEquals(copia, AlmacenCopiasAndroid(prefs, falso).ultima())
    }

    @Test
    fun `borrar la última copia la deja vacía y no toca la contraseña`() = runBlocking<Unit> {
        val almacen = AlmacenCopiasAndroid(prefs, falso)
        almacen.guardarContrasena("año pañuelo")
        almacen.apuntarUltima(UltimaCopia(1_764_000_000_000L, "laterraza-copia-2025-11-24-1600.ltcopia"))

        almacen.borrarUltima()

        assertNull(almacen.ultima())
        assertNull(AlmacenCopiasAndroid(prefs, falso).ultima())
        assertEquals("año pañuelo", almacen.contrasena())
    }

    @Test
    fun `el resultado del arranque se lee una sola vez y no toca lo demás`() = runBlocking<Unit> {
        val almacen = AlmacenCopiasAndroid(prefs, falso)
        almacen.guardarContrasena("año pañuelo")
        assertNull(almacen.tomarResultadoImportar())

        prefs.edit().putString(AlmacenCopiasAndroid.RESULTADO_IMPORTAR, ResultadoCambio.FALLIDO.name).commit()
        assertEquals(ResultadoImportar.FALLIDO, almacen.tomarResultadoImportar())
        assertNull(almacen.tomarResultadoImportar())
        assertFalse(prefs.contains(AlmacenCopiasAndroid.RESULTADO_IMPORTAR))

        prefs.edit().putString(AlmacenCopiasAndroid.RESULTADO_IMPORTAR, ResultadoCambio.APLICADO.name).commit()
        assertEquals(ResultadoImportar.APLICADO, almacen.tomarResultadoImportar())

        // Lo que no se entiende se olvida sin lanzar.
        prefs.edit().putString(AlmacenCopiasAndroid.RESULTADO_IMPORTAR, "RARO").commit()
        assertNull(almacen.tomarResultadoImportar())
        assertFalse(prefs.contains(AlmacenCopiasAndroid.RESULTADO_IMPORTAR))
        assertEquals("año pañuelo", almacen.contrasena())
    }

    @Test
    fun `si no se puede descifrar la contraseña es como si no hubiera`() = runBlocking<Unit> {
        AlmacenCopiasAndroid(prefs, falso).guardarContrasena("año pañuelo")
        val roto = object : Cifrador {
            override fun cifrar(datos: ByteArray) = datos
            override fun descifrar(datos: ByteArray): ByteArray = throw javax.crypto.AEADBadTagException("clave perdida")
        }
        assertNull(AlmacenCopiasAndroid(prefs, roto).contrasena())
        // Y la pestaña no dice «Cambiar contraseña» por una que ya no sirve.
        assertFalse(AlmacenCopiasAndroid(prefs, roto).hayContrasena())
    }
}
