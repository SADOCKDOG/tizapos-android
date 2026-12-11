package es.laterraza.tpv.data.fiscal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.ls.LSException
import org.xml.sax.SAXException
import java.io.File
import java.security.MessageDigest
import javax.xml.XMLConstants

class AeatEsquemasTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private val assets = app.resolve("src/main/assets/verifactu/xsd")
    private val contrato = app.resolve("../docs/fiscal/aeat/2026-12-11")

    @Test
    fun `se instancia el proveedor Xerces fijado y no el del JDK`() {
        val proveedor = crearProveedorXsd()
        assertEquals("org.apache.xerces.jaxp.validation.XMLSchemaFactory", proveedor.javaClass.name)
        assertTrue(proveedor.isSchemaLanguageSupported(XMLConstants.W3C_XML_SCHEMA_NS_URI))
    }

    @Test
    fun `todos los XSD locales se cargan sin red`() {
        val leidos = mutableSetOf<String>()
        AeatXmlValidator { nombre ->
            assertTrue("No es un nombre de asset fijado: $nombre", nombre in esquemas)
            leidos += nombre
            assets.resolve(nombre).inputStream()
        }
        assertEquals(esquemas, leidos)
    }

    @Test
    fun `un XML AEAT mínimo de fixture valida`() {
        assertEquals(ResultadoValidacionXml(true, emptyList()), validador().validar(consulta))
    }

    @Test
    fun `un elemento fuera del XSD se rechaza sin devolver su nombre ni valores privados`() {
        val xml = consulta.replace("</c:FiltroConsulta>", "<c:SinteticoPrivado/></c:FiltroConsulta>")
        val resultado = validador().validar(xml)
        assertFalse(resultado.valido)
        assertTrue(resultado.errores.isNotEmpty())
        assertFalse(resultado.errores.any { "SinteticoPrivado" in it || xml in it })
    }

    @Test
    fun `un valor fiscal inválido no aparece en los errores`() {
        val resultado = validador().validar(consulta.replace(">01<", ">VALOR-PRIVADO-SINTETICO<"))
        assertFalse(resultado.valido)
        assertTrue(resultado.errores.isNotEmpty())
        assertFalse(resultado.errores.any { "VALOR-PRIVADO-SINTETICO" in it })
    }

    @Test
    fun `el XML de entrada no admite DOCTYPE aunque no tenga entidades`() {
        assertFalse(validador().validar("<!DOCTYPE c:ConsultaFactuSistemaFacturacion>\n$consulta").valido)
    }

    @Test
    fun `el XML de entrada no admite entidades externas ni filtra su identificador`() {
        val xml = """
            <!DOCTYPE c:ConsultaFactuSistemaFacturacion [
                <!ENTITY privada SYSTEM "file:///aeat-fixture-que-no-existe">
            ]>
        """.trimIndent() + "\n" + consulta.replace(">01<", ">&privada;<")
        val resultado = validador().validar(xml)
        assertFalse(resultado.valido)
        assertTrue(resultado.errores.isNotEmpty())
        assertFalse(resultado.errores.any { "aeat-fixture-que-no-existe" in it })
    }

    @Test
    fun `un XSD con DOCTYPE tampoco se compila`() {
        assertThrows(SAXException::class.java) {
            AeatXmlValidator { nombre ->
                if (nombre == "ConsultaLR.xsd") {
                    val xsd = assets.resolve(nombre).readText()
                        .replaceFirst("?>", "?>\n<!DOCTYPE schema>")
                    xsd.byteInputStream()
                } else {
                    assets.resolve(nombre).inputStream()
                }
            }
        }
    }

    @Test
    fun `un import que no coincide exactamente con el catálogo falla sin delegar`() {
        for (ubicacion in listOf(
            "http://127.0.0.1:9/SuministroInformacion.xsd",
            "file:///SuministroInformacion.xsd",
            "../SuministroInformacion.xsd",
            "SuministroInformacion.xsd?extra",
        )) {
            assertThrows(ubicacion, LSException::class.java) {
                AeatXmlValidator { nombre ->
                    if (nombre == "ConsultaLR.xsd") {
                        assets.resolve(nombre).readText().replace(
                            """schemaLocation="SuministroInformacion.xsd"""",
                            """schemaLocation="$ubicacion"""",
                        ).byteInputStream()
                    } else {
                        assets.resolve(nombre).inputStream()
                    }
                }
            }
        }
    }

    @Test
    fun `una sugerencia XSD de la instancia no reemplaza el contrato fijado`() {
        val xml = consulta.replace(
            "<c:ConsultaFactuSistemaFacturacion",
            """<c:ConsultaFactuSistemaFacturacion
                xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                xsi:schemaLocation="$ns/ConsultaLR.xsd http://127.0.0.1:9/consulta.xsd
                    urn:desconocido http://127.0.0.1:9/desconocido.xsd"
            """.trimIndent(),
        )
        val validador = validador()
        assertTrue(validador.validar(xml).valido)
        assertFalse(validador.validar(xml.replace(">01<", ">00<")).valido)
    }

    @Test
    fun `cada artefacto tiene el hash y URL fuente declarados`() {
        val readme = contrato.resolve("README.md").readText()
        val publica = "https://prewww2.aeat.es/static_files/common/internet/dep/aplicaciones/es/aeat/tikeV1.0/cont/ws"
        val wsdl = "SistemaFacturacion.wsdl"
        for (nombre in esquemas + wsdl) {
            val fichero = if (nombre == wsdl) contrato.resolve(nombre) else assets.resolve(nombre)
            val fuente = if (nombre == "xmldsig-core-schema.xsd") {
                "https://www.w3.org/TR/xmldsig-core/xmldsig-core-schema.xsd"
            } else {
                "$publica/$nombre"
            }
            // Conserva una comprobación reproducible también con un checkout CRLF.
            val bytes = fichero.readText().replace("\r\n", "\n").toByteArray(Charsets.UTF_8)
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            assertTrue(nombre, "| `$nombre` | <$fuente> | `$hash` |" in readme)
        }
    }

    private fun validador() = AeatXmlValidator { assets.resolve(it).inputStream() }

    private companion object {
        const val ns = "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws"
        val esquemas = setOf(
            "ConsultaLR.xsd", "RespuestaConsultaLR.xsd", "RespuestaSuministro.xsd",
            "SuministroInformacion.xsd", "SuministroLR.xsd", "xmldsig-core-schema.xsd",
        )
        val consulta = """
            <c:ConsultaFactuSistemaFacturacion xmlns:c="$ns/ConsultaLR.xsd"
                xmlns:i="$ns/SuministroInformacion.xsd">
                <c:Cabecera><i:IDVersion>1.0</i:IDVersion></c:Cabecera>
                <c:FiltroConsulta>
                    <c:PeriodoImputacion><i:Ejercicio>2026</i:Ejercicio><i:Periodo>01</i:Periodo></c:PeriodoImputacion>
                </c:FiltroConsulta>
            </c:ConsultaFactuSistemaFacturacion>
        """.trimIndent()
    }
}
