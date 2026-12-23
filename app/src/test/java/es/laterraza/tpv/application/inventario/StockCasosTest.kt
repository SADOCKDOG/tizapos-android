package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StockCasosTest {

    private val e = Escenario()
    private val stock = e.stock

    /** Los casos con el puerto y el Registro que se les pase (por defecto, los del escenario). */
    private inner class Casos(repo: StockRepository = stock, auditoria: AuditLog = e.auditoria) {
        val alta = AltaProductoStock(e.tx, repo, e.maestrosStock, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val cambiar = CambiarProductoStock(e.tx, repo, e.maestrosStock, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val baja = BajaProductoStock(e.tx, repo, e.escandallos, e.gestionCarta, e.sesion, auditoria, e.reloj, e.ids)
        val recuperar = RecuperarProductoStock(e.tx, repo, e.sesion, auditoria, e.reloj, e.ids)
        val entrada = EntradaDeMercancia(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val corregir = CorregirStock(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val merma = MermaDeStock(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)
        val consultar = ConsultarStock(repo, e.escandallos, e.gestionCarta)
    }

    private val c = Casos()

    /** Cambia los datos de siempre dejando la clasificación del producto como está. */
    private suspend fun cambiarDatos(id: String, nombre: String, coste: Cents?, minimo: Milesimas?) {
        val p = stock.producto(id)
        c.cambiar(id, nombre, coste, minimo, p?.familiaId, p?.tipo ?: TipoArticulo.MATERIA_PRIMA, p?.proveedorId, p?.ubicacionId)
    }

    private fun eventos(tipo: String) = e.auditoria.eventos.filter { it.tipo == tipo }

    private suspend fun harina(inicial: Long = 10_000, coste: Long = 120): String = e.comoEncargado {
        c.alta("Harina", UnidadStock.KG, Cents(coste), Milesimas(inicial), Milesimas(2_000), "fam-stock-01")
    }

    private suspend fun latas(): String = e.comoEncargado {
        c.alta("Latas de atún", UnidadStock.UD, Cents(90), Milesimas(12_000), null, "fam-stock-01")
    }

    private fun campos(error: ErrorCuenta.DatosNoValidos) = error.errores.map { it.campo to it.texto }

    // --- Alta ---

    @Test
    fun `el alta guarda el producto, su existencia inicial con el coste y su evento`() = runTest {
        val id = harina()
        val p = stock.producto(id)!!
        assertEquals("Harina", p.nombre)
        assertEquals(UnidadStock.KG, p.unidad)
        assertEquals(Cents(120), p.coste)
        assertEquals(Milesimas(2_000), p.minimo)
        assertTrue(p.activo)
        assertEquals(e.reloj.ts, p.creadoTs)

        val m = stock.guardadosDe(id).single()
        assertEquals(TipoMovimientoStock.INICIAL, m.tipo)
        assertEquals(Milesimas(10_000), m.cantidad)
        assertEquals(Cents(120), m.costeUnitario)
        assertNull(m.motivo)
        assertNull(m.nota)
        assertEquals(e.reloj.ts, m.ts)
        assertEquals(ENCARGADO_ID, m.porId)
        assertEquals(Milesimas(10_000), stock.existencias(id))

        val ev = eventos(TipoEvento.STOCK_ALTA).single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals(m.id, ev.datos["movimientoId"])
        assertEquals("10000", ev.datos["cantidad"])
        assertEquals("KG", ev.datos["unidad"])
        assertEquals("120", ev.datos["coste"])
        assertEquals("2000", ev.datos["minimo"])
    }

    @Test
    fun `el alta con existencia 0 también deja su movimiento inicial`() = runTest {
        val id = e.comoEncargado { c.alta("  Sal  ", UnidadStock.KG, Cents(50), Milesimas.CERO, null, "fam-stock-01") }
        assertEquals("Sal", stock.producto(id)!!.nombre)
        assertNull(stock.producto(id)!!.minimo)
        val m = stock.guardadosDe(id).single()
        assertEquals(TipoMovimientoStock.INICIAL, m.tipo)
        assertEquals(Milesimas.CERO, m.cantidad)
        assertEquals(Cents(50), m.costeUnitario)
        assertNull(eventos(TipoEvento.STOCK_ALTA).single().datos["minimo"])
    }

    @Test
    fun `si falla el movimiento inicial no queda el producto ni el evento`() = runTest {
        val roto = object : StockRepository by stock {
            override suspend fun insertarMovimiento(m: MovimientoStock) = throw IllegalStateException("disco lleno")
        }
        val casos = Casos(repo = roto)
        esperaError<IllegalStateException> {
            e.comoEncargado { casos.alta("Harina", UnidadStock.KG, Cents(120), Milesimas(1_000), null, "fam-stock-01") }
        }
        assertTrue(stock.todos().isEmpty())
        assertTrue(stock.guardados.isEmpty())
        assertTrue(eventos(TipoEvento.STOCK_ALTA).isEmpty())
    }

    @Test
    fun `el alta rechaza lo que marca la validación y no guarda nada`() = runTest {
        harina()
        val antes = stock.todos()
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("  ", UnidadStock.KG, Cents(1), Milesimas.CERO, null, "fam-stock-01") }
        }
        assertEquals(listOf("nombre" to ErrorStock.NombreVacio.mensaje), campos(vacio))
        val repetido = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("HARINA ", UnidadStock.KG, Cents(1), Milesimas.CERO, null, "fam-stock-01") }
        }
        assertEquals(listOf("nombre" to ErrorStock.NombreRepetido.mensaje), campos(repetido))
        val varios = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("Aceite", UnidadStock.L, Cents(-1), Milesimas(-1), Milesimas(-5), "fam-stock-01") }
        }
        assertEquals(
            listOf(
                "coste" to ErrorStock.CosteNegativo.mensaje,
                "inicial" to ErrorStock.CantidadNoValida.mensaje,
                "minimo" to ErrorStock.MinimoNegativo.mensaje,
            ),
            campos(varios),
        )
        assertEquals(antes, stock.todos())
        assertEquals(1, stock.guardados.size)
        assertEquals(1, eventos(TipoEvento.STOCK_ALTA).size)
    }

    @Test
    fun `en unidades la existencia inicial y el mínimo tienen que ser enteros`() = runTest {
        val error = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("Latas", UnidadStock.UD, Cents(90), Milesimas(1_500), Milesimas(500), "fam-stock-01") }
        }
        assertEquals(
            listOf("inicial" to ErrorStock.CantidadNoValida.mensaje, "minimo" to ErrorStock.CantidadNoValida.mensaje),
            campos(error),
        )
        assertTrue(stock.todos().isEmpty())
    }

    @Test
    fun `se puede dar de alta un nombre que solo usa uno de baja`() = runTest {
        val vieja = harina()
        e.comoEncargado { c.baja(vieja) }
        val nueva = harina()
        assertTrue(vieja != nueva)
        assertTrue(stock.producto(nueva)!!.activo)
    }

    // --- Entrada de mercancía ---

    @Test
    fun `la entrada suma existencias, cambia el coste y deja el evento con cantidad, coste y nota`() = runTest {
        val id = harina()
        e.reloj.ts += 60_000
        val movId = e.comoEncargado { c.entrada(id, Milesimas(2_500), Cents(135), "  Albarán 33  ") }
        assertEquals(Milesimas(12_500), stock.existencias(id))
        assertEquals(Cents(135), stock.producto(id)!!.coste)

        val m = stock.guardadosDe(id).first()
        assertEquals(movId, m.id)
        assertEquals(TipoMovimientoStock.ENTRADA, m.tipo)
        assertEquals(Milesimas(2_500), m.cantidad)
        assertEquals(Cents(135), m.costeUnitario)
        assertEquals("Albarán 33", m.nota)
        assertNull(m.motivo)
        assertEquals(e.reloj.ts, m.ts)

        val ev = eventos(TipoEvento.STOCK_ENTRADA).single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals(movId, ev.datos["movimientoId"])
        assertEquals("2500", ev.datos["cantidad"])
        assertEquals("KG", ev.datos["unidad"])
        assertEquals("135", ev.datos["coste"])
        assertEquals("Albarán 33", ev.datos["nota"])
    }

    @Test
    fun `la entrada sin nota no la guarda y admite coste 0`() = runTest {
        val id = harina()
        e.comoEncargado { c.entrada(id, Milesimas(1_000), Cents.ZERO, "   ") }
        assertNull(stock.guardadosDe(id).first().nota)
        assertNull(eventos(TipoEvento.STOCK_ENTRADA).single().datos["nota"])
        assertEquals("0", eventos(TipoEvento.STOCK_ENTRADA).single().datos["coste"])
    }

    @Test
    fun `un regalo baja la media pero no cambia la última compra`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { c.entrada("stk-refresco", Milesimas(10_000), Cents.ZERO, null) }
        assertEquals(Cents.ZERO, stock.guardados.last().costeUnitario)
        assertEquals(Cents.of(1), stock.costeActual("stk-refresco"))
        assertEquals(Cents.of(2), stock.producto("stk-refresco")!!.coste)
        // Al agotarse vale lo último que se pagó.
        e.reloj.ts += 1_000
        e.comoEncargado { c.corregir("stk-refresco", Milesimas(-30_000), MotivoCorreccionStock.ERROR, null) }
        assertEquals(Cents.of(2), stock.costeActual("stk-refresco"))
    }

    @Test
    fun `un regalo sin existencias deja el producto con el coste de su última compra`() = runTest {
        val id = harina(inicial = 0)
        e.reloj.ts += 1_000
        e.comoEncargado { c.entrada(id, Milesimas(1_000), Cents.ZERO, null) }
        assertEquals(Cents(120), stock.costeActual(id))
        assertEquals(Cents(120), stock.producto(id)!!.coste)
    }

    /** 50 kg contados a 0 € y el coste puesto a mano en una versión que no lo apuntaba en el libro. */
    private suspend fun contadoConCosteAMano(coste: Long): String {
        val id = harina(inicial = 50_000, coste = 0)
        stock.actualizar(stock.producto(id)!!.copy(coste = Cents(coste)))
        e.reloj.ts += 60_000
        return id
    }

    @Test
    fun `una entrada promedia con el coste puesto a mano antes de que se apuntara, y solo ella va al Registro`() = runTest {
        val id = contadoConCosteAMano(45)
        val eventosAntes = e.auditoria.eventos.size
        val movId = e.comoEncargado { c.entrada(id, Milesimas(24_000), Cents(60), "Albarán 7") }
        assertEquals(Cents(50), stock.costeActual(id))
        assertEquals(Cents(60), stock.producto(id)!!.coste)
        assertEquals(Milesimas(74_000), stock.existencias(id))

        val (entrada, fijado) = stock.movimientos(id, 2, antesDe = null)
        assertEquals(movId, entrada.id)
        assertEquals(e.reloj.ts, entrada.ts)
        assertEquals(
            MovimientoStock(
                fijado.id, id, e.reloj.ts - 1, entrada.jornada, TipoMovimientoStock.COSTE, Milesimas.CERO, Cents(45),
                motivo = null, nota = null, porId = entrada.porId,
            ),
            fijado,
        )
        assertEquals(eventosAntes + 1, e.auditoria.eventos.size)
        assertEquals(movId, eventos(TipoEvento.STOCK_ENTRADA).single().datos["movimientoId"])
    }

    @Test
    fun `un regalo baja también el coste puesto a mano antes de que se apuntara`() = runTest {
        val id = contadoConCosteAMano(45)
        e.comoEncargado { c.entrada(id, Milesimas(50_000), Cents.ZERO, null) }
        assertEquals(Cents(23), stock.costeActual(id))
        assertEquals(Cents(45), stock.producto(id)!!.coste)
    }

    @Test
    fun `con la última compra a 0 lo que hay toma el coste de la entrada, sin otro apunte`() = runTest {
        val id = contadoConCosteAMano(0)
        e.comoEncargado { c.entrada(id, Milesimas(24_000), Cents(60), null) }
        assertEquals(Cents(60), stock.costeActual(id))
        assertEquals(2, stock.guardadosDe(id).size)
    }

    @Test
    fun `lo que llegó de regalo sin existencias promedia a la última compra con la entrada siguiente`() = runTest {
        val id = harina(inicial = 0)
        e.reloj.ts += 1_000
        e.comoEncargado { c.entrada(id, Milesimas(10_000), Cents.ZERO, null) }
        e.reloj.ts += 1_000
        e.comoEncargado { c.entrada(id, Milesimas(10_000), Cents(200), null) }
        assertEquals(Cents(160), stock.costeActual(id))
    }

    @Test
    fun `si falla el Registro de la entrada tampoco queda el coste fijado antes`() = runTest {
        val id = contadoConCosteAMano(45)
        var alFallar = 0
        val sinRegistro = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) {
                alFallar = stock.guardadosDe(id).size
                throw IllegalStateException("disco lleno")
            }
        }
        val casos = Casos(auditoria = sinRegistro)
        esperaError<IllegalStateException> { e.comoEncargado { casos.entrada(id, Milesimas(24_000), Cents(60), null) } }
        assertEquals(3, alFallar)
        assertEquals(1, stock.guardadosDe(id).size)
        assertEquals(Cents(45), stock.producto(id)!!.coste)
    }

    @Test
    fun `la entrada rechaza cantidad cero, negativa, con decimales en ud o coste negativo`() = runTest {
        val id = harina()
        val ud = latas()
        val cero = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.entrada(id, Milesimas.CERO, Cents(1), null) } }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadCero.mensaje), campos(cero))
        val negativa = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.entrada(id, Milesimas(-1), Cents(1), null) } }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadNoValida.mensaje), campos(negativa))
        val decimales = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.entrada(ud, Milesimas(1_500), Cents(1), null) } }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadNoValida.mensaje), campos(decimales))
        val coste = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { c.entrada(id, Milesimas(1), Cents(-1), null) } }
        assertEquals(listOf("coste" to ErrorStock.CosteNegativo.mensaje), campos(coste))
        assertEquals(2, stock.guardados.size)
        assertEquals(Cents(120), stock.producto(id)!!.coste)
        assertTrue(eventos(TipoEvento.STOCK_ENTRADA).isEmpty())
    }

    @Test
    fun `un producto de baja no admite entradas ni correcciones`() = runTest {
        val id = harina()
        e.comoEncargado { c.baja(id) }
        val entrada = esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.entrada(id, Milesimas(1_000), Cents(1), null) } }
        assertEquals("«Harina» está dado de baja: no admite movimientos", entrada.message)
        esperaError<ErrorCuenta.TransicionInvalida> {
            e.comoEncargado { c.corregir(id, Milesimas(-1_000), MotivoCorreccionStock.ERROR, null) }
        }
        assertEquals(1, stock.guardados.size)
        assertEquals(Cents(120), stock.producto(id)!!.coste)
    }

    @Test
    fun `un producto que no existe no admite movimientos`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.entrada("nada", Milesimas(1_000), Cents(1), null) } }
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.corregir("nada", Milesimas(1_000), MotivoCorreccionStock.ERROR, null) } }
    }

    @Test
    fun `si falla el Registro de la entrada no quedan ni el movimiento ni el coste nuevo`() = runTest {
        val id = harina()
        val sinRegistro = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = throw IllegalStateException("disco lleno")
        }
        val casos = Casos(auditoria = sinRegistro)
        esperaError<IllegalStateException> { e.comoEncargado { casos.entrada(id, Milesimas(5_000), Cents(200), null) } }
        assertEquals(Milesimas(10_000), stock.existencias(id))
        assertEquals(Cents(120), stock.producto(id)!!.coste)
        assertEquals(1, stock.guardados.size)
    }

    // --- Corrección ---

    @Test
    fun `la corrección lleva signo y motivo, no cambia el coste y puede dejar existencias negativas`() = runTest {
        val id = harina(inicial = 1_000)
        val movId = e.comoEncargado { c.corregir(id, Milesimas(-1_500), MotivoCorreccionStock.ERROR, null) }
        assertEquals(Milesimas(-500), stock.existencias(id))
        assertEquals(Cents(120), stock.producto(id)!!.coste)
        val m = stock.guardadosDe(id).first()
        assertEquals(movId, m.id)
        assertEquals(TipoMovimientoStock.CORRECCION, m.tipo)
        assertEquals(Milesimas(-1_500), m.cantidad)
        assertEquals(Cents(120), m.costeUnitario)
        assertEquals(MotivoCorreccionStock.ERROR, m.motivo)

        val ev = eventos(TipoEvento.STOCK_CORRECCION).single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals(movId, ev.datos["movimientoId"])
        assertEquals("-1500", ev.datos["cantidad"])
        assertEquals("KG", ev.datos["unidad"])
        assertEquals("ERROR", ev.datos["motivo"])
        assertEquals("120", ev.datos["coste"])
        assertNull(ev.datos["nota"])
    }

    @Test
    fun `la corrección guarda el coste medio de antes, sume o reste`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { c.corregir("stk-refresco", Milesimas(1_000), MotivoCorreccionStock.ERROR, null) }
        assertEquals(Cents.of(1, 50), stock.guardados.last().costeUnitario)
        e.comoEncargado { c.corregir("stk-refresco", Milesimas(-21_000), MotivoCorreccionStock.ERROR, null) }
        assertEquals(Cents.of(1, 50), stock.guardados.last().costeUnitario)
        // Ya sin existencias, el de la última compra.
        e.comoEncargado { c.corregir("stk-refresco", Milesimas(-1_000), MotivoCorreccionStock.ERROR, null) }
        assertEquals(Cents.of(2), stock.guardados.last().costeUnitario)
    }

    @Test
    fun `la corrección con «Otro» pide nota y la guarda`() = runTest {
        val id = harina()
        val sinNota = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.corregir(id, Milesimas(-1_000), MotivoCorreccionStock.OTRO, "  ") }
        }
        assertEquals(listOf("nota" to ErrorStock.NotaObligatoria.mensaje), campos(sinNota))
        e.comoEncargado { c.corregir(id, Milesimas(-1_000), MotivoCorreccionStock.OTRO, " Saco roto ") }
        assertEquals("Saco roto", stock.guardadosDe(id).first().nota)
        val ev = eventos(TipoEvento.STOCK_CORRECCION).single()
        assertEquals("OTRO", ev.datos["motivo"])
        assertEquals("Saco roto", ev.datos["nota"])
    }

    @Test
    fun `la corrección rechaza cero y decimales en ud`() = runTest {
        val id = harina()
        val ud = latas()
        val cero = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.corregir(id, Milesimas.CERO, MotivoCorreccionStock.ERROR, null) }
        }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadCero.mensaje), campos(cero))
        val decimales = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.corregir(ud, Milesimas(-500), MotivoCorreccionStock.ERROR, null) }
        }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadNoValida.mensaje), campos(decimales))
        assertTrue(eventos(TipoEvento.STOCK_CORRECCION).isEmpty())
    }

    // --- Merma a mano ---

    @Test
    fun `la merma a mano guarda el coste medio de antes y su valor sale de él`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { c.merma("stk-refresco", Milesimas(20_000), MotivoMermaStock.CADUCADO, null) }
        assertEquals(Cents.of(1, 50), stock.guardados.last().costeUnitario)
        val datos = eventos(TipoEvento.STOCK_MERMA).single().datos
        assertEquals("150", datos["coste"])
        assertEquals("3000", datos["valor"])
    }

    @Test
    fun `la merma resta con el coste del momento, no cambia el coste y deja su evento`() = runTest {
        val id = harina()
        e.reloj.ts += 1_000
        val movId = e.comoEncargado { c.merma(id, Milesimas(250), MotivoMermaStock.CADUCADO, null) }

        assertEquals(Milesimas(9_750), stock.existencias(id))
        assertEquals(Cents(120), stock.producto(id)!!.coste)
        val m = stock.guardadosDe(id).first()
        assertEquals(movId, m.id)
        assertEquals(TipoMovimientoStock.MERMA, m.tipo)
        assertEquals(Milesimas(-250), m.cantidad)
        assertEquals(Cents(120), m.costeUnitario)
        assertEquals(MotivoMermaStock.CADUCADO, m.motivoMerma)
        assertNull(m.motivo)
        assertNull(m.nota)
        assertNull(m.motivoAnulacionId)
        assertNull(m.cuentaId)
        assertEquals(e.reloj.ts, m.ts)
        assertEquals(e.jornada.de(e.reloj.ts), m.jornada)
        assertEquals(ENCARGADO_ID, m.porId)

        val ev = eventos(TipoEvento.STOCK_MERMA).single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals(movId, ev.datos["movimientoId"])
        assertEquals("-250", ev.datos["cantidad"])
        assertEquals("KG", ev.datos["unidad"])
        assertEquals("120", ev.datos["coste"])
        assertEquals("CADUCADO", ev.datos["motivoMerma"])
        // 0,25 kg × 1,20 €/kg = 0,30 €.
        assertEquals("30", ev.datos["valor"])
        assertNull(ev.datos["motivo"])
        assertNull(ev.datos["nota"])
    }

    @Test
    fun `la merma con «Otro» pide nota y la guarda`() = runTest {
        val id = harina()
        val sinNota = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.merma(id, Milesimas(1_000), MotivoMermaStock.OTRO, "  ") }
        }
        assertEquals(listOf("nota" to ErrorStock.NotaObligatoria.mensaje), campos(sinNota))
        e.comoEncargado { c.merma(id, Milesimas(1_000), MotivoMermaStock.OTRO, " Se la llevó el perro ") }
        assertEquals("Se la llevó el perro", stock.guardadosDe(id).first().nota)
        assertEquals("Se la llevó el perro", eventos(TipoEvento.STOCK_MERMA).single().datos["nota"])
    }

    @Test
    fun `la merma rechaza cantidad cero o negativa, decimales en ud y el motivo de anulación`() = runTest {
        val id = harina()
        val ud = latas()
        val cero = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.merma(id, Milesimas.CERO, MotivoMermaStock.ROTURA, null) }
        }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadCero.mensaje), campos(cero))
        val negativa = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.merma(id, Milesimas(-1_000), MotivoMermaStock.ROTURA, null) }
        }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadNoValida.mensaje), campos(negativa))
        val decimales = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.merma(ud, Milesimas(500), MotivoMermaStock.ROTURA, null) }
        }
        assertEquals(listOf("cantidad" to ErrorStock.CantidadNoValida.mensaje), campos(decimales))
        val anulacion = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.merma(id, Milesimas(1_000), MotivoMermaStock.ANULACION, null) }
        }
        assertEquals(listOf("motivo"), anulacion.errores.map { it.campo })

        assertEquals(2, stock.guardados.size)
        assertTrue(eventos(TipoEvento.STOCK_MERMA).isEmpty())
    }

    @Test
    fun `la merma exige al encargado y un producto activo`() = runTest {
        val id = harina()
        esperaError<ErrorCuenta.SinPermiso> { c.merma(id, Milesimas(1_000), MotivoMermaStock.ROTURA, null) }
        e.comoEncargado { c.baja(id) }
        val deBaja = esperaError<ErrorCuenta.TransicionInvalida> {
            e.comoEncargado { c.merma(id, Milesimas(1_000), MotivoMermaStock.ROTURA, null) }
        }
        assertEquals("«Harina» está dado de baja: no admite movimientos", deBaja.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.merma("nada", Milesimas(1_000), MotivoMermaStock.ROTURA, null) } }
        assertEquals(1, stock.guardados.size)
        assertTrue(eventos(TipoEvento.STOCK_MERMA).isEmpty())
    }

    // --- Cambiar ---

    @Test
    fun `cambiar guarda nombre, coste y mínimo con el antes y el después`() = runTest {
        val id = harina()
        e.comoEncargado { cambiarDatos(id, " Harina de trigo ", Cents(150), Milesimas(2_500)) }
        val p = stock.producto(id)!!
        assertEquals("Harina de trigo", p.nombre)
        assertEquals(Cents(150), p.coste)
        assertEquals(Milesimas(2_500), p.minimo)
        assertEquals(UnidadStock.KG, p.unidad)
        val ev = eventos(TipoEvento.STOCK_CAMBIADO).single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals("Nombre: Harina · Coste: 1,20 €/kg · Mínimo: 2 kg", ev.datos["antes"])
        assertEquals("Nombre: Harina de trigo · Coste: 1,50 €/kg · Mínimo: 2,5 kg", ev.datos["despues"])
    }

    @Test
    fun `cambiar el coste con existencias fija el de lo que hay, lo apunta en el libro y es la última compra`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { cambiarDatos("stk-refresco", "Refresco", Cents(45), null) }
        assertEquals(Cents(45), stock.producto("stk-refresco")!!.coste)
        assertEquals(Cents(45), stock.costeActual("stk-refresco"))
        assertEquals(Milesimas(20_000), stock.existencias("stk-refresco"))
        assertEquals(3, stock.guardados.size)
        val m = stock.guardados.last()
        assertEquals(TipoMovimientoStock.COSTE, m.tipo)
        assertEquals(Milesimas.CERO, m.cantidad)
        assertEquals(Cents(45), m.costeUnitario)
        assertEquals(e.reloj.ts, m.ts)
        assertEquals(e.jornada.de(e.reloj.ts), m.jornada)
        assertEquals(ENCARGADO_ID, m.porId)
        val ev = eventos(TipoEvento.STOCK_CAMBIADO).single()
        assertEquals("Coste: 1,50 €/ud", ev.datos["antes"])
        assertEquals("Coste: 0,45 €/ud", ev.datos["despues"])
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `poner como coste el de la última compra también cambia la media`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { cambiarDatos("stk-refresco", "Refresco", Cents.of(2), null) }
        assertEquals(Cents.of(2), stock.costeActual("stk-refresco"))
        assertEquals(TipoMovimientoStock.COSTE, stock.guardados.last().tipo)
        assertEquals("Coste: 1,50 €/ud", eventos(TipoEvento.STOCK_CAMBIADO).single().datos["antes"])
    }

    @Test
    fun `sin coste que cambiar, cambiar el nombre no toca la media, la última compra ni el libro`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { cambiarDatos("stk-refresco", "Refresco de limón", null, null) }
        assertEquals("Refresco de limón", stock.producto("stk-refresco")!!.nombre)
        assertEquals(Cents.of(2), stock.producto("stk-refresco")!!.coste)
        assertEquals(Cents.of(1, 50), stock.costeActual("stk-refresco"))
        assertEquals(2, stock.guardados.size)
        assertEquals("Nombre: Refresco", eventos(TipoEvento.STOCK_CAMBIADO).single().datos["antes"])
    }

    @Test
    fun `con el mismo coste que el actual no cambia nada, aunque la última compra sea otra`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { cambiarDatos("stk-refresco", "Refresco", Cents.of(1, 50), null) }
        assertEquals(Cents.of(2), stock.producto("stk-refresco")!!.coste)
        assertEquals(2, stock.guardados.size)
        assertTrue(eventos(TipoEvento.STOCK_CAMBIADO).isEmpty())
    }

    @Test
    fun `sin existencias o en negativo, cambiar el coste solo cambia la última compra`() = runTest {
        val vacio = harina(inicial = 0)
        e.comoEncargado { cambiarDatos(vacio, "Harina", Cents(150), Milesimas(2_000)) }
        assertEquals(Cents(150), stock.producto(vacio)!!.coste)
        assertEquals(1, stock.guardados.size)
        assertEquals("Coste: 1,20 €/kg", eventos(TipoEvento.STOCK_CAMBIADO).single().datos["antes"])

        e.comoEncargado { c.corregir(vacio, Milesimas(-1_000), MotivoCorreccionStock.ERROR, null) }
        e.comoEncargado { cambiarDatos(vacio, "Harina", Cents(160), Milesimas(2_000)) }
        assertEquals(Cents(160), stock.costeActual(vacio))
        assertTrue(stock.guardados.none { it.tipo == TipoMovimientoStock.COSTE })
    }

    @Test
    fun `poner el coste a 0 lo deja sin saber, y la entrada siguiente pone el suyo`() = runTest {
        stock.conDosCompras("stk-refresco")
        e.comoEncargado { cambiarDatos("stk-refresco", "Refresco", Cents.ZERO, null) }
        assertEquals(Cents.ZERO, stock.costeActual("stk-refresco"))
        assertEquals(Cents.ZERO, stock.guardados.last().costeUnitario)
        e.reloj.ts += 1_000
        e.comoEncargado { c.entrada("stk-refresco", Milesimas(5_000), Cents(45), null) }
        assertEquals(Cents(45), stock.costeActual("stk-refresco"))
    }

    @Test
    fun `si falla el Registro al cambiar el coste no queda el movimiento ni la última compra`() = runTest {
        stock.conDosCompras("stk-refresco")
        val sinRegistro = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = throw IllegalStateException("disco lleno")
        }
        esperaError<IllegalStateException> {
            e.comoEncargado {
                Casos(auditoria = sinRegistro).cambiar(
                    "stk-refresco", "Refresco", Cents(45), null, null, TipoArticulo.MATERIA_PRIMA, null, null,
                )
            }
        }
        assertEquals(Cents.of(2), stock.producto("stk-refresco")!!.coste)
        assertEquals(2, stock.guardados.size)
    }

    @Test
    fun `cambiar solo lo que cambia y quitar el mínimo`() = runTest {
        val id = harina()
        e.comoEncargado { cambiarDatos(id, "Harina", Cents(120), null) }
        val ev = eventos(TipoEvento.STOCK_CAMBIADO).single()
        assertEquals("Mínimo: 2 kg", ev.datos["antes"])
        assertEquals("Sin mínimo", ev.datos["despues"])
        assertNull(stock.producto(id)!!.minimo)
    }

    @Test
    fun `cambiar sin cambios no escribe nada`() = runTest {
        val id = harina()
        val antes = stock.producto(id)
        e.comoEncargado { cambiarDatos(id, " Harina ", Cents(120), Milesimas(2_000)) }
        assertEquals(antes, stock.producto(id))
        assertTrue(eventos(TipoEvento.STOCK_CAMBIADO).isEmpty())
    }

    @Test
    fun `cambiar a un nombre de otro activo se rechaza, y la validación usa existencia 0`() = runTest {
        val id = harina()
        latas()
        val repetido = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { cambiarDatos(id, "latas de ATÚN", Cents(120), null) }
        }
        assertEquals(listOf("nombre" to ErrorStock.NombreRepetido.mensaje), campos(repetido))
        val malos = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { cambiarDatos(id, "", Cents(-1), Milesimas(-1)) }
        }
        assertEquals(
            listOf(
                "nombre" to ErrorStock.NombreVacio.mensaje,
                "coste" to ErrorStock.CosteNegativo.mensaje,
                "minimo" to ErrorStock.MinimoNegativo.mensaje,
            ),
            campos(malos),
        )
        assertEquals("Harina", stock.producto(id)!!.nombre)
        assertTrue(eventos(TipoEvento.STOCK_CAMBIADO).isEmpty())
    }

    @Test
    fun `cambiar el mínimo de un producto en ud exige un entero`() = runTest {
        val id = latas()
        val error = esperaError<ErrorCuenta.DatosNoValidos> { e.comoEncargado { cambiarDatos(id, "Latas de atún", Cents(90), Milesimas(1_500)) } }
        assertEquals(listOf("minimo" to ErrorStock.CantidadNoValida.mensaje), campos(error))
    }

    @Test
    fun `un producto de baja no se cambia, primero se recupera`() = runTest {
        val id = harina()
        e.comoEncargado { c.baja(id) }
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { cambiarDatos(id, "Harina fina", Cents(150), null) } }
        assertEquals("«Harina» está dado de baja: no admite cambios", error.message)
        val p = stock.producto(id)!!
        assertEquals("Harina", p.nombre)
        assertEquals(Cents(120), p.coste)
        assertTrue(eventos(TipoEvento.STOCK_CAMBIADO).isEmpty())
    }

    @Test
    fun `cambiar un producto que no existe`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { cambiarDatos("nada", "X", Cents(1), null) } }
    }

    // --- Baja y recuperar ---

    @Test
    fun `baja y recuperar solo escriben si cambia el estado y dejan su evento`() = runTest {
        val id = harina()
        e.comoEncargado { c.baja(id) }
        assertFalse(stock.producto(id)!!.activo)
        e.comoEncargado { c.baja(id) }
        assertEquals(1, eventos(TipoEvento.STOCK_BAJA).size)
        assertEquals(id, eventos(TipoEvento.STOCK_BAJA).single().entidadId)
        assertEquals(TipoEntidad.PRODUCTO_STOCK, eventos(TipoEvento.STOCK_BAJA).single().tipoEntidad)

        e.comoEncargado { c.recuperar(id) }
        assertTrue(stock.producto(id)!!.activo)
        e.comoEncargado { c.recuperar(id) }
        assertEquals(1, eventos(TipoEvento.STOCK_RECUPERADO).size)
        assertEquals(id, eventos(TipoEvento.STOCK_RECUPERADO).single().entidadId)
        // El libro se conserva.
        assertEquals(1, stock.guardadosDe(id).size)
    }

    @Test
    fun `recuperar con el nombre de otro activo pide renombrar antes`() = runTest {
        val vieja = harina()
        e.comoEncargado { c.baja(vieja) }
        e.comoEncargado { c.alta("harina", UnidadStock.KG, Cents(100), Milesimas.CERO, null, "fam-stock-01") }
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.comoEncargado { c.recuperar(vieja) } }
        assertEquals("Ya hay un producto activo llamado “harina”: cámbiale el nombre a uno de los dos antes de recuperarlo", error.message)
        assertFalse(stock.producto(vieja)!!.activo)
        assertTrue(eventos(TipoEvento.STOCK_RECUPERADO).isEmpty())
    }

    @Test
    fun `baja y recuperar de un producto que no existe`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.baja("nada") } }
        esperaError<ErrorCuenta.NoEncontrado> { e.comoEncargado { c.recuperar("nada") } }
    }

    // --- Encargado y jornada ---

    @Test
    fun `todos exigen al encargado y sin él no escriben nada`() = runTest {
        val id = harina()
        val escritos = stock.guardados.size
        val eventosAntes = e.auditoria.eventos.size
        assertFalse(e.sesion.activa())
        esperaError<ErrorCuenta.SinPermiso> { c.alta("Sal", UnidadStock.KG, Cents(1), Milesimas.CERO, null, "fam-stock-01") }
        esperaError<ErrorCuenta.SinPermiso> { cambiarDatos(id, "Otra", Cents(1), null) }
        esperaError<ErrorCuenta.SinPermiso> { c.entrada(id, Milesimas(1_000), Cents(1), null) }
        esperaError<ErrorCuenta.SinPermiso> { c.corregir(id, Milesimas(1_000), MotivoCorreccionStock.ERROR, null) }
        esperaError<ErrorCuenta.SinPermiso> { c.baja(id) }
        e.comoEncargado { c.baja(id) }
        esperaError<ErrorCuenta.SinPermiso> { c.recuperar(id) }
        assertEquals(1, stock.todos().size)
        assertEquals("Harina", stock.producto(id)!!.nombre)
        assertEquals(escritos, stock.guardados.size)
        assertEquals(eventosAntes + 1, e.auditoria.eventos.size)
    }

    @Test
    fun `la jornada del movimiento es la de negocio`() = runTest {
        // A las 03:00 aún es la jornada del día anterior (empieza a las 06:00).
        e.reloj.ts = ZonedDateTime.of(2026, 11, 13, 3, 0, 0, 0, e.zona).toInstant().toEpochMilli()
        val id = harina()
        e.comoEncargado { c.entrada(id, Milesimas(1_000), Cents(1), null) }
        e.comoEncargado { c.corregir(id, Milesimas(1_000), MotivoCorreccionStock.ERROR, null) }
        assertEquals(List(3) { LocalDate.of(2026, 11, 12) }, stock.guardadosDe(id).map { it.jornada })
        e.reloj.ts = ZonedDateTime.of(2026, 11, 13, 7, 0, 0, 0, e.zona).toInstant().toEpochMilli()
        e.comoEncargado { c.entrada(id, Milesimas(1_000), Cents(1), null) }
        assertEquals(LocalDate.of(2026, 11, 13), stock.guardadosDe(id).first().jornada)
    }

    // --- Consultar ---

    @Test
    fun `consultar da los productos con sus existencias y el libro de uno`() = runTest {
        val id = harina()
        e.reloj.ts += 1_000
        e.comoEncargado { c.entrada(id, Milesimas(500), Cents(130), null) }
        val lista = c.consultar.observar().first()
        assertEquals(listOf(Milesimas(10_500)), lista.map { it.existencias })
        assertEquals(listOf(TipoMovimientoStock.ENTRADA, TipoMovimientoStock.INICIAL), c.consultar.libro(id).map { it.tipo })
    }

    @Test
    fun `el libro se lee de 50 en 50, del más reciente al más antiguo`() = runTest {
        val id = harina()
        repeat(119) { i ->
            stock.insertarMovimiento(
                MovimientoStock(
                    "m-${(i + 1).toString().padStart(3, '0')}", id, e.reloj.ts + i + 1, LocalDate.of(2026, 11, 15),
                    TipoMovimientoStock.CORRECCION, Milesimas(1_000), null, MotivoCorreccionStock.ERROR, null, ENCARGADO_ID,
                ),
            )
        }
        val primera = c.consultar.libro(id)
        assertEquals(50, primera.size)
        assertEquals("m-119", primera.first().id)
        val segunda = c.consultar.libro(id, antesDe = primera.last())
        assertEquals(50, segunda.size)
        assertEquals("m-069", segunda.first().id)
        val tercera = c.consultar.libro(id, antesDe = segunda.last())
        assertEquals(20, tercera.size)
        assertEquals(TipoMovimientoStock.INICIAL, tercera.last().tipo)
        assertEquals(120, (primera + segunda + tercera).map { it.id }.distinct().size)
        assertEquals(emptyList<MovimientoStock>(), c.consultar.libro(id, antesDe = tercera.last()))
        assertEquals(listOf("m-119", "m-118"), c.consultar.libro(id, limite = 2).map { it.id })
    }

    // --- Escandallos ---

    @Test
    fun `se usa en da el plato y el formato de ahora`() = runTest {
        val id = harina()
        assertEquals(emptyList<String>(), c.consultar.usadoEn(id))
        e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(id, Milesimas(300))))
        e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(id, Milesimas(150))))
        e.escandallos.guardar("fmt-ensalada", listOf(LineaEscandallo("otro", Milesimas(150))))
        assertEquals(listOf("Secreto ibérico · Plato", "Secreto ibérico · Ración"), c.consultar.usadoEn(id))
    }

    @Test
    fun `un producto que está en un escandallo no se da de baja`() = runTest {
        val id = harina()
        e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(id, Milesimas(150))))
        e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(id, Milesimas(300))))
        val eventosAntes = e.auditoria.eventos.size
        val error = e.comoEncargado { esperaError<ErrorCuenta.TransicionInvalida> { c.baja(id) } }
        assertEquals("Quítalo antes de: Secreto ibérico · Plato, Secreto ibérico · Ración", error.message)
        assertTrue(stock.producto(id)!!.activo)
        assertEquals(eventosAntes, e.auditoria.eventos.size)

        // Quitado de los dos, ya se puede.
        e.escandallos.guardar("fmt-secreto-plato", emptyList())
        e.escandallos.guardar("fmt-secreto-racion", emptyList())
        e.comoEncargado { c.baja(id) }
        assertFalse(stock.producto(id)!!.activo)
    }

    /** El Secreto con su escandallo en los dos formatos, y [cambio] aplicado a la carta de Gestión. */
    private suspend fun secretoCon(cambio: suspend () -> Unit): String {
        val id = harina()
        e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(id, Milesimas(150))))
        e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(id, Milesimas(300))))
        cambio()
        return id
    }

    private suspend fun noMolesta(id: String, quedan: List<String>) {
        assertEquals(quedan, c.consultar.usadoEn(id))
        if (quedan.isEmpty()) {
            e.comoEncargado { c.baja(id) }
            assertFalse(stock.producto(id)!!.activo)
        } else {
            val error = e.comoEncargado { esperaError<ErrorCuenta.TransicionInvalida> { c.baja(id) } }
            assertEquals("Quítalo antes de: ${quedan.joinToString(", ")}", error.message)
        }
    }

    @Test
    fun `un plato de baja no bloquea la baja ni sale en se usa en`() = runTest {
        val id = secretoCon { e.gestionCarta.activarPlato(Ejemplos.SECRETO.id, false) }
        noMolesta(id, quedan = emptyList())
    }

    @Test
    fun `un formato de baja de un plato activo no bloquea la baja ni sale en se usa en`() = runTest {
        // Como en Room: la carta de Gestión de un plato con formatos activos solo trae los activos.
        val id = secretoCon { e.gestionCarta.guardarPlato(Ejemplos.SECRETO.copy(formatos = Ejemplos.SECRETO.formatos.take(1))) }
        noMolesta(id, quedan = listOf("Secreto ibérico · Plato"))
        e.escandallos.guardar("fmt-secreto-plato", emptyList())
        noMolesta(id, quedan = emptyList())
    }

    @Test
    fun `un plato con todos sus formatos de baja no bloquea la baja ni sale en se usa en`() = runTest {
        // Room lo trae con sus formatos de baja y la marca, para poder recuperarlos al editarlo.
        val id = secretoCon {
            val carta = e.gestionCarta.flujo.value
            e.gestionCarta.flujo.value = carta.copy(
                platos = carta.platos.map { if (it.producto.id == Ejemplos.SECRETO.id) it.copy(formatosDeBaja = true) else it },
            )
        }
        noMolesta(id, quedan = emptyList())
    }

    // --- Clasificación ---

    private val cervezas = "fam-stock-01"
    private val aperitivos = "fam-stock-06"

    private suspend fun proveedor(id: String, nombre: String, activo: Boolean = true) =
        e.maestrosStock.insertar(MaestroStock(id, TipoMaestroStock.PROVEEDOR, nombre, 1, activo))

    private suspend fun darDeBaja(tipo: TipoMaestroStock, id: String) =
        e.maestrosStock.actualizar(e.maestrosStock.maestro(tipo, id)!!.copy(activo = false))

    /** Un producto anterior a la clasificación: sin familia. */
    private suspend fun antiguo(): String = e.comoEncargado {
        c.alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, familiaId = null, exigirFamilia = false)
    }

    @Test
    fun `el alta sin familia pide la familia y no guarda nada`() = runTest {
        val error = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, familiaId = null) }
        }
        assertEquals(listOf("familia" to "Elige la familia"), campos(error))
        assertTrue(stock.guardados.isEmpty())
        assertTrue(eventos(TipoEvento.STOCK_ALTA).isEmpty())
    }

    @Test
    fun `el alta con exigirFamilia falso admite no tener familia`() = runTest {
        val id = antiguo()
        assertNull(stock.producto(id)!!.familiaId)
    }

    @Test
    fun `el alta rechaza una familia, proveedor o ubicación que no existe o está de baja en su campo`() = runTest {
        proveedor("prov-baja", "Antiguo", activo = false)
        darDeBaja(TipoMaestroStock.UBICACION, "loc-barra")
        darDeBaja(TipoMaestroStock.FAMILIA, aperitivos)
        val error = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado {
                c.alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, aperitivos, proveedorId = "prov-baja", ubicacionId = "loc-barra")
            }
        }
        assertEquals(
            listOf(
                "familia" to "Esa familia no existe o está de baja",
                "proveedor" to "Ese proveedor no existe o está de baja",
                "ubicacion" to "Esa ubicación no existe o está de baja",
            ),
            campos(error),
        )
        val noExisten = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado {
                c.alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, "nada", proveedorId = "nada", ubicacionId = "nada")
            }
        }
        assertEquals(listOf("familia", "proveedor", "ubicacion"), campos(noExisten).map { it.first })
        // Con exigirFamilia falso, una familia dada se valida igual.
        val importando = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, "nada", exigirFamilia = false) }
        }
        assertEquals(listOf("familia"), campos(importando).map { it.first })
        assertTrue(stock.guardados.isEmpty())
    }

    @Test
    fun `el alta guarda familia, tipo, proveedor y ubicación y el Registro lleva sus nombres`() = runTest {
        proveedor("prov-sur", "Distribuciones Sur")
        val id = e.comoEncargado {
            c.alta(
                "Cerveza barril", UnidadStock.L, Cents(250), Milesimas.CERO, null, cervezas,
                TipoArticulo.MERCANCIA, "prov-sur", "loc-camara",
            )
        }
        val p = stock.producto(id)!!
        assertEquals(cervezas, p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals("prov-sur", p.proveedorId)
        assertEquals("loc-camara", p.ubicacionId)
        val datos = eventos(TipoEvento.STOCK_ALTA).single().datos
        assertEquals("Cervezas", datos["familia"])
        assertEquals("MERCANCIA", datos["tipo"])
        assertEquals("Distribuciones Sur", datos["proveedor"])
        assertEquals("Cámara", datos["ubicacion"])
    }

    @Test
    fun `el alta sin proveedor ni ubicación no los apunta en el Registro y el tipo por defecto es materia prima`() = runTest {
        val id = harina()
        assertEquals(TipoArticulo.MATERIA_PRIMA, stock.producto(id)!!.tipo)
        val datos = eventos(TipoEvento.STOCK_ALTA).single().datos
        assertEquals("Cervezas", datos["familia"])
        assertEquals("MATERIA_PRIMA", datos["tipo"])
        assertFalse("proveedor" in datos)
        assertFalse("ubicacion" in datos)
    }

    @Test
    fun `cambiar solo el coste de un producto antiguo sin familia se guarda`() = runTest {
        val id = antiguo()
        e.comoEncargado { c.cambiar(id, "Sal", Cents(80), null, null, TipoArticulo.MATERIA_PRIMA, null, null) }
        val p = stock.producto(id)!!
        assertEquals(Cents(80), p.coste)
        assertNull(p.familiaId)
        assertEquals("Coste: 0,50 €/kg", eventos(TipoEvento.STOCK_CAMBIADO).single().datos["antes"])
    }

    @Test
    fun `quitar la familia de un producto que la tenía se rechaza`() = runTest {
        val id = harina()
        val error = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado { c.cambiar(id, "Harina", Cents(120), Milesimas(2_000), null, TipoArticulo.MATERIA_PRIMA, null, null) }
        }
        assertEquals(listOf("familia" to "Elige la familia"), campos(error))
        assertEquals(cervezas, stock.producto(id)!!.familiaId)
    }

    @Test
    fun `cambiar a una familia, proveedor o ubicación nuevos que no existen o están de baja se rechaza`() = runTest {
        val id = harina()
        proveedor("prov-baja", "Antiguo", activo = false)
        darDeBaja(TipoMaestroStock.UBICACION, "loc-barra")
        darDeBaja(TipoMaestroStock.FAMILIA, aperitivos)
        val error = esperaError<ErrorCuenta.DatosNoValidos> {
            e.comoEncargado {
                c.cambiar(id, "Harina", Cents(120), Milesimas(2_000), aperitivos, TipoArticulo.MATERIA_PRIMA, "prov-baja", "loc-barra")
            }
        }
        assertEquals(listOf("familia", "proveedor", "ubicacion"), campos(error).map { it.first })
        assertTrue(eventos(TipoEvento.STOCK_CAMBIADO).isEmpty())
    }

    @Test
    fun `cambiar el coste no se bloquea porque la familia, el proveedor o la ubicación que ya tenía estén de baja`() = runTest {
        proveedor("prov-sur", "Distribuciones Sur")
        val id = e.comoEncargado {
            c.alta("Harina", UnidadStock.KG, Cents(120), Milesimas.CERO, null, cervezas, TipoArticulo.MATERIA_PRIMA, "prov-sur", "loc-barra")
        }
        darDeBaja(TipoMaestroStock.FAMILIA, cervezas)
        darDeBaja(TipoMaestroStock.PROVEEDOR, "prov-sur")
        darDeBaja(TipoMaestroStock.UBICACION, "loc-barra")
        e.comoEncargado { c.cambiar(id, "Harina", Cents(150), null, cervezas, TipoArticulo.MATERIA_PRIMA, "prov-sur", "loc-barra") }
        assertEquals(Cents(150), stock.producto(id)!!.coste)
    }

    @Test
    fun `cambiar familia, tipo, proveedor y ubicación deja el antes y el después con nombres`() = runTest {
        val id = harina()
        proveedor("prov-sur", "Distribuciones Sur")
        e.comoEncargado {
            c.cambiar(id, "Harina", Cents(120), Milesimas(2_000), aperitivos, TipoArticulo.MERCANCIA, "prov-sur", "loc-camara")
        }
        val p = stock.producto(id)!!
        assertEquals(aperitivos, p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals("prov-sur", p.proveedorId)
        assertEquals("loc-camara", p.ubicacionId)
        val ev = eventos(TipoEvento.STOCK_CAMBIADO).single()
        assertEquals("Familia: Cervezas · Tipo: Materia prima · Proveedor: sin proveedor · Ubicación: sin ubicación", ev.datos["antes"])
        assertEquals("Familia: Aperitivos y snacks · Tipo: Mercancía · Proveedor: Distribuciones Sur · Ubicación: Cámara", ev.datos["despues"])
        // Quitar proveedor y ubicación es posible.
        e.comoEncargado { c.cambiar(id, "Harina", Cents(120), Milesimas(2_000), aperitivos, TipoArticulo.MERCANCIA, null, null) }
        val quitar = eventos(TipoEvento.STOCK_CAMBIADO).last()
        assertEquals("Proveedor: Distribuciones Sur · Ubicación: Cámara", quitar.datos["antes"])
        assertEquals("Proveedor: sin proveedor · Ubicación: sin ubicación", quitar.datos["despues"])
        assertNull(stock.producto(id)!!.proveedorId)
    }

    @Test
    fun `cambiar un producto antiguo a tener familia lo dice en el Registro`() = runTest {
        val id = antiguo()
        e.comoEncargado { c.cambiar(id, "Sal", Cents(50), null, cervezas, TipoArticulo.MATERIA_PRIMA, null, null) }
        val ev = eventos(TipoEvento.STOCK_CAMBIADO).single()
        assertEquals("Familia: sin familia", ev.datos["antes"])
        assertEquals("Familia: Cervezas", ev.datos["despues"])
    }
}
