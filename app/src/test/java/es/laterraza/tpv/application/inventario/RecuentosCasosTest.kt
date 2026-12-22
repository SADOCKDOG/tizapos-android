package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recuentos del almacén (spec §4): abrir, anotar a ciegas, descartar, ver diferencias y confirmar. */
class RecuentosCasosTest {

    private val e = Escenario().apply {
        runBlocking {
            // Cerveza: 28,8 L a 3,00 €/L. Harina: 10 kg a 1,20 €/kg. Sal: 5 ud a 0,50 €/ud.
            producto(BARRIL, "Cerveza barril", UnidadStock.L, 300, 28_800)
            producto(HARINA, "Harina", UnidadStock.KG, 120, 10_000)
            producto(SAL, "Sal", UnidadStock.UD, 50, 5_000)
        }
    }

    private suspend fun Escenario.producto(id: String, nombre: String, unidad: UnidadStock, coste: Long, inicial: Long) {
        stock.insertar(ProductoStock(id, nombre, unidad, Cents(coste), null, activo = true, creadoTs = Ejemplos.T0))
        stock.insertarMovimiento(
            MovimientoStock(
                "ini-$id", id, Ejemplos.T0, Ejemplos.T0.let { jornada.de(it) }, TipoMovimientoStock.INICIAL, Milesimas(inicial),
                Cents(coste), motivo = null, nota = null, porId = ENCARGADO_ID,
            ),
        )
    }

    private inner class Casos(repo: RecuentosRepository = e.recuentos, auditoria: AuditLog = e.auditoria) {
        val abrir = AbrirRecuento(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val anotar = AnotarRecuento(e.tx, repo, e.stock, e.sesion, e.reloj)
        val descartar = DescartarRecuento(e.tx, repo, e.sesion, auditoria, e.reloj, e.ids)
        val diferencias = DiferenciasRecuento(repo, e.stock, e.cuentas, e.sesion)
        val confirmar = ConfirmarRecuento(e.tx, repo, e.stock, e.cuentas, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val consultar = ConsultarRecuentos(repo, e.sesion)
    }

    private val c = Casos()

    private fun eventos(tipo: String) = e.auditoria.eventos.filter { it.tipo == tipo }

    private fun recuentosEnLibro() = e.stock.guardados.filter { it.tipo == TipoMovimientoStock.RECUENTO }

    private suspend fun abrir() = e.comoEncargado { c.abrir() }

    private suspend fun anotar(recuentoId: String, productoId: String, cantidad: Long?) =
        e.comoEncargado { c.anotar(recuentoId, productoId, cantidad?.let { Milesimas(it) }) }

    /** Un movimiento del libro posterior al instante actual (una venta, por ejemplo). */
    private suspend fun venta(productoId: String, cantidad: Long, ts: Long) {
        e.stock.insertarMovimiento(
            MovimientoStock(
                "venta-$productoId-$ts", productoId, ts, e.jornada.de(ts), TipoMovimientoStock.VENTA, Milesimas(-cantidad), null,
                motivo = null, nota = null, porId = ENCARGADO_ID, ventaId = "v-$ts",
            ),
        )
    }

    // --- Abrir ---

    @Test
    fun `abrir dos veces da el mismo recuento y solo apunta el primero`() = runTest {
        val a = abrir()
        val b = abrir()
        assertEquals(a.id, b.id)
        assertEquals(EstadoRecuento.ABIERTO, a.estado)
        assertEquals(e.reloj.ts, a.empezadoTs)
        assertEquals(ENCARGADO_ID, a.empezadoPor)
        assertNull(a.cerradoTs)
        assertEquals(e.jornada.de(e.reloj.ts), a.jornada)
        val ev = eventos(TipoEvento.STOCK_RECUENTO_ABIERTO).single()
        assertEquals(TipoEntidad.RECUENTO, ev.tipoEntidad)
        assertEquals(a.id, ev.entidadId)
    }

    @Test
    fun `tras confirmar, abrir crea otro recuento`() = runTest {
        val a = abrir()
        e.comoEncargado { c.confirmar(a.id) }
        val b = abrir()
        assertNotEquals(a.id, b.id)
        assertEquals(EstadoRecuento.ABIERTO, b.estado)
        assertEquals(2, eventos(TipoEvento.STOCK_RECUENTO_ABIERTO).size)
    }

    // --- Anotar y diferencias ---

    @Test
    fun `28,0 L contra un teórico de 28,8 L es una diferencia de -0,8 L y -2,40 €`() = runTest {
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, BARRIL, 28_000)
        val resumen = e.comoEncargado { c.diferencias(r.id) }
        val d = resumen.diferencias.single()
        assertEquals(BARRIL, d.productoId)
        assertEquals(Milesimas(28_000), d.contado)
        assertEquals(Milesimas(28_800), d.teorico)
        assertEquals(Milesimas(-800), d.diferencia)
        assertEquals(Cents(-240), d.valor)
        assertFalse(d.cambioDuranteRecuento)
        assertEquals(Cents(-240), resumen.total)
        // Calcular las diferencias no apunta nada.
        assertTrue(recuentosEnLibro().isEmpty())
    }

    @Test
    fun `un 0 es una cantidad contada y ajusta a 0, y lo que no se anota va a no contados`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 0)
        val resumen = e.comoEncargado { c.diferencias(r.id) }
        val d = resumen.diferencias.single()
        assertEquals(HARINA, d.productoId)
        assertEquals(Milesimas(-10_000), d.diferencia)
        assertEquals(Cents(-1_200), d.valor)
        assertEquals(setOf(BARRIL, SAL), resumen.noContados.toSet())
        assertEquals(2, resumen.noContados.size)

