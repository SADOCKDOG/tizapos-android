package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La ficha del cliente en Gestión (spec §5): dar de baja, recuperar, renombrar y anonimizar exigen al
 * encargado y quedan en el Registro por id, sin el nombre del cliente.
 */
class FichasClienteTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

    private fun eventos(tipo: String) = e.auditoria.eventos.filter { it.tipo == tipo }

    /** Ningún evento del Registro lleva el nombre ni el apodo de un cliente. */
    private fun sinNombres(vararg nombres: String) {
        e.auditoria.eventos.forEach { ev ->
            nombres.forEach { n -> assertFalse("$n en ${ev.tipo}: ${ev.datos}", ev.datos.values.any { it.contains(n) }) }
        }
    }

    private suspend fun deuda(cliente: CuentaCliente, importe: Cents) {
        e.clientes.insertarMovimiento(
            MovimientoFiado("alta-${e.clientes.guardados.size}", cliente.id, TipoMovimientoFiado.ALTA, importe, null, Ejemplos.T0, "emp-encargado"),
        )
    }

    @Test
    fun `el alta deja el Registro solo con el id del cliente`() = runTest {
        val paco = e.nuevoCliente("Paco", apodo = "El del coche")
        val ev = eventos(TipoEvento.CLIENTE_DADO_DE_ALTA).single()
        assertEquals(TipoEntidad.CLIENTE, ev.tipoEntidad)
        assertEquals(paco.id, ev.entidadId)
        sinNombres("Paco", "El del coche")
    }

    @Test
    fun `el alta exige al encargado`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.altaCliente("Paco") }
        assertTrue(e.clientes.todos().isEmpty())
        assertTrue(eventos(TipoEvento.CLIENTE_DADO_DE_ALTA).isEmpty())

        e.sesion.abrir()
        val paco = e.altaCliente("Paco")
        assertEquals(ENCARGADO_ID, eventos(TipoEvento.CLIENTE_DADO_DE_ALTA).single().empleadoId)
        assertEquals(paco, e.clientes.cliente(paco.id))
    }

    @Test
    fun `la baja y la recuperación exigen al encargado y quedan en el Registro por id`() = runTest {
        val paco = e.nuevoCliente("Paco")
        esperaError<ErrorCuenta.SinPermiso> { e.bajaCliente(paco.id) }
        assertTrue(e.clientes.cliente(paco.id)!!.activa)

        e.sesion.abrir()
        e.bajaCliente(paco.id)
        assertFalse(e.clientes.cliente(paco.id)!!.activa)
        val baja = eventos(TipoEvento.CLIENTE_BAJA).single()
        assertEquals(TipoEntidad.CLIENTE, baja.tipoEntidad)
        assertEquals(paco.id, baja.entidadId)
        assertEquals(ENCARGADO_ID, baja.empleadoId)

        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { e.recuperarCliente(paco.id) }
        assertFalse(e.clientes.cliente(paco.id)!!.activa)

        e.sesion.abrir()
        e.recuperarCliente(paco.id)
        assertTrue(e.clientes.cliente(paco.id)!!.activa)
        assertEquals(paco.id, eventos(TipoEvento.CLIENTE_RECUPERADO).single().entidadId)
        sinNombres("Paco")
    }

    @Test
    fun `renombrar exige al encargado, valida el nombre y queda en el Registro por id`() = runTest {
        val paco = e.nuevoCliente("Paco")
        e.nuevoCliente("Ana")
        esperaError<ErrorCuenta.SinPermiso> { e.renombrarCliente(paco.id, "Francisco", null) }
        assertEquals("Paco", e.clientes.cliente(paco.id)!!.nombre)

        e.sesion.abrir()
        esperaError<ErrorCuenta.TransicionInvalida> { e.renombrarCliente(paco.id, "  ", null) }
        esperaError<ErrorCuenta.TransicionInvalida> { e.renombrarCliente(paco.id, "ana", null) }
        esperaError<ErrorCuenta.NoEncontrado> { e.renombrarCliente("no-existe", "Luis", null) }
        assertTrue(eventos(TipoEvento.CLIENTE_RENOMBRADO).isEmpty())

        e.renombrarCliente(paco.id, " Francisco ", " Paquito ")
        val ficha = e.clientes.cliente(paco.id)!!
        assertEquals("Francisco", ficha.nombre)
        assertEquals("Paquito", ficha.apodo)
        assertEquals(paco.id, eventos(TipoEvento.CLIENTE_RENOMBRADO).single().entidadId)
        // Cambiar solo las mayúsculas de su propio nombre no choca consigo mismo.
        e.renombrarCliente(paco.id, "FRANCISCO", null)
        assertEquals("FRANCISCO", e.clientes.cliente(paco.id)!!.nombre)
        assertNull(e.clientes.cliente(paco.id)!!.apodo)
        sinNombres("Paco", "Francisco", "FRANCISCO", "Paquito")
    }

    @Test
    fun `anonimizar con saldo 0 cambia el nombre por Cliente NNNN, quita el apodo y deja el libro`() = runTest {
        val paco = e.nuevoCliente("Paco", apodo = "El del coche")
        val ana = e.nuevoCliente("Ana")
        deuda(paco, Cents.of(3))
        e.saldarCliente(paco.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        val libro = e.clientes.movimientos(paco.id)

        esperaError<ErrorCuenta.SinPermiso> { e.anonimizarCliente(paco.id) }
        e.sesion.abrir()
        e.anonimizarCliente(paco.id)
        val ficha = e.clientes.cliente(paco.id)!!
        assertEquals("Cliente 0001", ficha.nombre)
        assertNull(ficha.apodo)
        assertTrue(ficha.activa)
        assertEquals(libro, e.clientes.movimientos(paco.id))
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), estadoSaldo(e.clientes.movimientos(paco.id)))
        val ev = eventos(TipoEvento.CLIENTE_ANONIMIZADO).single()
        assertEquals(TipoEntidad.CLIENTE, ev.tipoEntidad)
        assertEquals(paco.id, ev.entidadId)

        // El siguiente, con el número siguiente; uno ya anonimizado no cambia otra vez.
        e.anonimizarCliente(ana.id)
        assertEquals("Cliente 0002", e.clientes.cliente(ana.id)!!.nombre)
        e.anonimizarCliente(paco.id)
        assertEquals("Cliente 0001", e.clientes.cliente(paco.id)!!.nombre)
        assertEquals(2, eventos(TipoEvento.CLIENTE_ANONIMIZADO).size)
        sinNombres("Paco", "El del coche", "Ana")
    }

    @Test
    fun `anonimizar quita el nombre y el apodo de las altas antiguas del Registro, que siguen existiendo`() = runTest {
        val paco = e.nuevoCliente("Paco", apodo = "El del coche")
        val ana = e.nuevoCliente("Ana")
        // Altas como las guardaba el código anterior, con el nombre y el apodo en los datos.
        val antigua = EventoAuditoria(
            "ev-antiguo", Ejemplos.T0, "emp-encargado", "core", TipoEvento.CLIENTE_DADO_DE_ALTA, TipoEntidad.CLIENTE, paco.id,
            null, mapOf("nombre" to "Paco", "apodo" to "El del coche"),
        )
        val deAna = antigua.copy(id = "ev-ana", entidadId = ana.id, datos = mapOf("nombre" to "Ana"))
        e.auditoria.registrar(antigua)
        e.auditoria.registrar(deAna)

        e.sesion.abrir()
        e.anonimizarCliente(paco.id)
        val dePaco = e.auditoria.eventosDe(TipoEntidad.CLIENTE, paco.id)
        dePaco.forEach { ev ->
            listOf("Paco", "El del coche").forEach { n -> assertFalse("$n en ${ev.tipo}", ev.datos.values.any { it.contains(n) }) }
        }
        // El evento sigue, con su id, su fecha, su autor y su tipo; solo pierde los datos personales.
        val limpia = dePaco.single { it.id == "ev-antiguo" }
        assertEquals(antigua.copy(datos = emptyMap()), limpia)
        // Los de otro cliente no se tocan, y el evento de anonimizar dice cuántos limpió.
        assertEquals(deAna, e.auditoria.eventosDe(TipoEntidad.CLIENTE, ana.id).single { it.id == "ev-ana" })
        assertEquals("1", eventos(TipoEvento.CLIENTE_ANONIMIZADO).single().datos["eventosLimpiados"])
    }

    @Test
    fun `un cliente que ya se llama Cliente NNNN sí se anonimiza, porque la marca es el evento y no el nombre`() = runTest {
        val raro = e.nuevoCliente("Cliente 0003")
        e.sesion.abrir()
        e.anonimizarCliente(raro.id)
        assertEquals("Cliente 0004", e.clientes.cliente(raro.id)!!.nombre)
        assertEquals(raro.id, eventos(TipoEvento.CLIENTE_ANONIMIZADO).single().entidadId)
        // Ya anonimizado: no cambia de número ni deja otro evento.
        e.anonimizarCliente(raro.id)
        assertEquals("Cliente 0004", e.clientes.cliente(raro.id)!!.nombre)
        assertEquals(1, eventos(TipoEvento.CLIENTE_ANONIMIZADO).size)
    }

    @Test
    fun `una ficha anonimizada no se puede renombrar, para que no vuelva a tener un nombre real`() = runTest {
        val paco = e.nuevoCliente("Paco")
        e.sesion.abrir()
        e.anonimizarCliente(paco.id)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.renombrarCliente(paco.id, "Francisco", "Paquito") }
        assertEquals("Una ficha anonimizada no se puede renombrar", err.message)
        val ficha = e.clientes.cliente(paco.id)!!
        assertEquals("Cliente 0001", ficha.nombre)
        assertNull(ficha.apodo)
        assertTrue(eventos(TipoEvento.CLIENTE_RENOMBRADO).isEmpty())
        assertTrue(e.auditoria.clienteAnonimizado(paco.id))
        assertFalse(e.auditoria.clienteAnonimizado("otro"))
    }

    @Test
    fun `con saldo pendiente o por revisar no se anonimiza ni se cambia nada`() = runTest {
        val paco = e.nuevoCliente("Paco", apodo = "El del coche")
        deuda(paco, Cents.of(3))
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.anonimizarCliente(paco.id) }
        assertEquals("Paco tiene 3,00 € pendientes: solo se anonimiza un cliente con el saldo a 0", err.message)
        assertEquals(paco, e.clientes.cliente(paco.id))

        val ana = e.nuevoCliente("Ana")
        e.clientes.insertarMovimiento(
            MovimientoFiado("pago-raro", ana.id, TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "emp-encargado"),
        )
        esperaError<ErrorCuenta.TransicionInvalida> { e.anonimizarCliente(ana.id) }
        assertEquals("Ana", e.clientes.cliente(ana.id)!!.nombre)
        assertTrue(eventos(TipoEvento.CLIENTE_ANONIMIZADO).isEmpty())
    }
}
