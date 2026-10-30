package es.laterraza.tpv.data.lan.cliente

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.gestion.Cifrador
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ServicioComanderaLanTest {

    private var descifrando = 0
    private var fallaElKeystore = false

    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos
        override fun descifrar(datos: ByteArray): ByteArray {
            descifrando++
            if (fallaElKeystore) throw IllegalStateException("Keystore")
            return datos
        }
    }

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenComandera.PREFERENCIAS, Context.MODE_PRIVATE)
    private val almacen = AlmacenComandera(prefs, cifrador)
    private val servicio = ServicioComanderaLan(almacen)

    private fun emparejar() = almacen.guardar(DatosCore("192.168.1.10", 8443, "AB".repeat(32), "dev-1", "tok-secreto"))

    @Test
    fun `un fallo al descifrar no es una revocación y no borra el emparejamiento`() = runTest {
        emparejar()
        fallaElKeystore = true
        try {
            servicio.empleados()
            fail()
        } catch (x: ErrorComandera) {
            assertEquals(TipoErrorComandera.SIN_CONEXION, x.tipo)
            assertEquals("No se pudo leer el emparejamiento: inténtalo de nuevo", x.message)
        }
        assertTrue("sigue emparejada", servicio.emparejada())
        assertTrue("las preferencias siguen ahí", almacen.hayEmparejamiento())
        fallaElKeystore = false
        assertEquals("dev-1", servicio.dispositivoId())
    }

    @Test
    fun `sin nada guardado sí es una revocación`() = runTest {
        try {
            servicio.empleados()
            fail()
        } catch (x: ErrorComandera) {
            assertEquals(TipoErrorComandera.REVOCADO, x.tipo)
        }
    }

    @Test
    fun `lo leído se guarda en memoria y olvidar lo limpia`() {
        emparejar()
        assertEquals("dev-1", servicio.dispositivoId())
        assertEquals("dev-1", servicio.dispositivoId())
        assertEquals(1, descifrando)
        servicio.olvidar()
        assertEquals(null, servicio.dispositivoId())
        assertEquals(false, servicio.emparejada())
    }

    @Test(expected = IllegalStateException::class)
    fun `el almacén lanza si hay datos y no se pueden descifrar`() {
        emparejar()
        fallaElKeystore = true
        almacen.leer()
    }
}
