package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaCasosTest {

    private val e = Escenario()
    private val guardar = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val baja = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val recuperar = RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val familia = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val bajaFamilia = DarDeBajaFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)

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
        val p = guardar(BorradorPlato(null, "Presa", plato.familiaId, plato.puestoId, plato.paseId, 10, listOf(BorradorFormato(null, "fn-plato", "9")), emptySet()))
        assertEquals(TipoEvento.PRODUCTO_CREADO, e.auditoria.eventos.single().tipo)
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
}
