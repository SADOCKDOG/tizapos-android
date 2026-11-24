package es.laterraza.tpv.domain.tarjeta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class IntentoCobroTest {

    private fun intento(estado: EstadoIntento) = IntentoCobroTarjeta(
        id = "i-1", cuentaId = "cuenta-1", versionCuenta = 3, importe = Cents(1800),
        proveedor = ProveedorTarjeta.FAKE, referenciaCliente = "ref-1", referenciaProveedor = null,
        estado = estado, codigoTransaccion = null, motivoDenegacion = null, resolucion = null, ventaId = null,
        creadoTs = 1_000, actualizadoTs = 1_000, empleadoId = "emp-paco", resueltoPor = null,
    )

    private fun lanza(desde: EstadoIntento, hasta: EstadoIntento) {
        try {
            intento(desde).pasarA(hasta, 2_000)
            fail("$desde → $hasta debería lanzar")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun `pendiente es true solo con IN_PROGRESS y UNKNOWN`() {
        val pendientes = EstadoIntento.entries.filter { intento(it).pendiente }
        assertEquals(listOf(EstadoIntento.IN_PROGRESS, EstadoIntento.UNKNOWN), pendientes)
        assertFalse(intento(EstadoIntento.APPROVED).pendiente)
    }

    @Test
    fun `IN_PROGRESS pasa a APPROVED con sus datos y la hora`() {
        val r = intento(EstadoIntento.IN_PROGRESS).pasarA(
            EstadoIntento.APPROVED, 2_000, referenciaProveedor = "prov-1", codigoTransaccion = "TX1",
            resolucion = ResolucionIntento.AUTO,
        )
        assertEquals(EstadoIntento.APPROVED, r.estado)
        assertEquals(2_000, r.actualizadoTs)
        assertEquals(1_000, r.creadoTs)
        assertEquals("prov-1", r.referenciaProveedor)
        assertEquals("TX1", r.codigoTransaccion)
        assertEquals(ResolucionIntento.AUTO, r.resolucion)
        assertNull(r.ventaId)
    }

    @Test
    fun `UNKNOWN pasa a APPROVED y conserva la referencia del proveedor`() {
        val base = intento(EstadoIntento.UNKNOWN).copy(referenciaProveedor = "prov-1")
        val r = base.pasarA(EstadoIntento.APPROVED, 3_000, resolucion = ResolucionIntento.MANUAL, resueltoPor = "emp-enc")
        assertEquals("prov-1", r.referenciaProveedor)
        assertEquals("emp-enc", r.resueltoPor)
        assertTrue(!r.pendiente)
    }

    @Test
    fun `desde UNKNOWN valen APPROVED, DECLINED, CANCELLED y FAILED`() {
        listOf(EstadoIntento.APPROVED, EstadoIntento.DECLINED, EstadoIntento.CANCELLED, EstadoIntento.FAILED)
            .forEach { assertEquals(it, intento(EstadoIntento.UNKNOWN).pasarA(it, 2_000).estado) }
    }

    @Test
    fun `desde IN_PROGRESS vale cualquiera salvo IN_PROGRESS`() {
        EstadoIntento.entries.filter { it != EstadoIntento.IN_PROGRESS }
            .forEach { assertEquals(it, intento(EstadoIntento.IN_PROGRESS).pasarA(it, 2_000).estado) }
    }

    @Test
    fun `APPROVED a FAILED lanza`() = lanza(EstadoIntento.APPROVED, EstadoIntento.FAILED)

    @Test
    fun `FAILED a APPROVED lanza`() = lanza(EstadoIntento.FAILED, EstadoIntento.APPROVED)

    @Test
    fun `IN_PROGRESS a IN_PROGRESS lanza`() = lanza(EstadoIntento.IN_PROGRESS, EstadoIntento.IN_PROGRESS)

    @Test
    fun `UNKNOWN a UNKNOWN o IN_PROGRESS lanza`() {
        lanza(EstadoIntento.UNKNOWN, EstadoIntento.UNKNOWN)
        lanza(EstadoIntento.UNKNOWN, EstadoIntento.IN_PROGRESS)
    }

    @Test
    fun `los estados finales no pasan a nada`() {
        listOf(EstadoIntento.APPROVED, EstadoIntento.DECLINED, EstadoIntento.CANCELLED, EstadoIntento.FAILED)
            .forEach { desde -> EstadoIntento.entries.forEach { hasta -> lanza(desde, hasta) } }
    }
}
