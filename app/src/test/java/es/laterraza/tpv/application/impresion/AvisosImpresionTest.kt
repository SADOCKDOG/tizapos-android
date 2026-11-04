package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AvisosImpresionTest {

    private val e = Escenario()
    private val calculo = AvisosImpresion(e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir, e.reloj)

    private fun trabajo(id: String, estado: EstadoTrabajo, intentos: Int = 0, creado: Long = Ejemplos.T0) = TrabajoImpresion(
        id = id, tipo = TipoTrabajo.TICKET, origenId = "o-$id", puestoId = null, estado = estado, intentos = intentos,
        ultimoError = "No conecta", siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `observar da lo mismo que avisos directo`() = runTest {
        e.configurarCaja()
        e.salud.caer("imp-caja")
        val pendiente = trabajo("pj-1", EstadoTrabajo.PENDIENTE, intentos = 1)
        val fallido = trabajo("pj-2", EstadoTrabajo.FALLIDO, intentos = 3)
        e.trabajos.insertar(listOf(pendiente, fallido))

        val visto = calculo.observar(flowOf(Ejemplos.T0)).first()

        val caja = e.ajustes.observar(Ajuste.IMPRESORA_CAJA).first()
        val donde = e.sinImprimir.impresoraDe(listOf(pendiente, fallido), e.salud.caidas())
        val directo = avisos(
            e.impresoras.observar().first(), caja, e.catalogo.puestos(), e.salud.estado.value,
            listOf(pendiente to donde[pendiente.id]), listOf(fallido to donde[fallido.id]),
        )
        assertEquals(directo, visto)
        assertEquals(1, visto.impresoras.single().pendientes)
        assertEquals(1, visto.impresoras.single().fallidos)
        assertEquals(listOf("Caja no responde"), visto.bandas)
    }

    @Test
    fun `al cambiar de día deja de contar lo de ayer`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(listOf(trabajo("pj-1", EstadoTrabajo.FALLIDO, intentos = 3)))
        val manana = Ejemplos.T0 + 86_400_000L

        val visto = calculo.observar(flowOf(manana)).first()

        assertEquals(0, visto.impresoras.single().fallidos)
    }
}
