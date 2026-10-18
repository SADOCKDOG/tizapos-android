package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.LineaComanda
import es.laterraza.tpv.domain.cuenta.TipoComanda
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrabajoTest {

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val puestos = mapOf(
        Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id),
        Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
    )

    private fun comanda(tipo: TipoComanda) =
        ComandaPuesto(
            "c1", "cuenta-1", Ejemplos.COCINA.id, tipo, Ejemplos.T0, Ejemplos.ACTOR.empleadoId,
            listOf(LineaComanda("l1", "f1", "Croqueta", "Ración", 1, null)),
        )

    private fun trabajo(tipo: TipoTrabajo, puestoId: String? = null, origenId: String = "c1") = TrabajoImpresion(
        id = "pj-1", tipo = tipo, origenId = origenId, puestoId = puestoId,
        siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `de caja sale un trabajo pendiente sin puesto`() {
        val t = TrabajoImpresion.deCaja("pj-9", TipoTrabajo.TICKET, "venta-1", Ejemplos.T0 + 5, "emp-1", esCopia = true)
        assertEquals(TipoTrabajo.TICKET, t.tipo)
        assertEquals("venta-1", t.origenId)
        assertNull(t.puestoId)
        assertTrue(t.esCopia)
        assertEquals(EstadoTrabajo.PENDIENTE, t.estado)
        assertEquals(0, t.intentos)
        assertEquals(Ejemplos.T0 + 5, t.creadoTs)
        assertEquals(Ejemplos.T0 + 5, t.siguienteIntentoTs)
        assertEquals("emp-1", t.creadoPor)
        assertFalse(TrabajoImpresion.deCaja("pj-9", TipoTrabajo.CAJON, "venta-1", Ejemplos.T0, "emp-1").esCopia)
    }

    @Test
    fun `de una comanda sale un trabajo pendiente`() {
        val t = TrabajoImpresion.deComanda(comanda(TipoComanda.COMANDA), "pj-1")
        assertEquals(TipoTrabajo.COMANDA, t.tipo)
        assertEquals("c1", t.origenId)
        assertEquals(Ejemplos.COCINA.id, t.puestoId)
        assertEquals(EstadoTrabajo.PENDIENTE, t.estado)
        assertEquals(0, t.intentos)
        assertEquals(Ejemplos.T0, t.creadoTs)
        assertEquals(Ejemplos.T0, t.siguienteIntentoTs)
        assertEquals(Ejemplos.ACTOR.empleadoId, t.creadoPor)
        assertEquals(TipoTrabajo.COMANDA, TrabajoImpresion.deComanda(comanda(TipoComanda.MARCHA), "pj-2").tipo)
        assertEquals(TipoTrabajo.ANULACION, TrabajoImpresion.deComanda(comanda(TipoComanda.ANULACION), "pj-3").tipo)
    }

    @Test
    fun `tres intentos a 0, 2 y 5 segundos`() {
        assertEquals(TrasFallo.Reintentar(2_000L), decidirTrasFallo(1))
        assertEquals(TrasFallo.Reintentar(3_000L), decidirTrasFallo(2))
        assertEquals(TrasFallo.Fallido, decidirTrasFallo(3))
        assertEquals(TrasFallo.Fallido, decidirTrasFallo(4))
    }

    @Test
    fun `tras un fallo se reintenta y al tercero queda fallido`() {
        val t0 = trabajo(TipoTrabajo.COMANDA)
        val t1 = t0.trasFallo("No conecta", Ejemplos.T0)
        assertEquals(1, t1.intentos)
        assertEquals(Ejemplos.T0 + 2_000L, t1.siguienteIntentoTs)
        assertEquals(EstadoTrabajo.PENDIENTE, t1.estado)
        assertEquals("No conecta", t1.ultimoError)
        val t2 = t1.trasFallo("No conecta", Ejemplos.T0 + 2_000L)
        assertEquals(Ejemplos.T0 + 5_000L, t2.siguienteIntentoTs)
        val t3 = t2.trasFallo("No conecta", Ejemplos.T0 + 5_000L)
        assertEquals(3, t3.intentos)
        assertEquals(EstadoTrabajo.FALLIDO, t3.estado)
    }

    @Test
    fun `aplazar no gasta intentos e impreso limpia el error`() {
        val a = trabajo(TipoTrabajo.COMANDA).aplazar("Sin papel", Ejemplos.T0 + ESPERA_AVERIA_MS)
        assertEquals(0, a.intentos)
        assertEquals(Ejemplos.T0 + 5_000L, a.siguienteIntentoTs)
        assertEquals("Sin papel", a.ultimoError)
        val i = a.impreso("imp-cocina", Ejemplos.T0 + 6_000L)
        assertEquals(EstadoTrabajo.IMPRESO, i.estado)
        assertEquals("imp-cocina", i.impresoEnId)
        assertEquals(Ejemplos.T0 + 6_000L, i.impresoTs)
        assertNull(i.ultimoError)
        assertEquals(EstadoTrabajo.FALLIDO, a.fallido(SIN_IMPRESORA).estado)
        assertEquals(SIN_IMPRESORA, a.fallido(SIN_IMPRESORA).ultimoError)
    }

    @Test
    fun `destino de cada tipo`() {
        val todas = listOf(caja, cocina)
        assertEquals(cocina, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), todas, puestos, caja.id))
        assertEquals(cocina, destino(trabajo(TipoTrabajo.ANULACION, Ejemplos.COCINA.id), todas, puestos, caja.id))
        // Puesto sin impresora: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), todas, puestos, caja.id))
        // Principal de baja: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false)), puestos, caja.id))
        // Puesto que no existe: la de caja.
        assertEquals(caja, destino(trabajo(TipoTrabajo.COMANDA, "puesto-x"), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.TICKET), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.PRECUENTA), todas, puestos, caja.id))
        assertEquals(caja, destino(trabajo(TipoTrabajo.CAJON), todas, puestos, caja.id))
        assertEquals(cocina, destino(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), todas, puestos, caja.id))
        // Sin caja ni impresora del puesto: ninguna.
        assertNull(destino(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), todas, puestos, null))
        assertNull(destino(trabajo(TipoTrabajo.TICKET), listOf(caja.copy(activa = false)), puestos, caja.id))
        assertNull(destino(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), listOf(caja, cocina.copy(activa = false)), puestos, caja.id))
    }
}
