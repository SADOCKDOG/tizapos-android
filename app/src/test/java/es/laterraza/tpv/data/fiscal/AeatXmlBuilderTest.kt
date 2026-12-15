package es.laterraza.tpv.data.fiscal

import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder.CriterioConsultaAeat
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.ClasificacionFiscalAeat
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AeatXmlBuilderTest {
    private val assets = if (File("src/main").isDirectory) {
        File("src/main/assets/verifactu/xsd")
    } else {
        File("app/src/main/assets/verifactu/xsd")
    }
    private val validador = AeatXmlValidator { assets.resolve(it).inputStream() }

    @Test
    fun `factura completa F1 con destinatario remite con namespaces y orden AEAT`() {
        val snapshot = snapshot(TipoDocumentoFactura.COMPLETA_ART_6, destinatario(), "F")
        val registro = AeatXmlBuilder.construirRegistroFactura(snapshot)
        val xml = AeatXmlBuilder.construirPeticionRemision(snapshot.cabeceraRemision, listOf(registro))

        assertTrue(registro.indexOf("<sf:TipoFactura>F1") < registro.indexOf("<sf:Destinatarios>"))
        assertTrue(registro.contains("<sf:TipoHuella>01</sf:TipoHuella>"))
        assertEquals(ResultadoValidacionXml(true, emptyList()), validador.validar(xml))
    }

    @Test
    fun `factura simplificada F2 anónima y cualificada F1 pasan el XSD`() {
        val normal = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val cualificada = snapshot(
            TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
            destinatario(),
            "T",
        )
        val registros = listOf(normal, cualificada).map(AeatXmlBuilder::construirRegistroFactura)
        val xml = AeatXmlBuilder.construirPeticionRemision(normal.cabeceraRemision, registros)

        assertTrue(registros[0].contains("<sf:TipoFactura>F2</sf:TipoFactura>"))
        assertFalse(registros[0].contains("<sf:Destinatarios>"))
        assertTrue(registros[1].contains("<sf:TipoFactura>F1</sf:TipoFactura>"))
        assertTrue(registros[1].contains("<sf:FacturaSimplificadaArt7273>S</sf:FacturaSimplificadaArt7273>"))
        assertTrue(registros[1].contains("<sf:Destinatarios>"))
        assertEquals(ResultadoValidacionXml(true, emptyList()), validador.validar(xml))
    }

    @Test
    fun `rechaza serie completa para una factura simplificada`() {
        val snapshot = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "F")

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(snapshot)
        }
    }

    @Test
    fun `desglose se deriva de la venta y escapa texto XML`() {
        val snapshot = snapshot(
            TipoDocumentoFactura.COMPLETA_ART_6,
            destinatario("Peña & Hijos\nÁngel"),
            "F",
        )
        val registro = AeatXmlBuilder.construirRegistroFactura(snapshot)

        assertTrue(registro.contains("Peña &amp; Hijos\nÁngel"))
        assertTrue(registro.contains("<sf:TipoImpositivo>21.00</sf:TipoImpositivo>"))
        assertTrue(registro.contains("<sf:TipoImpositivo>10.00</sf:TipoImpositivo>"))
        assertTrue(validador.validar(AeatXmlBuilder.construirPeticionRemision(snapshot.cabeceraRemision, listOf(registro))).valido)
    }

    @Test
    fun `clasificacion fiscal no se deduce de IVA cero y serializa categorias separadas`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val categorias = ClasificacionFiscalAeat.entries
        val lineas = categorias.mapIndexed { index, categoria ->
            original.venta.lineas.first().copy(
                id = "fiscal-$index",
                precioUnitario = Cents.of(100),
                iva = VatRate(0),
                clasificacionFiscal = categoria,
            )
        }
        val venta = original.venta.copy(
            lineas = lineas,
            pago = Pago.efectivo(
                Cents.of(categorias.size.toLong()),
                Cents.of(categorias.size.toLong()),
            ),
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )
        val registro = AeatXmlBuilder.construirRegistroFactura(instantanea)
        val xml = AeatXmlBuilder.construirPeticionRemision(instantanea.cabeceraRemision, listOf(registro))

        assertTrue(registro.contains("<sf:CalificacionOperacion>S1</sf:CalificacionOperacion>"))
        assertTrue(registro.contains("<sf:CalificacionOperacion>S2</sf:CalificacionOperacion>"))
        assertTrue(registro.contains("<sf:OperacionExenta>E2</sf:OperacionExenta>"))
        assertTrue(registro.contains("<sf:CalificacionOperacion>N1</sf:CalificacionOperacion>"))
        assertTrue(registro.contains("<sf:CalificacionOperacion>N2</sf:CalificacionOperacion>"))
        assertEquals(8, Regex("<sf:OperacionExenta>E[1-8]</sf:OperacionExenta>").findAll(registro).count())
        assertEquals(2, Regex("<sf:TipoImpositivo>").findAll(registro).count())
        assertEquals(2, Regex("<sf:CuotaRepercutida>").findAll(registro).count())
        assertEquals(ResultadoValidacionXml(true, emptyList()), validador.validar(xml))
    }

    @Test
    fun `rechaza IVA cero sin clasificacion fiscal expresa`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val venta = original.venta.copy(
            lineas = original.venta.lineas.map { it.copy(iva = VatRate(0)) },
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        }
    }

    @Test
    fun `rechaza redondeo por categoria que no cuadra con cuota congelada`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val lineas = listOf(
            original.venta.lineas.first().copy(
                id = "s1",
                precioUnitario = Cents(1),
                iva = VatRate(21),
                clasificacionFiscal = ClasificacionFiscalAeat.SUJETA_NO_EXENTA_SIN_INVERSION,
            ),
            original.venta.lineas.last().copy(
                id = "s2",
                precioUnitario = Cents(2),
                iva = VatRate(21),
                clasificacionFiscal = ClasificacionFiscalAeat.SUJETA_NO_EXENTA_CON_INVERSION,
            ),
        )
        val venta = original.venta.copy(
            lineas = lineas,
            pago = Pago.efectivo(Cents(3), Cents(3)),
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        }
    }

    @Test
    fun `indicador art 6 1 d se emite solo en F2 sin destinatario`() {
        val f2 = snapshot(
            TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA,
            null,
            "T",
        ).let { snapshot ->
            snapshot.copy(
                venta = snapshot.venta.copy(
                    datosFactura = DatosFactura(
                        TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA,
                        facturaSinIdentifDestinatarioArt61d = true,
                    ),
                ),
            )
        }
        val registro = AeatXmlBuilder.construirRegistroFactura(f2)
        val xml = AeatXmlBuilder.construirPeticionRemision(f2.cabeceraRemision, listOf(registro))

        assertTrue(registro.contains("<sf:TipoFactura>F2</sf:TipoFactura>"))
        assertTrue(registro.contains("<sf:FacturaSinIdentifDestinatarioArt61d>S</sf:FacturaSinIdentifDestinatarioArt61d>"))
        assertTrue(validador.validar(xml).valido)
        assertThrows(IllegalArgumentException::class.java) {
            DatosFactura(
                TipoDocumentoFactura.COMPLETA_ART_6,
                facturaSinIdentifDestinatarioArt61d = true,
            )
        }
    }

    @Test
    fun `excepciones tecnicas 1150 no permiten al builder emitir F2 sobre 3000 euros`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val total = Cents.of(3100)
        val datos = DatosFactura(
            TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA,
            numeroAcuerdoFacturacion = "ACUERDO-SINTETICO",
            facturaSinIdentifDestinatarioArt61d = true,
        )
        val venta = original.venta.copy(
            lineas = original.venta.lineas.mapIndexed { index, linea ->
                linea.copy(precioUnitario = if (index == 0) Cents.of(2000) else Cents.of(1100))
            },
            pago = Pago.efectivo(total, total),
            datosFactura = datos,
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        }
    }

    @Test
    fun `rechaza invitaciones hasta fijar su tratamiento fiscal`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val venta = original.venta.copy(
            lineas = original.venta.lineas.mapIndexed { index, linea ->
                if (index == 0) linea.copy(precioUnitario = Cents.ZERO, esInvitacion = true) else linea
            },
            pago = Pago.efectivo(Cents.of(1100), Cents.of(1100)),
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        }
    }

    @Test
    fun `rechaza total cero hasta fijar una politica fiscal de emision`() {
        val original = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val venta = original.venta.copy(
            lineas = original.venta.lineas.map { it.copy(precioUnitario = Cents.ZERO) },
            pago = Pago.efectivo(Cents.ZERO, Cents.ZERO),
        )
        val instantanea = original.copy(
            venta = venta,
            registroAlta = registroAltaDe(venta, original.emisor.nif, "", original.generadoTs),
        )

        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        }
    }

    @Test
    fun `consulta local por factura valida XSD y formato de fecha`() {
        val consulta = AeatXmlBuilder.construirSolicitudConsulta(
            DatosObligadoAeat("Bar Sintético & Hijos", "B12345678"),
            listOf(CriterioConsultaAeat("B12345678", "T-000001", "09-12-2026")),
        )
        assertTrue(validador.validar(consulta).valido)
        assertTrue(consulta.contains("<sf:NombreRazon>Bar Sintético &amp; Hijos</sf:NombreRazon>"))
        assertTrue(consulta.contains("<sf:NIF>B12345678</sf:NIF>"))
        assertFalse(consulta.contains("Obligado emisor"))
        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirSolicitudConsulta(
                DatosObligadoAeat("Bar Sintético", "B12345678"),
                listOf(CriterioConsultaAeat("B12345678", "T-000001", "2026/12/09")),
            )
        }
    }

    @Test
    fun `remisión rechaza lote vacío mayor de mil y modo por requerimiento no modelado`() {
        val snapshot = snapshot(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA, null, "T")
        val registro = AeatXmlBuilder.construirRegistroFactura(snapshot)
        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirPeticionRemision(snapshot.cabeceraRemision, emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            AeatXmlBuilder.construirPeticionRemision(snapshot.cabeceraRemision, List(1001) { registro })
        }
        val loteMaximo = AeatXmlBuilder.construirPeticionRemision(
            snapshot.cabeceraRemision,
            List(1000) { registro },
        )
        assertTrue(validador.validar(loteMaximo).valido)
        assertFalse(validador.validar("<lr:RegFactuSistemaFacturacion/>").valido)
    }

    private fun snapshot(
        tipo: TipoDocumentoFactura,
        destinatario: DestinatarioFiscal?,
        serie: String,
    ): InstantaneaFiscal {
        val venta = Venta(
            id = "fixture-venta",
            serieId = serie,
            numero = 1,
            cuentaId = "fixture-cuenta",
            ts = 1_796_803_200_000,
            empleadoId = "fixture-empleado",
            dispositivoId = "fixture-core",
            lineas = listOf(
                LineaVenta("l1", "p1", "f1", "Plato & bebida", "Ración", 1, Cents(1210), null, VatRate(21), false),
                LineaVenta("l2", "p2", "f2", "Bebida", "Vaso", 1, Cents(1100), null, VatRate(10), false),
            ),
            pago = Pago.efectivo(Cents(2310), Cents(2310)),
            datosFactura = DatosFactura(tipo, destinatario),
        )
        val emisor = Emisor("fixture", null, "Bar Sintético", "B12345678", null, null, null, 0, "fixture")
        return InstantaneaFiscal(
            venta = venta,
            emisor = emisor,
            sistema = IdentidadSif("Productor sintético", "X0000000T", "TPV", "01", "1.0", "fixture-1", true, false, false),
            cabeceraRemision = CabeceraRemision(
                DatosObligadoAeat("Bar Sintético", "B12345678"),
                TipoRemision.VOLUNTARIA,
            ),
            encadenamiento = EncadenamientoFiscal(null),
            registroAlta = registroAltaDe(venta, emisor.nif, "", 1_796_803_200_000),
            generadoTs = 1_796_803_200_000,
        )
    }

    private fun destinatario(nombre: String = "Cliente Sintético") = DestinatarioFiscal(
        nombreRazon = nombre,
        domicilio = "Domicilio de prueba",
        identificacion = IdentificacionDestinatario(nif = "12345678Z"),
    )

}
