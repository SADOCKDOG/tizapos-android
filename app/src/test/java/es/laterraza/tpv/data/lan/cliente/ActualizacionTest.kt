package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.sha256DeArchivo
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActualizacionTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val contenido = ByteArray(10_000) { (it * 7 + 3).toByte() }

    private val esperada: VersionAppDto by lazy {
        val f = carpeta.newFile("origen.apk").also { it.writeBytes(contenido) }
        VersionAppDto(2, "0.2.0", 1, contenido.size.toLong(), sha256DeArchivo(f))
    }

    private fun destino() = File(carpeta.root, "laterraza.apk")

    /** Un servicio que escribe [bytes] de golpe y, si se pide, hace [despues]. */
    private class Falso(
        val bytes: ByteArray,
        val despues: suspend () -> Unit = { },
    ) : ServicioActualizacion {
        override suspend fun version(): VersionAppDto? = null
        override suspend fun descargarApk(salida: OutputStream, alProgreso: (Long) -> Unit) {
            salida.write(bytes)
            alProgreso(bytes.size.toLong())
            despues()
        }
    }

    @Test
    fun `correcta deja el archivo y avisa del progreso`() = runBlocking {
        val avisos = mutableListOf<Float>()
        descargarComprobado(Falso(contenido), esperada, destino()) { avisos += it }
        assertTrue(contenido.contentEquals(destino().readBytes()))
        assertEquals(1f, avisos.last(), 0f)
    }

    @Test
    fun `tamaño distinto borra el archivo y lanza`() = runBlocking {
        val corto = contenido.copyOf(contenido.size - 1)
        val err = runCatching { descargarComprobado(Falso(corto), esperada, destino()) { } }.exceptionOrNull()
        assertTrue(err is DescargaIncorrecta)
        assertFalse(destino().exists())
    }

    @Test
    fun `sha256 distinto borra el archivo y lanza`() = runBlocking {
        val otro = contenido.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val err = runCatching { descargarComprobado(Falso(otro), esperada, destino()) { } }.exceptionOrNull()
        assertTrue(err is DescargaIncorrecta)
        assertFalse(destino().exists())
    }

    @Test
    fun `un corte a medias borra el archivo y relanza`() = runBlocking {
        val corte = Falso(contenido.copyOf(100)) { throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja") }
        val err = runCatching { descargarComprobado(corte, esperada, destino()) { } }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, err.tipo)
        assertFalse(destino().exists())
    }

    @Test
    fun `cancelar borra el archivo`() = runBlocking {
        val escrito = CompletableDeferred<Unit>()
        val lenta = Falso(contenido.copyOf(100)) {
            escrito.complete(Unit)
            awaitCancellation()
        }
        val trabajo = async { descargarComprobado(lenta, esperada, destino()) { } }
        escrito.await()
        trabajo.cancelAndJoin()
        assertTrue(trabajo.isCancelled)
        assertFalse(destino().exists())
    }

    @Test
    fun `un archivo anterior no sobrevive a una descarga que falla`() = runBlocking {
        destino().writeBytes(byteArrayOf(1, 2, 3))
        val otro = contenido.copyOf().also { it[0] = (it[0] + 1).toByte() }
        runCatching { descargarComprobado(Falso(otro), esperada, destino()) { } }
        assertFalse(destino().exists())
    }

    @Test
    fun `sin espacio no queda nada y lanza SinEspacio`() = runBlocking {
        val enorme = esperada.copy(tamano = Long.MAX_VALUE)
        val err = runCatching { descargarComprobado(Falso(contenido), enorme, destino()) { } }.exceptionOrNull()
        assertTrue(err is SinEspacio)
        assertFalse(destino().exists())
    }
}
