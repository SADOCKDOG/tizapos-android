package es.laterraza.tpv.application.tarjeta

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.tarjeta.ConfigDatafonoFichero
import es.laterraza.tpv.data.tarjeta.DatafonoConfigurado
import es.laterraza.tpv.data.tarjeta.SimuladorComercia
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val CLAVE = "clave-inventada-123"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ConfigDatafonoTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val falso = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray()
        override fun descifrar(datos: ByteArray) = datos.reversedArray()
    }
    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(ConfigDatafonoFichero.PREFERENCIAS, Context.MODE_PRIVATE)
    private val almacen = ConfigDatafonoFichero(prefs, falso)
    private val e = Escenario()
    private val simulador by lazy { SimuladorComercia(carpeta.root) }
    private val comercia = ConfigDatafono(FormaTarjeta.COMERCIA, "192.168.1.60", "a".repeat(64), "DX4000")
    private val simulado = ConfigDatafono(FormaTarjeta.SIMULADO)

    private fun pruebas(app: Boolean) = ModoPruebasTarjeta(e.ajustes, app)
    private fun guardar(app: Boolean = false) =
        GuardarConfigDatafono(e.tx, almacen, e.intentos, pruebas(app), e.sesion, e.auditoria, e.reloj, e.ids)
    private fun proveedor(app: Boolean = false) = DatafonoConfigurado(almacen, pruebas(app), e.ajustes, simulador)
    private suspend fun config() = almacen.observar().first()

    private fun caso(encargado: Boolean = true, bloque: suspend () -> Unit) = runBlocking {
        if (encargado) e.sesion.abrir()
        bloque()
    }

    private suspend inline fun <reified E : Throwable> falla(bloque: () -> Unit): E {
        try {
            bloque()
        } catch (x: Throwable) {
            assertTrue("$x", x is E)
            return x as E
        }
        throw AssertionError("No ha fallado")
    }

    @After
    fun parar() = simulador.parar()

    @Test
    fun `sin configurar no hay datáfono`() = caso {
        assertEquals(ConfigDatafono(), config())
        assertNull(proveedor().datafono())
        assertFalse(proveedor().observarDisponible().first())
    }

    @Test
    fun `el simulado se rechaza en un bar de verdad`() = caso {
        falla<ErrorCuenta.TransicionInvalida> { guardar()(simulado) }
        assertEquals(FormaTarjeta.APARTE, config().forma)
        guardar(app = true)(simulado)
        assertEquals(FormaTarjeta.SIMULADO, config().forma)
    }

    @Test
    fun `un simulado que aparece guardado en un bar de verdad no cobra`() = caso {
        almacen.guardar(simulado, null)
        assertNull(proveedor().datafono())
        assertFalse(proveedor().observarDisponible().first())
        e.ajustes.guardar(Ajuste.DEMO, "1")
        assertNotNull(proveedor().datafono())
        assertTrue(proveedor().observarDisponible().first())
    }

    @Test
    fun `un terminal de verdad cobra con la aplicación del banco y en el ejemplo con la de pruebas`() = caso {
        guardar()(comercia, CLAVE)
        assertEquals("ComerciaRestAdapter(app=comercia)", proveedor().datafono().toString())
        assertEquals("ComerciaRestAdapter(app=dummy)", proveedor(app = true).datafono().toString())
        e.ajustes.guardar(Ajuste.DEMO, "1")
        assertEquals("ComerciaRestAdapter(app=dummy)", proveedor().datafono().toString())
    }

    @Test
    fun `el cambio se nota sin reiniciar y el conector se reutiliza`() = caso {
        val p = proveedor()
        assertNull(p.datafono())
        guardar()(comercia, CLAVE)
        val uno = p.datafono()
        assertNotNull(uno)
        assertSame(uno, p.datafono())
        guardar()(comercia.copy(direccion = "192.168.1.61"))
        assertTrue(p.datafono() !== uno)
        guardar()(ConfigDatafono())
        assertNull(p.datafono())
    }

    @Test
    fun `no se cambia con un cobro sin resolver`() = caso {
        guardar()(comercia, CLAVE)
        e.intentos.insertar(
            IntentoCobroTarjeta(
                "i", "c", 1, Cents(100), ProveedorTarjeta.COMERCIA, "r", "p", EstadoIntento.UNKNOWN, null, null, null, null, 0, 0, "x", null,
            ),
        )
        falla<ErrorCuenta.TransicionInvalida> { guardar()(ConfigDatafono()) }
        falla<ErrorCuenta.TransicionInvalida> { guardar()(comercia.copy(huella = "b".repeat(64))) }
        assertEquals(comercia, config())
        assertEquals(CLAVE, almacen.clave())
    }

    /** Si no, un cobro dudoso no se podría consultar cuando el router le cambia la dirección al datáfono. */
    @Test
    fun `con un cobro sin resolver sí se corrige la dirección o la clave del mismo datáfono`() = caso {
        guardar()(comercia, CLAVE)
        e.intentos.insertar(
            IntentoCobroTarjeta(
                "i", "c", 1, Cents(100), ProveedorTarjeta.COMERCIA, "r", "p", EstadoIntento.UNKNOWN, null, null, null, null, 0, 0, "x", null,
            ),
        )
        guardar()(comercia.copy(direccion = "192.168.1.61"), "otra-clave")
        assertEquals("192.168.1.61", config().direccion)
        assertEquals("otra-clave", almacen.clave())
    }

    @Test
    fun `sin dirección, certificado o clave no se guarda`() = caso {
        falla<ErrorCuenta.DatosNoValidos> { guardar()(comercia, null) }
        falla<ErrorCuenta.DatosNoValidos> { guardar()(comercia, "  ") }
        falla<ErrorCuenta.DatosNoValidos> { guardar()(comercia.copy(direccion = null), CLAVE) }
        falla<ErrorCuenta.DatosNoValidos> { guardar()(comercia.copy(direccion = "8.8.8.8"), CLAVE) }
        falla<ErrorCuenta.DatosNoValidos> { guardar()(comercia.copy(huella = null), CLAVE) }
        assertEquals(ConfigDatafono(), config())
    }

    @Test
    fun `una configuración incompleta no da datáfono`() = caso {
        almacen.guardar(comercia, null)
        assertNull(proveedor().datafono())
        almacen.guardar(comercia.copy(huella = null), CLAVE)
        assertNull(proveedor().datafono())
        almacen.guardar(comercia.copy(direccion = null), CLAVE)
        assertNull(proveedor().datafono())
    }

    @Test
    fun `volver a aparte olvida la clave y la dirección`() = caso {
        guardar()(comercia, CLAVE)
        guardar()(ConfigDatafono())
        assertEquals(ConfigDatafono(), config())
        assertNull(almacen.clave())
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun `se vuelve a leer tras reiniciar y la clave no queda en claro`() = caso {
        guardar()(comercia, " $CLAVE ")
        val otro = ConfigDatafonoFichero(prefs, falso)
        assertEquals(comercia, otro.observar().first())
        assertEquals(CLAVE, otro.clave())
        assertTrue(prefs.all.values.none { CLAVE in it.toString() })
    }

    /** Las copias llevan la base entera: lo que no está en ella no viaja. */
    @Test
    fun `ni la clave ni la dirección llegan a la base ni al Registro`() = caso {
        guardar()(comercia, CLAVE)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.AJUSTE_CAMBIADO }
        assertEquals(Ajuste.DATAFONO, ev.entidadId)
        assertEquals(mapOf("antes" to "Datáfono o móvil aparte", "despues" to "Datáfono de Comercia"), ev.datos)
        val base = e.ajustes.flujo.value.toString() + e.auditoria.eventos
        assertFalse(CLAVE in base || "192.168.1.60" in base)
    }

    @Test
    fun `solo el encargado`() = caso(encargado = false) {
        falla<Exception> { guardar()(comercia, CLAVE) }
        assertEquals(ConfigDatafono(), config())
    }

    @Test
    fun `la dirección tiene que ser de la red del bar`() {
        assertEquals("192.168.1.60", direccionLocal(" 192.168.1.60 "))
        assertEquals("192.168.1.60", direccionLocal("https://192.168.1.60:3000/"))
        assertEquals("10.0.0.5", direccionLocal("10.0.0.5"))
        assertEquals("172.16.0.5", direccionLocal("172.16.0.5"))
        for (mala in listOf("", "8.8.8.8", "172.32.0.1", "192.168.1", "192.168.1.256", "192.168.1.60@x.com", "datafono.com", "127.0.0.1", "192.168.1.60:80", "192.168.01.6")) {
            assertNull(mala, direccionLocal(mala))
        }
    }
}
