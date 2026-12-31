package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val WEB = "https://www.ejemplo.es/carta/"

@OptIn(ExperimentalCoroutinesApi::class)
class CasosWebTest {

    private val e = Escenario()
    private val almacen = FakeAlmacenConfigWeb()
    private val cartero = FakeCartero { e.reloj.ts }
    private val publicador = PublicadorCarta(ArmarCartaPublica(e.catalogo, e.calendario, e.agotados, e.ofertas, e.reloj, e.zona), almacen, cartero, e.reloj)
    private val direcciones = DireccionesWeb(ModoPruebasTarjeta(e.ajustes, false)) { true }
    private val activar = ActivarCartaWeb(e.tx, almacen, direcciones, publicador, e.sesion, e.auditoria, e.reloj, e.ids)
    private val dejar = DejarDeEnviarCarta(e.tx, almacen, e.sesion, e.auditoria, e.reloj, e.ids)
    private val ahora = EnviarCartaAhora(almacen, publicador, e.sesion)

    private fun TestScope.enMarcha() {
        backgroundScope.launch { publicador.mantener { throw it } }
        runCurrent()
    }

    private fun apuntes() = e.auditoria.eventos.filter { it.tipo == TipoEvento.AJUSTE_CAMBIADO }

    @Test
    fun `solo el encargado`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { activar(WEB, CLAVE_WEB) }
        esperaError<ErrorCuenta.SinPermiso> { dejar() }
        esperaError<ErrorCuenta.SinPermiso> { ahora() }
        assertEquals(ConfigWeb(), almacen.flujo.value)
    }

    @Test
    fun `activar guarda la dirección y la clave limpias, y se apunta sin ellas`() = runTest {
        e.sesion.abrir()
        activar(" www.ejemplo.es/carta ", CLAVE_WEB.chunked(4).joinToString(" ").lowercase())
        assertEquals(ConfigWeb(true, WEB), almacen.flujo.value)
        assertEquals(CLAVE_WEB, almacen.claveGuardada)
        val ev = apuntes().single()
        assertEquals(TipoEntidad.AJUSTE to Ajuste.CARTA_WEB, ev.tipoEntidad to ev.entidadId)
        assertEquals(mapOf("antes" to "desactivada", "despues" to "activada", "direccion" to WEB), ev.datos)
        // Corregir la clave con la carta ya activada no es otra activación.
        activar(WEB, OTRA_CLAVE_WEB)
        assertEquals(1, apuntes().size)
        assertEquals(OTRA_CLAVE_WEB, almacen.claveGuardada)
    }

    @Test
    fun `lo mal escrito se dice campo a campo, sin repetir la clave`() = runTest {
        e.sesion.abrir()
        val mala = CLAVE_WEB.dropLast(1) + "8"
        val error = esperaError<ErrorCuenta.DatosNoValidos> { activar("http://ejemplo.es", mala) }
        assertEquals(listOf("direccion", "clave"), error.errores.map { it.campo })
        assertFalse(mala in error.toString() + error.errores)
        // Sin clave escrita vale la guardada, si la hay y sirve.
        assertEquals(listOf("clave"), esperaError<ErrorCuenta.DatosNoValidos> { activar(WEB) }.errores.map { it.campo })
        almacen.claveGuardada = CLAVE_WEB
        activar(WEB)
        assertTrue(almacen.flujo.value.activa)
    }

    @Test
    fun `si la clave guardada no se puede leer, pide volver a escribirla`() = runTest {
        e.sesion.abrir()
        val roto = object : AlmacenConfigWeb by almacen {
            override suspend fun clave(): String? = throw ClaveNoLeida(IllegalStateException("el Keystore no contesta"))
        }
        val caso = ActivarCartaWeb(e.tx, roto, direcciones, publicador, e.sesion, e.auditoria, e.reloj, e.ids)
        val error = esperaError<ErrorCuenta.DatosNoValidos> { caso(WEB) }
        assertEquals(listOf("clave"), error.errores.map { it.campo })
        caso(WEB, CLAVE_WEB)
        assertTrue(almacen.flujo.value.activa)
    }

    @Test
    fun `dejar de enviar queda pendiente hasta que la web lo sabe`() = runTest {
        e.sesion.abrir()
        dejar()
        assertEquals("sin activar no hay nada que apagar", ConfigWeb(), almacen.flujo.value)
        assertTrue(apuntes().isEmpty())
        activar(WEB, CLAVE_WEB)
        dejar()
        assertEquals(ConfigWeb(false, WEB, apagadaPendiente = true), almacen.flujo.value)
        assertEquals(mapOf("antes" to "activada", "despues" to "desactivada", "direccion" to WEB), apuntes().last().datos)
        assertEquals(CLAVE_WEB, almacen.claveGuardada)
        dejar()
        assertEquals(2, apuntes().size)
        // Volver a activar quita la apagada pendiente.
        activar(WEB)
        assertEquals(ConfigWeb(true, WEB), almacen.flujo.value)
    }

    @Test
    fun `con la carta activada no se cambia de web`() = runTest {
        e.sesion.abrir()
        activar(WEB, CLAVE_WEB)
        esperaError<ErrorCuenta.TransicionInvalida> { activar("https://otra.ejemplo.es/", OTRA_CLAVE_WEB) }
        esperaError<ErrorCuenta.TransicionInvalida> { activar("https://otra.ejemplo.es/", OTRA_CLAVE_WEB, sinAvisarALaAnterior = true) }
        assertEquals(ConfigWeb(true, WEB), almacen.flujo.value)
        assertEquals(CLAVE_WEB, almacen.claveGuardada)
        assertEquals(1, apuntes().size)
    }

    @Test
    fun `con una apagada sin entregar, otra web pide confirmación y la misma no`() = runTest {
        e.sesion.abrir()
        activar(WEB, CLAVE_WEB)
        almacen.ultimo = e.reloj.ts
        dejar()
        val pendiente = almacen.flujo.value
        esperaError<WebAnteriorSinAvisar> { activar("https://otra.ejemplo.es/", OTRA_CLAVE_WEB) }
        assertEquals(pendiente, almacen.flujo.value)
        assertEquals(2, apuntes().size)
        activar(WEB)
        dejar()
        activar("https://otra.ejemplo.es/", OTRA_CLAVE_WEB, sinAvisarALaAnterior = true)
        assertEquals(ConfigWeb(true, "https://otra.ejemplo.es/"), almacen.flujo.value)
    }

    @Test
    fun `una web que nunca ha recibido nada se cambia sin confirmar`() = runTest {
        e.sesion.abrir()
        activar(WEB, CLAVE_WEB)
        dejar()
        activar("https://otra.ejemplo.es/", OTRA_CLAVE_WEB)
        assertEquals(ConfigWeb(true, "https://otra.ejemplo.es/"), almacen.flujo.value)
    }

    @Test
    fun `la clave nueva pone otra vez en marcha un envío parado`() = runTest {
        e.sesion.abrir()
        cartero.siempre = ResultadoEnvio.ClaveMala
        activar(WEB, CLAVE_WEB)
        enMarcha()
        assertEquals(1, cartero.envios.size)
        cartero.siempre = ResultadoEnvio.Ok
        activar(WEB, OTRA_CLAVE_WEB)
        runCurrent()
        assertEquals(2, cartero.envios.size)
        assertEquals(null, publicador.estado.value.fallo)
    }

    @Test
    fun `enviar ahora necesita la carta activada o una apagada pendiente`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.TransicionInvalida> { ahora() }
        activar(WEB, CLAVE_WEB)
        enMarcha()
        assertEquals(RespuestaEnvio.Contestada(EstadoWeb(SituacionWeb.ENVIANDO, e.reloj.ts)), ahora())
        assertEquals(2, cartero.envios.size)
    }
}
