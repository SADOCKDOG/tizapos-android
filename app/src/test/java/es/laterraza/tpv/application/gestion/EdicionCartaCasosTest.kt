package es.laterraza.tpv.application.gestion

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.application.inventario.datosEscandallo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaCasosTest {

    private val e = Escenario().also {
        runBlocking {
            it.abrirCaja()
            it.stock.insertar(ProductoStock(CERVEZA, "Cerveza", UnidadStock.UD, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
            it.stock.insertar(ProductoStock(LIMON, "Limón", UnidadStock.UD, Cents(10), null, activo = true, creadoTs = Ejemplos.T0))
            it.stock.insertar(ProductoStock(VIEJO, "Barril viejo", UnidadStock.UD, Cents(200), null, activo = false, creadoTs = Ejemplos.T0))
        }
    }
    private val guardar = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.escandallos, e.stock, e.ofertas)
    private val baja = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.ofertas)
    private val recuperar = RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val familia = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val bajaFamilia = DarDeBajaFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)

    private val recuperarFamilia = RecuperarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)

    private val plato = Ejemplos.SECRETO

    @Test
    fun `sin la sesión del encargado no se cambia nada ni se audita`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(BorradorPlato.desde(plato).copy(nombre = "Otro")) }
        esperaError<ErrorCuenta.SinPermiso> { baja(plato.id) }
        assertEquals(0, e.auditoria.eventos.size)
        assertEquals(plato.nombre, e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto.nombre)
    }

    @Test
    fun `editar un precio guarda y deja el antes y el después`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val nuevo = guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "12,50") else f }))
        assertEquals(Cents(1250), nuevo.formatos.first().precio)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PRODUCTO_CAMBIADO, ev.tipo)
        assertTrue(ev.datos.getValue("antes") != ev.datos.getValue("despues"))
        assertEquals("emp-encargado", ev.empleadoId)
    }

    @Test
    fun `un plato no válido no se guarda ni se audita`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(BorradorPlato.desde(plato).copy(nombre = "")) }
        assertEquals("nombre", err.errores.single().campo)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `un alta nueva va al final de su familia`() = runTest {
        e.sesion.abrir()
        val p = guardar(BorradorPlato(null, "Presa", plato.familiaId, plato.puestoId, plato.paseId, 10, listOf(BorradorFormato(null, "fn-plato", "9", referencia = ref())), emptySet()))
        assertEquals(listOf(TipoEvento.PRODUCTO_CREADO, TipoEvento.ESCANDALLO_CAMBIADO), e.auditoria.eventos.map { it.tipo })
        val hermanos = e.gestionCarta.carta().platos.map { it.producto }.filter { it.familiaId == plato.familiaId }
        assertEquals(hermanos.maxOf { it.orden }, p.orden)
    }

    @Test
    fun `un precio de más de 18 cifras es un error de campo y no una excepción`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "9".repeat(25)) else f }))
        }
        assertEquals("formato.0.precio", err.errores.single().campo)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `un formato de otro plato se rechaza y no se reasigna`() = runTest {
        e.sesion.abrir()
        val otro = e.gestionCarta.carta().platos.map { it.producto }.first { it.id != plato.id }
        val b = BorradorPlato.desde(plato)
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(b.copy(formatos = b.formatos + BorradorFormato(otro.formatos.first().id, "fn-tapa", "5")))
        }
        assertEquals("formato.${b.formatos.size}", err.errores.single().campo)
        assertEquals(0, e.auditoria.eventos.size)
        assertEquals(otro.formatos.map { it.id }, e.gestionCarta.carta().platos.first { it.producto.id == otro.id }.producto.formatos.map { it.id })
    }

    @Test
    fun `un plato con id que no está en la carta no se da de alta`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.NoEncontrado> { guardar(BorradorPlato.desde(plato).copy(id = "no-existe")) }
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `el precio y el coste tienen tope de 9999,99 euros`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        fun con(precio: String, coste: String = "") = b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = precio, coste = coste) else f })
        assertEquals(Cents(999_999), guardar(con("9999,99", "9999,99")).formatos.first().precio)
        val p = esperaError<ErrorCuenta.DatosNoValidos> { guardar(con("10000,00")) }
        assertEquals(ErrorCampo("formato.0.precio", "el precio es demasiado alto"), p.errores.single())
        val c = esperaError<ErrorCuenta.DatosNoValidos> { guardar(con("5", "10000")) }
        assertEquals(ErrorCampo("formato.0.coste", "el coste es demasiado alto"), c.errores.single())
    }

    @Test
    fun `un mismo formato repetido en el formulario se rechaza`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val repetido = b.formatos.first()
        esperaError<ErrorCuenta.DatosNoValidos> { guardar(b.copy(formatos = listOf(repetido, repetido))) }
    }

    @Test
    fun `dar de baja y recuperar`() = runTest {
        e.sesion.abrir()
        baja(plato.id)
        assertFalse(e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.activo)
        recuperar(plato.id)
        assertTrue(e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.activo)
        assertEquals(listOf(TipoEvento.PRODUCTO_BAJA, TipoEvento.PRODUCTO_RECUPERADO), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `familias, alta, nombre obligatorio y baja`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.DatosNoValidos> { familia(null, " ") }
        val f = familia(null, "Pizzas")
        bajaFamilia(f.id)
        assertFalse(e.gestionCarta.carta().familias.first { it.familia.id == f.id }.activa)
        assertEquals(listOf(TipoEvento.FAMILIA_CREADA, TipoEvento.FAMILIA_BAJA), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `no se da de baja un plato con líneas en una mesa abierta`() = runTest {
        e.sesion.abrir()
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        val err = esperaError<ErrorCuenta.EnUso> { baja(Ejemplos.SECRETO.id) }
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)"), err.vinculos)
        assertEquals("Cóbrala o anula esas líneas antes.", err.queHacer)
    }

    @Test
    fun `no se quita un formato que está en una cuenta abierta`() = runTest {
        e.sesion.abrir()
        val s = Ejemplos.SECRETO
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, s.id, s.formatos[1].id)
        val b = BorradorPlato.desde(s).let { it.copy(formatos = it.formatos.take(1)) }
        val err = esperaError<ErrorCuenta.EnUso> { guardar(b) }
        assertEquals("guardar", err.accion)
    }

    @Test
    fun `cambiar el precio con la cuenta abierta sí se puede`() = runTest {
        e.sesion.abrir()
        val s = Ejemplos.SECRETO
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, s.id, s.formatos[0].id)
        val b = BorradorPlato.desde(s).let { it.copy(formatos = it.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "10") else f }) }
        guardar(b)
    }

    @Test
    fun `no se da de baja una familia con platos activos`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.EnUso> { bajaFamilia(Ejemplos.SECRETO.familiaId) }
        assertEquals(listOf("tiene 1 producto activo: Secreto ibérico"), err.vinculos)
    }

    @Test
    fun `cobrada la cuenta, el plato ya se da de baja`() = runTest {
        e.sesion.abrir()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, entregado = Cents.of(20))
        baja(Ejemplos.SECRETO.id)
        assertFalse(e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.activo)
    }

    @Test
    fun `no se pasa un plato activo a una familia de baja`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.ENSALADA.id)
        bajaFamilia(Ejemplos.ENSALADA.familiaId)
        val b = BorradorPlato.desde(Ejemplos.SECRETO).copy(familiaId = Ejemplos.ENSALADA.familiaId)
        val err = esperaError<ErrorCuenta.EnUso> { guardar(b) }
        assertEquals(listOf("la familia «fam-varios» está de baja"), err.vinculos) // FakeCatalogo nombra la familia con su id
    }

    @Test
    fun `no se crea un plato en una familia de baja`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.SECRETO.id)
        bajaFamilia(Ejemplos.SECRETO.familiaId)
        val nuevo = BorradorPlato(null, "Chuletón", Ejemplos.SECRETO.familiaId, "puesto-cocina", "pase-segundos", 10, listOf(BorradorFormato(null, "fn-plato", "20", referencia = ref())), emptySet())
        val err = esperaError<ErrorCuenta.EnUso> { guardar(nuevo) }
        assertEquals("No se puede guardar «Chuletón»", err.titulo)
    }

    @Test
    fun `no se recupera un plato con la familia de baja, y la familia sí se recupera`() = runTest {
        e.sesion.abrir()
        baja(Ejemplos.SECRETO.id)
        bajaFamilia(Ejemplos.SECRETO.familiaId)
        val err = esperaError<ErrorCuenta.EnUso> { recuperar(Ejemplos.SECRETO.id) }
        assertEquals("recuperar", err.accion)
        recuperarFamilia(Ejemplos.SECRETO.familiaId)
        recuperar(Ejemplos.SECRETO.id)
    }

    @Test
    fun `no se recupera una familia si otra activa ya tiene su nombre`() = runTest {
        e.sesion.abrir()
        val vieja = familia(null, "Postres")
        bajaFamilia(vieja.id)
        familia(null, "  POSTRES ")
        val err = esperaError<ErrorCuenta.EnUso> { recuperarFamilia(vieja.id) }
        assertEquals("No se puede recuperar «Postres»", err.titulo)
        assertEquals(listOf("ya hay otro activo con ese nombre"), err.vinculos)
        assertEquals("Cámbiale el nombre antes de recuperarlo.", err.queHacer)
        assertFalse(e.gestionCarta.carta().familias.first { it.familia.id == vieja.id }.activa)
    }

    @Test
    fun `coste mayor que el precio se guarda con aviso en la auditoría`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(Ejemplos.SECRETO).let { it.copy(formatos = it.formatos.mapIndexed { i, f -> if (i == 0) f.copy(coste = "99") else f }) }
        guardar(b)
        assertEquals("coste>precio formato Plato", e.auditoria.eventos.last().datos["aviso"])
    }

    @Test
    fun `guardar un plato sin cambios no lo reescribe ni lo audita`() = runTest {
        e.sesion.abrir()
        val p = guardar(BorradorPlato.desde(plato))
        assertEquals(plato, p)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `con todos los formatos de baja, guardar sin cambios los reactiva y lo apunta`() = runTest {
        e.sesion.abrir()
        val c = e.gestionCarta.carta()
        e.gestionCarta.flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == plato.id) it.copy(formatosDeBaja = true) else it })
        guardar(BorradorPlato.desde(plato))
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PRODUCTO_CAMBIADO, ev.tipo)
        assertEquals("1", ev.datos["formatosReactivados"])
    }

    @Test
    fun `guardar una familia sin cambios no la audita`() = runTest {
        e.sesion.abrir()
        val f = familia(null, "Pizzas")
        familia(f.id, " Pizzas ")
        assertEquals(listOf(TipoEvento.FAMILIA_CREADA), e.auditoria.eventos.map { it.tipo })
    }

    // ---- La referencia a inventario de cada formato ----

    private fun ref(id: String = CERVEZA, ud: Long = 1) = listOf(LineaEscandallo(id, Milesimas(ud * 1_000)))

    private fun nuevo(vararg formatos: BorradorFormato) =
        BorradorPlato(null, "Presa", plato.familiaId, plato.puestoId, plato.paseId, 10, formatos.toList(), emptySet())

    private suspend fun productos() = e.gestionCarta.carta().platos.map { it.producto.id }

    @Test
    fun `un producto nuevo con un formato sin referencia no se guarda`() = runTest {
        e.sesion.abrir()
        val antes = productos()
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = ref()), BorradorFormato(null, "fn-racion", "15")))
        }
        assertEquals(listOf(ErrorCampo("formato.1.referencia", FALTA_REFERENCIA)), err.errores)
        assertEquals(antes, productos())
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `un producto nuevo fuera de carta se guarda sin referencia, y se completa después`() = runTest {
        e.sesion.abrir()
        val sin = nuevo(BorradorFormato(null, "fn-plato", "9"), BorradorFormato(null, "fn-racion", "15", referencia = emptyList()))
        val p = guardar(sin.copy(fueraDeCarta = true))
        assertTrue(p.fueraDeCarta)
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(listOf(TipoEvento.PRODUCTO_CREADO), e.auditoria.eventos.map { it.tipo })

        val b = BorradorPlato.desde(p)
        guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(referencia = ref()) else f }))
        assertEquals(ref(), e.escandallos.escandallo(p.formatos[0].id))
        // Una vez puesta, es como la de cualquiera: no se quita.
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(referencia = emptyList()) else f }))
        }
        assertEquals(listOf(ErrorCampo("formato.0.referencia", REFERENCIA_NO_SE_QUITA)), err.errores)
    }

    @Test
    fun `fuera de carta, una referencia mal puesta sigue sin guardarse`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = ref(VIEJO))).copy(fueraDeCarta = true))
        }
        assertEquals("formato.0.referencia", err.errores.single().campo)
    }

    @Test
    fun `un producto nuevo al que se le quita fuera de carta vuelve a exigir la referencia`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9")).copy(fueraDeCarta = false))
        }
        assertEquals(listOf(ErrorCampo("formato.0.referencia", FALTA_REFERENCIA)), err.errores)
    }

    @Test
    fun `uno guardado sin referencia que deja de ser fuera de carta la exige en cada formato que no la tenga`() = runTest {
        e.sesion.abrir()
        val p = guardar(nuevo(BorradorFormato(null, "fn-plato", "9")).copy(fueraDeCarta = true))
        // Sin tocar la marca, un formato más tampoco la exige: sigue siendo fuera de carta.
        val conDos = BorradorPlato.desde(p).let { it.copy(fueraDeCarta = null, formatos = it.formatos + BorradorFormato(null, "fn-racion", "15")) }
        val b = BorradorPlato.desde(guardar(conDos)).copy(fueraDeCarta = false)
        fun con(vararg referencias: List<LineaEscandallo>?) = b.copy(formatos = b.formatos.mapIndexed { i, f -> f.copy(referencia = referencias[i]) })
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(con(null, emptyList())) }
        assertEquals(List(2) { ErrorCampo("formato.$it.referencia", FALTA_REFERENCIA) }, err.errores)
        val uno = esperaError<ErrorCuenta.DatosNoValidos> { guardar(con(ref(), null)) }
        assertEquals(listOf(ErrorCampo("formato.1.referencia", FALTA_REFERENCIA)), uno.errores)
        assertTrue(e.gestionCarta.carta().platos.first { it.producto.id == p.id }.producto.fueraDeCarta)

        val normal = guardar(con(ref(), ref(LIMON)))
        assertFalse(normal.fueraDeCarta)
        // Con las suyas ya guardadas no hay nada que pedir.
        guardar(BorradorPlato.desde(normal).copy(fueraDeCarta = true))
        assertFalse(guardar(b).fueraDeCarta)
    }

    @Test
    fun `un formato nuevo con la referencia vacía tampoco se guarda`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = emptyList())))
        }
        assertEquals(listOf(ErrorCampo("formato.0.referencia", FALTA_REFERENCIA)), err.errores)
    }

    @Test
    fun `un producto nuevo se guarda con la referencia de cada formato`() = runTest {
        e.sesion.abrir()
        val ref0 = ref(CERVEZA)
        val ref1 = listOf(LineaEscandallo(CERVEZA, Milesimas(2_000)), LineaEscandallo(LIMON, Milesimas(1_000)))
        val p = guardar(
            nuevo(BorradorFormato(null, "fn-plato", "9", referencia = ref0), BorradorFormato(null, "fn-racion", "15", referencia = ref1)),
        )
        assertEquals(ref0, e.escandallos.escandallo(p.formatos[0].id))
        assertEquals(ref1, e.escandallos.escandallo(p.formatos[1].id))
        assertEquals(
            listOf(TipoEvento.PRODUCTO_CREADO, TipoEvento.ESCANDALLO_CAMBIADO, TipoEvento.ESCANDALLO_CAMBIADO),
            e.auditoria.eventos.map { it.tipo },
        )
        e.auditoria.eventos.drop(1).forEachIndexed { i, ev ->
            val f = p.formatos[i]
            assertEquals(TipoEntidad.FORMATO, ev.tipoEntidad)
            assertEquals(f.id, ev.entidadId)
            assertEquals(p.id, ev.datos["productoId"])
            assertEquals("", ev.datos["antes"])
            assertEquals(datosEscandallo(e.escandallos.escandallo(f.id)), ev.datos["despues"])
        }
    }

    @Test
    fun `cambiar el precio de un producto sin referencia se guarda y sigue sin ella`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val p = guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "10") else f }))
        assertEquals(Cents.of(10), p.formatos[0].precio)
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(listOf(TipoEvento.PRODUCTO_CAMBIADO), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `cambiar el precio no valida una referencia que no se toca`() = runTest {
        e.sesion.abrir()
        val formatoId = plato.formatos[0].id
        e.escandallos.guardar(formatoId, ref(VIEJO)) // su producto de inventario está de baja
        val b = BorradorPlato.desde(plato)
        fun con(referencia: List<LineaEscandallo>?) =
            b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "10", referencia = referencia) else f })
        guardar(con(null))
        guardar(con(ref(VIEJO)).let { it.copy(formatos = it.formatos.map { f -> f.copy(precio = "11") }) })
        assertEquals(ref(VIEJO), e.escandallos.escandallo(formatoId))
        assertEquals(listOf(TipoEvento.PRODUCTO_CAMBIADO, TipoEvento.PRODUCTO_CAMBIADO), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `un formato nuevo en un producto existente exige la referencia`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(b.copy(formatos = b.formatos + BorradorFormato(null, "fn-unidad", "5")))
        }
        assertEquals(listOf(ErrorCampo("formato.${b.formatos.size}.referencia", FALTA_REFERENCIA)), err.errores)
        assertEquals(plato.formatos.size, e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto.formatos.size)
        val p = guardar(b.copy(formatos = b.formatos + BorradorFormato(null, "fn-unidad", "5", referencia = ref())))
        assertEquals(ref(), e.escandallos.escandallo(p.formatos.last().id))
    }

    @Test
    fun `quitar un formato y volver a añadirlo la exige`() = runTest {
        e.sesion.abrir()
        val quitado = plato.formatos[1]
        val b = BorradorPlato.desde(plato)
        val sin = guardar(b.copy(formatos = b.formatos.take(1)))
        assertEquals(1, sin.formatos.size)
        val sinFormato = BorradorPlato.desde(sin)
        // Con otro id nuevo y con el mismo id que tenía: ya no es suyo.
        listOf(null, quitado.id).forEach { id ->
            val err = esperaError<ErrorCuenta.DatosNoValidos> {
                guardar(sinFormato.copy(formatos = sinFormato.formatos + BorradorFormato(id, quitado.nombreId, "18")))
            }
            assertEquals(listOf(ErrorCampo("formato.1.referencia", FALTA_REFERENCIA)), err.errores)
        }
    }

    @Test
    fun `un formato quitado y vuelto a añadir en un solo guardado se apunta por su nombre, y uno añadido no`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(plato)
        val p = guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 1) f.copy(id = null, referencia = ref()) else f }))
        val ev = e.auditoria.eventos.first { it.tipo == TipoEvento.PRODUCTO_CAMBIADO }
        assertEquals(ev.datos["antes"], ev.datos["despues"])
        assertEquals(plato.formatos[1].nombre, ev.datos["formatosNuevos"])

        val b2 = BorradorPlato.desde(p)
        guardar(b2.copy(formatos = b2.formatos + BorradorFormato(null, "fn-unidad", "5", referencia = ref())))
        val otro = e.auditoria.eventos.last { it.tipo == TipoEvento.PRODUCTO_CAMBIADO }
        assertFalse("formatosNuevos" in otro.datos)
    }

    @Test
    fun `quitar un formato y volver a añadirlo igual en un solo guardado respeta el bloqueo de la cuenta abierta`() = runTest {
        e.sesion.abrir()
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, plato.id, plato.formatos[1].id)
        val b = BorradorPlato.desde(plato)
        val err = esperaError<ErrorCuenta.EnUso> {
            guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 1) f.copy(id = null, referencia = ref()) else f }))
        }
        assertEquals("guardar", err.accion)
        assertTrue(e.escandallos.todos().isEmpty())
    }

    @Test
    fun `un formato retirado que vuelve con su id deja en el Registro la referencia que tenía`() = runTest {
        e.sesion.abrir()
        val quitado = plato.formatos[1]
        val vieja = ref(LIMON, 3)
        e.escandallos.guardar(quitado.id, vieja)
        val b = BorradorPlato.desde(plato)
        guardar(b.copy(formatos = b.formatos.take(1)))
        val sinFormato = BorradorPlato.desde(e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto)
        guardar(sinFormato.copy(formatos = sinFormato.formatos + BorradorFormato(quitado.id, quitado.nombreId, "18", referencia = ref())))
        val ev = e.auditoria.eventos.last { it.tipo == TipoEvento.ESCANDALLO_CAMBIADO }
        assertEquals(quitado.id, ev.entidadId)
        assertEquals(datosEscandallo(vieja), ev.datos["antes"])
        assertEquals(datosEscandallo(ref()), ev.datos["despues"])
    }

    @Test
    fun `una referencia puesta no se puede vaciar`() = runTest {
        e.sesion.abrir()
        val puesta = plato.formatos[0].id
        e.escandallos.guardar(puesta, ref())
        val b = BorradorPlato.desde(plato)
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(b.copy(formatos = b.formatos.map { it.copy(precio = "20", referencia = emptyList()) }))
        }
        // El otro formato no tenía referencia: vaciarla no es quitarla, sigue pendiente.
        assertEquals(listOf(ErrorCampo("formato.0.referencia", REFERENCIA_NO_SE_QUITA)), err.errores)
        assertEquals(ref(), e.escandallos.escandallo(puesta))
        assertEquals(0, e.auditoria.eventos.size)
        guardar(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 1) f.copy(referencia = emptyList()) else f.copy(precio = "20") }))
        assertTrue(e.escandallos.escandallo(plato.formatos[1].id).isEmpty())
    }

    @Test
    fun `cambiar solo la referencia se guarda sin tocar el producto`() = runTest {
        e.sesion.abrir()
        val id = plato.formatos[0].id
        val b = BorradorPlato.desde(plato)
        fun con(referencia: List<LineaEscandallo>) = b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(referencia = referencia) else f })
        val devuelto = guardar(con(ref(CERVEZA)))
        assertEquals(plato, devuelto)
        assertEquals(ref(CERVEZA), e.escandallos.escandallo(id))
        assertEquals(listOf(TipoEvento.ESCANDALLO_CAMBIADO), e.auditoria.eventos.map { it.tipo })
        guardar(con(ref(CERVEZA))) // lo mismo: sin cambios
        assertEquals(1, e.auditoria.eventos.size)
        guardar(con(ref(LIMON, 2)))
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.ESCANDALLO_CAMBIADO, ev.tipo)
        assertEquals(datosEscandallo(ref(CERVEZA)), ev.datos["antes"])
        assertEquals(datosEscandallo(ref(LIMON, 2)), ev.datos["despues"])
        assertEquals(2, e.auditoria.eventos.size)
    }

    @Test
    fun `los errores de la referencia salen en su formato, unidos con un espacio`() = runTest {
        e.sesion.abrir()
        val mala = listOf(LineaEscandallo(CERVEZA, Milesimas(0)), LineaEscandallo(VIEJO, Milesimas(1_000)))
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = mala)))
        }
        assertEquals(
            listOf(ErrorCampo("formato.0.referencia", "La cantidad de «Cerveza» no es válida. «Barril viejo» está de baja.")),
            err.errores,
        )
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `un producto de inventario repetido o una cantidad con decimales en unidades no se guardan`() = runTest {
        e.sesion.abrir()
        val mala = listOf(LineaEscandallo(LIMON, Milesimas(500)), LineaEscandallo(LIMON, Milesimas(1_000)))
        val err = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = mala)))
        }
        assertEquals(
            listOf(ErrorCampo("formato.0.referencia", "La cantidad de «Limón» no es válida. «Limón» está repetido.")),
            err.errores,
        )
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `los errores de precio y de referencia salen juntos`() = runTest {
        e.sesion.abrir()
        val ilegible = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "abc"), BorradorFormato(null, "fn-racion", "15", referencia = ref())))
        }
        assertEquals(listOf("formato.0.precio", "formato.0.referencia"), ilegible.errores.map { it.campo })
        val regla = esperaError<ErrorCuenta.DatosNoValidos> {
            guardar(nuevo(BorradorFormato(null, "fn-plato", "0")).copy(nombre = ""))
        }
        assertEquals(setOf("nombre", "formato.0.precio", "formato.0.referencia"), regla.errores.map { it.campo }.toSet())
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `sin la sesión del encargado no se guarda ni la referencia`() = runTest {
        val antes = productos()
        esperaError<ErrorCuenta.SinPermiso> { guardar(nuevo(BorradorFormato(null, "fn-plato", "9", referencia = ref()))) }
        assertEquals(antes, productos())
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `cambiar solo el rendimiento se guarda y queda en el Registro con el antes y el después`() = runTest {
        e.sesion.abrir()
        e.stock.insertar(ProductoStock(PATATA, "Patata", UnidadStock.KG, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
        val id = plato.formatos[0].id
        e.escandallos.guardar(id, listOf(LineaEscandallo(PATATA, Milesimas(250))))
        val b = BorradorPlato.desde(plato)
        fun con(rendimiento: Int) = b.copy(
            formatos = b.formatos.mapIndexed { i, f ->
                if (i == 0) f.copy(referencia = listOf(LineaEscandallo(PATATA, Milesimas(250), rendimiento))) else f
            },
        )
        guardar(con(800))
        assertEquals(listOf(LineaEscandallo(PATATA, Milesimas(250), 800)), e.escandallos.escandallo(id))
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.ESCANDALLO_CAMBIADO, ev.tipo)
        assertEquals("$PATATA=250", ev.datos["antes"])
        assertEquals("$PATATA=250@800", ev.datos["despues"])

        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(con(5)) }
        assertEquals(
            listOf(ErrorCampo("formato.0.referencia", "El rendimiento de «Patata» tiene que ser un número entero entre 1 y 100 %.")), err.errores,
        )
    }

    private companion object {
        const val CERVEZA = "st-cerveza"
        const val LIMON = "st-limon"
        const val PATATA = "st-patata"
        const val VIEJO = "st-viejo"
    }

    @Test
    fun `guardar sin conocer los campos nuevos conserva la descripción y las marcas`() = runTest {
        e.sesion.abrir()
        e.gestionCarta.guardarPlato(plato.copy(descripcion = "Con patatas", fueraDeCarta = true, alergenosRevisados = true))
        // Como la pantalla que aún no los conoce: el borrador los lleva sin tocar.
        val b = BorradorPlato.desde(plato).copy(iva = 21, descripcion = null, fueraDeCarta = null, alergenosRevisados = null)

        guardar(b)

        val p = e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto
        assertEquals(21, p.iva.percent)
        assertEquals(listOf("Con patatas", true, true), listOf(p.descripcion, p.fueraDeCarta, p.alergenosRevisados))
    }

    @Test
    fun `cambiar el nombre o la descripción quita los alérgenos revisados si nadie los ha mirado`() = runTest {
        e.sesion.abrir()
        val revisado = plato.copy(descripcion = "Con patatas", alergenosRevisados = true, alergenos = setOf(Alergeno.SOJA))
        val b = BorradorPlato.desde(revisado)
        suspend fun tras(cambio: BorradorPlato): Boolean {
            e.gestionCarta.guardarPlato(revisado)
            return guardar(cambio).alergenosRevisados
        }
        assertFalse(tras(b.copy(nombre = "Presa")))
        assertFalse(tras(b.copy(descripcion = "Con almendras")))
        assertFalse(tras(b.copy(descripcion = "")))
        // Quien no conoce la marca tampoco la ha mirado.
        assertFalse(tras(b.copy(nombre = "Presa", alergenosRevisados = null)))
        assertEquals("alergenosRevisados=1" in e.auditoria.eventos.last().datos.getValue("antes"), true)
        assertEquals("alergenosRevisados=1" in e.auditoria.eventos.last().datos.getValue("despues"), false)

        assertTrue("la ha vuelto a marcar", tras(b.copy(nombre = "Presa", revisadosAhora = true)))
        assertTrue("ha cambiado los alérgenos", tras(b.copy(nombre = "Presa", alergenos = setOf(Alergeno.SOJA, Alergeno.APIO))))
        assertTrue("es el mismo nombre", tras(b.copy(nombre = "  " + plato.nombre.uppercase().replace("É", "E"), descripcion = "con  PATÁTAS ")))
        assertTrue("solo ha cambiado el IVA", tras(b.copy(iva = 21)))
        assertFalse("la ha quitado él", tras(b.copy(alergenosRevisados = false)))
    }

    @Test
    fun `cambiar solo la descripción o una marca se guarda y queda en el Registro, y vaciarla también`() = runTest {
        e.sesion.abrir()
        guardar(BorradorPlato.desde(plato).copy(descripcion = " Con patatas ", alergenosRevisados = true))
        val p = e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto
        assertEquals("Con patatas", p.descripcion)
        assertTrue(p.alergenosRevisados)

        guardar(BorradorPlato.desde(p).copy(descripcion = ""))
        assertEquals("", e.gestionCarta.carta().platos.first { it.producto.id == plato.id }.producto.descripcion)
        assertEquals(List(2) { TipoEvento.PRODUCTO_CAMBIADO }, e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `renombrar una familia que no se ve en la web la deja sin ver`() = runTest {
        e.sesion.abrir()
        val f = e.gestionCarta.carta().familias.first().familia.copy(enWeb = false)
        e.gestionCarta.guardarFamilia(f)
        familia(f.id, "Otro nombre")
        assertEquals(f.copy(nombre = "Otro nombre"), e.gestionCarta.carta().familias.first { it.familia.id == f.id }.familia)
    }

    @Test
    fun `que una familia se vea o no en la web se guarda y queda auditado`() = runTest {
        e.sesion.abrir()
        val f = e.gestionCarta.carta().familias.first().familia
        familia(f.id, f.nombre, enWeb = false)
        assertEquals(f.copy(enWeb = false), e.gestionCarta.carta().familias.first { it.familia.id == f.id }.familia)
        assertEquals(TipoEvento.FAMILIA_CAMBIADA, e.auditoria.eventos.single().tipo)
        assertFalse(familia(null, "Bebidas nuevas", enWeb = false).enWeb)
    }
}
