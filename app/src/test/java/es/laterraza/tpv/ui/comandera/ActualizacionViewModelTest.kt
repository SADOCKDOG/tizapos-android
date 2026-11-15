package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.cliente.AlmacenBorradores
import es.laterraza.tpv.data.lan.cliente.Borrador
import es.laterraza.tpv.data.lan.cliente.LineaGuardada
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioActualizacion
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.lan.ResultadoVersion
import es.laterraza.tpv.ui.core.ReglaMain
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ActualizacionViewModelTest {

    private val programador = TestCoroutineScheduler()
    private val principal = UnconfinedTestDispatcher(programador)

    @get:Rule(order = 0)
    val main = ReglaMain(principal)

    @get:Rule(order = 1)
    val carpeta = TemporaryFolder()

    private val contenido = ByteArray(10_000) { (it * 7 + 3).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(contenido).joinToString("") { "%02x".format(it) }
    private val nueva = VersionAppDto(3, "0.3.0", 1, contenido.size.toLong(), sha)

    private class Servicio(val bytes: ByteArray) : ServicioActualizacion {
        var version: VersionAppDto? = null
        var errorVersion: ErrorComandera? = null
        var errorDescarga: Throwable? = null
        var descargas = 0
        var lecturas = 0
        var espera: CompletableDeferred<Unit>? = null

        override suspend fun version(): VersionAppDto? {
            lecturas++
            errorVersion?.let { throw it }
            return version
        }

        override suspend fun descargarApk(salida: OutputStream, alProgreso: (Long) -> Unit) {
            descargas++
            espera?.await()
            errorDescarga?.let { throw it }
            salida.write(bytes)
            alProgreso(bytes.size.toLong())
        }
    }

    private class Instalador : InstaladorApk {
        // Los lee el hilo de la prueba mientras los escribe otro: volátiles, y `recibido` se asigna antes de contar.
        @Volatile var permiso = true
        @Volatile var pedidos = 0
        @Volatile var instalaciones = 0
        @Volatile var recibido: ByteArray? = null
        var resultado = ResultadoInstalacion.CANCELADA
        var error: Throwable? = null
        var espera: CompletableDeferred<Unit>? = null
        override fun puedeInstalar() = permiso
        override fun pedirPermiso() { pedidos++ }
        override suspend fun instalar(apk: File): ResultadoInstalacion {
            recibido = apk.readBytes()
            instalaciones++
            error?.let { throw it }
            espera?.await()
            return resultado
        }
    }

    private val servicio = Servicio(contenido)
    private val instalador = Instalador()
    private val apk get() = File(carpeta.root, "actualizacion.apk")

    private val revocados = mutableListOf<ErrorComandera>()

    private fun vm(versionCode: Int = 2, protocolo: Int = 1) = ActualizacionViewModel(
        servicio, carpeta.root, versionCode, protocolo, comprobarIncompatibleMs = 30_000L, alRevocado = { revocados += it }, io = principal,
    ).also { it.instalador = instalador }

    /**
     * La descarga y la instalación corren en [principal], sin hilos de verdad: el estado ya ha llegado al volver la
     * llamada. Con un hilo de verdad, la corrutina podía volver a `Dispatchers.Main` después de `resetMain` y su
     * excepción tumbaba la siguiente prueba con `runTest` de la JVM.
     */
    private fun esperar(condicion: () -> Boolean) {
        assertTrue("No llegó al estado esperado", condicion())
    }

    private fun ActualizacionViewModel.hayError(texto: String) = (paso.value as? PasoActualizacion.Error)?.texto == texto

    @Test
    fun `comprobar con caja más nueva da HAY_NUEVA`() {
        servicio.version = nueva
        val v = vm()
        v.comprobar()
        assertEquals(ResultadoVersion.HAY_NUEVA, v.resultado.value)
    }

    @Test
    fun `una lectura fallida no quita lo que había`() {
        servicio.version = nueva
        val v = vm()
        v.comprobar()
        servicio.errorVersion = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        v.comprobar()
        assertEquals(ResultadoVersion.HAY_NUEVA, v.resultado.value)
    }

    @Test
    fun `caja antigua sin la ruta da SIN_CAMBIOS`() {
        servicio.version = null
        val v = vm()
        v.comprobar()
        assertEquals(ResultadoVersion.SIN_CAMBIOS, v.resultado.value)
    }

    @Test
    fun `incompatible vuelve a comprobar solo`() {
        servicio.version = nueva.copy(protocolo = 2)
        val v = vm()
        v.comprobar()
        assertEquals(ResultadoVersion.ACTUALIZAR_MOVIL, v.resultado.value)
        servicio.version = nueva
        programador.advanceTimeBy(30_000)
        programador.runCurrent()
        assertEquals(ResultadoVersion.HAY_NUEVA, v.resultado.value)
        servicio.version = nueva.copy(versionCode = 2)
        v.comprobar()
        assertEquals(ResultadoVersion.SIN_CAMBIOS, v.resultado.value)
    }

    @Test
    fun `incompatible que pasa a compatible deja de comprobar`() {
        servicio.version = nueva.copy(protocolo = 2)
        val v = vm()
        v.comprobar()
        servicio.version = nueva.copy(versionCode = 2)
        programador.advanceTimeBy(30_000)
        programador.runCurrent()
        assertEquals(ResultadoVersion.SIN_CAMBIOS, v.resultado.value)
        val lecturas = servicio.lecturas
        programador.advanceTimeBy(120_000)
        programador.runCurrent()
        assertEquals(lecturas, servicio.lecturas)
    }

    @Test
    fun `sin permiso lo pide y sigue al volver`() {
        servicio.version = nueva
        instalador.permiso = false
        instalador.resultado = ResultadoInstalacion.CANCELADA
        val v = vm()
        v.comprobar()
        v.actualizar()
        assertEquals(1, instalador.pedidos)
        assertEquals(PasoActualizacion.PidiendoPermiso, v.paso.value)
        assertEquals(0, servicio.descargas)

        instalador.permiso = true
        v.alVolverDeAjustes()
        esperar { instalador.instalaciones == 1 }
        assertEquals(1, servicio.descargas)
    }

    @Test
    fun `al volver sin permiso no descarga`() {
        servicio.version = nueva
        instalador.permiso = false
        val v = vm()
        v.comprobar()
        v.actualizar()
        v.alVolverDeAjustes()
        assertEquals(PasoActualizacion.Nada, v.paso.value)
        assertEquals(0, servicio.descargas)
    }

    @Test
    fun `volver de ajustes sin haber pedido el permiso no hace nada`() {
        servicio.version = nueva
        val v = vm()
        v.comprobar()
        v.alVolverDeAjustes()
        assertEquals(PasoActualizacion.Nada, v.paso.value)
        assertEquals(0, servicio.descargas)
    }

    @Test
    fun `correcta llega a instalar`() {
        servicio.version = nueva
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { instalador.instalaciones == 1 }
        assertTrue(contenido.contentEquals(instalador.recibido))
    }

    @Test
    fun `sha256 distinto no instala y avisa`() {
        servicio.version = nueva.copy(sha256 = "0".repeat(64))
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("La descarga no es correcta") }
        assertEquals(0, instalador.instalaciones)
        assertFalse(apk.exists())
    }

    @Test
    fun `corte avisa y deja reintentar`() {
        servicio.version = nueva
        servicio.errorDescarga = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido descargar") }
        assertFalse(apk.exists())

        servicio.errorDescarga = null
        v.actualizar()
        esperar { instalador.instalaciones == 1 }
        assertEquals(2, servicio.descargas)
    }

    @Test
    fun `un fallo de disco al descargar avisa y no deja la pantalla colgada`() {
        servicio.version = nueva
        servicio.errorDescarga = IOException("disco")
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido descargar") }
    }

    @Test
    fun `sin espacio avisa`() {
        servicio.version = nueva.copy(tamano = Long.MAX_VALUE)
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No hay espacio en el móvil") }
        assertEquals(0, servicio.descargas)
    }

    @Test
    fun `caja ocupada avisa`() {
        servicio.version = nueva
        servicio.errorDescarga = ErrorComandera(TipoErrorComandera.OCUPADA, "ocupada")
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("La caja está ocupada: inténtalo en un momento") }
    }

    @Test
    fun `cancelar vuelve a donde estaba y borra el archivo`() {
        servicio.version = nueva
        instalador.resultado = ResultadoInstalacion.CANCELADA
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { instalador.instalaciones == 1 && v.paso.value == PasoActualizacion.Nada }
        assertEquals(ResultadoVersion.HAY_NUEVA, v.resultado.value)
        assertFalse(apk.exists())
    }

    @Test
    fun `Android la rechaza`() {
        servicio.version = nueva
        instalador.resultado = ResultadoInstalacion.RECHAZADA
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido instalar: avisa al encargado") }
        assertFalse(apk.exists())
    }

    @Test
    fun `actualizar no toca el almacén de borradores`() {
        val cifrador = object : Cifrador {
            override fun cifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
            override fun descifrar(datos: ByteArray) = cifrar(datos)
        }
        val dirBorradores = carpeta.newFolder("borradores")
        val almacen = AlmacenBorradores(dirBorradores, cifrador) { 1_000L }
        val b = Borrador("c-1", listOf(LineaGuardada("l-1", "p-cana", "fmt-cana", 2, "sin espuma", 1_000L)), 1_000L)
        almacen.guardar(b)
        val antes = dirBorradores.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

        servicio.version = nueva
        instalador.resultado = ResultadoInstalacion.RECHAZADA
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido instalar: avisa al encargado") }

        assertEquals(b, almacen.leer("c-1"))
        assertEquals(antes, dirBorradores.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
    }

    @Test
    fun `si el instalador lanza acaba en error y sin archivo`() {
        servicio.version = nueva
        instalador.error = IOException("sesión")
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido instalar: avisa al encargado") }
        assertFalse(apk.exists())
    }

    @Test
    fun `al arrancar borra un APK que quedó de antes`() {
        apk.writeBytes(byteArrayOf(1, 2, 3))
        vm()
        assertFalse(apk.exists())
    }

    @Test
    fun `dos pulsaciones no lanzan dos descargas`() {
        servicio.version = nueva
        servicio.espera = CompletableDeferred()
        val v = vm()
        v.comprobar()
        v.actualizar()
        v.actualizar()
        servicio.espera!!.complete(Unit)
        esperar { instalador.instalaciones == 1 }
        assertEquals(1, servicio.descargas)
    }

    @Test
    fun `sin instalador actualizar no lanza nada`() {
        servicio.version = nueva
        val v = vm()
        v.instalador = null
        v.comprobar()
        v.actualizar()
        assertEquals(PasoActualizacion.Nada, v.paso.value)
        assertEquals(0, servicio.descargas)
        assertEquals(0, instalador.pedidos)
    }

    @Test
    fun `actualizar sin versión leída la lee primero`() {
        servicio.version = nueva
        val v = vm()
        v.actualizar()
        esperar { instalador.instalaciones == 1 }
        assertNotNull(instalador.recibido)
    }

    @Test
    fun `actualizar sin versión y sin poder leerla avisa`() {
        servicio.errorVersion = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        val v = vm()
        v.actualizar()
        assertTrue(v.hayError("No se ha podido descargar"))
        assertEquals(0, servicio.descargas)
    }

    @Test
    fun `limpiarError vuelve a nada`() {
        servicio.version = nueva
        servicio.errorDescarga = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "x")
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.hayError("No se ha podido descargar") }
        v.limpiarError()
        assertEquals(PasoActualizacion.Nada, v.paso.value)
    }

    private val revocado get() = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja")

    @Test
    fun `revocado en la descarga avisa a la comandera y no deja error`() {
        servicio.version = nueva
        servicio.errorDescarga = revocado
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { revocados.size == 1 }
        assertEquals(TipoErrorComandera.REVOCADO, revocados[0].tipo)
        assertEquals(PasoActualizacion.Nada, v.paso.value)
        assertEquals(ResultadoVersion.SIN_CAMBIOS, v.resultado.value)
        assertFalse(apk.exists())
    }

    @Test
    fun `revocado en la lectura avisa y la pantalla incompatible desaparece`() {
        servicio.version = nueva.copy(protocolo = 2)
        val v = vm()
        v.comprobar()
        assertEquals(ResultadoVersion.ACTUALIZAR_MOVIL, v.resultado.value)
        servicio.errorVersion = revocado
        programador.advanceTimeBy(30_000)
        programador.runCurrent()
        assertEquals(1, revocados.size)
        assertEquals(ResultadoVersion.SIN_CAMBIOS, v.resultado.value)
        assertEquals(PasoActualizacion.Nada, v.paso.value)
    }

    @Test
    fun `cancelar desde instalando vuelve a nada, borra el archivo y deja actualizar de nuevo`() {
        servicio.version = nueva
        instalador.espera = CompletableDeferred()
        val v = vm()
        v.comprobar()
        v.actualizar()
        esperar { v.paso.value == PasoActualizacion.Instalando && instalador.instalaciones == 1 }
        assertTrue(apk.exists())

        v.cancelarInstalacion()
        assertEquals(PasoActualizacion.Nada, v.paso.value)
        assertFalse(apk.exists())
        assertEquals(ResultadoVersion.HAY_NUEVA, v.resultado.value)

        instalador.espera = null
        v.actualizar()
        esperar { instalador.instalaciones == 2 }
        assertEquals(2, servicio.descargas)
    }

    @Test
    fun `cancelar fuera de instalando no hace nada`() {
        servicio.version = nueva
        servicio.espera = CompletableDeferred()
        val v = vm()
        v.comprobar()
        v.actualizar()
        v.cancelarInstalacion()
        assertTrue(v.paso.value is PasoActualizacion.Descargando)
        servicio.espera!!.complete(Unit)
        esperar { instalador.instalaciones == 1 }
    }
}
