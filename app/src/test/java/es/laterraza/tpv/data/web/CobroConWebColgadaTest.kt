package es.laterraza.tpv.data.web

import android.app.Application
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeCodificador
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakePrinterPort
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.application.web.ArmarCartaPublica
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.Cartero
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.application.web.PublicadorCarta
import es.laterraza.tpv.application.web.ResultadoEnvio
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomOfertasRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.money.Cents
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Con la base de verdad y la web colgada de verdad: el envío tiene parado un hilo entero. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CobroConWebColgadaTest {

    @Test
    fun `con el hilo del envío parado se cobra y se imprime`() = runBlocking<Unit> {
        val db = baseEnMemoria()
        val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val enviando = CountDownLatch(1)
        val soltar = CountDownLatch(1)
        try {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
            val reloj = FakeReloj(Ejemplos.T0)
            val zona = RelojDelSistema.ZONA_BAR
            val ids = FakeIds()
            val actor = Ejemplos.ACTOR
            val quien = QuienOpera { actor }
            val tx = RoomTransaccion(db)
            val turnos = RoomTurnosRepository(db)
            val ajustes = RoomAjustesRepository(db)
            val cuentas = RoomOrderRepository(db, reloj)
            val auditoria = RoomAuditLog(db)
            val intentos = RoomIntentosCobroRepository(db)
            val ventas = RoomSaleRepository(db)
            val emisores = RoomEmisorRepository(db)
            val trabajos = RoomPrintJobRepository(db)
            val impresoras = RoomPrinterRepository(db)
            val catalogo = RoomCatalogRepository(db)
            val papel = FakePrinterPort()
            AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)(Cents.of(100), null)
            impresoras.insertar(Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0))
            ajustes.guardar(Ajuste.IMPRESORA_CAJA, "imp-caja")
            cuentas.insertar(
                Cuenta.deMesa("cuenta-1", Ejemplos.I1, 2, reloj.ts, actor)
                    .copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA, cantidad = 2).copy(estado = EstadoLinea.SERVIDA))),
            )

            val cartero = object : Cartero {
                override suspend fun enviar(numero: Long, cuerpo: String): ResultadoEnvio {
                    enviando.countDown()
                    soltar.await()
                    return ResultadoEnvio.Ok
                }
            }
            val armar = ArmarCartaPublica(catalogo, RoomCalendarioRepository(db), RoomAgotadosRepository(db), RoomOfertasRepository(db), reloj, zona)
            val publicador = PublicadorCarta(armar, FakeAlmacenConfigWeb(ConfigWeb(true, "https://www.ejemplo.es/"), CLAVE_WEB), cartero, reloj)
            alcance.launch { publicador.mantener { } }
            assertTrue("el envío no ha empezado", enviando.await(20, TimeUnit.SECONDS))
            alcance.launch {
                ColaImpresion(
                    tx, trabajos, impresoras, catalogo, ajustes, cuentas, ventas, turnos, auditoria, emisores, RoomEmpleadosRepository(db),
                    RoomCuentasClienteRepository(db), RoomNumerosOperacionRepository(db), intentos, FakeCodificador(), papel, SaludImpresoras(), reloj, zona,
                ).arrancar()
            }
            val permiso = ExigirPermiso(AutorizarEncargado(FakeAlmacenPin(), SesionEncargado(reloj, actor), auditoria, reloj, ids), ajustes)
            val cobrar = CobrarEnEfectivo(
                tx, cuentas, ventas, emisores, trabajos, impresoras, ajustes, ExigirTurno(turnos, ajustes, reloj, zona), reloj, ids, quien, permiso, auditoria,
                DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids), ExigirSinCobroTarjeta(intentos),
            )
            // Aparte: si el cobro se quedase esperando, la prueba tiene que poder decirlo.
            val cobro = alcance.async { cobrar("cuenta-1", cuentas.cuenta("cuenta-1")!!.version, Cents(500)) }

            assertNotNull("el cobro espera a la web", withTimeoutOrNull(10_000) { cobro.await() })
            assertEquals(EstadoCuenta.COBRADA, cuentas.cuenta("cuenta-1")!!.estado)
            assertNotNull("el ticket espera a la web", withTimeoutOrNull(10_000) { while (papel.envios.isEmpty()) delay(20) })
            assertEquals("el envío sigue parado", 1L, soltar.count)
        } finally {
            soltar.countDown()
            alcance.cancel()
            db.close()
        }
    }
}
