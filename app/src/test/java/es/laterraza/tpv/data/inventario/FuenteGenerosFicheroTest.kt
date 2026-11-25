package es.laterraza.tpv.data.inventario

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FuenteGenerosFicheroTest {
    @get:Rule
    val carpeta = TemporaryFolder()

    @Test
    fun `un fichero que existe devuelve su texto`() {
        val fichero = File(carpeta.root, FuenteGenerosFichero.NOMBRE)
        fichero.writeText("{\"version\":1,\"generos\":[]} ñ", Charsets.UTF_8)
        assertEquals("{\"version\":1,\"generos\":[]} ñ", runBlocking { FuenteGenerosFichero(fichero).leer() })
    }

    @Test
    fun `sin fichero devuelve null`() {
        val fichero = File(carpeta.root, FuenteGenerosFichero.NOMBRE)
        assertNull(runBlocking { FuenteGenerosFichero(fichero).leer() })
    }
}