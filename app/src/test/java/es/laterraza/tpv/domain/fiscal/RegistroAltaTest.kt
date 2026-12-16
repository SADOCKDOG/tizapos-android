package es.laterraza.tpv.domain.fiscal

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.serieDe
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class RegistroAltaTest {

    private val huella1 = "3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60"

    private fun ejemplo1() = RegistroAlta(
        "89890001K", "12345678/G33", "01-01-2024", "F1", "12.35", "123.45", "", "2024-01-01T19:20:30+01:00",
    )

    private fun ts(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private fun linea(id: String, precio: Cents, cantidad: Int = 1, iva: VatRate = VatRate.REDUCED) = LineaVenta(
        id = id, productoId = "p-$id", formatoId = "f-$id", nombre = "Producto $id", nombreFormato = "Ración",
        cantidad = cantidad, precioUnitario = precio, costeUnitario = null, iva = iva, esInvitacion = false,
    )

    private fun venta(
        lineas: List<LineaVenta>,
        ts: Long = ts("2026-11-25T02:02:10Z"),
        datosFactura: DatosFactura = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
    ): Venta {
        val total = lineas.fold(Cents.ZERO) { acc, l -> acc + l.importe }
        return Venta(
            id = "v-1", serieId = serieDe(datosFactura.tipoDocumento), numero = 10, cuentaId = "c-1", ts = ts, empleadoId = "e-1",
            dispositivoId = "d-1", lineas = lineas, pago = Pago.efectivo(total, total), datosFactura = datosFactura,
        )
    }

    @Test
    fun `ejemplo 1 de la AEAT`() {
        val r = ejemplo1()
        assertEquals(
            "IDEmisorFactura=89890001K&NumSerieFactura=12345678/G33&FechaExpedicionFactura=01-01-2024" +
                "&TipoFactura=F1&CuotaTotal=12.35&ImporteTotal=123.45&Huella=" +
                "&FechaHoraHusoGenRegistro=2024-01-01T19:20:30+01:00",
            r.cadena(),
        )
        assertEquals(huella1, r.huella())
    }

    @Test
    fun `ejemplo 2 de la AEAT`() {
        val r = RegistroAlta(
            "89890001K", "12345679/G34", "01-01-2024", "F1", "12.35", "123.45", huella1, "2024-01-01T19:20:35+01:00",
        )
        assertEquals("F7B94CFD8924EDFF273501B01EE5153E4CE8F259766F88CF6ACB8935802A2B97", r.huella())
    }

    @Test
    fun `los valores se recortan`() {
        val con = RegistroAlta(
            " 89890001K ", " 12345678/G33", "01-01-2024 ", "F1 ", " 12.35", "123.45 ", " ", " 2024-01-01T19:20:30+01:00 ",
        )
        assertEquals(huella1, con.huella())
        assertEquals(ejemplo1().cadena(), con.cadena())
    }

    @Test
    fun `importes con punto y dos decimales`() {
        assertEquals("1.50", importeFiscal(Cents(150)))
        assertEquals("0.00", importeFiscal(Cents.ZERO))
        assertEquals("0.14", importeFiscal(Cents(14)))
        assertEquals("1234.56", importeFiscal(Cents(123_456)))
    }

    @Test
    fun `fecha y hora en invierno llevan más uno`() {
        val t = ts("2026-11-25T02:02:10Z")
        assertEquals("25-11-2026", fechaExpedicion(t))
        assertEquals("2026-11-25T03:02:10+01:00", fechaHoraGeneracion(t))
    }

    @Test
    fun `fecha y hora en verano llevan más dos`() {
        val t = ts("2026-07-15T10:00:00Z")
        assertEquals("15-07-2026", fechaExpedicion(t))
        assertEquals("2026-07-15T12:00:00+02:00", fechaHoraGeneracion(t))
    }

    @Test
    fun `alrededor del cambio de hora de octubre`() {
        // El cambio de 2026 es el 25 de octubre a las 01:00 UTC (03:00 CEST pasa a 02:00 CET).
        assertEquals("2026-10-25T02:59:59+02:00", fechaHoraGeneracion(ts("2026-10-25T00:59:59Z")))
        assertEquals("2026-10-25T02:00:00+01:00", fechaHoraGeneracion(ts("2026-10-25T01:00:00Z")))
    }

    @Test
    fun `una venta a las 00 30 de Madrid lleva la fecha de Madrid`() {
        val t = ts("2026-11-24T23:30:00Z")
        assertEquals("25-11-2026", fechaExpedicion(t))
        assertEquals("2026-11-25T00:30:00+01:00", fechaHoraGeneracion(t))
        assertEquals("24-11-2026", fechaExpedicion(t, ZoneId.of("UTC")))
    }

    @Test
    fun `el registro de una venta con tres líneas`() {
        val v = venta(
            listOf(
                linea("a", Cents.of(1, 50), 2),
                linea("b", Cents.of(4)),
                linea("c", Cents.of(2, 20), 1, VatRate.GENERAL),
            ),
        )
        val r = registroAltaDe(v, "12345678Z", "", ts("2026-11-25T02:02:10Z"))
        assertEquals("12345678Z", r.idEmisor)
        assertEquals(v.ticket, r.numSerie)
        assertEquals("T-000010", r.numSerie)
        assertEquals("25-11-2026", r.fechaExpedicion)
        assertEquals("F2", r.tipoFactura)
        assertEquals(importeFiscal(v.cuota), r.cuotaTotal)
        assertEquals(importeFiscal(v.total), r.importeTotal)
        assertEquals("9.20", r.importeTotal)
        assertEquals("", r.huellaAnterior)
        assertEquals("2026-11-25T03:02:10+01:00", r.fechaHoraGeneracion)
    }

    @Test
    fun `un ticket de cero euros lleva ceros`() {
        val r = registroAltaDe(venta(listOf(linea("a", Cents.ZERO))), "12345678Z", "", 0L)
        assertEquals("0.00", r.cuotaTotal)
        assertEquals("0.00", r.importeTotal)
    }

    @Test
    fun `el NIF se recorta y si falta queda vacío`() {
        val v = venta(listOf(linea("a", Cents.of(2))))
        assertEquals("12345678z", registroAltaDe(v, "  12345678z ", "", 0L).idEmisor)
        assertEquals("", registroAltaDe(v, null, "", 0L).idEmisor)
    }

    @Test
    fun `la huella anterior se copia al registro`() {
        val v = venta(listOf(linea("a", Cents.of(2))))
        assertEquals(huella1, registroAltaDe(v, "X", huella1, 0L).huellaAnterior)
    }

    @Test
    fun `la factura completa se registra como F1`() {
        val datos = DatosFactura(
            TipoDocumentoFactura.COMPLETA_ART_6,
            destinatario = DestinatarioFiscal(
                "Cliente sintético", "Domicilio sintético",
                IdentificacionDestinatario(nif = "12345678Z"),
            ),
        )
        val registro = registroAltaDe(venta(listOf(linea("a", Cents.of(2))), datosFactura = datos), "X", "", 0L)

        assertEquals("F1", registro.tipoFactura)
        assertEquals("F-000010", registro.numSerie)
    }

    @Test
    fun `la simplificada cualificada conserva F1 en el registro aunque mantenga la serie T`() {
        val datos = DatosFactura(
            TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
            destinatario = DestinatarioFiscal(
                "Cliente sintético", "Domicilio sintético",
                IdentificacionDestinatario(nif = "12345678Z"),
            ),
        )
        val registro = registroAltaDe(venta(listOf(linea("a", Cents.of(2))), datosFactura = datos), "X", "", 0L)

        assertEquals("F1", registro.tipoFactura)
        assertEquals("T-000010", registro.numSerie)
    }
}
