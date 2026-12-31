package es.laterraza.tpv.ui.core.cobro

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.tarjeta.COBRO_NO_ENVIADO
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.application.tarjeta.RespuestaFake
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Con el hilo principal sin adelantarse, como en la tablet: del segundo intento solo se llega a ver el final. */
@OptIn(ExperimentalCoroutinesApi::class)
class CobroViewModelAvisosTest {

    private val tiempo = TestCoroutineScheduler()

    @get:Rule
    val main = ReglaMain(StandardTestDispatcher(tiempo))

    @Test
    fun `un cobro que no llega a empezar no deja la denegada de antes`() {
        val e = Escenario()
        val fake = FakeCardPayment()
        val alcance = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(tiempo))
        val id = runBlocking {
            e.abrirCaja()
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version).id
        }
        val vm = CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual, e.cobrosTarjeta(fake, alcance), e.resolverCobroTarjeta)
        vm.abrir(id)
        tiempo.runCurrent()
        fake.programarCharge(
            RespuestaFake.Resultado(ChargeResult.Declined(null, "Fondos insuficientes")),
            RespuestaFake.Resultado(ChargeResult.Declined(null, COBRO_NO_ENVIADO + "el datáfono no responde.")),
        )
        vm.cobrarConDatafono()
        tiempo.runCurrent()
        assertEquals("Tarjeta denegada", vm.avisoTarjeta.value?.titulo)
        vm.cobrarConDatafono()
        tiempo.runCurrent()
        assertNotNull(vm.sinEmpezar.value)
        assertNull(vm.avisoTarjeta.value)
        alcance.cancel()
    }
}
