package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Test

class EstadosTest {

    @Test
    fun `la última prueba no repite el estado si dice lo mismo`() {
        assertEquals("Tapa abierta", ResultadoPrueba(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA).texto)
        assertEquals("Sin papel", ResultadoPrueba(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL).texto)
        assertEquals("Impreso (estado: Lista)", ResultadoPrueba(EstadoImpresora.LISTA, ResultadoEnvio.OK).texto)
        assertEquals("No conecta (estado: Sin respuesta)", ResultadoPrueba(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA).texto)
    }

    @Test
    fun `cada resultado de envío dice cómo está la impresora`() {
        assertEquals(EstadoImpresora.LISTA, ResultadoEnvio.OK.comoEstado())
        assertEquals(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL.comoEstado())
        assertEquals(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA.comoEstado())
        assertEquals(EstadoImpresora.CON_ERROR, ResultadoEnvio.CON_ERROR.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.TIEMPO_AGOTADO.comoEstado())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.CORTADO.comoEstado())
    }
}
