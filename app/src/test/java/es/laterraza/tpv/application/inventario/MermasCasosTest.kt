package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mermas automáticas al anular (spec §3.1): si el motivo dice que se gastó y el formato tiene escandallo, un
 * movimiento `MERMA` por producto de stock, en negativo y con el coste del momento, en la misma transacción que la
 * anulación.
 */
class MermasCasosTest {

    // Un camarero en la tablet: lo enviado pide el PIN del encargado.
    private val e = Escenario(quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)).apply {
        almacenPin.pin = PIN
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(300), null, activo = true, creadoTs = Ejemplos.T0))
            escandallos.guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200))))
        }
    }

    private fun mermas() = e.stock.guardados.filter { it.tipo == TipoMovimientoStock.MERMA }

    /** Una caña en la mesa I1, enviada y servida. */
    private suspend fun canaServida(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        c = e.enviar(c.id, c.version)
        return e.servir(c.id, c.version, c.lineas.single().id)
    }

    @Test
    fun `anular una caña servida que se gastó apunta su merma con el coste, el motivo y la mesa`() = runTest {
        val c = canaServida()
        val linea = c.lineas.single()
        assertEquals(EstadoLinea.SERVIDA, linea.estado)
        e.reloj.ts += 1_000

        e.anularLinea(c.id, c.version, linea.id, Ejemplos.ROTURA.id, nota = null, pin = PIN)

        val m = mermas().single()
        assertEquals(BARRIL, m.productoId)
        assertEquals(Milesimas(-200), m.cantidad)
        assertEquals(Cents(300), m.costeUnitario)
        assertEquals(MotivoMermaStock.ANULACION, m.motivoMerma)
        assertEquals(Ejemplos.ROTURA.id, m.motivoAnulacionId)
        assertEquals(c.id, m.cuentaId)
        assertEquals("Rotura o caída · I1", m.nota)
        assertEquals(e.reloj.ts, m.ts)
        assertEquals(e.jornada.de(e.reloj.ts), m.jornada)
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, m.porId)
        assertNull(m.motivo)
        assertNull(m.ventaId)
        assertEquals(Milesimas(-200), e.stock.existencias(BARRIL))
        // El coste del producto no cambia.
        assertEquals(Cents(300), e.stock.producto(BARRIL)!!.coste)
    }

    @Test
    fun `la merma de una anulación guarda el coste medio de antes, y el informe la valora con él`() = runTest {
        e.stock.conDosCompras(REFRESCO)
        e.escandallos.guardar(CANA, listOf(LineaEscandallo(REFRESCO, Milesimas(20_000))))
        val c = canaServida()
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)

        val m = mermas().single()
        assertEquals(Milesimas(-20_000), m.cantidad)
        assertEquals(Cents.of(1, 50), m.costeUnitario)
        val informe = e.comoEncargado { InformeDeMermas(e.stock, e.catalogo, e.sesion)(m.jornada, m.jornada) }
        assertEquals(Cents.of(30), informe.total)
    }

    @Test
    fun `la merma de algo que se limpia es la cantidad bruta, como en la venta`() = runTest {
        e.escandallos.guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(250), 800)))
        val c = canaServida()
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)
        assertEquals(Milesimas(-313), mermas().single().cantidad)
    }

    @Test
    fun `lo que no se gastó no apunta merma`() = runTest {
        val servida = canaServida()
        var c = e.anularLinea(servida.id, servida.version, servida.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = PIN)

        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        val pendiente = c.lineas.last()
        assertEquals(EstadoLinea.PENDIENTE, pendiente.estado)
        e.anularLinea(c.id, c.version, pendiente.id, Ejemplos.CAMBIO_DE_IDEA.id, nota = null, pin = null)

        assertTrue(e.stock.guardados.isEmpty())
    }

    @Test
    fun `un formato sin escandallo no apunta merma`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        c = e.enviar(c.id, c.version)
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)
        assertTrue(e.stock.guardados.isEmpty())
    }

    @Test
    fun `anular la cuenta suma las líneas gastadas en un solo movimiento por producto`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        c = e.enviar(c.id, c.version)
        for (l in c.lineas) c = e.servir(c.id, c.version, l.id)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        assertEquals(
            listOf(EstadoLinea.SERVIDA, EstadoLinea.SERVIDA, EstadoLinea.PENDIENTE),
            c.lineas.map { it.estado },
        )

        e.anularCuenta(c.id, c.version, Ejemplos.CAMBIO_DE_IDEA.id, nota = null, pin = PIN)

        val m = mermas().single()
        assertEquals(Milesimas(-400), m.cantidad)
        assertEquals(Cents(300), m.costeUnitario)
        assertEquals(Ejemplos.CAMBIO_DE_IDEA.id, m.motivoAnulacionId)
        assertEquals(c.id, m.cuentaId)
        assertEquals("El cliente cambió de idea · I1", m.nota)
    }

    @Test
    fun `en barra la nota dice Barra y nunca el nombre del cliente`() = runTest {
        var c = e.abrirBarra("Lola")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        c = e.enviar(c.id, c.version)
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)

        val m = mermas().single()
        assertEquals("Rotura o caída · Barra", m.nota)
        assertFalse(m.nota!!.contains("Lola"))
    }

    @Test
    fun `al anular una cuenta de barra con nombre la nota dice Barra y nunca el nombre del cliente`() = runTest {
        var c = e.abrirBarra("Lola")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, CANA)
        c = e.enviar(c.id, c.version)
        e.anularCuenta(c.id, c.version, Ejemplos.ROTURA.id, nota = null, pin = PIN)

        val m = mermas().single()
        assertEquals(c.id, m.cuentaId)
        assertEquals("Rotura o caída · Barra", m.nota)
        assertFalse(m.nota!!.contains("Lola"))
    }

    @Test
    fun `una anulación que falla por la versión o por el PIN no deja merma`() = runTest {
        val c = canaServida()
        val linea = c.lineas.single().id
        assertTrue(runCatching { e.anularLinea(c.id, c.version - 1, linea, Ejemplos.ROTURA.id, null, pin = PIN) }.isFailure)
        esperaError<ErrorCuenta.PinNecesario> { e.anularLinea(c.id, c.version, linea, Ejemplos.ROTURA.id, null, pin = null) }
        esperaError<ErrorCuenta.PinNecesario> { e.anularCuenta(c.id, c.version, Ejemplos.ROTURA.id, null, pin = null) }
        assertEquals(emptyList<MovimientoStock>(), e.stock.guardados)
        assertEquals(EstadoLinea.SERVIDA, e.cuenta(c.id).lineas.single().estado)
    }

    @Test
    fun `si la anulación falla después de apuntar la merma no queda ningún movimiento`() = runTest {
        val c = canaServida()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = AnularLinea(e.editor, e.catalogo, falla, e.reloj, e.ids, e.quien, e.exigirPermiso, e.jornada, e.mermaDeAnulacion)
        assertTrue(runCatching { caso(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, null, pin = PIN) }.isFailure)
        assertEquals(emptyList<MovimientoStock>(), e.stock.guardados)
        assertEquals(EstadoLinea.SERVIDA, e.cuenta(c.id).lineas.single().estado)
    }

    @Test
    fun `un ingrediente de baja se apunta igual`() = runTest {
        val c = canaServida()
        e.stock.actualizar(e.stock.producto(BARRIL)!!.copy(activo = false))
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)
        assertEquals(Milesimas(-200), mermas().single().cantidad)
    }

    @Test
    fun `vale el escandallo del momento de anular`() = runTest {
        val c = canaServida()
        e.escandallos.guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(250))))
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ROTURA.id, nota = null, pin = PIN)
        assertEquals(Milesimas(-250), mermas().single().cantidad)
    }

    private companion object {
        const val PIN = "1234"
        const val CANA = "fmt-cana"
        const val BARRIL = "stk-barril"
        const val REFRESCO = "stk-refresco"
    }
}
