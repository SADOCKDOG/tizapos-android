package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.data.fiscal.AeatXmlValidator
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.error
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.linea
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.lote
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.registro
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.sobre
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AeatResponseParserTest {

    private val invalida = ResultadoEnvio.Fallo(ErrorEnvioFiscal.RespuestaInvalida)

    private fun leer(cuerpo: String, vararg numeros: String) = AeatResponseParser.registro(sobre(cuerpo), lote(*numeros))

    private fun recibida(cuerpo: String, vararg numeros: String): RespuestaRemision =
        (leer(cuerpo, *numeros) as ResultadoEnvio.Recibida).respuesta

    private val duplicada = error(3000, "Registro duplicado") +
        "<r:RegistroDuplicado><sf:IdPeticionRegistroDuplicado>PET-1</sf:IdPeticionRegistroDuplicado>" +
        "<sf:EstadoRegistroDuplicado>Correcta</sf:EstadoRegistroDuplicado></r:RegistroDuplicado>"

    @Test
    fun `las respuestas sinteticas cumplen los XSD de la AEAT`() {
        val validador = AeatXmlValidator { File("src/main/assets/verifactu/xsd/$it").inputStream() }
        listOf(
            registro("Correcto", linea("T-000001", "Correcto")),
            registro("ParcialmenteCorrecto", linea("T-000001", "Correcto"), linea("T-000002", "Incorrecto", duplicada)),
            RespuestasAeat.consulta(RespuestasAeat.consultado("T-000001", "Correcto", "A".repeat(64))),
            RespuestasAeat.consulta(""),
        ).forEach { assertEquals(emptyList<String>(), validador.validar(it).errores) }
    }

    @Test
    fun `una respuesta correcta trae CSV espera y el resultado de cada registro`() {
        val r = recibida(registro("Correcto", linea("T-000001", "Correcto"), espera = "90"), "T-000001")
        assertEquals("A-CSVSINTETICO", r.csv)
        assertEquals(90, r.tiempoEsperaEnvio)
        assertEquals(EstadoGlobalAeat.CORRECTO, r.resultadoGlobal)
        assertEquals("id-T-000001", r.registros.single().recordId)
        assertEquals(EstadoRegistroAeat.CORRECTO, r.registros.single().estado)
    }

    @Test
    fun `una espera vacia es que no la indica`() {
        assertNull(recibida(registro("Correcto", linea("T-000001", "Correcto"), espera = ""), "T-000001").tiempoEsperaEnvio)
    }

    @Test
    fun `las lineas se emparejan por factura y no por orden`() {
        val r = recibida(
            registro(
                "ParcialmenteCorrecto",
                linea("F-000001", "Incorrecto", error(1100, "Valor incorrecto")),
                linea("T-000001", "AceptadoConErrores", error(2000, "Huella")),
            ),
            "T-000001", "F-000001",
        )
        val porId = r.registros.associateBy { it.recordId }
        assertEquals(EstadoRegistroAeat.ACEPTADO_CON_ERRORES, porId.getValue("id-T-000001").estado)
        assertEquals(EstadoRegistroAeat.INCORRECTO, porId.getValue("id-F-000001").estado)
        assertEquals(listOf("1100"), porId.getValue("id-F-000001").codigosError)
        assertEquals(listOf("Valor incorrecto"), porId.getValue("id-F-000001").mensajesMinimizados)
    }

    @Test
    fun `un duplicado dice como consta en la AEAT`() {
        val r = recibida(registro("Incorrecto", linea("T-000001", "Incorrecto", duplicada), csv = null), "T-000001")
        assertNull(r.csv)
        assertEquals(EstadoEnAeat.CORRECTO, r.registros.single().duplicado)
    }

    @Test
    fun `los mensajes no conservan identificaciones fiscales y van acotados`() {
        val texto = "El NIF 12345678Z y el B12345678 no constan. " + "x".repeat(600)
        val mensaje = recibida(registro("Incorrecto", linea("T-000001", "Incorrecto", error(1, texto))), "T-000001")
            .registros.single().mensajesMinimizados.single()
        assertFalse(mensaje, "12345678" in mensaje)
        assertTrue(mensaje.length <= 200)
    }

    @Test
    fun `una respuesta que no casa con lo enviado es invalida`() {
        assertEquals("falta una línea", invalida, leer(registro("Correcto", linea("T-000001", "Correcto")), "T-000001", "T-000002"))
        assertEquals("otra factura", invalida, leer(registro("Correcto", linea("T-000009", "Correcto")), "T-000001"))
        assertEquals("otro emisor", invalida, leer(registro("Correcto", linea("T-000001", "Correcto", nif = "X1111111G")), "T-000001"))
        assertEquals(
            "línea repetida", invalida,
            leer(registro("Correcto", linea("T-000001", "Correcto"), linea("T-000001", "Correcto")), "T-000001", "T-000002"),
        )
    }

    @Test
    fun `lo que no se entiende es respuesta invalida`() {
        assertEquals(invalida, AeatResponseParser.registro("<html>Mantenimiento</html>", lote("T-000001")))
        assertEquals(invalida, AeatResponseParser.registro("no es XML", lote("T-000001")))
        assertEquals(invalida, AeatResponseParser.registro("", lote("T-000001")))
        assertEquals(invalida, leer(registro("OtraCosa", linea("T-000001", "Correcto")), "T-000001"))
        assertEquals(invalida, leer(registro("Correcto", linea("T-000001", "OtraCosa")), "T-000001"))
    }

    @Test
    fun `un DOCTYPE se rechaza sin resolver nada`() {
        val xml = sobre(registro("Correcto", linea("T-000001", "Correcto")))
            .replace("?><env:Envelope", "?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///no-existe\">]><env:Envelope")
        assertTrue("DOCTYPE" in xml)
        assertEquals(invalida, AeatResponseParser.registro(xml, lote("T-000001")))
    }

    @Test
    fun `un SOAP Fault distingue Client de Server y guarda solo el codigo`() {
        assertEquals(
            ResultadoEnvio.Fallo(ErrorEnvioFiscal.SoapClient(4102)),
            leer(RespuestasAeat.fault("Client", "Codigo[4102].El XML no cumple el esquema. NIF 12345678Z"), "T-000001"),
        )
        assertEquals(
            ResultadoEnvio.Fallo(ErrorEnvioFiscal.SoapServer(null)),
            leer(RespuestasAeat.fault("Server", "Error interno"), "T-000001"),
        )
        assertEquals("SOAP_CLIENT:4102", ErrorEnvioFiscal.SoapClient(4102).clave)
    }

    @Test
    fun `la consulta dice el estado de la factura pedida o que no consta`() {
        val pedida = FacturaEnAeat(RespuestasAeat.NIF, "T-000001", RespuestasAeat.FECHA)
        fun consultar(registros: String) = AeatResponseParser.consulta(sobre(RespuestasAeat.consulta(registros)), pedida)
        val huella = "A".repeat(64)
        assertEquals(
            ResultadoEnvio.Recibida(RespuestaConsulta(EstadoEnAeat.ACEPTADO_CON_ERRORES, huella)),
            consultar(RespuestasAeat.consultado("T-000001", "AceptadoConErrores", huella)),
        )
        assertEquals(ResultadoEnvio.Recibida(RespuestaConsulta(null, null)), consultar(""))
        assertEquals(invalida, consultar(RespuestasAeat.consultado("T-000002", "Correcto", huella)))
    }
}
