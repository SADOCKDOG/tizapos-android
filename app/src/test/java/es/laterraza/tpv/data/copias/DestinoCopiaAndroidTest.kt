package es.laterraza.tpv.data.copias

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.copias.FicheroCopia
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DestinoCopiaAndroidTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver

    private val bytes = "LTCOPIA;formato=1;esquema=17\n".toByteArray(Charsets.US_ASCII) + ByteArray(5000) { (it % 251).toByte() }

    private val falsa = object : FicheroCopia {
        override val sha256: String = sha(bytes)
        override fun abrir(): InputStream = ByteArrayInputStream(bytes)
        override fun close() = Unit
    }

    @Test
    fun `escribe la copia y al releerla da el mismo SHA-256`() = runBlocking<Unit> {
        val fichero = File(carpeta.root, "laterraza-copia-2026-11-25-1200.ltcopia")
        val destino = Uri.fromFile(fichero).toString()
        val adaptador = DestinoCopiaAndroid(resolver)
        adaptador.escribir(destino, falsa)
        assertArrayEquals(bytes, fichero.readBytes())
        assertEquals(falsa.sha256, adaptador.sha256(destino))
    }

    @Test
    fun `escribir trunca lo que hubiera antes`() = runBlocking<Unit> {
        val fichero = File(carpeta.root, "copia.ltcopia").apply { writeBytes(ByteArray(20_000) { 7 }) }
        val destino = Uri.fromFile(fichero).toString()
        val adaptador = DestinoCopiaAndroid(resolver)
        adaptador.escribir(destino, falsa)
        assertEquals(falsa.sha256, adaptador.sha256(destino))
    }

    @Test
    fun `un destino que no se puede abrir lanza`() = runBlocking<Unit> {
        val destino = Uri.fromFile(File(carpeta.root, "no/existe/copia.ltcopia")).toString()
        val adaptador = DestinoCopiaAndroid(resolver)
        try {
            adaptador.escribir(destino, falsa)
            fail("Tenía que lanzar al escribir")
        } catch (e: Exception) {
            // Esperado.
        }
        try {
            adaptador.sha256(destino)
            fail("Tenía que lanzar al releer")
        } catch (e: Exception) {
            // Esperado.
        }
    }

    /** Un proveedor de documentos que no admite «wt» (como puede pasar con algunos de la nube) pero sí «w» y «r». */
    class ProveedorSinTruncar : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): android.database.Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
        override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor {
            modos += mode
            if (mode == "wt") throw UnsupportedOperationException("wt no admitido")
            return android.os.ParcelFileDescriptor.open(fichero!!, android.os.ParcelFileDescriptor.parseMode(mode))
        }

        companion object {
            val modos = mutableListOf<String>()
            var fichero: File? = null
        }
    }

    @Test
    fun `si el proveedor no admite wt se reintenta con w`() = runBlocking<Unit> {
        val fichero = File(carpeta.root, "nube.ltcopia").apply { writeBytes(ByteArray(0)) }
        ProveedorSinTruncar.modos.clear()
        ProveedorSinTruncar.fichero = fichero
        org.robolectric.Robolectric.buildContentProvider(ProveedorSinTruncar::class.java).create("copias.pruebas")
        val destino = "content://copias.pruebas/doc/1"
        val adaptador = DestinoCopiaAndroid(resolver)
        adaptador.escribir(destino, falsa)
        assertEquals(listOf("wt", "w"), ProveedorSinTruncar.modos)
        assertArrayEquals(bytes, fichero.readBytes())
    }

    @Test
    fun `borrar quita lo escrito`() = runBlocking<Unit> {
        val fichero = File(carpeta.root, "a medias.ltcopia")
        val destino = Uri.fromFile(fichero).toString()
        val adaptador = DestinoCopiaAndroid(resolver)
        adaptador.escribir(destino, falsa)
        assertTrue(fichero.exists())
        adaptador.borrar(destino)
        assertFalse(fichero.exists())
    }

    private fun sha(datos: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(datos).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
