package es.laterraza.tpv.ui.core.avisos

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AvisosImpresionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val reintentadas = mutableListOf<String>()

    private val vm by lazy {
        AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            { reintentadas += it }, e.reimprimirFallido, flowOf(Ejemplos.T0), e.reloj,
        )
    }

    private fun fallido(id: String, tipo: TipoTrabajo) = TrabajoImpresion(
        id = id, tipo = tipo, origenId = "o-$id", puestoId = null, estado = EstadoTrabajo.FALLIDO, intentos = 3,
        ultimoError = "No conecta", siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `sigue la salud de la caja y saca la banda`() = runTest {
        e.configurarCaja()
        assertEquals(listOf("Lista"), vm.estado.value.impresoras.map { it.texto })
        e.salud.caer("imp-caja")
        assertEquals("Sin respuesta", vm.estado.value.impresoras.single().texto)
        assertEquals(listOf("Caja no responde"), vm.estado.value.bandas)
    }

    @Test
    fun `cuenta los fallidos de hoy y los reimprime`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(listOf(fallido("pj-1", TipoTrabajo.TICKET), fallido("pj-2", TipoTrabajo.CAJON)))
        assertEquals("1 sin imprimir", vm.estado.value.impresoras.single().texto)
        vm.reimprimirFallidos("imp-caja")
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.FALLIDO, e.trabajos.trabajo("pj-2").estado)
        assertEquals("1 enviado otra vez", vm.mensaje.value)
        // Reencolado desde cero: ni intentos ni error, así que el chip vuelve a «Lista».
        assertEquals("Lista", vm.estado.value.impresoras.single().texto)
    }

    @Test
    fun `reintentar ahora llama a la cola`() = runTest {
        e.configurarCaja()
        vm.reintentarAhora("imp-caja")
        assertEquals(listOf("imp-caja"), reintentadas)
    }
}
