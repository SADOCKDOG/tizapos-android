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
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)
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
    fun `ruta de cada tipo`() {
        val todas = listOf(caja, cocina)
        fun r(t: TrabajoImpresion, l: List<Impresora> = todas, cajaId: String? = caja.id) = ruta(t, l, puestos, cajaId, emptySet())
        assertEquals(cocina, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id))?.impresora)
        assertEquals(cocina, r(trabajo(TipoTrabajo.ANULACION, Ejemplos.COCINA.id))?.impresora)
        // Puesto sin impresora: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id))?.impresora)
        // Principal de baja: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false)))?.impresora)
        // Puesto que no existe: la de caja.
        assertEquals(caja, r(trabajo(TipoTrabajo.COMANDA, "puesto-x"))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.TICKET))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.PRECUENTA))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.CAJON))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.INFORME_X))?.impresora)
        assertEquals(caja, r(trabajo(TipoTrabajo.CIERRE))?.impresora)
        assertEquals(cocina, r(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id))?.impresora)
        assertFalse(r(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id))!!.desviado)
        assertFalse(r(trabajo(TipoTrabajo.TICKET))!!.desviado)
        // Sin caja ni impresora del puesto: ninguna.
        assertNull(r(trabajo(TipoTrabajo.COMANDA, Ejemplos.PUESTO_BARRA.id), cajaId = null))
        assertNull(r(trabajo(TipoTrabajo.TICKET), listOf(caja.copy(activa = false))))
        assertNull(r(trabajo(TipoTrabajo.PRUEBA, origenId = cocina.id), listOf(caja, cocina.copy(activa = false))))
    }

    private val conRespaldo = mapOf(
        Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id),
        Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
    )

    @Test
    fun `con la principal caída la comanda va al respaldo desviada`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina, barra), conRespaldo, caja.id, setOf(cocina.id))
        assertEquals(Ruta(barra, desviado = true), r)
    }

    @Test
    fun `con la principal de baja la comanda va al respaldo desviada`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina.copy(activa = false), barra), conRespaldo, null, emptySet())
        assertEquals(Ruta(barra, desviado = true), r)
    }

    @Test
    fun `un trabajo desviado va siempre al respaldo`() {
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertEquals(Ruta(barra, desviado = true), ruta(t, listOf(caja, cocina, barra), conRespaldo, caja.id, emptySet()))
    }

    @Test
    fun `desviado sin respaldo o con el respaldo de baja vuelve a la principal`() {
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertEquals(Ruta(cocina, desviado = false), ruta(t, listOf(caja, cocina, barra), puestos, caja.id, emptySet()))
        assertEquals(Ruta(cocina, desviado = false), ruta(t, listOf(caja, cocina, barra.copy(activa = false)), conRespaldo, caja.id, emptySet()))
    }

    @Test
    fun `desviado con el respaldo igual a la principal vuelve a la principal`() {
        val mismo = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = cocina.id))
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertEquals(Ruta(cocina, desviado = false), ruta(t, listOf(caja, cocina), mismo, caja.id, emptySet()))
    }

    @Test
    fun `desviado sin principal ni caja no tiene ruta`() {
        val sinImpresora = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = null, respaldoId = null))
        val t = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(desviado = true)
        assertNull(ruta(t, listOf(caja, cocina, barra), sinImpresora, null, emptySet()))
    }

    @Test
    fun `si el respaldo es la misma impresora no desvía`() {
        val mismo = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = cocina.id))
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina), mismo, caja.id, setOf(cocina.id))
        assertEquals(Ruta(cocina, desviado = false), r)
    }

    @Test
    fun `con la principal caída y sin respaldo se queda en la principal`() {
        val r = ruta(trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id), listOf(caja, cocina), puestos, caja.id, setOf(cocina.id))
        assertEquals(Ruta(cocina, desviado = false), r)
    }

    @Test
    fun `los de caja no se desvían aunque la caja esté caída`() {
        val r = ruta(trabajo(TipoTrabajo.TICKET), listOf(caja, cocina, barra), conRespaldo, caja.id, setOf(caja.id))
        assertEquals(Ruta(caja, desviado = false), r)
    }

    @Test
    fun `desviar y reencolar`() {
        val f = trabajo(TipoTrabajo.COMANDA, Ejemplos.COCINA.id).copy(intentos = 3, estado = EstadoTrabajo.FALLIDO, ultimoError = "No conecta")
        val d = f.desviar(Ejemplos.T0 + 9)
        assertEquals(EstadoTrabajo.PENDIENTE, d.estado)
        assertTrue(d.desviado)
        assertEquals(0, d.intentos)
        assertEquals(Ejemplos.T0 + 9, d.siguienteIntentoTs)
        // El error se guarda: la UI enseña por qué se desvió.
        assertEquals("No conecta", d.ultimoError)

        val r = d.copy(estado = EstadoTrabajo.FALLIDO, intentos = 3).reencolar(Ejemplos.T0 + 20)
        assertEquals(EstadoTrabajo.PENDIENTE, r.estado)
        assertFalse(r.desviado)
        assertEquals(0, r.intentos)
        assertNull(r.ultimoError)
        assertEquals(Ejemplos.T0 + 20, r.siguienteIntentoTs)
    }
}
