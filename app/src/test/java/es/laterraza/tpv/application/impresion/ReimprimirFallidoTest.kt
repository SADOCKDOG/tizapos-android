package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReimprimirFallidoTest {

    private val e = Escenario()

    private fun t(id: String, tipo: TipoTrabajo, estado: EstadoTrabajo = EstadoTrabajo.FALLIDO, creado: Long = Ejemplos.T0) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = "o-$id", puestoId = null, estado = estado,
            intentos = 3, desviado = true, ultimoError = "No conecta",
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    @Test
    fun `un fallido vuelve a la cola desde cero sin crear otro`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.TICKET)))
        e.reloj.ts = Ejemplos.T0 + 60_000
        e.reimprimirFallido("pj-1")
        val r = e.trabajos.flujo.value.single()
        assertEquals(EstadoTrabajo.PENDIENTE, r.estado)
        assertEquals(0, r.intentos)
        assertFalse(r.desviado)
        assertEquals(Ejemplos.T0 + 60_000, r.siguienteIntentoTs)
        assertEquals(Ejemplos.T0, r.creadoTs)
    }

    @Test
    fun `el cajón no se reimprime`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.CAJON)))
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirFallido("pj-1") }
        assertEquals(CAJON_NO_SE_REIMPRIME, err.message)
        assertEquals(EstadoTrabajo.FALLIDO, e.trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `lo que ya no está fallido o no existe avisa`() = runTest {
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.TICKET, EstadoTrabajo.IMPRESO)))
        assertEquals(YA_NO_ESTA_SIN_IMPRIMIR, esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirFallido("pj-1") }.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirFallido("pj-x") }
    }

    @Test
    fun `de una impresora reencola sus fallidos de hoy salvo el cajón`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(
            listOf(
                t("pj-1", TipoTrabajo.TICKET),
                t("pj-2", TipoTrabajo.CAJON),
                t("pj-3", TipoTrabajo.PRECUENTA),
                t("pj-ayer", TipoTrabajo.TICKET, creado = Ejemplos.T0 - 86_400_000L),
            ),
        )
        assertEquals(2, e.reimprimirFallido.deImpresora("imp-caja", emptySet()))
        val estados = e.trabajos.flujo.value.associate { it.id to it.estado }
        assertEquals(EstadoTrabajo.PENDIENTE, estados["pj-1"])
        assertEquals(EstadoTrabajo.FALLIDO, estados["pj-2"])
        assertEquals(EstadoTrabajo.PENDIENTE, estados["pj-3"])
        assertEquals(EstadoTrabajo.FALLIDO, estados["pj-ayer"])
        assertEquals(0, e.reimprimirFallido.deImpresora("imp-cocina", emptySet()))
    }

    @Test
    fun `de una impresora no reencola lo que salió entre la lectura y la transacción`() = runTest {
        e.configurarCaja()
        e.trabajos.insertar(listOf(t("pj-1", TipoTrabajo.TICKET), t("pj-2", TipoTrabajo.PRECUENTA)))
        val cambiante = object : Transaccion {
            override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
                e.trabajos.actualizar(e.trabajos.trabajo("pj-1").impreso("imp-caja", Ejemplos.T0 + 1))
                return bloque()
            }
        }
        val caso = ReimprimirFallido(cambiante, e.trabajos, e.sinImprimir, e.reloj)
        assertEquals(1, caso.deImpresora("imp-caja", emptySet()))
        assertEquals(EstadoTrabajo.IMPRESO, e.trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.trabajo("pj-2").estado)
    }
}
