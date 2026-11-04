package es.laterraza.tpv.ui.comandera

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.ImpresorasDto
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.aDto
import es.laterraza.tpv.data.lan.cliente.AlmacenBorradores
import es.laterraza.tpv.data.lan.cliente.Borrador
import es.laterraza.tpv.data.lan.cliente.CartaRespuesta
import es.laterraza.tpv.data.lan.cliente.LineaGuardada
import es.laterraza.tpv.data.lan.cliente.PuertoCuentaRemoto
import es.laterraza.tpv.data.lan.cliente.PuertoSalaRemoto
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.SesionRemota
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import es.laterraza.tpv.ui.core.sala.SalaViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El camino más normal de un borrador perdido: el camarero está en la Sala y la mesa se cobra en la caja.
 * Con las piezas de verdad y solo la caja simulada, armadas como en `MainActivity` y `ComanderaRaiz`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BorradorCerradoEnSalaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    @get:Rule(order = 3)
    val carpeta = TemporaryFolder()

    private val e = Escenario()
    private val alcance = CoroutineScope(Dispatchers.Unconfined)

    @After
    fun cerrar() = alcance.cancel()

    private inner class CajaFalsa : ServicioComandera {
        override suspend fun sala(s: SesionDto): SalaDto =
            e.catalogo.observarSala().first().aDto(e.cuentas.abiertas(), e.catalogo.pases(), e.catalogo.motivosAnulacion())
        override suspend fun cuenta(s: SesionDto, id: String): CuentaDto = e.cuenta(id).aDto()
        override fun eventos(s: SesionDto): Flow<EventoLan> = emptyFlow()
        override fun dispositivoId() = "dev-1"
        override fun emparejada() = true
        override fun huellaGuardada(): String? = null
        override fun direccionGuardada(): Pair<String, Int>? = null
        override suspend fun probarDireccion(host: String, puerto: Int) = false
        override suspend fun cambiarDireccion(host: String, puerto: Int) = Unit
        override fun olvidar() = Unit
        override suspend fun cerrarSesion(sesion: SesionDto) = Unit
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String = error("no se usa")
        override suspend fun huellaDe(host: String, puerto: Int): String = error("no se usa")
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String = error("no se usa")
        override suspend fun empleados(): EmpleadosDto = error("no se usa")
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = error("no se usa")
        override suspend fun comprobar(sesion: SesionDto): YoDto = error("no se usa")
        override suspend fun impresoras(s: SesionDto): ImpresorasDto = error("no se usa")
        override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta = error("no se usa")
        override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto = error("no se usa")
        override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto = error("no se usa")
        override suspend fun abrirBarra(s: SesionDto, nombre: String, id: String?): CuentaDto = error("no se usa")
        override suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto = error("no se usa")
        override suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto = error("no se usa")
        override suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto = error("no se usa")
        override suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no se usa")
        override suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto = error("no se usa")
        override suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no se usa")
        override suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean) = error("no se usa")
    }

    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos
        override fun descifrar(datos: ByteArray) = datos
    }

    @Test
    fun `la mesa cobrada en la caja avisa en la Sala de lo que no se envió`() {
        val aviso = "Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado"
        val borradores = AlmacenBorradores(carpeta.root, cifrador) { e.reloj.ts }
        val c = runBlocking { e.abrirMesa(Ejemplos.I1.id, 2) }
        borradores.guardar(Borrador(c.id, listOf(LineaGuardada("l-1", Ejemplos.CANA.id, "fmt-cana", 1, ts = e.reloj.ts)), e.reloj.ts))
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to c.copy(estado = EstadoCuenta.COBRADA))

        val sr = SesionRemota(CajaFalsa(), { SesionDto("tok-s", "emp-paco", "Paco", Long.MAX_VALUE) }, Dispatchers.Unconfined) { }
        val puerto = PuertoCuentaRemoto(sr, borradores, alcance, { e.reloj.ts }, { "id" }, Dispatchers.Unconfined)
        val cuenta = CuentaViewModel(puerto)
        val sala = SalaViewModel(PuertoSalaRemoto(sr, alcance, alLeerAbiertas = puerto::conciliarBorradores), extras = null)

        compose.setContent {
            val avisos = remember { SnackbarHostState() }
            MostrarMensaje(cuenta, avisos)
            Scaffold(snackbarHost = { SnackbarHost(avisos) }) { relleno ->
                Box(Modifier.padding(relleno)) {
                    SalaMovil(sala, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {})
                }
            }
        }

        compose.waitUntil(5_000) { compose.onAllNodesWithText(aviso).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cerrar sesión").assertExists()
    }
}
