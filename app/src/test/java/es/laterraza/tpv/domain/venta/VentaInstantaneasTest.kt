package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Test

class VentaInstantaneasTest {
    @Test
    fun `la venta copia familia y maestro de cada línea`() {
        val s = Ejemplos.SECRETO
        val l = Ejemplos.linea(s, s.formatos[0])
            .copy(familiaId = "fam-carnes", nombreFamilia = "Carnes", nombreFormatoId = "fn-plato")
        val cuenta = Ejemplos.mesaI1().anadirLinea(l)
        val v = Venta.deCuenta(
            cuenta, id = "v", serieId = "T", numero = 1, ts = Ejemplos.T0, actor = Ejemplos.ACTOR,
            pago = Pago.efectivo(cuenta.total(), cuenta.total()), nuevoId = Ejemplos.ids(),
        )
        val lv = v.lineas.single()
        assertEquals(Triple("fam-carnes", "Carnes", "fn-plato"), Triple(lv.familiaId, lv.nombreFamilia, lv.nombreFormatoId))
    }
}
