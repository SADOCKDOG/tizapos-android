package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun `indicador art 6 1 d pertenece a F2 y no amplia elegibilidad legal`() {
        val errores = validarDatosFactura(
            DatosFactura(TipoDocumentoFactura.COMPLETA_ART_6),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )
        assertTrue(errores.any { it is ErrorFiscal.DatosDestinatarioRequeridos })

        assertThrows(IllegalArgumentException::class.java) {
            DatosFactura(
                TipoDocumentoFactura.COMPLETA_ART_6,
                facturaSinIdentifDestinatarioArt61d = true,
            )
        }

        val simplificada = DatosFactura(
            TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA,
            facturaSinIdentifDestinatarioArt61d = true,
        )
        assertTrue(
            validarDatosFactura(
                simplificada,
                Cents.of(3000),
                OperacionFacturable.HOSTELERIA_RESTAURACION,
            ).isEmpty(),
        )
        assertTrue(
            validarDatosFactura(
                simplificada,
                Cents.of(3000, 1),
                OperacionFacturable.HOSTELERIA_RESTAURACION,
            ).any { it is ErrorFiscal.LimiteSimplificada },
        )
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

    @Test
    fun `IDOtro distinto de 02 requiere codigo de pais`() {
        val errores = validarIdentificacionAlternativa(
            codigoPais = null,
            tipo = TipoIdOtroAeat.PASAPORTE,
        )

        assertTrue(errores.contains(ErrorFiscal.CodigoPaisRequerido))
    }

    @Test
    fun `NIF con codigo de pais se rechaza como identificacion inconsistente`() {
        val errores = validarDatosFactura(
            DatosFactura(
                tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
                destinatario = destinatario.copy(
                    identificacion = IdentificacionDestinatario(
                        nif = "12345678Z",
                        codigoPais = "ZZ",
                    ),
                ),
            ),
            Cents.of(10),
            OperacionFacturable.NO_SIMPLIFICABLE,
        )

        assertEquals(listOf(ErrorFiscal.IdentificacionInconsistente), errores)
    }

    @Test
    fun `IDOtro 02 acepta ausencia de codigo de pais`() {
        val errores = validarIdentificacionAlternativa(
            codigoPais = null,
            tipo = TipoIdOtroAeat.NIF_IVA,
        )

        assertTrue(errores.isEmpty())
    }

    @Test
    fun `IDOtro 02 no admite ES como codigo de pais`() {
        val errores = validarIdentificacionAlternativa(
            codigoPais = "ES",
            tipo = TipoIdOtroAeat.NIF_IVA,
        )

        assertTrue(errores.contains(ErrorFiscal.CombinacionIdentificacionInvalida))
    }

    @Test
    fun `ES se admite para 03 y 07`() {
        listOf(TipoIdOtroAeat.PASAPORTE, TipoIdOtroAeat.NO_CENSADO).forEach { tipo ->
            val errores = validarIdentificacionAlternativa(codigoPais = "ES", tipo = tipo)
            assertFalse("$tipo con ES no debe generar errores", errores.isNotEmpty())
        }
    }

    @Test
    fun `IDOtro 07 requiere codigo de pais ES`() {
        val errores = validarIdentificacionAlternativa(
            codigoPais = "FR",
            tipo = TipoIdOtroAeat.NO_CENSADO,
        )

        assertTrue(errores.contains(ErrorFiscal.CombinacionIdentificacionInvalida))
    }

    @Test
    fun `ES no se admite para IDType 04 05 ni 06`() {
        listOf(
            TipoIdOtroAeat.DOCUMENTO_OFICIAL_RESIDENCIA,
            TipoIdOtroAeat.CERTIFICADO_RESIDENCIA,
            TipoIdOtroAeat.OTRO_DOCUMENTO_PROBATORIO,
        ).forEach { tipo ->
            val errores = validarIdentificacionAlternativa(codigoPais = "ES", tipo = tipo)
            assertTrue("$tipo con ES debe rechazarse", errores.contains(ErrorFiscal.CombinacionIdentificacionInvalida))
        }
    }

    private fun validarIdentificacionAlternativa(
        codigoPais: String?,
        tipo: TipoIdOtroAeat,
    ): List<ErrorFiscal> = validarDatosFactura(
        DatosFactura(
            tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
            destinatario = destinatario.copy(
                identificacion = IdentificacionDestinatario(
                    codigoPais = codigoPais,
                    idFiscalAlternativo = "ID-123",
                    tipoIdOtro = tipo,
                ),
            ),
        ),
        Cents.of(10),
        OperacionFacturable.NO_SIMPLIFICABLE,
    )
}
