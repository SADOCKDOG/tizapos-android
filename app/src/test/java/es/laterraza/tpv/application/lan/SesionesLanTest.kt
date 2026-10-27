package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SesionesLanTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val autenticar = AutenticarDispositivo(e.dispositivos, e.reloj)
    private val abrir = AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids)
    private val validar = ValidarSesion(e.sesionesLan, e.empleados, e.reloj)
    private val cerrar = CerrarSesionEmpleado(e.sesionesLan)

    private suspend fun movil(): Dispositivo =
        Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0).also { e.dispositivos.insertar(it, sha256("token-1")) }

    @Test
    fun `el token identifica al dispositivo y apunta el contacto`() = runTest {
        movil()
        e.reloj.ts = Ejemplos.T0 + 120_000
        assertEquals("dev-1", autenticar("token-1").id)
        assertEquals(Ejemplos.T0 + 120_000, e.dispositivos.dispositivo("dev-1")!!.ultimoContactoTs)
        esperaError<ErrorLan.DispositivoRevocado> { autenticar("otro") }
        esperaError<ErrorLan.DispositivoRevocado> { autenticar(null) }
    }

    @Test
    fun `un dispositivo revocado no entra`() = runTest {
        val d = movil()
        e.dispositivos.actualizar(d.copy(revocadoTs = Ejemplos.T0 + 1))
        val err = esperaError<ErrorLan.DispositivoRevocado> { autenticar("token-1") }
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", err.message)
    }

    @Test
    fun `sesión con el PIN del camarero, válida 12 horas`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        assertEquals(paco, s.empleadoId)
        assertEquals(Ejemplos.T0 + DURACION_SESION_MS, s.expiraTs)
        assertEquals(s, validar(d, s.token))
        e.reloj.ts = s.expiraTs
        val caducada = esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
        assertEquals("La sesión ha caducado: vuelve a meter el PIN", caducada.message)
    }

    @Test
    fun `PIN malo cuenta y a los 5 fallos bloquea`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { abrir(d, paco, "9999") } }
        esperaError<ErrorCuenta.PinBloqueado> { abrir(d, paco, "9999") }
        esperaError<ErrorCuenta.PinBloqueado> { abrir(d, paco, "1234") }
        assertEquals(5, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_PIN_FALLIDO })
        e.reloj.ts = Ejemplos.T0 + 60_000
        abrir(d, paco, "1234")
    }

    @Test
    fun `el encargado entra con su PIN de siempre`() = runTest {
        val d = movil()
        e.almacenPin.pin = "1234"
        assertEquals("emp-encargado", abrir(d, "emp-encargado", "1234").empleadoId)
        esperaError<ErrorCuenta.PinIncorrecto> { abrir(d, "emp-encargado", "9999") }
    }

    @Test
    fun `de baja o genérico no entra, y la baja corta la sesión`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        e.personal.baja(paco)
        esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
        esperaError<ErrorCuenta.NoEncontrado> { abrir(d, paco, "1234") }
        esperaError<ErrorCuenta.NoEncontrado> { abrir(d, "emp-camarero", "1234") }
    }

    @Test
    fun `la sesión es de su dispositivo y se puede cerrar`() = runTest {
        val d = movil()
        val otro = Dispositivo("dev-2", "Otro", "emp-encargado", Ejemplos.T0)
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        esperaError<ErrorLan.SesionCaducada> { validar(otro, s.token) }
        cerrar(otro, s.token)
        validar(d, s.token) // El otro móvil no la cierra.
        cerrar(d, s.token)
        esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
    }
}
