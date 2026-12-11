package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.ACTOR
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VentaTest {

    @Test
    fun `el número de ticket lleva la serie y seis cifras`() {
        assertEquals("T-000001", Venta.numeroDeTicket("T", 1))
        assertEquals("T-123456", Venta.numeroDeTicket("T", 123_456))
    }

    @Test
    fun `la venta conserva los datos documentales sin inferirlos del cliente de fiado`() {
        val datos = DatosFactura(
            tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
            destinatario = DestinatarioFiscal("Cliente sintético", "Domicilio sintético"),
        )
        val venta = Venta(
            id = "v", serieId = "F", numero = 1, cuentaId = "c", ts = T0, empleadoId = "e",
            dispositivoId = "d", lineas = emptyList(), pago = Pago.efectivo(Cents.ZERO, Cents.ZERO),
            clienteId = "cliente-de-fiado", clienteNombre = "No usar fiscalmente", datosFactura = datos,
        )

        assertEquals(datos, venta.datosFactura)
        assertEquals("cliente-de-fiado", venta.clienteId)
        assertEquals("Cliente sintético", venta.datosFactura.destinatario?.nombreRazon)
    }

    @Test
    fun `la fabrica de venta rechaza una simplificada superior al limite`() {
        val cuenta = Ejemplos.mesaI1().anadirLinea(
            Ejemplos.linea(CANA).copy(precioUnitario = Cents.of(3000, 1)),
        )

        esperaError<IllegalArgumentException> {
            Venta.deCuenta(
                cuenta = cuenta,
                id = "v-limite",
                serieId = "T",
                numero = 1,
                ts = T0,
                actor = ACTOR,
                pago = Pago.efectivo(cuenta.total(), cuenta.total()),
                datosFactura = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
                nuevoId = Ejemplos.ids(),
            )
        }
    }

    @Test
    fun `la fabrica de venta exige la serie que corresponde al documento`() {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))

        esperaError<IllegalArgumentException> {
            Venta.deCuenta(
                cuenta = cuenta,
                id = "v-serie",
                serieId = "T",
                numero = 1,
                ts = T0,
                actor = ACTOR,
                pago = Pago.efectivo(cuenta.total(), cuenta.total()),
                datosFactura = DatosFactura(
                    TipoDocumentoFactura.COMPLETA_ART_6,
                    destinatario = DestinatarioFiscal(
                        "Cliente sintético",
                        "Domicilio sintético",
                        IdentificacionDestinatario(nif = "12345678Z"),
                    ),
                ),
                nuevoId = Ejemplos.ids(),
            )
        }
    }

    @Test
    fun `desglose de IVA con precios que ya lo incluyen`() {
        val d = desglosarIva(listOf(VatRate.REDUCED to Cents.of(21))).single()
        assertEquals(Cents(1909), d.base)
        assertEquals(Cents(191), d.cuota)
        assertEquals(Cents.of(21), d.total)
    }

    @Test
    fun `cada tipo de IVA se desglosa por separado, de mayor a menor`() {
        val d = desglosarIva(listOf(VatRate.REDUCED to Cents.of(11), VatRate.GENERAL to Cents.of(5)))
        assertEquals(listOf(21, 10), d.map { it.iva.percent })
        assertEquals(Cents(413), d[0].base)
        assertEquals(Cents(87), d[0].cuota)
        assertEquals(Cents(1000), d[1].base)
        assertEquals(Cents(100), d[1].cuota)
    }

    @Test
    fun `un tipo de IVA cuyo importe es cero no genera fila de desglose`() {
        val d = desglosarIva(listOf(VatRate.GENERAL to Cents.ZERO, VatRate.REDUCED to Cents.of(11)))
        assertEquals(1, d.size)
        assertEquals(VatRate.REDUCED, d.single().iva)
        assertEquals(Cents.of(11), d.single().total)
    }

    @Test
    fun `el IVA se calcula sobre la suma de cada tipo y no línea a línea`() {
        // Línea a línea: 3 × 136 = 408. Sobre la suma: 450 / 1,10 = 409,09 → 409.
        val d = desglosarIva(List(3) { VatRate.REDUCED to Cents.of(1, 50) }).single()
        assertEquals(Cents(409), d.base)
        assertEquals(Cents(41), d.cuota)
    }

    @Test
    fun `el cambio es lo entregado menos el total`() {
        val pago = Pago.efectivo(Cents.of(21), Cents.of(50))
        assertEquals(MetodoPago.EFECTIVO, pago.metodo)
        assertEquals(Cents.of(29), pago.cambio)
        assertEquals(Cents.of(29), Pago.cambio(Cents.of(21), Cents.of(50)))
        assertNull(Pago.cambio(Cents.of(21), Cents.of(20)))
    }

    @Test
    fun `con menos dinero que el total no se cobra`() {
        val e = esperaError<ErrorCuenta.ImporteInsuficiente> { Pago.efectivo(Cents.of(21), Cents.of(20)) }
        assertEquals(Cents.of(21), e.total)
    }

    @Test
    fun `el aviso de factura completa salta por encima de 3000 euros`() {
        assertFalse(Venta.superaLimite(Cents.of(3000)))
        assertTrue(Venta.superaLimite(Cents.of(3000, 1)))
    }

    @Test
    fun `la venta copia solo las líneas vivas y conserva las invitaciones`() {
        val cana = Ejemplos.linea(CANA, cantidad = 2)
        val ensalada = Ejemplos.linea(ENSALADA)
        val secreto = Ejemplos.linea(SECRETO)
        val base = Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(ensalada).anadirLinea(secreto)
            .invitar(secreto.id, "Cumpleaños")
        val cuenta = base.copy(lineas = base.lineas.map {
            if (it.id == ensalada.id) it.copy(estado = EstadoLinea.ANULADA) else it.copy(estado = EstadoLinea.SERVIDA)
        })
        val ids = Ejemplos.ids()
        val venta = Venta.deCuenta(
            cuenta, id = "v1", serieId = "T", numero = 1, ts = T0, actor = ACTOR,
            pago = Pago.efectivo(cuenta.total(), Cents.of(5)), nuevoId = ids,
        )
        assertEquals("T-000001", venta.ticket)
        assertEquals(2, venta.lineas.size)
        assertEquals(Cents.of(3), venta.total)
        assertTrue(venta.lineas.single { it.productoId == SECRETO.id }.esInvitacion)
        assertEquals(Cents.ZERO, venta.lineas.single { it.productoId == SECRETO.id }.importe)
        assertEquals(venta.total, venta.base + venta.cuota)
        assertEquals(cuenta.desgloseIva(), venta.desglose)
    }

    @Test
    fun `el pago tiene que cuadrar con el total`() {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))
        esperaError<IllegalArgumentException> {
            Venta.deCuenta(cuenta, "v", "T", 1, T0, ACTOR, Pago.efectivo(Cents.of(9), Cents.of(10)), Ejemplos.ids())
        }
    }
}
