package es.laterraza.tpv.ui.core.tickets

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TicketsViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val dia = 86_400_000L

    // FakeReloj cuenta los días en UTC: la vista usa la misma zona para que cuadren.
    private val vm by lazy { TicketsViewModel(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, e.reimprimir, e.sinImprimir, e.reimprimirFallido, e.turnos, e.reimprimirCierre) }

    private suspend fun cobrarMesa(): Venta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `al entrar enseña los tickets de hoy con hora, mesa, pago y total`() = runTest {
        val venta = cobrarMesa()

        vm.entrar()
        vm.recargar()

        val v = vm.estado.value
        assertTrue(v.cargada)
        assertTrue(v.esHoy)
        // T0 es el jueves 9 de octubre de 2025, a las 08:53 UTC.
        assertEquals("Jueves 09/10/2025", v.dia)
        val fila = v.filas.single()
        assertEquals(FilaTicket(venta.id, "08:53", venta.ticket, "Mesa I1", "Efectivo", venta.total.format()), fila)
        assertEquals(venta.total.format(), v.total)
    }

    @Test
    fun `las flechas cambian de día, no pasan de hoy, y al volver a entrar se vuelve a hoy`() = runTest {
        cobrarMesa()
        e.reloj.ts += dia
        vm.entrar()
        vm.recargar()
        assertTrue(vm.estado.value.filas.isEmpty())

        vm.anterior()
        assertFalse(vm.estado.value.esHoy)
        assertEquals(1, vm.estado.value.filas.size)

        // Volver de un ticket recarga el mismo día, no hoy.
        vm.recargar()
        assertFalse(vm.estado.value.esHoy)

        vm.siguiente()
        assertTrue(vm.estado.value.esHoy)
        vm.siguiente()
        assertTrue(vm.estado.value.esHoy)

        vm.anterior()
        vm.entrar()
        vm.recargar()
        assertTrue(vm.estado.value.esHoy)
    }

    @Test
    fun `si la base falla deja de cargar y avisa`() = runTest {
        val rota = object : SaleRepository by e.ventas {
            override suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta> = throw IllegalStateException("base rota")
        }
        val roto = TicketsViewModel(ConsultarTickets(rota, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, e.reimprimir, e.sinImprimir, e.reimprimirFallido, e.turnos, e.reimprimirCierre)

        roto.recargar()

        assertTrue(roto.estado.value.cargada)
        assertEquals(MENSAJE_FALLO_INESPERADO, roto.mensaje.value)
    }

    private fun marcarTicket(estado: EstadoTrabajo) {
        e.trabajos.flujo.value = e.trabajos.flujo.value.map { if (it.tipo == TipoTrabajo.TICKET) it.copy(estado = estado) else it }
    }

    @Test
    fun `reimprimir desde la lista encola el ticket y avisa`() = runTest {
        e.configurarCaja()
        val venta = cobrarMesa()
        marcarTicket(EstadoTrabajo.IMPRESO)

        vm.reimprimir(venta.id)

        assertEquals("Copia enviada a la impresora", vm.mensaje.value)
        assertEquals(1, e.trabajos.flujo.value.count { it.esCopia && it.origenId == venta.id })
    }

    @Test
    fun `dos toques seguidos en reimprimir encolan un solo ticket`() = runTest {
        e.configurarCaja()
        val venta = cobrarMesa()
        marcarTicket(EstadoTrabajo.IMPRESO)
        val puerta = CompletableDeferred<Unit>()
        val lenta = object : Transaccion {
            override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
                puerta.await()
                return bloque()
            }
        }
        val caso = Reimprimir(lenta, e.ventas, e.impresoras, e.ajustes, e.trabajos, e.auditoria, e.reloj, e.ids, e.quien, e.exigirPermiso)
        val lento = TicketsViewModel(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC, caso, e.sinImprimir, e.reimprimirFallido, e.turnos, e.reimprimirCierre)
        lento.reimprimir(venta.id)
        assertTrue(lento.reimprimiendo.value)
        lento.reimprimir(venta.id)
        puerta.complete(Unit)
        assertEquals(2, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
        assertFalse(lento.reimprimiendo.value)
        assertEquals("Copia enviada a la impresora", lento.mensaje.value)
    }

    @Test
    fun `reimprimir con el original aún pendiente avisa y libera el botón`() = runTest {
        e.configurarCaja()
        val venta = cobrarMesa()

        vm.reimprimir(venta.id)

        assertEquals("El ticket aún se está imprimiendo", vm.mensaje.value)
        assertFalse(vm.reimprimiendo.value)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
    }

    @Test
    fun `sin imprimir enseña lo que no salió hoy y lo reimprime`() = runTest {
        e.configurarCaja()
        cobrarMesa()
        // Solo el ticket y el cajón: la comanda de la caña sí salió.
        e.trabajos.flujo.value = e.trabajos.flujo.value.map {
            if (it.tipo == TipoTrabajo.TICKET || it.tipo == TipoTrabajo.CAJON) it.copy(estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta") else it
        }
        vm.entrar()
        vm.recargar()
        vm.ver(Filtro.SIN_IMPRIMIR)
        val v = vm.estado.value
        assertEquals(Filtro.SIN_IMPRIMIR, v.filtro)
        assertEquals(mapOf("Ticket T-000001" to true, "Cajón" to false), v.sinImprimir.associate { it.que to it.reimprimible })
        val fila = v.sinImprimir.single { it.que == "Ticket T-000001" }
        // FakeReloj está en T0, que son las 08:53:20 UTC.
        assertEquals("08:53", fila.hora)
        assertEquals("No conecta", fila.error)

        vm.reimprimirTrabajo(fila.trabajoId)
        assertEquals(EstadoTrabajo.PENDIENTE, e.trabajos.trabajo(fila.trabajoId).estado)
        assertEquals("Enviado a la impresora", vm.mensaje.value)
        assertEquals(listOf("Cajón"), vm.estado.value.sinImprimir.map { it.que })
    }

    @Test
    fun `al entrar desde la sala vuelve a los tickets del día`() = runTest {
        vm.ver(Filtro.SIN_IMPRIMIR)
        vm.entrar()
        assertEquals(Filtro.DIA, vm.estado.value.filtro)
    }

    @Test
    fun `recargar el día no pierde el filtro`() = runTest {
        vm.ver(Filtro.SIN_IMPRIMIR)
        vm.recargar()
        assertEquals(Filtro.SIN_IMPRIMIR, vm.estado.value.filtro)
    }

    /** Cobra una mesa y cierra la caja con lo [contado]; devuelve el id del turno cerrado. */
    private suspend fun cerrarCajaCon(contado: Cents, motivo: MotivoDescuadre? = null): String {
        e.almacenPin.pin = "1234"
        val turno = e.turnos.abierto()!!
        e.reloj.ts += 3_600_000
        e.cerrarTurno("1234", Recuento.deTotal(contado), motivo, null)
        return turno.id
    }

    @Test
    fun `Cierres enseña una fila por Z con número, jornada, total y descuadre`() = runTest {
        val venta = cobrarMesa()
        val primero = cerrarCajaCon(venta.total)
        e.abrirCaja(Cents.of(10))
        val segundo = cerrarCajaCon(Cents.of(8), MotivoDescuadre.ERROR_AL_CONTAR)
        e.abrirCaja()
        val otra = cobrarMesa()
        val tercero = cerrarCajaCon(otra.total + Cents.of(1), MotivoDescuadre.ERROR_AL_CONTAR)

        vm.entrar()
        vm.ver(Filtro.CIERRES)

        val filas = vm.estado.value.cierres
        assertEquals(listOf("Z-0003", "Z-0002", "Z-0001"), filas.map { it.z })
        assertEquals(listOf(tercero, segundo, primero), filas.map { it.turnoId })
        assertEquals(FilaCierre(primero, "Z-0001", "09/10/2025", venta.total.format(), "Cuadra"), filas[2])
        assertEquals(FilaCierre(segundo, "Z-0002", "09/10/2025", Cents.ZERO.format(), "Faltan ${Cents.of(2).format()}"), filas[1])
        assertEquals(FilaCierre(tercero, "Z-0003", "09/10/2025", otra.total.format(), "Sobran ${Cents.of(1).format()}"), filas[0])
    }

    @Test
    fun `tocar una fila enseña el resumen guardado, sin recalcularlo`() = runTest {
        val venta = cobrarMesa()
        val id = cerrarCajaCon(venta.total)
        vm.entrar()
        vm.ver(Filtro.CIERRES)

        vm.verCierre(id)

        val d = vm.estado.value.detalle!!
        assertEquals(id, d.turnoId)
        assertEquals("Z-0001", d.titulo)
        val texto = d.lineas.joinToString("; ") { "${it.etiqueta} ${it.valor}" }
        assertTrue(texto, texto.contains("Jornada 09/10/2025"))
        assertTrue(texto, texto.contains("Total ${venta.total.format()}"))
        assertTrue(texto, texto.contains("Descuadre Cuadra"))
        vm.cerrarDetalle()
        assertNull(vm.estado.value.detalle)
    }

    @Test
    fun `Reimprimir un cierre sin impresora de caja avisa como con un ticket`() = runTest {
        val id = cerrarCajaCon(Cents.ZERO)
        vm.entrar()
        vm.ver(Filtro.CIERRES)

        vm.reimprimirCierre(id)

        assertEquals(SIN_IMPRESORA_CAJA, vm.mensaje.value)
        assertFalse(vm.reimprimiendo.value)
    }

    @Test
    fun `Reimprimir un cierre que ya salió encola una copia`() = runTest {
        e.configurarCaja()
        val id = cerrarCajaCon(Cents.ZERO)
        e.trabajos.actualizar(e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.CIERRE }.impreso("imp-caja", e.reloj.ts))
        vm.entrar()
        vm.ver(Filtro.CIERRES)

        vm.reimprimirCierre(id)

        assertEquals("Copia del cierre enviada a la impresora", vm.mensaje.value)
        val cierres = e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.CIERRE }
        assertEquals(2, cierres.size)
        assertTrue(cierres.last().esCopia)
    }

    @Test
    fun `un cierre con el resumen ilegible sigue en la lista y el detalle avisa`() = runTest {
        val id = cerrarCajaCon(Cents.ZERO)
        e.turnos.guardarResumenRoto(id)
        vm.entrar()
        vm.ver(Filtro.CIERRES)

        assertEquals("—", vm.estado.value.cierres.single().total)
        vm.verCierre(id)
        assertNull(vm.estado.value.detalle)
        assertEquals("No se puede leer el resumen de este cierre", vm.mensaje.value)
    }
}
