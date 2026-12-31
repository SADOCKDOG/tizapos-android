package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.AVISO_COSTE
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Margen
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CartaGestionViewModelTest {

    private val despachador = UnconfinedTestDispatcher()

    @get:Rule val main = ReglaMain(despachador)
    private val e = Escenario()
    private val tic = MutableStateFlow(e.reloj.ts)
    private val vm by lazy { cartaGestion(casosGestion(e), tic) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `editar un precio`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "11") else f }))
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.producto
        assertEquals(Cents(1100), guardado.formatos.first().precio)
    }

    @Test
    fun `los errores salen junto a cada campo y la ficha sigue abierta`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = ""))
        vm.guardar()
        assertEquals(listOf("nombre"), vm.estado.value.errores.map { it.campo })
        assertEquals("", vm.estado.value.borrador!!.nombre)
    }

    @Test
    fun `si lo escrito ya vale pero está en una cuenta abierta, los errores de antes se quitan`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[1].id)
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(nombre = "", formatos = b.formatos.take(1)))
        vm.guardar()
        assertEquals(listOf("nombre"), vm.estado.value.errores.map { it.campo })
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = b.nombre))
        vm.guardar()
        assertTrue(vm.estado.value.dialogo is DialogoCarta.NoSePuede)
        assertEquals(emptyList<ErrorCampo>(), vm.estado.value.errores)
    }

    @Test
    fun `un formato con el id de otro plato no enseña el UUID, sino un texto genérico`() = runTest {
        val ajeno = e.gestionCarta.carta().platos
            .first { it.producto.id != Ejemplos.SECRETO.id }.producto.formatos.first().id
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(id = ajeno) else f }))
        vm.guardar()
        val error = vm.estado.value.errores.single()
        assertEquals("formato.0", error.campo)
        assertEquals(TEXTO_FORMATO_RECHAZADO, error.texto)
        assertFalse(ajeno in error.texto)
        assertTrue(vm.estado.value.borrador != null)
    }

    @Test
    fun `un plato con todos los formatos de baja avisa de que al guardar se activarán`() = runTest {
        val c = e.gestionCarta.carta()
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map { if (it.producto.id == Ejemplos.SECRETO.id) it.copy(formatosDeBaja = true) else it },
        )
        vm.editar(Ejemplos.SECRETO.id)
        assertTrue(vm.estado.value.reactivaFormatos)
        vm.cerrarFicha()
        assertFalse(vm.estado.value.reactivaFormatos)
        vm.editar(Ejemplos.CANA.id)
        assertFalse(vm.estado.value.reactivaFormatos)
    }

    @Test
    fun `editar un plato que ya no está no abre la ficha`() = runTest {
        vm.editar("no-existe")
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `el encargado marca y quita un agotado desde Gestión aunque los camareros no puedan`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        val plato = Ejemplos.SECRETO

        vm.marcarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id in vm.estado.value.agotados)
        assertEquals("emp-encargado", e.agotados.vigente(plato.id, e.reloj.ts)!!.marcadoPor)

        vm.quitarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id !in vm.estado.value.agotados)
        assertNull(e.agotados.vigente(plato.id, e.reloj.ts))
    }

    private fun guardado(id: String) = e.gestionCarta.flujo.value.platos.first { it.producto.id == id }.producto

    @Test
    fun `la descripción, fuera de carta y los alérgenos revisados se guardan, y cancelar no guarda`() = runTest {
        val antes = guardado(Ejemplos.SECRETO.id)
        fun rellenar() {
            vm.editar(antes.id)
            vm.cambiarBorrador(vm.estado.value.borrador!!.copy(descripcion = " A la brasa ", fueraDeCarta = true, alergenosRevisados = true))
        }
        rellenar()
        vm.pedirCerrarFicha()
        assertTrue(vm.estado.value.dialogo is DialogoCarta.Descartar)
        vm.descartar()
        assertEquals(antes, guardado(antes.id))

        rellenar()
        vm.guardar()
        assertEquals(antes.copy(descripcion = "A la brasa", fueraDeCarta = true, alergenosRevisados = true), guardado(antes.id))
    }

    @Test
    fun `cambiar los alérgenos en la ficha conserva la marca de revisados`() = runTest {
        e.gestionCarta.guardarPlato(Ejemplos.SECRETO.copy(alergenosRevisados = true))
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(alergenos = setOf(Alergeno.SOJA)))
        vm.guardar()
        assertEquals(setOf(Alergeno.SOJA), guardado(Ejemplos.SECRETO.id).alergenos)
        assertTrue(guardado(Ejemplos.SECRETO.id).alergenosRevisados)
    }

    @Test
    fun `en un producto nuevo, marcar y desmarcar no deja cambios que descartar`() = runTest {
        vm.editar(null)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(descripcion = "x", fueraDeCarta = true, alergenosRevisados = true))
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(descripcion = "", fueraDeCarta = false, alergenosRevisados = false))
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.dialogo)
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `el encargado ofrece hoy un plato fuera de carta y deja de ofrecerlo`() = runTest {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.gestionCarta.guardarPlato(plato)
        vm.ofrecerHoy(plato.id, plato.nombre)
        assertEquals(setOf(plato.id), vm.estado.value.ofrecidos)
        vm.dejarDeOfrecer(plato.id, plato.nombre)
        assertEquals(emptySet<String>(), vm.estado.value.ofrecidos)
    }

    @Test
    fun `ofrecer con cambios sin guardar deja el borrador como estaba y no guarda nada`() = runTest {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.gestionCarta.guardarPlato(plato)
        vm.editar(plato.id)
        val cambiado = vm.estado.value.borrador!!.copy(nombre = "Otro nombre", descripcion = "A medias")
        vm.cambiarBorrador(cambiado)
        vm.ofrecerHoy(plato.id, plato.nombre)
        assertEquals(setOf(plato.id), vm.estado.value.ofrecidos)
        assertEquals(cambiado, vm.estado.value.borrador)
        assertEquals(plato, guardado(plato.id))
        vm.pedirCerrarFicha()
        assertTrue(vm.estado.value.dialogo is DialogoCarta.Descartar)
    }

    @Test
    fun `a las 6 lo ofrecido y lo agotado caducan solos`() = runTest {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.gestionCarta.guardarPlato(plato)
        vm.ofrecerHoy(plato.id, plato.nombre)
        vm.marcarAgotado(plato.id, plato.nombre)
        assertEquals(setOf(plato.id), vm.estado.value.ofrecidos)

        e.reloj.ts = e.ofertas.todas.value.single().hasta
        tic.value = e.reloj.ts
        assertEquals(emptySet<String>(), vm.estado.value.ofrecidos)
        assertEquals(emptySet<String>(), vm.estado.value.agotados)
    }

    @Test
    fun `Se ve en la web se guarda con la familia, y cancelar pregunta y no guarda`() = runTest {
        val id = "fam-carnes"
        fun enWeb() = e.gestionCarta.flujo.value.familias.first { it.familia.id == id }.familia.enWeb
        vm.editarNombre(TipoBaja.FAMILIA, id)
        assertTrue(vm.estado.value.edicionNombre!!.enWeb)
        vm.cambiarEnWeb(false)
        vm.pedirCerrarFicha()
        assertTrue(vm.estado.value.dialogo is DialogoCarta.Descartar)
        vm.descartar()
        assertTrue(enWeb())

        vm.editarNombre(TipoBaja.FAMILIA, id)
        vm.cambiarEnWeb(false)
        vm.guardarNombre()
        assertFalse(enWeb())
        vm.editarNombre(TipoBaja.FAMILIA, id)
        assertFalse(vm.estado.value.edicionNombre!!.enWeb)
    }

    @Test
    fun `pedir la baja de un plato abre la confirmación con las franjas`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        val d = vm.estado.value.dialogo as DialogoCarta.ConfirmarBaja
        assertEquals("Secreto ibérico", d.nombre)
        assertTrue(d.detalle!!.startsWith("Se ofrece ahora en "))
    }

    @Test
    fun `confirmar la baja bloqueada abre No se puede`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        vm.confirmarBaja()
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «Secreto ibérico»", d.titulo)
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)"), d.vinculos)
    }

    @Test
    fun `la baja confirmada avisa en breve`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        vm.confirmarBaja()
        assertNull(vm.estado.value.dialogo)
        assertEquals("Producto «Secreto ibérico» dado de baja", vm.mensaje.value)
    }

    @Test
    fun `cerrar la ficha sin cambios no pregunta y con cambios pide descartar`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.borrador)
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = "Secreto ibérico asado"))
        vm.pedirCerrarFicha()
        assertEquals(DialogoCarta.Descartar("Secreto ibérico"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.borrador)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `renombrar un maestro en uso pide confirmación`() = runTest {
        vm.editarNombre(TipoBaja.FORMATO, "fn-plato")
        vm.cambiarNombre("Ración grande")
        vm.guardarNombre()
        assertEquals(DialogoCarta.ConfirmarRenombre("fn-plato", "Plato", "Ración grande", 1), vm.estado.value.dialogo)
        vm.confirmarRenombre()
        assertEquals("Ración grande", vm.estado.value.carta!!.nombresFormato.first { it.id == "fn-plato" }.nombre)
        assertEquals("Formato «Ración grande» guardado", vm.mensaje.value)
    }

    @Test
    fun `renombrar un maestro en uso a un nombre repetido deja el error en el campo sin preguntar`() = runTest {
        vm.editarNombre(TipoBaja.FORMATO, "fn-plato")
        vm.cambiarNombre("tapa")
        vm.guardarNombre()
        assertNull(vm.estado.value.dialogo)
        assertEquals(listOf(ErrorCampo("nombre", "ya hay un formato con ese nombre")), vm.estado.value.errores)
        assertEquals("tapa", vm.estado.value.edicionNombre!!.texto)
        assertEquals("Plato", vm.estado.value.carta!!.nombresFormato.first { it.id == "fn-plato" }.nombre)
    }

    @Test
    fun `pedir la baja de un maestro en uso abre No se puede sin confirmar`() = runTest {
        vm.pedirBaja(TipoBaja.FORMATO, "fn-plato")
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «Plato»", d.titulo)
        assertTrue(d.vinculos.single().startsWith("lo usa"))
    }

    @Test
    fun `pedir la baja de una familia con platos activos abre No se puede sin confirmar`() = runTest {
        val familia = vm.estado.value.carta!!.familias.first { it.familia.id == Ejemplos.SECRETO.familiaId }.familia
        vm.pedirBaja(TipoBaja.FAMILIA, familia.id)
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «${familia.nombre}»", d.titulo)
        assertTrue(d.vinculos.single().startsWith("tiene "))
    }

    @Test
    fun `recuperar un maestro cuyo nombre ya usa otro activo abre No se puede`() = runTest {
        vm.pedirBaja(TipoBaja.FORMATO, "fn-tapa")
        vm.confirmarBaja()
        vm.editarNombre(TipoBaja.FORMATO, null)
        vm.cambiarNombre("Tapa")
        vm.guardarNombre()
        vm.recuperarFormato("fn-tapa")
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede recuperar «Tapa»", d.titulo)
        assertEquals(listOf("ya hay otro activo con ese nombre"), d.vinculos)
    }

    @Test
    fun `los avisos de éxito concuerdan con el tipo y llevan el nombre`() = runTest {
        vm.editarNombre(TipoBaja.FAMILIA, null)
        vm.cambiarNombre("Bebidas")
        vm.guardarNombre()
        assertEquals("Familia «Bebidas» guardada", vm.mensaje.value)
        val id = vm.estado.value.carta!!.familias.first { it.familia.nombre == "Bebidas" }.familia.id
        vm.pedirBaja(TipoBaja.FAMILIA, id)
        vm.confirmarBaja()
        assertEquals("Familia «Bebidas» dada de baja", vm.mensaje.value)
        vm.recuperarFamilia(id)
        assertEquals("Familia «Bebidas» recuperada", vm.mensaje.value)
        vm.pedirBaja(TipoBaja.FORMATO, "fn-tapa")
        vm.confirmarBaja()
        assertEquals("Formato «Tapa» dado de baja", vm.mensaje.value)
        vm.recuperarFormato("fn-tapa")
        assertEquals("Formato «Tapa» recuperado", vm.mensaje.value)
    }

    @Test
    fun `guardar con coste alto avisa pero guarda`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(coste = "99") else f }))
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), vm.estado.value.avisos)
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        assertEquals("Producto «Secreto ibérico» guardado", vm.mensaje.value)
    }

    private fun segundos() = vm.estado.value.carta!!.pases.first { it.id == Ejemplos.SEGUNDOS.id }

    @Test
    fun `el aviso en espera se pone, se queda al renombrar y se quita`() = runTest {
        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        vm.cambiarAviso("2x")
        assertEquals("", vm.estado.value.edicionAviso!!.texto)
        vm.cambiarAviso("20")
        vm.guardarAviso()
        assertNull(vm.estado.value.edicionAviso)
        assertEquals(20, segundos().avisoMinutos)

        vm.editarNombre(TipoBaja.PASE, Ejemplos.SEGUNDOS.id)
        vm.cambiarNombre("Principales")
        vm.guardarNombre()
        vm.cambiarMarchaPase(Ejemplos.SEGUNDOS.id, true)
        assertEquals(20, segundos().avisoMinutos)

        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        assertEquals("20", vm.estado.value.edicionAviso!!.texto)
        vm.quitarAviso()
        assertNull(segundos().avisoMinutos)
    }

    @Test
    fun `un aviso fuera de rango deja el error en el campo`() = runTest {
        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        vm.cambiarAviso("0")
        vm.guardarAviso()
        assertEquals(listOf(ErrorCampo("aviso", "entre 1 y 180 minutos")), vm.estado.value.errores)
        assertTrue(vm.estado.value.edicionAviso != null)
        assertNull(segundos().avisoMinutos)
    }

    // --- El coste de la referencia ---

    @Test
    fun `la ficha calcula el coste y el margen con el coste medio, y los rehace al entrar mercancía`() {
        runBlocking {
            e.stock.conDosCompras("stk-refresco")
            e.escandallos.guardar("fmt-ensalada", listOf(LineaEscandallo("stk-refresco", Milesimas(1_000))))
        }
        vm.editar(Ejemplos.ENSALADA.id)
        val formato = vm.estado.value.borrador!!.formatos.single()
        assertEquals(Cents.of(1, 50), vm.estado.value.costeCalculado(formato))
        // 8 € con el 10 %: 7,27 € sin IVA; 7,27 − 1,50 = 5,77 €, el 79 %.
        assertEquals(Margen(Cents(577), 79), vm.estado.value.margenDe(formato))

        // 20 más a 2,00 €, lo que ya costó la última compra: la media pasa a 1,75 €.
        runBlocking { e.comoEncargado { casosGestion(e).entradaDeMercancia("stk-refresco", Milesimas(20_000), Cents.of(2), null) } }
        assertEquals(Cents.of(1, 75), vm.estado.value.costeCalculado(formato))
    }

    // --- Crear un producto de inventario desde la referencia ---

    /** Un puerto que retiene la lista mientras [lista] es falso, espera a [puerta] al escribir y puede fallar. */
    private class StockLento(private val base: StockRepository) : StockRepository by base {
        val lista = MutableStateFlow(true)
        val puerta = CompletableDeferred<Unit>()
        var falla = false

        override fun observar() = base.observar().onEach { lista.first { it } }

        override suspend fun insertarMovimiento(m: MovimientoStock) {
            puerta.await()
            check(!falla) { "fallo de la base" }
            base.insertarMovimiento(m)
        }
    }

    private fun conStock(stock: StockRepository) = cartaGestion(casosGestion(e, stock = stock))

    private fun CartaGestionViewModel.alta() = estado.value.altaInventario!!

    private fun CartaGestionViewModel.filas() = estado.value.edicionEscandallo!!.filas

    /** La referencia de la ensalada con el alta de [nombre] abierta y la familia «Panadería» elegida. */
    private fun CartaGestionViewModel.altaDe(nombre: String) {
        editar(Ejemplos.ENSALADA.id)
        abrirEscandallo(0)
        abrirAltaInventario(nombre)
        cambiarAltaInventario(alta().copy(familiaId = PANADERIA))
    }

    private fun enStock() = runBlocking { e.stock.todos() }

    @Test
    fun `el producto de inventario creado desde la referencia queda en Stock sin existencias y añadido a ella`() {
        vm.editar(Ejemplos.ENSALADA.id)
        vm.abrirEscandallo(0)
        vm.abrirAltaInventario(" Pan de molde ")
        assertEquals(AltaInventario("Pan de molde"), vm.alta())
        vm.cambiarAltaInventario(vm.alta().copy(familiaId = PANADERIA, tipo = TipoArticulo.MERCANCIA, unidad = UnidadStock.KG, coste = "2,50"))
        vm.guardarAltaInventario()

        val p = enStock().single()
        assertEquals(
            ProductoStock(p.id, "Pan de molde", UnidadStock.KG, Cents(250), null, true, p.creadoTs, PANADERIA, TipoArticulo.MERCANCIA),
            p,
        )
        assertEquals(listOf(Milesimas(0)), e.stock.guardadosDe(p.id).map { it.cantidad })
        assertNull(vm.estado.value.altaInventario)
        assertEquals(listOf(FilaEscandallo(p.id, "")), vm.filas())
        assertEquals("Producto de inventario «Pan de molde» creado", vm.mensaje.value)
    }

    @Test
    fun `lo que ya llevaba la referencia se conserva y la ficha se guarda con el recién creado`() {
        runBlocking { e.stock.insertar(ProductoStock("stk-sal", "Sal", UnidadStock.KG, Cents(50), null, activo = true, creadoTs = Ejemplos.T0)) }
        vm.editar(Ejemplos.ENSALADA.id)
        vm.abrirEscandallo(0)
        vm.anadirIngrediente("stk-sal")
        vm.cambiarCantidadIngrediente("stk-sal", "0,1")
        vm.abrirAltaInventario("Pan")
        vm.cambiarAltaInventario(vm.alta().copy(familiaId = PANADERIA))
        vm.guardarAltaInventario()
        val pan = enStock().single { it.nombre == "Pan" }
        assertEquals(listOf(FilaEscandallo("stk-sal", "0,1"), FilaEscandallo(pan.id, "")), vm.filas())

        // Sin coste escrito se guarda como 0 y la ficha avisa de que falta.
        assertEquals(Cents.ZERO, pan.coste)
        assertEquals(listOf("Pan"), vm.estado.value.sinCosteEdicion)
        vm.cambiarCantidadIngrediente(pan.id, "2")
        vm.aceptarEscandallo()
        vm.guardar()
        assertEquals(
            listOf(LineaEscandallo("stk-sal", Milesimas(100)), LineaEscandallo(pan.id, Milesimas(2_000))),
            runBlocking { e.escandallos.escandallo("fmt-ensalada") },
        )
    }

    @Test
    fun `si la lista de stock aún no lo trae, espera a que llegue antes de añadirlo`() {
        val lento = StockLento(e.stock).apply { puerta.complete(Unit) }
        val vm = conStock(lento)
        vm.altaDe("Pan")
        lento.lista.value = false
        vm.guardarAltaInventario()
        assertEquals("Pan", enStock().single().nombre)
        assertTrue(vm.estado.value.stock.isEmpty())
        assertTrue(vm.alta().guardando)
        assertTrue(vm.filas().isEmpty())

        lento.lista.value = true
        assertNull(vm.estado.value.altaInventario)
        assertEquals(listOf(FilaEscandallo(enStock().single().id, "")), vm.filas())
    }

    @Test
    fun `si la lista de stock no llega, deja de esperar, dice que ya está creado y después se puede elegir`() {
        val lento = StockLento(e.stock).apply { puerta.complete(Unit) }
        val vm = conStock(lento)
        vm.altaDe("Pan")
        lento.lista.value = false
        vm.guardarAltaInventario()
        despachador.scheduler.advanceTimeBy(ESPERA_LISTA_STOCK_MS + 1)

        assertNull(vm.estado.value.altaInventario)
        assertTrue(vm.filas().isEmpty())
        assertEquals(listOf(ErrorCampo(CAMPO_GENERAL, textoCreadoSinAnadir("Pan"))), vm.estado.value.edicionEscandallo!!.errores)

        lento.lista.value = true
        assertTrue("fuera de plazo no se añade solo", vm.filas().isEmpty())
        val id = enStock().single().id
        vm.anadirIngrediente(id)
        assertEquals(listOf(FilaEscandallo(id, "")), vm.filas())
        assertTrue(vm.estado.value.edicionEscandallo!!.errores.isEmpty())
    }

    @Test
    fun `si se cierra la referencia o la ficha mientras espera, no se añade nada ni queda nada bloqueado`() {
        val cierres = listOf<(CartaGestionViewModel) -> Unit>({ it.cerrarEscandallo() }, { it.cerrarFicha() }, { it.descartar() })
        cierres.forEachIndexed { i, cerrar ->
            val lento = StockLento(e.stock).apply { puerta.complete(Unit) }
            val vm = conStock(lento)
            vm.altaDe("Pan $i")
            lento.lista.value = false
            vm.guardarAltaInventario()
            assertTrue(vm.alta().guardando)
            cerrar(vm)
            assertNull(vm.estado.value.edicionEscandallo)
            assertNull(vm.estado.value.altaInventario)

            // Otra referencia, con otra alta a medias, no recibe lo de la anterior.
            vm.altaDe("Otro")
            lento.lista.value = true
            despachador.scheduler.advanceTimeBy(ESPERA_LISTA_STOCK_MS + 1)
            assertTrue(vm.filas().isEmpty())
            assertEquals(AltaInventario("Otro", PANADERIA), vm.alta())
            assertTrue(enStock().any { it.nombre == "Pan $i" })
        }
    }

    @Test
    fun `abrir la referencia de otro formato mientras espera quita el alta y no recibe el producto`() {
        val lento = StockLento(e.stock).apply { puerta.complete(Unit) }
        val vm = conStock(lento)
        vm.editar(Ejemplos.SECRETO.id)
        vm.abrirEscandallo(0)
        vm.abrirAltaInventario("Pan")
        vm.cambiarAltaInventario(vm.alta().copy(familiaId = PANADERIA))
        lento.lista.value = false
        vm.guardarAltaInventario()
        assertTrue(vm.alta().guardando)

        vm.abrirEscandallo(1)
        assertNull(vm.estado.value.altaInventario)
        lento.lista.value = true
        assertEquals(1, vm.estado.value.edicionEscandallo!!.indice)
        assertTrue(vm.filas().isEmpty())
        assertEquals(listOf("Pan"), enStock().map { it.nombre })
    }

    @Test
    fun `sin familia o con un nombre que ya existe, el error sale en su campo y no se pierde lo escrito`() {
        runBlocking { e.stock.insertar(ProductoStock("stk-sal", "Sal", UnidadStock.KG, Cents(50), null, activo = true, creadoTs = Ejemplos.T0)) }
        vm.editar(Ejemplos.ENSALADA.id)
        vm.abrirEscandallo(0)
        vm.abrirAltaInventario("Pan")
        val escrito = vm.alta().copy(unidad = UnidadStock.KG, coste = "1,20")
        vm.cambiarAltaInventario(escrito)
        vm.guardarAltaInventario()
        assertEquals(escrito.copy(errores = listOf(ErrorCampo("familia", "Elige la familia"))), vm.alta())

        val repetido = escrito.copy(nombre = "sal", familiaId = PANADERIA)
        vm.cambiarAltaInventario(repetido)
        assertEquals("al escribir se van los errores", repetido, vm.alta())
        vm.guardarAltaInventario()
        assertEquals(listOf("nombre"), vm.alta().errores.map { it.campo })
        assertEquals(repetido, vm.alta().copy(errores = emptyList()))
        assertEquals(listOf("Sal"), enStock().map { it.nombre })
        assertTrue(vm.filas().isEmpty())
    }

    @Test
    fun `un coste mal escrito lo dice en su campo y no crea nada`() {
        vm.altaDe("Pan")
        for (malo in listOf("abc", "1,2,3", "-1")) {
            vm.cambiarAltaInventario(vm.alta().copy(coste = malo))
            vm.guardarAltaInventario()
            assertEquals(malo, listOf(ErrorCampo("coste", MENSAJE_COSTE)), vm.alta().errores)
            assertEquals(malo, vm.alta().coste)
        }
        assertTrue(enStock().isEmpty())
    }

    @Test
    fun `mientras guarda el alta no admite otro toque, ni cambios, ni cancelar`() {
        val lento = StockLento(e.stock)
        val vm = conStock(lento)
        vm.altaDe("Pan")
        vm.guardarAltaInventario()
        val enviada = vm.alta()
        assertTrue(enviada.guardando)
        vm.guardarAltaInventario()
        vm.cambiarAltaInventario(enviada.copy(nombre = "Otro", guardando = false))
        vm.cerrarAltaInventario()
        vm.abrirAltaInventario("Otro")
        assertEquals(enviada, vm.alta())

        lento.puerta.complete(Unit)
        assertNull(vm.estado.value.altaInventario)
        assertEquals(listOf("Pan"), enStock().map { it.nombre })
        assertEquals(1, vm.filas().size)
        assertEquals("un segundo intento lo taparía con «nombre repetido»", "Producto de inventario «Pan» creado", vm.mensaje.value)
    }

    @Test
    fun `un error inesperado o de permiso sale en el alta, la libera y se puede reintentar`() {
        val lento = StockLento(e.stock).apply { puerta.complete(Unit); falla = true }
        val vm = conStock(lento)
        vm.altaDe("Pan")
        vm.guardarAltaInventario()
        assertEquals(AltaInventario("Pan", PANADERIA, errores = listOf(ErrorCampo(CAMPO_GENERAL, MENSAJE_FALLO_INESPERADO))), vm.alta())

        lento.falla = false
        e.sesion.cerrar()
        vm.guardarAltaInventario()
        assertEquals(listOf(ErrorCampo(CAMPO_GENERAL, "No tienes permiso para gestionar el stock")), vm.alta().errores)
        assertFalse(vm.alta().guardando)
        assertTrue(enStock().isEmpty())

        e.sesion.abrir()
        vm.guardarAltaInventario()
        assertNull(vm.estado.value.altaInventario)
        assertEquals(1, vm.filas().size)
    }

    @Test
    fun `si falla con la referencia ya cerrada, lo dice el aviso general`() {
        val lento = StockLento(e.stock).apply { falla = true }
        val vm = conStock(lento)
        vm.altaDe("Pan")
        vm.guardarAltaInventario()
        vm.cerrarFicha()
        lento.puerta.complete(Unit)
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.mensaje.value)
        assertNull(vm.estado.value.altaInventario)
        assertTrue(enStock().isEmpty())
    }

    @Test
    fun `cancelar el alta vuelve a la referencia sin crear nada, y sin referencia abierta no se abre`() {
        vm.editar(Ejemplos.ENSALADA.id)
        vm.abrirAltaInventario("Pan")
        assertNull(vm.estado.value.altaInventario)
        vm.abrirEscandallo(0)
        vm.abrirAltaInventario("Pan")
        assertEquals("Pan", vm.alta().nombre)
        vm.cerrarAltaInventario()
        assertNull(vm.estado.value.altaInventario)
        assertTrue(vm.filas().isEmpty())
        assertTrue(enStock().isEmpty())
    }

    // --- Producto nuevo desde el inventario ---

    private fun enInventario(
        id: String,
        nombre: String,
        tipo: TipoArticulo = TipoArticulo.MERCANCIA,
        unidad: UnidadStock = UnidadStock.UD,
        activo: Boolean = true,
        familiaId: String? = null,
    ) = runBlocking { e.stock.insertar(ProductoStock(id, nombre, unidad, Cents(40), null, activo, Ejemplos.T0, familiaId, tipo)) }

    @Test
    fun `desde inventario solo se ofrece la mercancía activa en unidades, por familia y con buscador`() {
        enInventario("stk-pan", "Pan de barra", familiaId = PANADERIA)
        enInventario("stk-refresco", "Refresco de limón")
        enInventario("stk-agua", "Agua")
        enInventario("stk-harina", "Harina", tipo = TipoArticulo.MATERIA_PRIMA)
        enInventario("stk-salsa", "Salsa", tipo = TipoArticulo.ELABORACION_PROPIA)
        enInventario("stk-granel", "Vino a granel", unidad = UnidadStock.L)
        enInventario("stk-viejo", "Refresco viejo", activo = false)
        fun ofrecido(busqueda: String) = vm.estado.value.mercanciaAgrupada(busqueda).map { (f, l) -> f to l.map { it.nombre } }

        assertEquals(listOf("Panadería" to listOf("Pan de barra"), "Sin familia" to listOf("Agua", "Refresco de limón")), ofrecido(""))
        assertEquals(listOf("Sin familia" to listOf("Refresco de limón")), ofrecido("LIMON"))
        assertTrue(ofrecido("harina").isEmpty())
    }

    @Test
    fun `desde inventario propone lo de un producto nuevo, con el nombre, el formato Unidad con 1 ud de referencia y el precio en blanco`() {
        enInventario("stk-refresco", "Refresco de cola")
        vm.elegirFamilia(Ejemplos.SECRETO.familiaId)
        vm.editar(null)
        val nuevo = vm.estado.value.borrador!!
        assertEquals(Ejemplos.SECRETO.puestoId, nuevo.puestoId)
        vm.cerrarFicha()

        vm.nuevoDesdeInventario("stk-refresco")
        val formato = nuevo.formatos.single().copy(nombreId = "fn-unidad", precio = "", referencia = listOf(LineaEscandallo("stk-refresco", Milesimas(1_000))))
        assertEquals(nuevo.copy(nombre = "Refresco de cola", formatos = listOf(formato)), vm.estado.value.borrador)

        // Lo propuesto no es un cambio: cancelar no pregunta.
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.dialogo)
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `sin un formato Unidad activo, desde inventario propone el de un producto nuevo`() {
        enInventario("stk-refresco", "Refresco de cola")
        val carta = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value =
            carta.copy(nombresFormato = carta.nombresFormato.map { if (it.id == "fn-unidad") it.copy(activo = false) else it })
        vm.editar(null)
        val propuesto = vm.estado.value.borrador!!.formatos.single().nombreId
        vm.cerrarFicha()

        vm.nuevoDesdeInventario("stk-refresco")
        assertEquals(propuesto, vm.estado.value.borrador!!.formatos.single().nombreId)
    }

    @Test
    fun `sin precio lo dice en su campo, y con él queda en la carta con su referencia`() {
        enInventario("stk-refresco", "Refresco de cola")
        vm.nuevoDesdeInventario("stk-refresco")
        vm.guardar()
        assertEquals(listOf("formato.0.precio"), vm.estado.value.errores.map { it.campo })

        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(precio = "2,20") }))
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val p = e.gestionCarta.flujo.value.platos.single { it.producto.nombre == "Refresco de cola" }.producto
        assertEquals(Cents(220), p.formatos.single().precio)
        assertEquals(
            listOf(LineaEscandallo("stk-refresco", Milesimas(1_000))),
            runBlocking { e.escandallos.escandallo(p.formatos.single().id) },
        )
        assertEquals(listOf("Refresco de cola"), vm.estado.value.enLaCarta("stk-refresco"))
    }

    @Test
    fun `lo que no se ofrece desde inventario no abre la ficha`() {
        enInventario("stk-harina", "Harina", tipo = TipoArticulo.MATERIA_PRIMA)
        vm.nuevoDesdeInventario("stk-harina")
        vm.nuevoDesdeInventario("no-existe")
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `ya en la carta cuenta los productos activos con formatos activos, cada uno una vez`() {
        val linea = listOf(LineaEscandallo("stk-refresco", Milesimas(1_000)))
        enInventario("stk-refresco", "Refresco de cola")
        assertTrue(vm.estado.value.enLaCarta("stk-refresco").isEmpty())
        runBlocking {
            (Ejemplos.SECRETO.formatos + Ejemplos.ENSALADA.formatos + Ejemplos.CANA.formatos).forEach { e.escandallos.guardar(it.id, linea) }
        }
        assertEquals(listOf("Caña", "Ensalada mixta", "Secreto ibérico"), vm.estado.value.enLaCarta("stk-refresco"))

        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map {
                when (it.producto.id) {
                    Ejemplos.CANA.id -> it.copy(activo = false)
                    Ejemplos.ENSALADA.id -> it.copy(formatosDeBaja = true)
                    else -> it
                }
            },
        )
        assertEquals(listOf("Secreto ibérico"), vm.estado.value.enLaCarta("stk-refresco"))
    }

    private fun referencias(vararg formatos: String) = runBlocking {
        formatos.forEach { e.escandallos.guardar(it, listOf(LineaEscandallo("stk-refresco", Milesimas(1_000)))) }
    }

    private fun pendientes() = vm.estado.value.sinReferencia.map { p -> p.producto.nombre to p.formatos.map { it.nombre } }

    @Test
    fun `sin referencia salen los productos activos con lo que les falta, no los de baja ni los de formatos de baja`() {
        referencias("fmt-secreto-plato")
        assertEquals(
            setOf("Caña" to listOf("Caña"), "Ensalada mixta" to listOf("Unidad"), "Secreto ibérico" to listOf("Ración")),
            pendientes().toSet(),
        )

        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map {
                when (it.producto.id) {
                    Ejemplos.CANA.id -> it.copy(activo = false)
                    Ejemplos.ENSALADA.id -> it.copy(formatosDeBaja = true)
                    else -> it
                }
            },
        )
        assertEquals(listOf("Secreto ibérico" to listOf("Ración")), pendientes())
        referencias("fmt-secreto-racion")
        assertTrue(pendientes().isEmpty())
    }

    @Test
    fun `lo que falta va por familia en el orden de la carta, también en una de baja, y sin familias vacías`() {
        val c = e.gestionCarta.flujo.value
        val otro = Ejemplos.SECRETO.copy(
            id = "prod-otro", nombre = "Abanico", orden = 2,
            formatos = Ejemplos.SECRETO.formatos.map { it.copy(id = "otro-${it.id}", productoId = "prod-otro") },
        )
        val orden = mapOf("fam-carnes" to 1, "fam-bebidas" to 2, "fam-varios" to 3)
        e.gestionCarta.flujo.value = c.copy(
            familias = c.familias.map { it.copy(familia = it.familia.copy(orden = orden.getValue(it.familia.id)), activa = it.familia.id != "fam-bebidas") },
            // El orden es el del producto, no el de llegada ni el alfabético.
            platos = listOf(PlatoGestion(otro, true)) + c.platos,
        )
        referencias("fmt-ensalada")
        assertEquals(
            listOf("fam-carnes" to listOf("Secreto ibérico", "Abanico"), "fam-bebidas" to listOf("Caña")),
            vm.estado.value.sinReferenciaPorFamilia.map { (f, l) -> f.familia.id to l.map { it.producto.nombre } },
        )
    }

    @Test
    fun `una referencia puesta en la ficha no cuenta hasta que se guarda`() {
        referencias("fmt-cana", "fmt-secreto-plato", "fmt-secreto-racion")
        enInventario("stk-refresco", "Refresco de cola")
        vm.abrirSinReferencia()
        vm.editar(Ejemplos.ENSALADA.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(referencia = listOf(LineaEscandallo("stk-refresco", Milesimas(1_000)))) }))
        assertEquals(listOf("Ensalada mixta" to listOf("Unidad")), pendientes())
        assertTrue(vm.estado.value.verSinReferencia)

        vm.guardar()
        assertNull(vm.estado.value.borrador)
        assertTrue(pendientes().isEmpty())
        assertFalse(vm.estado.value.verSinReferencia)

        // Cerrada de verdad: un pendiente nuevo no la vuelve a abrir solo.
        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.CANA.copy(id = "prod-doble", formatos = Ejemplos.CANA.formatos.map { it.copy(id = "fmt-doble") })) }
        assertEquals(1, pendientes().size)
        assertFalse(vm.estado.value.verSinReferencia)
    }

    @Test
    fun `si el último se completa por otra vía con su ficha abierta, se cierra la lista y la ficha sigue como estaba`() {
        referencias("fmt-cana", "fmt-secreto-plato", "fmt-secreto-racion")
        vm.abrirSinReferencia()
        vm.editar(Ejemplos.ENSALADA.id)
        val aMedias = vm.estado.value.borrador!!.copy(nombre = "Ensalada de la casa")
        vm.cambiarBorrador(aMedias)

        referencias("fmt-ensalada")
        assertFalse(vm.estado.value.verSinReferencia)
        assertEquals(aMedias, vm.estado.value.borrador)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `sin nada pendiente la lista no se abre, y se puede cerrar sin completar`() {
        vm.abrirSinReferencia()
        assertTrue(vm.estado.value.verSinReferencia)
        vm.cerrarSinReferencia()
        assertFalse(vm.estado.value.verSinReferencia)

        referencias("fmt-cana", "fmt-ensalada", "fmt-secreto-plato", "fmt-secreto-racion")
        vm.abrirSinReferencia()
        assertFalse(vm.estado.value.verSinReferencia)
    }

    // --- Márgenes de toda la carta ---

    private fun margenes() = vm.estado.value.filasDeMargen

    @Test
    fun `los márgenes salen de los formatos activos de los productos activos, con las cifras de la ficha`() {
        enInventario("stk-refresco", "Refresco de cola")
        runBlocking {
            e.stock.conDosCompras("stk-medio")
            e.stock.insertar(ProductoStock("stk-pan", "Pan", UnidadStock.KG, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
            e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo("stk-refresco", Milesimas(1_000))))
            e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo("stk-medio", Milesimas(2_000))))
            e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo("stk-pan", Milesimas(100))))
        }
        assertEquals(setOf("Caña", "Unidad", "Plato", "Ración"), margenes().map { it.formato }.toSet())
        val fichas = Ejemplos.SECRETO.formatos + Ejemplos.ENSALADA.formatos + Ejemplos.CANA.formatos
        for (f in fichas) {
            vm.editar(f.productoId)
            val deLaFicha = vm.estado.value.borrador!!.formatos.single { it.id == f.id }
            val fila = margenes().single { it.productoId == f.productoId && it.formato == f.nombre }
            assertEquals(f.nombre, vm.estado.value.margenDe(deLaFicha), fila.margen)
            assertEquals(f.nombre, vm.estado.value.sinCosteDe(deLaFicha), fila.falta)
            vm.cerrarFicha()
        }
        // El coste es el medio (1,50 €), no el de la última compra (2,00 €).
        assertEquals(Cents(300), margenes().single { it.formato == "Plato" }.coste)

        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map {
                when (it.producto.id) {
                    Ejemplos.CANA.id -> it.copy(activo = false)
                    Ejemplos.ENSALADA.id -> it.copy(formatosDeBaja = true)
                    else -> it
                }
            },
        )
        assertEquals(setOf("Plato", "Ración"), margenes().map { it.formato }.toSet())
    }

    @Test
    fun `los márgenes no cambian con lo escrito en la ficha hasta que se guarda`() {
        vm.abrirMargenes()
        val familia = vm.estado.value.familiaId
        val antes = margenes()
        vm.editar(Ejemplos.ENSALADA.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(precio = "2,20") }))
        assertEquals(antes, margenes())
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        assertTrue(vm.estado.value.verMargenes)
        assertEquals(familia, vm.estado.value.familiaId)
        assertEquals(Margen(Cents(-40), -20), margenes().first().margen)   // 2,00 € sin IVA y 2,40 € de coste a mano
    }

    @Test
    fun `con el coste a mano a 0 o en blanco no hay margen, ni en la ficha ni en la lista, y se guarda lo escrito`() {
        fun fila() = margenes().single { it.productoId == Ejemplos.ENSALADA.id }
        fun guardado() = e.gestionCarta.flujo.value.platos.single { it.producto.id == Ejemplos.ENSALADA.id }.producto.formatos.single().coste
        for ((escrito, enLaBase) in listOf("0" to Cents.ZERO, "" to null)) {
            vm.editar(Ejemplos.ENSALADA.id)
            val b = vm.estado.value.borrador!!
            vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(coste = escrito) }))
            assertNull("«$escrito»", vm.estado.value.margenDe(vm.estado.value.borrador!!.formatos.single()))
            vm.guardar()
            assertNull(vm.estado.value.borrador)
            assertEquals(enLaBase, guardado())
            assertNull("«$escrito»", fila().margen)
            assertEquals(false, fila().costeAMano)
        }
    }

    @Test
    fun `la lista de márgenes y la de sin referencia no se abren a la vez`() {
        vm.abrirSinReferencia()
        vm.abrirMargenes()
        assertEquals(true to false, vm.estado.value.let { it.verMargenes to it.verSinReferencia })
        vm.abrirSinReferencia()
        assertEquals(false to true, vm.estado.value.let { it.verMargenes to it.verSinReferencia })
        vm.abrirMargenes()
        vm.cerrarMargenes()
        assertEquals(false to false, vm.estado.value.let { it.verMargenes to it.verSinReferencia })
    }

    private companion object {
        const val PANADERIA = "fam-stock-12"
    }

    @Test
    fun `mientras exporta la carta otro toque no hace nada, y al acabar avisa y se puede repetir`() = runTest {
        val suelta = CompletableDeferred<Unit>()
        var llamadas = 0
        e.descargas.alGuardar = { llamadas++; suelta.await() }
        vm.exportarCarta()
        assertTrue(vm.estado.value.exportando)
        vm.exportarCarta()
        assertNull(vm.mensaje.value)
        suelta.complete(Unit)
        assertEquals(1, llamadas)
        assertFalse(vm.estado.value.exportando)
        assertEquals("Guardado en Descargas: ${e.descargas.ficheros.single().nombre}", vm.mensaje.value)
        vm.exportarCarta()
        assertEquals(2, e.descargas.ficheros.size)
    }

    @Test
    fun `si la exportación falla lo dice y se puede repetir, también con un error inesperado`() = runTest {
        e.descargas.fallo = java.io.IOException("Disco lleno")
        vm.exportarCarta()
        assertEquals("No se pudo guardar el CSV: Disco lleno", vm.mensaje.value)
        assertFalse(vm.estado.value.exportando)

        e.descargas.fallo = null
        e.tx.antesDeEntrar = { error("base cerrada") }
        vm.exportarCarta()
        assertEquals(MENSAJE_FALLO_INESPERADO, vm.mensaje.value)
        assertFalse(vm.estado.value.exportando)

        e.tx.antesDeEntrar = null
        vm.exportarCarta()
        assertEquals(1, e.descargas.ficheros.size)
    }
}
