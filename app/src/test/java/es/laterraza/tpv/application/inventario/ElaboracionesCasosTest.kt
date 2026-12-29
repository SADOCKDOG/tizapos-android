package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorElaboracion
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.LineaVendida
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElaboracionesCasosTest {

    private val e = Escenario()
    private val consultar = ConsultarElaboracion(e.stock)

    private val aceite = alta("Aceite", UnidadStock.L, coste = 400, inicial = 5_000)
    private val ajo = alta("Ajo", UnidadStock.KG, coste = 500, inicial = 1_000)
    private val huevo = alta("Huevo", UnidadStock.UD, coste = 20, inicial = 30_000)
    private val alioli = alta("Alioli", UnidadStock.KG, tipo = TipoArticulo.ELABORACION_PROPIA)

    /** 5,70 € de género: con 1,2 kg, a 4,75 €/kg. */
    private val receta = listOf(Gasto(aceite, Milesimas(1_000)), Gasto(ajo, Milesimas(100)), Gasto(huevo, Milesimas(6_000)))

    private fun alta(
        nombre: String, unidad: UnidadStock, coste: Long = 0, inicial: Long = 0, tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    ): String = runBlocking {
        e.comoEncargado {
            AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
                nombre, unidad, Cents(coste), Milesimas(inicial), null, "fam-stock-01", tipo,
            )
        }
    }

    private suspend fun baja(id: String) = e.stock.actualizar(e.stock.producto(id)!!.copy(activo = false))

    /** Apunta un lote un minuto después de lo último, con la sesión del encargado abierta. */
    private suspend fun elaborar(
        productoId: String, salen: Milesimas, gastos: List<Gasto>, nota: String?,
        repo: StockRepository = e.stock, auditoria: AuditLog = e.auditoria,
    ): String {
        e.reloj.ts += 60_000
        return e.comoEncargado {
            Elaborar(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)(productoId, salen, gastos, nota)
        }
    }

    /** Deshace el último lote un minuto después de lo último, con la sesión del encargado abierta. */
    private suspend fun deshacer(productoId: String = alioli, repo: StockRepository = e.stock, auditoria: AuditLog = e.auditoria) {
        e.reloj.ts += 60_000
        e.comoEncargado { DeshacerLote(e.tx, repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)(productoId) }
    }

    /** Un movimiento suelto, un minuto después de lo último. */
    private suspend fun mover(productoId: String, tipo: TipoMovimientoStock, cantidad: Long, coste: Long) {
        e.reloj.ts += 60_000
        e.stock.insertarMovimiento(
            MovimientoStock(
                e.ids.nuevo(), productoId, e.reloj.ts, e.jornada.de(e.reloj.ts), tipo, Milesimas(cantidad), Cents(coste),
                motivo = null, nota = null, porId = ENCARGADO_ID,
            ),
        )
    }

    /** Existencias, coste actual y último coste de cada producto. */
    private suspend fun foto() = listOf(aceite, ajo, huevo, alioli).map {
        Triple(e.stock.existencias(it).value, e.stock.costeActual(it)!!.value, e.stock.producto(it)!!.coste.value)
    }

    /** No se deja deshacer, lo dice y no cambia nada. */
    private suspend fun noSeDeshace(productoId: String = alioli): String {
        val antes = Triple(e.stock.guardados, e.stock.detallesGuardados, e.stock.todos())
        val apuntes = e.auditoria.eventos.size
        assertFalse(consultar.sePuedeDeshacer(productoId))
        val error = esperaError<ErrorCuenta.TransicionInvalida> { deshacer(productoId) }
        assertEquals(antes, Triple(e.stock.guardados, e.stock.detallesGuardados, e.stock.todos()))
        assertEquals(apuntes, e.auditoria.eventos.size)
        return error.message!!
    }

    private fun lotes() = e.stock.guardados.filter { it.tipo == TipoMovimientoStock.PRODUCCION }

    private fun eventos() = e.auditoria.eventos.filter { it.tipo == TipoEvento.STOCK_ELABORACION }

    private suspend fun camposDe(salen: Long, gastos: List<Gasto>, productoId: String = alioli): List<Pair<String, String>> =
        esperaError<ErrorCuenta.DatosNoValidos> { elaborar(productoId, Milesimas(salen), gastos, null) }.errores.map { it.campo to it.texto }

    // --- Apuntar ---

    @Test
    fun `un lote baja lo gastado, sube lo elaborado y le pone su coste`() = runTest {
        val id = elaborar(alioli, Milesimas(1_200), receta, "  Turno de mañana ")
        assertEquals(Milesimas(1_200), e.stock.existencias(alioli))
        assertEquals(Cents(475), e.stock.costeActual(alioli))
        assertEquals(Milesimas(4_000), e.stock.existencias(aceite))
        assertEquals(Milesimas(900), e.stock.existencias(ajo))
        assertEquals(Milesimas(24_000), e.stock.existencias(huevo))
        assertEquals(Cents(475), e.stock.producto(alioli)!!.coste)
        // Lo gastado sale a su coste y no lo cambia.
        assertEquals(listOf(400L, 500L, 20L), listOf(aceite, ajo, huevo).map { e.stock.costeActual(it)!!.value })

        suspend fun esperado(id: String, producto: String, cantidad: Long, coste: Long, nota: String) = MovimientoStock(
            id, producto, e.reloj.ts, e.jornada.de(e.reloj.ts), TipoMovimientoStock.PRODUCCION, Milesimas(cantidad), Cents(coste),
            motivo = null, nota = nota, porId = ENCARGADO_ID,
        )
        val positivo = lotes().single { it.cantidad.value > 0 }
        assertEquals(esperado(id, alioli, 1_200, 475, "Turno de mañana"), positivo)
        val salidas = lotes() - positivo
        assertEquals(
            listOf(
                esperado(salidas[0].id, aceite, -1_000, 400, "Alioli"),
                esperado(salidas[1].id, ajo, -100, 500, "Alioli"),
                esperado(salidas[2].id, huevo, -6_000, 20, "Alioli"),
            ),
            salidas,
        )
        val detalles = e.stock.detallesGuardados
        assertTrue(detalles.all { it.movimientoId == id })
        assertEquals(
            listOf(Triple(aceite, -1_000L, 400L), Triple(ajo, -100L, 500L), Triple(huevo, -6_000L, 20L)),
            detalles.map { Triple(it.productoId, it.cantidad.value, it.costeUnitario!!.value) },
        )
    }

    @Test
    fun `un segundo lote hace media con lo que queda y pasa a ser el último coste`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        // 1 L de aceite en 1 kg: 4,00 €. (1,2 × 4,75 + 1 × 4,00) / 2,2 = 4,409.
        elaborar(alioli, Milesimas(1_000), listOf(Gasto(aceite, Milesimas(1_000))), null)
        assertEquals(Milesimas(2_200), e.stock.existencias(alioli))
        assertEquals(Cents(441), e.stock.costeActual(alioli))
        assertEquals(Cents(400), e.stock.producto(alioli)!!.coste)
    }

    @Test
    fun `una elaboración puede llevar otra, a lo que costó`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        val bravas = alta("Salsa brava", UnidadStock.KG, tipo = TipoArticulo.ELABORACION_PROPIA)
        elaborar(bravas, Milesimas(500), listOf(Gasto(alioli, Milesimas(200))), null)
        assertEquals(Milesimas(1_000), e.stock.existencias(alioli))
        assertEquals(Cents(475), e.stock.costeActual(alioli))
        assertEquals(Cents(190), e.stock.costeActual(bravas))   // 0,95 € en medio kilo
    }

    @Test
    fun `vender lo que lleva la salsa baja la salsa y no lo que llevaba`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(alioli, Milesimas(50))))
        e.reloj.ts += 60_000
        val venta = Venta(
            "venta-1", "T", 1, "cuenta-x", e.reloj.ts, "emp-1", "disp-1", emptyList(), Pago(MetodoPago.EFECTIVO, Cents.ZERO, null, null),
        )
        e.descontarVenta(venta, listOf(LineaVendida("fmt-cana", 1, anulada = false)), e.reloj.ts, e.jornada.de(e.reloj.ts), "emp-1")

        assertEquals(Milesimas(1_150), e.stock.existencias(alioli))
        assertEquals(Milesimas(4_000), e.stock.existencias(aceite))
        assertEquals(Milesimas(900), e.stock.existencias(ajo))
        assertEquals(Milesimas(24_000), e.stock.existencias(huevo))
        val vendido = e.stock.guardados.single { it.tipo == TipoMovimientoStock.VENTA }
        assertEquals(alioli, vendido.productoId)
        assertEquals(Cents(475), vendido.costeUnitario)
        assertEquals(Cents(475), e.stock.costeActual(alioli))
    }

    @Test
    fun `sin existencias se elabora igual y quedan en negativo`() = runTest {
        elaborar(alioli, Milesimas(6_000), listOf(Gasto(aceite, Milesimas(5_400)), Gasto(huevo, Milesimas(31_000))), null)
        assertEquals(Milesimas(-400), e.stock.existencias(aceite))
        assertEquals(Milesimas(-1_000), e.stock.existencias(huevo))
        assertEquals(Milesimas(6_000), e.stock.existencias(alioli))
        assertEquals(Cents(463), e.stock.costeActual(alioli))   // (21,60 € + 6,20 €) / 6 kg = 4,633
        // Otro más, ya en negativo, cuenta lo gastado al coste de su última compra.
        elaborar(alioli, Milesimas(1_000), listOf(Gasto(aceite, Milesimas(1_000))), null)
        assertEquals(Milesimas(-1_400), e.stock.existencias(aceite))
        assertEquals(Cents(400), lotes().last { it.productoId == aceite }.costeUnitario)
    }

    @Test
    fun `si a algo le falta el coste el lote se apunta sin coste y no baja la media`() = runTest {
        val mostaza = alta("Mostaza", UnidadStock.KG, inicial = 1_000)
        elaborar(alioli, Milesimas(1_200), receta, null)
        val id = elaborar(alioli, Milesimas(1_000), receta + Gasto(mostaza, Milesimas(50)), null)

        assertEquals(Cents.ZERO, lotes().single { it.id == id }.costeUnitario)
        assertEquals(Milesimas(2_200), e.stock.existencias(alioli))
        assertEquals(Cents(475), e.stock.costeActual(alioli))
        assertEquals(Cents(475), e.stock.producto(alioli)!!.coste)
        assertEquals(Milesimas(950), e.stock.existencias(mostaza))
        assertEquals(Cents.ZERO, lotes().single { it.productoId == mostaza }.costeUnitario)
        assertEquals("0", eventos().last().datos["coste"])
    }

    // --- El coste de lo que ya había ---

    /** Alioli contado (0,8 kg) a última hora y con 3,00 €/kg puestos a mano sin que el libro lo sepa. */
    private suspend fun contadoConCosteAMano(ts: Long) {
        e.stock.actualizar(e.stock.producto(alioli)!!.copy(coste = Cents(300)))
        e.stock.insertarMovimiento(
            MovimientoStock(
                "zz-recuento", alioli, ts, e.jornada.de(ts), TipoMovimientoStock.RECUENTO, Milesimas(800), Cents.ZERO,
                motivo = null, nota = null, porId = ENCARGADO_ID,
            ),
        )
    }

    @Test
    fun `lo que había con un coste puesto a mano hace media con el lote, y solo lo elaborado va más tarde`() = runTest {
        // Contado en la misma milésima en que se elabora: lo elaborado tiene que irse algo más tarde.
        val ahora = e.reloj.ts + 60_000
        contadoConCosteAMano(ahora)
        elaborar(alioli, Milesimas(1_200), receta, null)

        assertEquals(ahora, e.reloj.ts)
        assertEquals(Cents(405), e.stock.costeActual(alioli))   // (0,8 × 3,00 + 1,2 × 4,75) / 2
        assertEquals(Cents(475), e.stock.producto(alioli)!!.coste)
        val fijado = e.stock.guardados.single { it.tipo == TipoMovimientoStock.COSTE }
        assertEquals(Triple(alioli, Cents(300), ahora + 1), Triple(fijado.productoId, fijado.costeUnitario, fijado.ts))
        assertEquals(List(3) { ahora } + (ahora + 2), lotes().map { it.ts })
        assertEquals(ahora, eventos().single().ts)
    }

    @Test
    fun `una hora adelantada en lo elaborado no pasa a lo gastado, ni al elaborar ni al deshacer`() = runTest {
        val manana = e.reloj.ts + 86_400_000
        contadoConCosteAMano(manana)
        elaborar(alioli, Milesimas(1_200), receta, null)
        assertEquals(List(3) { e.reloj.ts } + (manana + 2), lotes().map { it.ts })
        // Lo que se compra después cuenta en la media: (4 × 4,00 + 5 × 6,00) / 9.
        mover(aceite, TipoMovimientoStock.ENTRADA, 5_000, 600)
        assertEquals(Cents(511), e.stock.costeActual(aceite))

        deshacer()
        assertEquals(List(3) { e.reloj.ts } + (manana + 3), lotes().takeLast(4).map { it.ts })
        assertEquals(Triple(800L, 300L, 300L), foto().last())
        assertEquals(Cents(500), e.stock.costeActual(aceite))   // (9 × 5,11 + 1 × 4,00) / 10
    }

    @Test
    fun `un lote sin coste no fija el de lo que había`() = runTest {
        val mostaza = alta("Mostaza", UnidadStock.KG)
        contadoConCosteAMano(e.reloj.ts + 1)
        elaborar(alioli, Milesimas(1_000), listOf(Gasto(mostaza, Milesimas(50))), null)
        assertTrue(e.stock.guardados.none { it.tipo == TipoMovimientoStock.COSTE })
        assertEquals(Cents(300), e.stock.costeActual(alioli))
        assertEquals(Cents(300), e.stock.producto(alioli)!!.coste)
        assertEquals(List(2) { e.reloj.ts }, lotes().map { it.ts })
    }

    // --- Lo que no se admite ---

    @Test
    fun `solo el encargado, solo elaboración propia y solo productos activos`() = runTest {
        val antes = e.stock.guardados
        val casos = Elaborar(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        esperaError<ErrorCuenta.SinPermiso> { casos(alioli, Milesimas(1_200), receta, null) }
        val otroTipo = esperaError<ErrorCuenta.TransicionInvalida> {
            elaborar(aceite, Milesimas(1_000), listOf(Gasto(ajo, Milesimas(100))), null)
        }
        assertEquals("«Aceite» no es una elaboración propia", otroTipo.message)
        esperaError<ErrorCuenta.NoEncontrado> { elaborar("no-existe", Milesimas(1_000), receta, null) }
        baja(alioli)
        val deBaja = esperaError<ErrorCuenta.TransicionInvalida> { elaborar(alioli, Milesimas(1_200), receta, null) }
        assertTrue(deBaja.message, deBaja.message!!.startsWith("«Alioli» está dado de baja"))
        assertEquals(antes, e.stock.guardados)
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `cada error va a su campo`() = runTest {
        val antes = e.stock.guardados
        val sinCantidad = ErrorElaboracion.CANTIDAD.mensaje
        val repetido = ErrorElaboracion.REPETIDO.mensaje
        val noValida = ErrorStock.CantidadNoValida.mensaje
        val cero = ErrorStock.CantidadCero.mensaje
        assertEquals(listOf("salen" to sinCantidad, "gastos" to ErrorElaboracion.SIN_GASTOS.mensaje), camposDe(0, emptyList()))
        assertEquals(listOf("salen" to sinCantidad), camposDe(-1, receta))
        assertEquals(
            listOf("gasto-$aceite" to cero, "gasto-$ajo" to noValida),
            camposDe(1_000, listOf(Gasto(aceite, Milesimas(0)), Gasto(ajo, Milesimas(-1)))),
        )
        assertEquals(
            listOf("gasto-$alioli" to ErrorElaboracion.A_SI_MISMO.mensaje),
            camposDe(1_000, receta + Gasto(alioli, Milesimas(100))),
        )
        assertEquals(
            listOf("gasto-$aceite" to ErrorElaboracion.REPETIDO.mensaje),
            camposDe(1_000, receta + Gasto(aceite, Milesimas(100))),
        )
        // Repetido y las dos veces a cero: cada error, una vez.
        assertEquals(
            listOf("gasto-$aceite" to cero, "gasto-$aceite" to repetido),
            camposDe(1_000, List(2) { Gasto(aceite, Milesimas(0)) }),
        )
        assertEquals(
            listOf("gasto-$huevo" to repetido, "gasto-$huevo" to noValida),
            camposDe(1_000, listOf(Gasto(huevo, Milesimas(500)), Gasto(huevo, Milesimas(1_500)))),
        )
        assertEquals(antes, e.stock.guardados)
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `en unidades se elabora y se gasta entero`() = runTest {
        val croqueta = alta("Croqueta", UnidadStock.UD, tipo = TipoArticulo.ELABORACION_PROPIA)
        val noValida = ErrorStock.CantidadNoValida.mensaje
        assertEquals(
            listOf("salen" to noValida, "gasto-$huevo" to noValida),
            camposDe(10_500, listOf(Gasto(aceite, Milesimas(250)), Gasto(huevo, Milesimas(1_500))), croqueta),
        )
        elaborar(croqueta, Milesimas(10_000), listOf(Gasto(aceite, Milesimas(250)), Gasto(huevo, Milesimas(2_000))), null)
        assertEquals(Milesimas(10_000), e.stock.existencias(croqueta))
        assertEquals(Cents(14), e.stock.costeActual(croqueta))   // 1,40 € entre 10
    }

    @Test
    fun `gastar algo que no existe o que está de baja se rechaza`() = runTest {
        val antes = e.stock.guardados
        esperaError<ErrorCuenta.NoEncontrado> { elaborar(alioli, Milesimas(1_000), receta + Gasto("no-existe", Milesimas(1)), null) }
        baja(ajo)
        assertEquals(listOf("gasto-$ajo" to "«Ajo» está dado de baja."), camposDe(1_200, receta))
        assertEquals(antes, e.stock.guardados)
    }

    @Test
    fun `con un error no queda ningún movimiento ni apunte en el Registro`() = runTest {
        // Con un coste que fijar, para ver que también se deshace.
        contadoConCosteAMano(e.reloj.ts + 1)
        val antes = e.stock.guardados
        val productos = e.stock.todos()
        var alFallar = 0
        val sinDetalles = object : StockRepository by e.stock {
            override suspend fun insertarDetalles(detalles: List<DetalleMovimiento>) {
                alFallar = e.stock.guardados.size - antes.size
                throw IllegalStateException("disco lleno")
            }
        }
        esperaError<IllegalStateException> { elaborar(alioli, Milesimas(1_200), receta, null, repo = sinDetalles) }
        assertEquals(5, alFallar)   // el coste fijado, tres salidas y lo elaborado
        assertEquals(antes, e.stock.guardados)
        assertTrue(eventos().isEmpty())

        val sinRegistro = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) {
                alFallar = e.stock.detallesGuardados.size
                throw IllegalStateException("disco lleno")
            }
        }
        esperaError<IllegalStateException> { elaborar(alioli, Milesimas(1_200), receta, null, auditoria = sinRegistro) }
        assertEquals(3, alFallar)
        assertEquals(antes, e.stock.guardados)
        assertEquals(emptyList<DetalleMovimiento>(), e.stock.detallesGuardados)
        assertEquals(productos, e.stock.todos())
        assertTrue(eventos().isEmpty())
        assertNull(consultar.ultimo(alioli))
    }

    // --- El último lote ---

    @Test
    fun `el último lote se recuerda, y lo que está de baja se dice y no se carga`() = runTest {
        assertNull(consultar.ultimo(alioli))
        elaborar(alioli, Milesimas(1_200), receta, null)
        assertEquals(LoteAnterior(Milesimas(1_200), receta, emptyList()), consultar.ultimo(alioli))

        // El orden es el que se escribió, no el de los nombres ni el de los ids.
        val otra = listOf(Gasto(huevo, Milesimas(9_000)), Gasto(aceite, Milesimas(1_500)), Gasto(ajo, Milesimas(150)))
        elaborar(alioli, Milesimas(1_800), otra, null)
        assertEquals(LoteAnterior(Milesimas(1_800), otra, emptyList()), consultar.ultimo(alioli))
        // Ser gastado no es ser elaborado.
        assertNull(consultar.ultimo(aceite))

        baja(aceite)
        assertEquals(LoteAnterior(Milesimas(1_800), listOf(otra[0], otra[2]), listOf("Aceite")), consultar.ultimo(alioli))
    }

    // --- Deshacer ---

    private val conAceite = listOf(Gasto(aceite, Milesimas(2_250)))   // 9,00 €

    @Test
    fun `deshacer devuelve lo gastado y deja el coste medio como estaba`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        mover(alioli, TipoMovimientoStock.VENTA, -200, 475)
        val antes = foto()
        assertEquals(Triple(1_000L, 475L, 475L), antes.last())
        val lote = elaborar(alioli, Milesimas(1_000), conAceite, "Doble")
        assertEquals(Triple(2_000L, 688L, 900L), foto().last())
        assertTrue(consultar.sePuedeDeshacer(alioli))

        val yaEstaban = e.stock.guardados
        deshacer()
        assertEquals(antes, foto())
        assertEquals(yaEstaban, e.stock.guardados.dropLast(2))
        val (vuelve, contrario) = e.stock.guardados.takeLast(2)
        fun esperado(id: String, producto: String, cantidad: Long, coste: Long, nota: String?) = MovimientoStock(
            id, producto, e.reloj.ts, yaEstaban.last().jornada, TipoMovimientoStock.PRODUCCION, Milesimas(cantidad), Cents(coste),
            motivo = null, nota = nota, porId = ENCARGADO_ID,
        )
        assertEquals(esperado(vuelve.id, aceite, 2_250, 400, "Alioli"), vuelve)
        assertEquals(esperado(contrario.id, alioli, -1_000, 475, null), contrario)
        // El contrario lleva lo que vuelve, en positivo; lo que vuelve no lleva nada colgando.
        val detalles = e.stock.detalles(listOf(lote, vuelve.id, contrario.id))
        assertEquals(setOf(lote, contrario.id), detalles.keys)
        assertEquals(
            listOf(Triple(aceite, 2_250L, 400L)),
            detalles.getValue(contrario.id).map { Triple(it.productoId, it.cantidad.value, it.costeUnitario!!.value) },
        )
    }

    @Test
    fun `deshacer el primer lote deja el producto sin existencias y sin coste, como estaba`() = runTest {
        val antes = foto()
        elaborar(alioli, Milesimas(1_200), receta, null)
        deshacer()
        assertEquals(antes, foto())
        assertEquals(Triple(0L, 0L, 0L), foto().last())
        assertEquals(Cents.ZERO, e.stock.guardados.last().costeUnitario)
        // Lo que se cuente después tampoco coge el del lote equivocado.
        mover(alioli, TipoMovimientoStock.RECUENTO, 2_000, e.stock.costeParaApuntar(alioli).value)
        assertNull(e.stock.estadoCoste(alioli).medio)
    }

    @Test
    fun `si el libro no dice el coste de antes del lote, al deshacer queda sin saberse`() = runTest {
        // Puesto a mano sin existencias: no está en el libro.
        e.stock.actualizar(e.stock.producto(alioli)!!.copy(coste = Cents(300)))
        elaborar(alioli, Milesimas(1_200), receta, null)
        deshacer()
        assertEquals(Triple(0L, 0L, 0L), foto().last())
    }

    @Test
    fun `si la salsa ya se ha vendido o contado no se puede deshacer`() = runTest {
        for (tipo in listOf(TipoMovimientoStock.VENTA, TipoMovimientoStock.RECUENTO)) {
            elaborar(alioli, Milesimas(1_200), receta, null)
            assertTrue(consultar.sePuedeDeshacer(alioli))
            mover(alioli, tipo, -50, 475)
            val texto = noSeDeshace()
            assertTrue(texto, "«Alioli»" in texto && "«Corrección»" in texto)
        }
    }

    @Test
    fun `si se ha cambiado el coste a mano después del lote no se puede deshacer`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        mover(alioli, TipoMovimientoStock.COSTE, 0, 600)
        noSeDeshace()
    }

    @Test
    fun `que se haya movido lo gastado no impide deshacer`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        mover(aceite, TipoMovimientoStock.VENTA, -500, 400)
        mover(ajo, TipoMovimientoStock.COSTE, 0, 900)
        baja(huevo)
        deshacer()
        assertEquals(Milesimas(4_500), e.stock.existencias(aceite))
        assertEquals(Cents(400), e.stock.costeActual(aceite))
        assertEquals(Milesimas(1_000), e.stock.existencias(ajo))
        assertEquals(Cents(860), e.stock.costeActual(ajo))   // 0,9 kg a 9,00 € y 0,1 kg que vuelve a 5,00 €
        assertEquals(Milesimas(30_000), e.stock.existencias(huevo))
        assertFalse(e.stock.producto(huevo)!!.activo)
    }

    @Test
    fun `no se deshace dos veces el mismo lote`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        deshacer()
        noSeDeshace()
    }

    @Test
    fun `con dos lotes solo se deshace el último`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        elaborar(alioli, Milesimas(1_000), conAceite, null)
        deshacer()
        noSeDeshace()
        assertEquals(Triple(1_200L, 475L, 475L), foto().last())
    }

    @Test
    fun `tras deshacer, el lote deshecho sigue saliendo para repetirlo corregido`() = runTest {
        elaborar(alioli, Milesimas(12_000), receta, null)
        deshacer()
        assertEquals(LoteAnterior(Milesimas(12_000), receta, emptyList()), consultar.ultimo(alioli))
        elaborar(alioli, Milesimas(1_200), receta, null)
        assertEquals(Triple(1_200L, 475L, 475L), foto().last())
        assertTrue(consultar.sePuedeDeshacer(alioli))
    }

    @Test
    fun `sin lotes no hay nada que deshacer`() = runTest {
        noSeDeshace()
        noSeDeshace(aceite)
        // Gastado en un lote, pero no elaborado.
        elaborar(alioli, Milesimas(1_200), receta, null)
        noSeDeshace(aceite)
    }

    @Test
    fun `el último coste vuelve al de antes, sin contar los lotes deshechos ni lo que volvió`() = runTest {
        mover(alioli, TipoMovimientoStock.ENTRADA, 1_000, 300)
        e.stock.actualizar(e.stock.producto(alioli)!!.copy(coste = Cents(300)))
        elaborar(alioli, Milesimas(1_000), conAceite, null)
        deshacer()
        assertEquals(Triple(1_000L, 300L, 300L), foto().last())

        // Otra elaboración gasta alioli y se deshace: lo que vuelve no es un lote ni una compra.
        val bravas = alta("Salsa brava", UnidadStock.KG, tipo = TipoArticulo.ELABORACION_PROPIA)
        mover(alioli, TipoMovimientoStock.ENTRADA, 1_000, 0)   // un regalo: la media baja a 1,50 € y el último coste no
        elaborar(bravas, Milesimas(500), listOf(Gasto(alioli, Milesimas(200))), null)
        deshacer(bravas)
        val antes = foto()
        assertEquals(Triple(2_000L, 150L, 300L), antes.last())

        elaborar(alioli, Milesimas(1_200), receta, null)
        deshacer()
        assertEquals(antes, foto())
    }

    @Test
    fun `si no se sabía el coste de lo que había, al deshacer vuelve a no saberse`() = runTest {
        mover(alioli, TipoMovimientoStock.RECUENTO, 2_000, 0)
        val antes = foto()
        elaborar(alioli, Milesimas(1_000), conAceite, null)
        assertEquals(Triple(3_000L, 900L, 900L), foto().last())
        deshacer()
        assertEquals(antes, foto())
        assertNull(e.stock.estadoCoste(alioli).medio)
        val (contrario, sinSaber) = e.stock.guardados.takeLast(2)
        assertEquals(-1_000L, contrario.cantidad.value)
        assertEquals(
            listOf(alioli, TipoMovimientoStock.COSTE, Milesimas.CERO, Cents.ZERO, contrario.ts + 1),
            listOf(sinSaber.productoId, sinSaber.tipo, sinSaber.cantidad, sinSaber.costeUnitario, sinSaber.ts),
        )
        noSeDeshace()
    }

    @Test
    fun `un coste que se había quitado a mano no vuelve al deshacer`() = runTest {
        mover(alioli, TipoMovimientoStock.ENTRADA, 1_000, 300)
        mover(alioli, TipoMovimientoStock.COSTE, 0, 0)
        mover(alioli, TipoMovimientoStock.VENTA, -1_000, 0)
        val antes = foto()
        elaborar(alioli, Milesimas(1_000), conAceite, null)
        deshacer()
        assertEquals(antes, foto())
        assertEquals(Cents.ZERO, e.stock.producto(alioli)!!.coste)
    }

    @Test
    fun `si el lote tampoco tenía coste, al deshacerlo no hay ninguno que quitar`() = runTest {
        val mostaza = alta("Mostaza", UnidadStock.KG, inicial = 1_000)
        mover(alioli, TipoMovimientoStock.RECUENTO, 2_000, 0)
        elaborar(alioli, Milesimas(1_000), listOf(Gasto(mostaza, Milesimas(50))), null)
        deshacer()
        assertTrue(e.stock.guardados.none { it.tipo == TipoMovimientoStock.COSTE })
        assertEquals(Triple(2_000L, 0L, 0L), foto().last())
        assertNull(e.stock.estadoCoste(alioli).medio)
    }

    @Test
    fun `deshacer un lote sin coste no toca el último coste`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        val mostaza = alta("Mostaza", UnidadStock.KG, inicial = 1_000)
        // Puesto a mano sin existencias: no está en el libro.
        mover(alioli, TipoMovimientoStock.VENTA, -1_200, 475)
        for (aMano in listOf(Cents(520), Cents.ZERO)) {
            e.stock.actualizar(e.stock.producto(alioli)!!.copy(coste = aMano))
            elaborar(alioli, Milesimas(1_000), listOf(Gasto(mostaza, Milesimas(50))), null)
            deshacer()
            assertEquals(aMano, e.stock.producto(alioli)!!.coste)
        }
        assertEquals(Milesimas(1_000), e.stock.existencias(mostaza))
        assertEquals(Cents.ZERO, e.stock.costeActual(mostaza))
    }

    @Test
    fun `un último coste cambiado a mano después del lote no se pierde al deshacer`() = runTest {
        // Con las existencias en negativo el cambio no queda en el libro y no impide deshacer.
        mover(alioli, TipoMovimientoStock.ENTRADA, 1_000, 300)
        mover(alioli, TipoMovimientoStock.VENTA, -6_000, 300)
        elaborar(alioli, Milesimas(1_200), receta, null)
        e.stock.actualizar(e.stock.producto(alioli)!!.copy(coste = Cents(520)))
        deshacer()
        assertEquals(Cents(520), e.stock.producto(alioli)!!.coste)
        assertEquals(Milesimas(-5_000), e.stock.existencias(alioli))
    }

    @Test
    fun `el coste que se fijó antes del lote se queda, y lo contrario va detrás aunque el reloj no avance`() = runTest {
        contadoConCosteAMano(e.reloj.ts + 60_000)
        elaborar(alioli, Milesimas(1_200), receta, null)
        val tsLote = lotes().last().ts
        assertTrue(consultar.sePuedeDeshacer(alioli))
        e.reloj.ts -= 60_000   // `deshacer` lo adelanta un minuto: queda como al elaborar
        deshacer()
        assertTrue(e.reloj.ts < tsLote)
        // Cada uno, detrás del suyo.
        assertEquals(List(3) { e.reloj.ts + 1 } + (tsLote + 1), lotes().takeLast(4).map { it.ts })
        assertEquals(1, e.stock.guardados.count { it.tipo == TipoMovimientoStock.COSTE })
        assertEquals(Triple(800L, 300L, 300L), foto().last())
        assertEquals(e.reloj.ts, e.auditoria.eventos.last().ts)
        noSeDeshace()
    }

    @Test
    fun `solo el encargado deshace, y solo en un producto activo`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        val antes = e.stock.guardados
        val casos = DeshacerLote(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        esperaError<ErrorCuenta.SinPermiso> { casos(alioli) }
        esperaError<ErrorCuenta.NoEncontrado> { deshacer("no-existe") }
        baja(alioli)
        val deBaja = esperaError<ErrorCuenta.TransicionInvalida> { deshacer() }
        assertTrue(deBaja.message, deBaja.message!!.startsWith("«Alioli» está dado de baja"))
        assertEquals(antes, e.stock.guardados)
    }

    @Test
    fun `si falla el Registro no se deshace nada`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, null)
        elaborar(alioli, Milesimas(1_000), conAceite, null)
        val antes = Triple(e.stock.guardados, e.stock.detallesGuardados, e.stock.todos())
        val sinRegistro = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = throw IllegalStateException("disco lleno")
        }
        esperaError<IllegalStateException> { deshacer(auditoria = sinRegistro) }
        assertEquals(antes, Triple(e.stock.guardados, e.stock.detallesGuardados, e.stock.todos()))
        assertTrue(consultar.sePuedeDeshacer(alioli))
    }

    @Test
    fun `el Registro guarda el lote deshecho, con lo que se quita en positivo`() = runTest {
        elaborar(alioli, Milesimas(1_200), receta, " Para el sábado ")
        val delLote = eventos().single()
        deshacer()
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.STOCK_ELABORACION_DESHECHA }
        assertEquals(TipoEntidad.PRODUCTO_STOCK to alioli, ev.tipoEntidad to ev.entidadId)
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals(delLote.datos + ("movimientoId" to e.stock.guardados.last().id), ev.datos)
        assertEquals("1200", ev.datos["cantidad"])
    }

    // --- El Registro ---

    @Test
    fun `el Registro guarda lo que salió, su coste y lo gastado`() = runTest {
        val id = elaborar(alioli, Milesimas(1_200), receta, " Para el sábado ")
        val ev = eventos().single()
        assertEquals(TipoEntidad.PRODUCTO_STOCK, ev.tipoEntidad)
        assertEquals(alioli, ev.entidadId)
        assertEquals(ENCARGADO_ID, ev.empleadoId)
        assertEquals(e.reloj.ts, ev.ts)
        assertEquals(
            mapOf(
                "movimientoId" to id, "cantidad" to "1200", "unidad" to "KG", "coste" to "475",
                "gastos" to "$aceite=1000,$ajo=100,$huevo=6000", "nota" to "Para el sábado",
            ),
            ev.datos,
        )
        assertEquals(receta, leerDatosEscandallo(ev.datos["gastos"]).map { Gasto(it.productoStockId, it.cantidad) })

        elaborar(alioli, Milesimas(1_200), receta, "  ")
        assertNull(eventos().last().datos["nota"])
        assertNull(lotes().last { it.productoId == alioli }.nota)
    }
}