        e.comoEncargado { c.confirmar(r.id) }
        val m = recuentosEnLibro().single()
        assertEquals(HARINA, m.productoId)
        assertEquals(Milesimas(-10_000), m.cantidad)
        assertEquals(Milesimas.CERO, e.stock.existencias(HARINA))
        assertEquals(Milesimas(28_800), e.stock.existencias(BARRIL))
    }

    @Test
    fun `anotar null borra lo escrito y el producto vuelve a no contado`() = runTest {
        val r = abrir()
        anotar(r.id, BARRIL, 28_000)
        anotar(r.id, BARRIL, null)
        val resumen = e.comoEncargado { c.diferencias(r.id) }
        assertTrue(resumen.diferencias.isEmpty())
        assertTrue(BARRIL in resumen.noContados)
        assertNull(e.recuentos.lineas(r.id).single().contado)
    }

    @Test
    fun `una venta después de anotar avisa del cambio y volver a anotar lo quita`() = runTest {
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, BARRIL, 28_000)
        assertFalse(e.comoEncargado { c.diferencias(r.id) }.diferencias.single().cambioDuranteRecuento)

        venta(BARRIL, 500, e.reloj.ts + 1_000)
        val tras = e.comoEncargado { c.diferencias(r.id) }.diferencias.single()
        assertTrue(tras.cambioDuranteRecuento)
        assertEquals(Milesimas(28_300), tras.teorico)

        e.reloj.ts += 5_000
        anotar(r.id, BARRIL, 28_300)
        assertFalse(e.comoEncargado { c.diferencias(r.id) }.diferencias.single().cambioDuranteRecuento)
    }

    @Test
    fun `cambiar el coste después de anotar no cuenta como movimiento`() = runTest {
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, HARINA, 9_000)
        e.reloj.ts += 1_000
        e.comoEncargado {
            CambiarProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
                HARINA, "Harina", Cents(200), null, null, TipoArticulo.MATERIA_PRIMA, null, null,
            )
        }
        assertEquals(TipoMovimientoStock.COSTE, e.stock.guardados.last().tipo)
        val d = e.comoEncargado { c.diferencias(r.id) }.diferencias.single()
        assertFalse(d.cambioDuranteRecuento)
        assertEquals(Cents(-200), d.valor)
    }

    @Test
    fun `anotar guarda la hora de la anotación`() = runTest {
        val r = abrir()
        e.reloj.ts += 7_000
        anotar(r.id, HARINA, 9_000)
        assertEquals(e.reloj.ts, e.recuentos.lineas(r.id).single().contadoTs)
    }

    @Test
    fun `anotar rechaza lo negativo y los decimales en ud, y no guarda nada`() = runTest {
        val r = abrir()
        val negativa = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.anotar(r.id, HARINA, Milesimas(-1)) } }
        assertEquals("cantidad", negativa.errores.single().campo)
        val decimales = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.anotar(r.id, SAL, Milesimas(2_500)) } }
        assertEquals("cantidad", decimales.errores.single().campo)
        assertTrue(e.recuentos.lineas(r.id).isEmpty())
        // En kg los decimales sí valen; en ud, una cantidad entera también.
        anotar(r.id, HARINA, 2_500)
        anotar(r.id, SAL, 4_000)
        assertEquals(2, e.recuentos.lineas(r.id).size)
    }

    @Test
    fun `anotar en un recuento cerrado o que no existe es un error y no cambia nada`() = runTest {
        val r = abrir()
        e.comoEncargado { c.descartar(r.id) }
        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.anotar(r.id, HARINA, Milesimas(1_000)) } }
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.anotar("no-existe", HARINA, Milesimas(1_000)) } }
        esperaError<ErrorCuenta.NoEncontrado> {
            e.comoEncargado {
                val otro = c.abrir()
                c.anotar(otro.id, "no-existe", Milesimas(1_000))
            }
        }
        assertTrue(e.recuentos.lineas(r.id).isEmpty())
    }

    // --- Confirmar ---

    @Test
    fun `confirmar apunta un RECUENTO por diferencia, guarda teórico y coste y deja el Registro`() = runTest {
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, BARRIL, 28_000)      // -0,8 L
        anotar(r.id, HARINA, 10_400)      // +0,4 kg
        anotar(r.id, SAL, 5_000)          // cuadra
        e.reloj.ts += 1_000
        val resumen = e.comoEncargado { c.confirmar(r.id) }

        assertEquals(3, resumen.diferencias.size)
        assertTrue(resumen.noContados.isEmpty())
        assertEquals(Cents(-240 + 48), resumen.total)

        val movs = recuentosEnLibro()
        assertEquals(setOf(BARRIL, HARINA), movs.map { it.productoId }.toSet())
        val barril = movs.single { it.productoId == BARRIL }
        assertEquals(Milesimas(-800), barril.cantidad)
        assertEquals(Cents(300), barril.costeUnitario)
        assertEquals(r.id, barril.recuentoId)
        assertEquals(e.reloj.ts, barril.ts)
        assertEquals(ENCARGADO_ID, barril.porId)
        assertNull(barril.motivoMerma)
        val harina = movs.single { it.productoId == HARINA }
        assertEquals(Milesimas(400), harina.cantidad)
        assertEquals(Cents(120), harina.costeUnitario)
        assertEquals(Milesimas(28_000), e.stock.existencias(BARRIL))
        assertEquals(Milesimas(10_400), e.stock.existencias(HARINA))

        val cerrado = e.recuentos.recuento(r.id)!!
        assertEquals(EstadoRecuento.CONFIRMADO, cerrado.estado)
        assertEquals(e.reloj.ts, cerrado.cerradoTs)
        assertEquals(ENCARGADO_ID, cerrado.cerradoPor)

        val lineas = e.recuentos.lineas(r.id).associateBy { it.productoId }
        assertEquals(Milesimas(28_800), lineas.getValue(BARRIL).teorico)
        assertEquals(Cents(300), lineas.getValue(BARRIL).costeUnitario)
        assertEquals(Milesimas(5_000), lineas.getValue(SAL).teorico)
        assertEquals(Cents(50), lineas.getValue(SAL).costeUnitario)

        val ev = eventos(TipoEvento.STOCK_RECUENTO).single()
        assertEquals(TipoEntidad.RECUENTO, ev.tipoEntidad)
        assertEquals(r.id, ev.entidadId)
        assertEquals("3", ev.datos["contados"])
        assertEquals("2", ev.datos["ajustados"])
        assertEquals("-192", ev.datos["valor"])
    }

    @Test
    fun `el recuento valora y guarda el coste medio de antes de ajustar, aunque deje el producto a 0`() = runTest {
        e.stock.conDosCompras(REFRESCO)
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, REFRESCO, 0)
        assertEquals(Cents.of(-30), e.comoEncargado { c.diferencias(r.id) }.total)

        assertEquals(Cents.of(-30), e.comoEncargado { c.confirmar(r.id) }.total)
        val m = recuentosEnLibro().single()
        assertEquals(Milesimas(-20_000), m.cantidad)
        assertEquals(Cents.of(1, 50), m.costeUnitario)
        assertEquals(Cents.of(1, 50), e.recuentos.lineas(r.id).single().costeUnitario)
        assertEquals("-3000", eventos(TipoEvento.STOCK_RECUENTO).single().datos["valor"])
    }

    @Test
    fun `si todo cuadra no hay movimientos pero el recuento se confirma`() = runTest {
        val r = abrir()
        anotar(r.id, BARRIL, 28_800)
        anotar(r.id, HARINA, 10_000)
        val resumen = e.comoEncargado { c.confirmar(r.id) }
        assertEquals(Cents.ZERO, resumen.total)
        assertTrue(recuentosEnLibro().isEmpty())
        assertEquals(EstadoRecuento.CONFIRMADO, e.recuentos.recuento(r.id)!!.estado)
        val ev = eventos(TipoEvento.STOCK_RECUENTO).single()
        assertEquals("2", ev.datos["contados"])
        assertEquals("0", ev.datos["ajustados"])
        assertEquals("0", ev.datos["valor"])
    }

    @Test
    fun `confirmar un recuento ya confirmado, anotarlo o descartarlo es un error sin movimientos nuevos`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        e.comoEncargado { c.confirmar(r.id) }
        val movs = e.stock.guardados.size
        val eventosAntes = e.auditoria.eventos.size
        val lineasAntes = e.recuentos.lineas(r.id)

        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.confirmar(r.id) } }
        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.anotar(r.id, HARINA, Milesimas(1_000)) } }
        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.descartar(r.id) } }

        assertEquals(movs, e.stock.guardados.size)
        assertEquals(eventosAntes, e.auditoria.eventos.size)
        assertEquals(lineasAntes, e.recuentos.lineas(r.id))
        assertEquals(EstadoRecuento.CONFIRMADO, e.recuentos.recuento(r.id)!!.estado)
    }

    @Test
    fun `si cerrar dice que ya no estaba abierto, confirmar falla y no deja nada apuntado`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        val carrera = object : RecuentosRepository by e.recuentos {
            override suspend fun cerrar(id: String, estado: EstadoRecuento, ts: Long, porId: String) = false
        }
        val casos = Casos(repo = carrera)
        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { casos.confirmar(r.id) } }
        assertTrue(recuentosEnLibro().isEmpty())
        assertTrue(eventos(TipoEvento.STOCK_RECUENTO).isEmpty())
        // Ni la línea se queda con el teórico guardado.
        val l = e.recuentos.lineas(r.id).single()
        assertNull(l.teorico)
        assertNull(l.costeUnitario)
        assertEquals(EstadoRecuento.ABIERTO, e.recuentos.recuento(r.id)!!.estado)
    }

    @Test
    fun `confirmar con el teórico de ahora, aunque haya cambiado desde que se contó`() = runTest {
        val r = abrir()
        e.reloj.ts += 1_000
        anotar(r.id, BARRIL, 28_000)
        venta(BARRIL, 500, e.reloj.ts + 1_000)
        e.reloj.ts += 2_000
        e.comoEncargado { c.confirmar(r.id) }
        val m = recuentosEnLibro().single()
        assertEquals(Milesimas(-300), m.cantidad)
        assertEquals(Milesimas(28_000), e.stock.existencias(BARRIL))
    }

    @Test
    fun `un producto de baja con línea escrita no se ajusta ni se cuenta`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        anotar(r.id, BARRIL, 28_000)
        e.stock.actualizar(e.stock.producto(HARINA)!!.copy(activo = false))

        val resumen = e.comoEncargado { c.diferencias(r.id) }
        assertEquals(listOf(BARRIL), resumen.diferencias.map { it.productoId })
        assertFalse(HARINA in resumen.noContados)

        e.comoEncargado { c.confirmar(r.id) }
        assertEquals(listOf(BARRIL), recuentosEnLibro().map { it.productoId })
        assertEquals(Milesimas(10_000), e.stock.existencias(HARINA))
        assertEquals("1", eventos(TipoEvento.STOCK_RECUENTO).single().datos["contados"])
    }

    @Test
    fun `anotar un producto de baja es un error`() = runTest {
        val r = abrir()
        e.stock.actualizar(e.stock.producto(HARINA)!!.copy(activo = false))
        esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.anotar(r.id, HARINA, Milesimas(1_000)) } }
        assertTrue(e.recuentos.lineas(r.id).isEmpty())
    }

    // --- Descartar ---

    @Test
    fun `descartar deja el recuento descartado, sin movimientos, y se puede abrir otro`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        e.comoEncargado { c.descartar(r.id) }
        val cerrado = e.recuentos.recuento(r.id)!!
        assertEquals(EstadoRecuento.DESCARTADO, cerrado.estado)
        assertEquals(ENCARGADO_ID, cerrado.cerradoPor)
        assertTrue(recuentosEnLibro().isEmpty())
        val ev = eventos(TipoEvento.STOCK_RECUENTO_DESCARTADO).single()
        assertEquals(r.id, ev.entidadId)
        assertTrue(e.recuentos.confirmados().isEmpty())
        assertNotEquals(r.id, abrir().id)
    }

    // --- Quién puede ---

    @Test
    fun `sin el encargado no se abre, anota, descarta, confirma ni consulta`() = runTest {
        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        val movs = e.stock.guardados.size
        val eventosAntes = e.auditoria.eventos.size

        esperaError<ErrorCuenta.SinPermiso> { c.abrir() }
        esperaError<ErrorCuenta.SinPermiso> { c.anotar(r.id, HARINA, Milesimas(1_000)) }
        esperaError<ErrorCuenta.SinPermiso> { c.diferencias(r.id) }
        esperaError<ErrorCuenta.SinPermiso> { c.confirmar(r.id) }
        esperaError<ErrorCuenta.SinPermiso> { c.descartar(r.id) }
        esperaError<ErrorCuenta.SinPermiso> { c.consultar.confirmados() }
        esperaError<ErrorCuenta.SinPermiso> { c.consultar.detalle(r.id) }

        assertEquals(movs, e.stock.guardados.size)
        assertEquals(eventosAntes, e.auditoria.eventos.size)
        assertEquals(EstadoRecuento.ABIERTO, e.recuentos.recuento(r.id)!!.estado)
        assertEquals(Milesimas(9_000), e.recuentos.lineas(r.id).single().contado)
    }

    // --- Consultar ---

    @Test
    fun `los confirmados salen del más reciente al más antiguo y el detalle trae sus líneas`() = runTest {
        val a = abrir()
        anotar(a.id, HARINA, 9_000)
        e.reloj.ts += 10_000
        e.comoEncargado { c.confirmar(a.id) }
        val b = abrir()
        anotar(b.id, SAL, 4_000)
        e.reloj.ts += 10_000
        e.comoEncargado { c.confirmar(b.id) }
        val descartado = abrir()
        e.comoEncargado { c.descartar(descartado.id) }

        val lista = e.comoEncargado { c.consultar.confirmados() }
        assertEquals(listOf(b.id, a.id), lista.map { it.id })
        val detalle = e.comoEncargado { c.consultar.detalle(a.id) }
        assertEquals(listOf(LineaRecuento(a.id, HARINA, Milesimas(9_000), e.reloj.ts - 20_000, Milesimas(10_000), Cents(120))), detalle)
    }

    // --- Cuentas abiertas ---

    @Test
    fun `cuenta las cuentas abiertas con algo enviado, no las que solo tienen pendientes o anuladas`() = runTest {
        e.almacenPin.pin = PIN
        // Mesa I1: una caña enviada y sin cobrar. Cuenta.
        var mesa = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        mesa = e.anadir(mesa.id, mesa.version, Ejemplos.CANA.id, CANA)
        e.enviar(mesa.id, mesa.version)
        // Barra: una caña enviada y anulada y otra pendiente. No cuenta.
        var barra = e.abrirBarra("Lola")
        barra = e.anadir(barra.id, barra.version, Ejemplos.CANA.id, CANA)
        barra = e.enviar(barra.id, barra.version)
        barra = e.anularLinea(barra.id, barra.version, barra.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = PIN)
        barra = e.anadir(barra.id, barra.version, Ejemplos.CANA.id, CANA)
        assertEquals(listOf(EstadoLinea.ANULADA, EstadoLinea.PENDIENTE), barra.lineas.map { it.estado })
        // Barra vacía. No cuenta.
        e.abrirBarra("Pepe")

        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        assertEquals(1, e.comoEncargado { c.diferencias(r.id) }.cuentasAbiertas)
        assertEquals(1, e.comoEncargado { c.confirmar(r.id) }.cuentasAbiertas)
    }

    @Test
    fun `una cuenta con solo lo pendiente o lo anulado no cuenta como abierta`() = runTest {
        var barra = e.abrirBarra("Ana")
        barra = e.anadir(barra.id, barra.version, Ejemplos.CANA.id, CANA)
        barra = e.anadir(barra.id, barra.version, Ejemplos.CANA.id, CANA)
        e.anularLinea(barra.id, barra.version, barra.lineas.first().id, Ejemplos.CAMBIO_DE_IDEA.id, nota = null, pin = null)

        val r = abrir()
        anotar(r.id, HARINA, 9_000)
        assertEquals(0, e.comoEncargado { c.diferencias(r.id) }.cuentasAbiertas)
        assertEquals(0, e.comoEncargado { c.confirmar(r.id) }.cuentasAbiertas)
    }

    private companion object {
        const val PIN = "1234"
        const val CANA = "fmt-cana"
        const val BARRIL = "st-barril"
        const val HARINA = "st-harina"
        const val SAL = "st-sal"
        const val REFRESCO = "stk-refresco"
    }
}
