package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FacturaTest {

    private val destinatario = DestinatarioFiscal(
        nombreRazon = "Cliente sintético",
        domicilio = "Calle de prueba 1",
        identificacion = IdentificacionDestinatario(nif = "12345678Z"),
    )

    @Test
    fun `el tipo legal determina por separado el codigo AEAT y la serie`() {
        assertEquals(TipoFacturaAeat.F1, tipoFacturaAeat(TipoDocumentoFactura.COMPLETA_ART_6))
        assertEquals("F", serieDe(TipoDocumentoFactura.COMPLETA_ART_6))
        assertEquals(TipoFacturaAeat.F2, tipoFacturaAeat(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA))
        assertEquals("T", serieDe(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA))
        assertEquals(TipoFacturaAeat.F1, tipoFacturaAeat(TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3))
        assertEquals("T", serieDe(TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3))
    }

    @Test
    fun `F2 elegible acepta exactamente 3000 euros`() {
        val errores = validarDatosFactura(
            DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
            Cents.of(3000),
            OperacionFacturable.HOSTELERIA_RESTAURACION,
        )

        assertTrue(errores.isEmpty())
    }

    @Test
    fun `la simplificada no supera 3000 ni con destinatario cualificado`() {
        val cualificada = DatosFactura(
            TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
            destinatario = destinatario,
        )

        listOf(
            DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
            cualificada,
        ).forEach { datos ->
            val errores = validarDatosFactura(
                datos,
                Cents.of(3000, 1),
                OperacionFacturable.HOSTELERIA_RESTAURACION,
            )
            assertTrue(errores.any { it is ErrorFiscal.LimiteSimplificada })
        }
    }

    @Test
    fun `el limite de elegibilidad del TPV tampoco se amplia por encima de 3010`() {
        val errores = validarDatosFactura(
            DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
            Cents.of(3010, 1),
            OperacionFacturable.HOSTELERIA_RESTAURACION,
        )

        assertTrue(errores.any { it is ErrorFiscal.LimiteSimplificada })
    }

    @Test
    fun `operacion no simplificable devuelve error para cualquier documento simplificado`() {
        val errores = validarDatosFactura(
            DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )

        assertTrue(errores.any { it is ErrorFiscal.OperacionNoElegible })
        assertFalse(errores.any { it is ErrorFiscal.LimiteSimplificada })
    }

    @Test
    fun `simplificada cualificada exige destinatario`() {
        val error = runCatching {
            DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3)
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `factura completa exige destinatario salvo supuesto art 6 1 d`() {
        val errores = validarDatosFactura(
            DatosFactura(TipoDocumentoFactura.COMPLETA_ART_6),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )
        assertTrue(errores.any { it is ErrorFiscal.DatosDestinatarioRequeridos })

        val exenta = validarDatosFactura(
            DatosFactura(
                tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
                facturaSinIdentifDestinatarioArt61d = true,
            ),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )
        assertFalse(exenta.any { it is ErrorFiscal.DatosDestinatarioRequeridos })
    }

    @Test
    fun `IDOtro exige tipo explicito y conserva su codigo AEAT`() {
        val sinTipo = validarDatosFactura(
            DatosFactura(
                tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
                destinatario = destinatario.copy(
                    identificacion = IdentificacionDestinatario(
                        codigoPais = "FR",
                        idFiscalAlternativo = "AB-123",
                    ),
                ),
            ),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )
        assertTrue(sinTipo.any { it is ErrorFiscal.TipoIdentificacionAlternativaRequerido })

        val identificacion = IdentificacionDestinatario(
            codigoPais = "FR",
            idFiscalAlternativo = "AB-123",
            tipoIdOtro = TipoIdOtroAeat.PASAPORTE,
        )
        assertEquals("03", identificacion.tipoIdOtro?.codigo)
    }
}
