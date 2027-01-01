package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfrecerHoyTest {

    private val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
    private val formato = plato.formatos.first().id
    private val e = Escenario(FakeCatalogo(listOf(Ejemplos.CANA, Ejemplos.ENSALADA, plato)))

    private fun t(texto: String): Long = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    /** A esa hora y con la sesión del encargado recién abierta, porque caduca con el reloj. */
    private suspend fun ofrecerA(texto: String) {
        e.reloj.ts = t(texto)
        e.sesion.abrir()
        e.ofrecerHoy(plato.id, plato.nombre)
    }

    @Test
    fun `el encargado lo ofrece y queda auditado`() = runTest {
        ofrecerA("2026-10-10T14:00")
        val o = e.ofertas.todas.value.single()
        assertEquals("emp-encargado", o.marcadoPor)
        assertEquals(t("2026-10-11T06:00"), o.hasta)
        val ev = e.auditoria.eventos.single()
        assertEquals("OFFERED_TODAY", ev.tipo)
        assertEquals(TipoEntidad.PRODUCTO, ev.tipoEntidad)
        assertEquals(plato.id, ev.entidadId)
        assertEquals(mapOf("producto" to plato.nombre, "hasta" to o.hasta.toString()), ev.datos)
    }

    @Test
    fun `un camarero ni lo ofrece ni lo retira, aunque pueda marcar agotados`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { e.ofrecerHoy(plato.id, plato.nombre) }
        assertTrue(e.ofertas.todas.value.isEmpty())
        ofrecerA("2026-10-10T14:00")
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { e.dejarDeOfrecer(plato.id, plato.nombre) }
        assertNotNull(e.ofertas.vigente(plato.id, e.reloj.ts))
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `uno que no es fuera de carta, o que no existe, no se ofrece ni deja apunte`() = runTest {
        e.reloj.ts = t("2026-10-10T14:00")
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.ofrecerHoy(Ejemplos.ENSALADA.id, Ejemplos.ENSALADA.nombre) }
        assertEquals("Ensalada mixta no es un producto fuera de carta", err.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.ofrecerHoy("no-existe", "Nada") }
        e.gestionCarta.activarPlato(plato.id, false)
        esperaError<ErrorCuenta.NoDisponible> { e.ofrecerHoy(plato.id, plato.nombre) }
        assertTrue(e.ofertas.todas.value.isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    private val guardar = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.escandallos, e.stock, e.ofertas)
    private val baja = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.ofertas)

    private fun comprobarRetirada(tipoDelCambio: String) {
        val cerrada = e.ofertas.todas.value.single()
        assertEquals(e.reloj.ts, cerrada.quitadoTs)
        assertEquals("emp-encargado", cerrada.quitadoPor)
        assertEquals(listOf("OFFERED_TODAY", tipoDelCambio, "OFFER_WITHDRAWN"), e.auditoria.eventos.map { it.tipo })
        assertEquals(plato.id, e.auditoria.eventos.last().entidadId)
        assertEquals(mapOf("producto" to plato.nombre, "marcadoPor" to "emp-encargado"), e.auditoria.eventos.last().datos)
    }

    @Test
    fun `guardarlo sin la marca retira la oferta, y volver a marcarlo no la trae`() = runTest {
        // Con su referencia puesta: sin ella no se le puede quitar la marca.
        plato.formatos.forEach { e.escandallos.guardar(it.id, listOf(LineaEscandallo("st-carne", Milesimas(200)))) }
        ofrecerA("2026-10-10T14:00")
        e.reloj.ts += 60_000
        guardar(BorradorPlato.desde(plato).copy(fueraDeCarta = false))
        comprobarRetirada("PRODUCT_UPDATED")
        guardar(BorradorPlato.desde(plato))
        assertNull(e.ofertas.vigente(plato.id, e.reloj.ts))
    }

    @Test
    fun `darlo de baja retira la oferta, y recuperarlo no la trae`() = runTest {
        ofrecerA("2026-10-10T14:00")
        e.reloj.ts += 60_000
        baja(plato.id)
        comprobarRetirada("PRODUCT_DEACTIVATED")
        RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)(plato.id)
        assertNull(e.ofertas.vigente(plato.id, e.reloj.ts))
    }

    @Test
    fun `guardar otro cambio de un plato ofrecido no lo retira`() = runTest {
        ofrecerA("2026-10-10T14:00")
        guardar(BorradorPlato.desde(plato).copy(descripcion = "A la brasa"))
        assertNotNull(e.ofertas.vigente(plato.id, e.reloj.ts))
        assertEquals(listOf("OFFERED_TODAY", "PRODUCT_UPDATED"), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `ofrecer dos veces no duplica y retirarlo lo cierra con hora y autor`() = runTest {
        ofrecerA("2026-10-10T14:00")
        e.ofrecerHoy(plato.id, plato.nombre)
        assertEquals(1, e.ofertas.todas.value.size)
        e.reloj.ts += 60_000
        e.dejarDeOfrecer(plato.id, plato.nombre)
        val cerrada = e.ofertas.todas.value.single()
        assertEquals(e.reloj.ts, cerrada.quitadoTs)
        assertEquals("emp-encargado", cerrada.quitadoPor)
        assertEquals(listOf("OFFERED_TODAY", "OFFER_WITHDRAWN"), e.auditoria.eventos.map { it.tipo })
        e.dejarDeOfrecer(plato.id, plato.nombre) // sin oferta vigente no hace nada
        assertEquals(2, e.auditoria.eventos.size)
    }

    @Test
    fun `al día siguiente no vuelve solo y se puede ofrecer otra vez`() = runTest {
        ofrecerA("2026-10-10T14:00")
        e.reloj.ts = t("2026-10-11T13:00")
        assertNull(e.ofertas.vigente(plato.id, e.reloj.ts))
        ofrecerA("2026-10-11T13:00")
        assertEquals(t("2026-10-12T06:00"), e.ofertas.vigente(plato.id, e.reloj.ts)!!.hasta)
        assertEquals(2, e.ofertas.todas.value.size)
    }

    @Test
    fun `ofrecido a las 23 vale hasta las 6, también las noches del cambio de hora`() = runTest {
        // Una noche normal, la que se atrasa (25 de octubre) y la que se adelanta (28 de marzo).
        listOf("2026-10-10" to "2026-10-11", "2026-10-24" to "2026-10-25", "2027-03-27" to "2027-03-28").forEach { (dia, siguiente) ->
            ofrecerA("${dia}T23:00")
            e.reloj.ts = t("${siguiente}T05:59")
            e.disponibles.comprobar(plato)
            e.reloj.ts = t("${siguiente}T06:00")
            val err = esperaError<ErrorCuenta.NoDisponible> { e.disponibles.comprobar(plato) }
            assertEquals(MotivoNoDisponible.NO_OFRECIDO_HOY, err.motivo)
        }
    }

    @Test
    fun `sin ofrecer no se puede pedir y lo dice`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val err = esperaError<ErrorCuenta.NoDisponible> { e.anadir(c.id, c.version, plato.id, formato) }
        assertEquals("Secreto ibérico no se ofrece hoy", err.message)
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `retirado deja de poder pedirse`() = runTest {
        ofrecerA("2026-10-10T14:00")
        e.dejarDeOfrecer(plato.id, plato.nombre)
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        esperaError<ErrorCuenta.NoDisponible> { e.anadir(c.id, c.version, plato.id, formato) }
    }

    @Test
    fun `lo ya pedido se envía, se marcha, se imprime y se cobra después de las 6, en su familia`() = runTest {
        ofrecerA("2026-10-10T23:00")
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, plato.id, formato)
        c = e.enviar(c.id, c.version)
        c = e.anadir(c.id, c.version, plato.id, formato) // esta se queda sin enviar
        assertEquals(EstadoLinea.EN_ESPERA, c.lineas.first().estado)

        e.reloj.ts = t("2026-10-11T06:01")
        esperaError<ErrorCuenta.NoDisponible> { e.anadir(c.id, c.version, plato.id, formato) }
        c = e.enviar(c.id, c.version)
        val impresos = e.trabajos.flujo.value.size
        c = e.marchar(c.id, c.version, plato.paseId)
        assertTrue(c.lineas.all { it.marchadaTs != null })
        assertTrue(e.trabajos.flujo.value.size > impresos)

        e.abrirCaja()
        val venta = e.cobrar(c.id, c.version, Cents.of(18)).venta
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(listOf("fam-carnes", "fam-carnes"), venta.lineas.map { it.familiaId })
    }

    @Test
    fun `después de las 6 se baja la cantidad de lo pedido pero no se sube, como con un agotado`() = runTest {
        ofrecerA("2026-10-10T23:00")
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, plato.id, formato, cantidad = 2)
        val linea = c.lineas.single().id
        e.reloj.ts = t("2026-10-11T06:01")
        val err = esperaError<ErrorCuenta.NoDisponible> { e.cambiarCantidad(c.id, c.version, linea, 3) }
        assertEquals(MotivoNoDisponible.NO_OFRECIDO_HOY, err.motivo)
        assertEquals(1, e.cambiarCantidad(c.id, c.version, linea, 1).lineas.single().cantidad)
    }
}
