package es.laterraza.tpv.application.impresion

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ConsultarSinImprimirTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val dia = 86_400_000L
    private val hoy = Ejemplos.T0 - Ejemplos.T0 % dia

    private fun t(id: String, tipo: TipoTrabajo, origen: String, creado: Long = Ejemplos.T0, puestoId: String? = null, copia: Boolean = false) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = origen, puestoId = puestoId, esCopia = copia,
            estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta",
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    @Test
    fun `del día solo los fallidos de hoy, por hora`() = runTest {
        e.trabajos.insertar(
            listOf(
                t("pj-ayer", TipoTrabajo.CAJON, "ev-0", hoy - 1),
                t("pj-2", TipoTrabajo.CAJON, "ev-2", Ejemplos.T0 + 5),
                t("pj-1", TipoTrabajo.CAJON, "ev-1", hoy),
                TrabajoImpresion.deCaja("pj-p", TipoTrabajo.CAJON, "ev-3", Ejemplos.T0, Ejemplos.ACTOR.empleadoId),
                t("pj-manana", TipoTrabajo.CAJON, "ev-4", hoy + dia),
            ),
        )
        assertEquals(listOf("pj-1", "pj-2"), e.sinImprimir.delDia().map { it.id })
    }

    @Test
    fun `describe cada tipo y dice a qué impresora iba`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        // Al cobrar, la I1 queda libre: se abre otra cuenta para la precuenta.
        val otra = e.abrirMesa(Ejemplos.I1.id, comensales = 1)
        e.trabajos.datos["c1"] = DatosComanda(TipoComanda.COMANDA, "Cocina", 3, Ejemplos.T0, mesa = "4", lineas = emptyList())
        e.trabajos.datos["c2"] = DatosComanda(TipoComanda.ANULACION, "Cocina", 4, Ejemplos.T0, etiqueta = "Juan", lineas = emptyList())
        e.trabajos.datos["c3"] = DatosComanda(TipoComanda.COMANDA, "Barra", 5, Ejemplos.T0, lineas = emptyList())
        val lista = listOf(
            t("pj-1", TipoTrabajo.COMANDA, "c1", puestoId = Ejemplos.COCINA.id),
            t("pj-2", TipoTrabajo.ANULACION, "c2", puestoId = Ejemplos.COCINA.id),
            t("pj-3", TipoTrabajo.COMANDA, "c3", puestoId = Ejemplos.PUESTO_BARRA.id),
            t("pj-4", TipoTrabajo.COMANDA, "c-x", puestoId = Ejemplos.COCINA.id),
            t("pj-5", TipoTrabajo.TICKET, venta.id),
            t("pj-6", TipoTrabajo.TICKET, venta.id, copia = true),
            t("pj-7", TipoTrabajo.PRECUENTA, otra.id),
            t("pj-8", TipoTrabajo.CAJON, "ev-1"),
            t("pj-9", TipoTrabajo.PRUEBA, "imp-caja"),
        )
        val s = e.sinImprimir.describir(lista)
        assertEquals(
            listOf(
                "Comanda · Mesa 4 · Cocina",
                "Anulación · Barra · Juan · Cocina",
                "Comanda · Barra · Barra",
                "Comanda",
                "Ticket T-000001",
                "Ticket T-000001 (copia)",
                "Precuenta · ${tituloCuenta(e.cuenta(otra.id))}",
                "Cajón",
                "Prueba",
            ),
            s.map { it.que },
        )
        // Los puestos de Ejemplos no tienen impresora: todo va a la de caja.
        assertEquals(List(9) { "imp-caja" }, s.map { it.impresoraId })
        assertEquals(lista, s.map { it.trabajo })
    }

    @Test
    fun `un justificante se describe con su número`() = runTest {
        e.configurarCaja()
        val datos = es.laterraza.tpv.domain.impresion.DatosJustificante(
            numero = 12, ts = Ejemplos.T0, cliente = "Paco", importe = Cents.of(1),
            forma = es.laterraza.tpv.domain.venta.MetodoPago.TARJETA_MANUAL, entregado = null,
            saldoPendiente = Cents.ZERO, cobradoPor = "Encargado",
        )
        val lista = listOf(
            t("pj-1", TipoTrabajo.JUSTIFICANTE, "mov-1").copy(textoExtra = datos.comoTexto()),
            t("pj-2", TipoTrabajo.JUSTIFICANTE, "mov-1", copia = true).copy(textoExtra = datos.comoTexto()),
            t("pj-3", TipoTrabajo.JUSTIFICANTE, "mov-2"),
        )
        val s = e.sinImprimir.describir(lista)
        assertEquals(listOf("Justificante P-000012", "Justificante P-000012 (copia)", "Justificante"), s.map { it.que })
        assertEquals(List(3) { "imp-caja" }, s.map { it.impresoraId })
    }

    @Test
    fun `sin impresora de caja no hay a dónde`() = runTest {
        val d = e.sinImprimir.impresoraDe(listOf(t("pj-1", TipoTrabajo.TICKET, "v-1")))
        assertEquals(mapOf("pj-1" to null), d)
    }
}
