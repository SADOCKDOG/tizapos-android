package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.gestion.AlmacenPinAndroid
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.domain.gestion.EstadoPin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenPinAndroidTest {

    /** En las pruebas no hay Keystore: un cifrado reversible basta para ver que se usa. */
    private val falso = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray) = cifrar(datos)
    }

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenPinAndroid.PREFERENCIAS, Context.MODE_PRIVATE)

    @Test
    fun `guarda el PIN sin dejarlo en claro y lo comprueba`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        assertFalse(almacen.hayPin())
        almacen.guardar("482915")
        assertTrue(almacen.hayPin())
        assertTrue(almacen.comprueba("482915"))
        assertFalse(almacen.comprueba("482916"))
        assertTrue(prefs.all.values.none { it.toString().contains("482915") })
    }

    @Test
    fun `el estado de la espera sobrevive a otra instancia`() = runBlocking<Unit> {
        AlmacenPinAndroid(prefs, falso).guardarEstado(EstadoPin(3, 2, 123_456L))
        assertEquals(EstadoPin(3, 2, 123_456L), AlmacenPinAndroid(prefs, falso).estado())
    }

    @Test
    fun `olvidar deja la app sin PIN`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        almacen.guardar("1234")
        almacen.olvidar()
        assertFalse(almacen.hayPin())
        assertEquals(EstadoPin(), almacen.estado())
    }

    @Test
    fun `un blob corrupto o una clave perdida cuentan como PIN incorrecto`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        almacen.guardar("1234")
        prefs.edit().putString("hash", "AAAA").commit() // demasiado corto
        assertFalse(almacen.comprueba("1234"))
        prefs.edit().putString("hash", "esto no es base64 %%%").commit()
        assertFalse(almacen.comprueba("1234"))
        val roto = object : Cifrador {
            override fun cifrar(datos: ByteArray) = datos
            override fun descifrar(datos: ByteArray): ByteArray = throw javax.crypto.AEADBadTagException("clave perdida")
        }
        AlmacenPinAndroid(prefs, falso).guardar("1234")
        assertFalse(AlmacenPinAndroid(prefs, roto).comprueba("1234"))
    }

    @Test
    fun `el PIN vacío nunca vale`() = runBlocking<Unit> {
        val almacen = AlmacenPinAndroid(prefs, falso)
        almacen.guardar("1234")
        assertFalse(almacen.comprueba(""))
    }
}
