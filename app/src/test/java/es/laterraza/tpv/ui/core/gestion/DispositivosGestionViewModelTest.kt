package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AceptarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.DireccionServidor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.RechazarEmparejamiento
import es.laterraza.tpv.application.personal.CambiarEmpleadoDispositivo
import es.laterraza.tpv.application.personal.ConsultarDispositivos
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.RenombrarDispositivo
import es.laterraza.tpv.application.personal.RevocarDispositivo
import es.laterraza.tpv.data.lan.PUERTO_REPARTO
import es.laterraza.tpv.data.lan.Reparto
import es.laterraza.tpv.data.lan.VENTANA_REPARTO_MS
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.ReglaMain
import java.net.BindException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DispositivosGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val huella = "ab".repeat(32)

    private class Servidor(var direccion: DireccionServidor?) : InfoServidor {
        override val estado: StateFlow<EstadoServidor> = MutableStateFlow(EstadoServidor.Parado)
        override fun direccion() = direccion
    }

    private class RepartoFalso : Reparto {
        var abiertas = 0
        var cerradas = 0
        var fallo: Throwable? = null
        override fun abrir() {
            fallo?.let { throw it }
            abiertas++
        }
        override fun cerrar() {
            cerradas++
        }
    }

    private val reparto = RepartoFalso()
    private var ip: String? = "192.168.1.50"

    private val e = Escenario().also { it.sesion.abrir() }
    private val servidor = Servidor(DireccionServidor("192.168.1.10", 8443, huella))
    private val casos = CasosDispositivos(
        ConsultarDispositivos(e.dispositivos),
        ConsultarEmpleados(e.empleados, e.jornada),
        RenombrarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
        CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
        RevocarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
        CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj),
        AceptarEmparejamiento(e.tx, e.emparejamientos, e.dispositivos, e.secretos, e.sesion, e.auditoria, e.reloj, e.ids),
        RechazarEmparejamiento(e.emparejamientos, e.sesion, e.auditoria, e.reloj, e.ids),
        e.emparejamientos,
        servidor,
        e.reloj,
        CasosReparto(reparto, { ip }, Dispatchers.Unconfined),
    )
    private val vm by lazy { DispositivosGestionViewModel(casos) }
    private val pedir by lazy { PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj) }

    @Test
    fun `generar el QR, recibir la solicitud y aceptarla`() = runTest {
        vm.emparejar()
        assertEquals("emp-encargado", vm.estado.value.formulario!!.empleadoId)
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil de Paco"))
        vm.generarQr()
        val qr = DatosQr.leer(vm.estado.value.qr!!.texto)!!
        assertEquals("192.168.1.10", qr.host)
        assertEquals(huella, qr.huella)
        assertNull(vm.estado.value.formulario)

        pedir(qr.codigo, "Xiaomi")
        assertNull(vm.estado.value.qr)
        assertEquals("Xiaomi", vm.estado.value.solicitud!!.modelo)
        vm.aceptar()
        assertEquals("«Móvil de Paco» emparejada", vm.mensaje.value)
        assertEquals(listOf("Móvil de Paco"), vm.estado.value.dispositivos.map { it.nombre })
        assertNull(vm.estado.value.solicitud)
    }

    @Test
    fun `sin servidor no hay QR`() = runTest {
        servidor.direccion = null
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        assertNull(vm.estado.value.qr)
        assertEquals("El servidor de comanderas no está en marcha", vm.mensaje.value)
    }

    @Test
    fun `los errores del formulario se quedan en él`() = runTest {
        vm.emparejar()
        vm.generarQr()
        assertEquals("Escribe un nombre para el móvil", vm.estado.value.formulario!!.errores.single().texto)
    }

    @Test
    fun `renombrar y revocar con confirmación`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        pedir(DatosQr.leer(vm.estado.value.qr!!.texto)!!.codigo, "Xiaomi")
        vm.aceptar()
        val d = vm.estado.value.dispositivos.single()
        vm.editar(d)
        vm.cambiarEdicion(vm.estado.value.edicion!!.copy(nombre = "Móvil 2"))
        vm.guardarEdicion()
        assertEquals("Móvil 2", vm.estado.value.dispositivos.single().nombre)
        vm.pedirRevocar(vm.estado.value.dispositivos.single())
        vm.confirmarRevocar()
        assertFalse(vm.estado.value.dispositivos.single().activo)
        assertEquals("«Móvil 2» revocada", vm.mensaje.value)
    }

    @Test
    fun `rechazar la solicitud avisa`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        pedir(DatosQr.leer(vm.estado.value.qr!!.texto)!!.codigo, "Xiaomi")
        vm.rechazar()
        assertEquals("Emparejamiento rechazado", vm.mensaje.value)
        assertNull(vm.estado.value.solicitud)
        assertEquals(emptyList<String>(), vm.estado.value.dispositivos.map { it.nombre })
    }

    @Test
    fun `una solicitud caducada sale como aviso y no rompe`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        pedir(DatosQr.leer(vm.estado.value.qr!!.texto)!!.codigo, "Xiaomi")
        // La solicitud sigue en pantalla, pero ya no se puede reclamar.
        e.reloj.ts += 10 * 60_000L
        e.sesion.abrir()
        vm.aceptar()
        assertEquals("No existe esa solicitud", vm.mensaje.value)
        assertEquals(emptyList<String>(), vm.estado.value.dispositivos.map { it.nombre })
        assertNull(vm.estado.value.solicitud)
        assertNull(vm.estado.value.qr)
    }

    @Test
    fun `rechazar una solicitud caducada también la retira`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        pedir(DatosQr.leer(vm.estado.value.qr!!.texto)!!.codigo, "Xiaomi")
        e.reloj.ts += 10 * 60_000L
        e.sesion.abrir()
        vm.rechazar()
        assertEquals("No existe esa solicitud", vm.mensaje.value)
        assertNull(vm.estado.value.solicitud)
    }

    @Test
    fun `el texto del QR no sale en toString`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        val qr = vm.estado.value.qr!!
        val codigo = DatosQr.leer(qr.texto)!!.codigo
        assertFalse(qr.toString().contains(codigo))
        assertFalse(vm.estado.value.toString().contains(codigo))
    }

    @Test
    fun `el QR enseña la dirección, el código corto y la huella corta`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        val qr = vm.estado.value.qr!!
        assertEquals("K7M4-Q2XP", qr.codigo)
        assertEquals("192.168.1.10:8443", qr.direccion)
        assertTrue(Regex("([0-9A-F]{4}-){3}[0-9A-F]{4}").matches(qr.huella))
        assertFalse(qr.toString().contains("K7M4"))
    }

    @Test
    fun `abrir enseña el enlace con el puerto`() = runTest {
        vm.abrirReparto()
        val r = vm.estado.value.reparto as RepartoMostrado.Abierto
        assertEquals("http://192.168.1.50:$PUERTO_REPARTO/laterraza.apk", r.enlace)
        assertEquals(e.reloj.ahora() + VENTANA_REPARTO_MS, r.expiraTs)
        assertEquals(1, reparto.abiertas)
    }

    @Test
    fun `a los 5 minutos se cierra`() = runTest {
        vm.abrirReparto()
        advanceTimeBy(VENTANA_REPARTO_MS - 1)
        runCurrent()
        assertEquals(0, reparto.cerradas)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, reparto.cerradas)
        assertNull(vm.estado.value.reparto)
    }

    @Test
    fun `sin red explica el fallo y no abre`() = runTest {
        ip = null
        vm.abrirReparto()
        assertEquals(RepartoMostrado.Fallo("La tablet no tiene red: revisa el Wi-Fi"), vm.estado.value.reparto)
        assertEquals(0, reparto.abiertas)
    }

    @Test
    fun `puerto ocupado explica el fallo`() = runTest {
        reparto.fallo = BindException("Address already in use")
        vm.abrirReparto()
        assertEquals(
            RepartoMostrado.Fallo("No se ha podido abrir: reinicia la app e inténtalo otra vez"),
            vm.estado.value.reparto,
        )
    }

    @Test
    fun `cerrar a mano cierra el servidor y no deja la caducidad viva`() = runTest {
        vm.abrirReparto()
        vm.cerrarReparto()
        assertEquals(1, reparto.cerradas)
        assertNull(vm.estado.value.reparto)
        // Pasado el plazo no se vuelve a cerrar: la corrutina de caducidad se canceló.
        advanceTimeBy(VENTANA_REPARTO_MS * 2)
        runCurrent()
        assertEquals(1, reparto.cerradas)
    }

    @Test
    fun `se puede volver a abrir`() = runTest {
        vm.abrirReparto()
        vm.cerrarReparto()
        vm.abrirReparto()
        assertTrue(vm.estado.value.reparto is RepartoMostrado.Abierto)
        assertEquals(2, reparto.abiertas)
        // El plazo de la segunda apertura es el suyo, no el de la primera.
        advanceTimeBy(VENTANA_REPARTO_MS)
        runCurrent()
        assertEquals(2, reparto.cerradas)
        assertNull(vm.estado.value.reparto)
    }

    @Test
    fun `reintentar tras un fallo abre`() = runTest {
        ip = null
        vm.abrirReparto()
        ip = "192.168.1.50"
        vm.abrirReparto()
        assertTrue(vm.estado.value.reparto is RepartoMostrado.Abierto)
    }

    @Test
    fun `volver a pedir con el reparto abierto no lo reabre`() = runTest {
        vm.abrirReparto()
        vm.abrirReparto()
        assertEquals(1, reparto.abiertas)
    }
}
