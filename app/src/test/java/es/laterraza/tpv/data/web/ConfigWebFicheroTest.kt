package es.laterraza.tpv.data.web

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.OTRA_CLAVE_WEB
import es.laterraza.tpv.data.gestion.AlmacenPinAndroid
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.inicio.olvidarAjustesDelEjemplo
import es.laterraza.tpv.data.tarjeta.ConfigDatafonoFichero
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ConfigWebFicheroTest {

    private class Falso(var roto: Boolean = false) : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray()
        override fun descifrar(datos: ByteArray): ByteArray {
            if (roto) throw GeneralSecurityException("clave perdida")
            return datos.reversedArray()
        }
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences(ConfigWebFichero.PREFERENCIAS, Context.MODE_PRIVATE)
    private val cifrador = Falso()
    private fun abrir() = ConfigWebFichero(prefs, cifrador, Dispatchers.IO)
    private val almacen = abrir()
    private val config = ConfigWeb(true, "https://www.ejemplo.es/carta/")

    @Test
    fun `apagada de fábrica`() = runBlocking {
        assertEquals("web", ConfigWebFichero.PREFERENCIAS)
        assertEquals(ConfigWeb(), almacen.observar().first())
        assertNull(almacen.clave())
        assertNull(almacen.ultimoEnvio())
    }

    @Test
    fun `todo se vuelve a leer tras reiniciar y la clave no queda en claro`() = runBlocking {
        almacen.guardar(config, CLAVE_WEB)
        almacen.guardarUltimoEnvio(1234)
        assertEquals(config, almacen.observar().first())
        val otro = abrir()
        assertEquals(config, otro.observar().first())
        assertEquals(CLAVE_WEB, otro.clave())
        assertEquals(1234L, otro.ultimoEnvio())
        assertTrue(prefs.all.values.none { CLAVE_WEB in it.toString() || Base64.encodeToString(CLAVE_WEB.toByteArray(), Base64.NO_WRAP) in it.toString() })

        otro.guardar(config.copy(activa = false, apagadaPendiente = true), null)
        assertEquals(ConfigWeb(false, config.direccion, true), abrir().observar().first())
        assertEquals(CLAVE_WEB, abrir().clave())
    }

    @Test
    fun `una clave que ya no se puede descifrar es como no tenerla`() = runBlocking {
        almacen.guardar(config, OTRA_CLAVE_WEB)
        cifrador.roto = true
        assertNull(almacen.clave())
    }

    @Test
    fun `el número siempre crece, también tras reiniciar y con el reloj atrasado`() = runBlocking {
        assertEquals(1000L, almacen.siguienteNumero(1000))
        assertEquals(1001L, almacen.siguienteNumero(1000))
        assertEquals(1002L, abrir().siguienteNumero(3))
        assertEquals(5000L, abrir().siguienteNumero(5000))
    }

    @Test
    fun `con otra dirección se olvida la hora del último envío, pero no el número`() = runBlocking {
        almacen.guardar(config, CLAVE_WEB)
        almacen.siguienteNumero(1000)
        almacen.guardarUltimoEnvio(1234)
        almacen.guardar(config.copy(direccion = "https://otra.ejemplo.es/"), null)
        assertNull(almacen.ultimoEnvio())
        assertEquals(1001L, almacen.siguienteNumero(1))
    }

    @Test
    fun `la apagada solo se da por entregada si nada ha cambiado`() = runBlocking {
        val pendiente = config.copy(activa = false, apagadaPendiente = true)
        almacen.guardar(config, CLAVE_WEB)
        almacen.apagadaEntregada(pendiente)
        assertEquals(config, almacen.observar().first())
        almacen.guardar(pendiente, null)
        almacen.apagadaEntregada(pendiente)
        assertEquals(ConfigWeb(false, config.direccion), abrir().observar().first())
    }

    @Test
    fun `borrar lo olvida todo`() = runBlocking {
        almacen.guardar(config, CLAVE_WEB)
        almacen.siguienteNumero(1000)
        almacen.borrar()
        assertTrue(prefs.all.isEmpty())
        assertEquals(ConfigWeb(), almacen.observar().first())
    }

    @Test
    fun `borrar el bar de ejemplo olvida el PIN, el datáfono y la carta en la web`() = runBlocking {
        val nombres = listOf(AlmacenPinAndroid.PREFERENCIAS, ConfigDatafonoFichero.PREFERENCIAS, ConfigWebFichero.PREFERENCIAS)
        nombres.forEach { app.getSharedPreferences(it, Context.MODE_PRIVATE).edit().putString("x", "1").commit() }
        olvidarAjustesDelEjemplo(app)
        nombres.forEach { assertTrue(it, app.getSharedPreferences(it, Context.MODE_PRIVATE).all.isEmpty()) }
    }
}
