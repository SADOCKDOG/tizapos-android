package es.laterraza.tpv.data.fiscal

import android.content.res.AssetManager
import org.apache.xerces.dom.DOMInputImpl
import org.apache.xerces.jaxp.validation.XMLSchemaFactory
import org.apache.xerces.parsers.SAXParser
import org.apache.xerces.parsers.XIncludeAwareParserConfiguration
import org.apache.xerces.util.SecurityManager
import org.w3c.dom.ls.LSException
import org.w3c.dom.ls.LSInput
import org.w3c.dom.ls.LSResourceResolver
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.transform.sax.SAXSource
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.SchemaFactory

data class ResultadoValidacionXml(val valido: Boolean, val errores: List<String>)

/** Valida elementos fiscales locales; no valida el sobre SOAP ni reglas de negocio AEAT. */
class AeatXmlValidator internal constructor(abrirXsd: (String) -> InputStream) {
    constructor(assets: AssetManager) : this({ assets.open("$DIRECTORIO/$it") })

    // Compilar cada raíz por separado impide que una gramática ya cacheada oculte imports alterados.
    private val esquemas = RAICES.associateWith { raiz ->
        val resolver = ResolverXsdLocal(abrirXsd)
        crearProveedorXsd().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature(SIN_DOCTYPE, true)
            setFeature("$XERCES_FEATURES/internal/validation/schema/use-grammar-pool-only", true)
            resourceResolver = resolver
            errorHandler = object : DefaultHandler() {
                override fun warning(e: SAXParseException) = throw e
                override fun error(e: SAXParseException) = throw e
                override fun fatalError(e: SAXParseException) = throw e
            }
        }.newSchema(arrayOf(resolver.fuente(raiz)))
    }

    fun validar(xml: String): ResultadoValidacionXml {
        for (esquema in esquemas.values) {
            val lector = SAXParser(XIncludeAwareParserConfiguration()).apply {
                setFeature("http://xml.org/sax/features/namespaces", true)
                setFeature(SIN_DOCTYPE, true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature("$XERCES_FEATURES/nonvalidating/load-external-dtd", false)
                setFeature("$XERCES_FEATURES/xinclude", false)
                setProperty("http://apache.org/xml/properties/security-manager", SecurityManager())
            }
            val validador = esquema.newValidator().apply {
                resourceResolver = LSResourceResolver { _, _, _, _, _ -> throw recursoNoPermitido() }
            }
            try {
                validador.validate(SAXSource(lector, InputSource(StringReader(xml))))
                return ResultadoValidacionXml(true, emptyList())
            } catch (_: SAXException) {
                // Otro contrato raíz del catálogo puede corresponder al documento de entrada.
            } catch (_: LSException) {
                // Nunca se delegan recursos aportados por el documento.
            }
        }
        return ResultadoValidacionXml(false, listOf("XML mal formado o no conforme al contrato AEAT."))
    }
}

// Independiente de ServiceLoader/propiedades JAXP y del nombre reflectivo que R8 deba conservar.
internal fun crearProveedorXsd(): SchemaFactory = XMLSchemaFactory()

private class ResolverXsdLocal(private val abrirXsd: (String) -> InputStream) : LSResourceResolver {
    fun fuente(nombre: String) = StreamSource(contenido(nombre), "$BASE_LOCAL$nombre")

    override fun resolveResource(
        type: String?,
        namespaceURI: String?,
        publicId: String?,
        systemId: String?,
        baseURI: String?,
    ): LSInput {
        if (type != XMLConstants.W3C_XML_SCHEMA_NS_URI || publicId != null) {
            throw recursoNoPermitido()
        }
        val nombre = when {
            namespaceURI == "$NS_AEAT/SuministroInformacion.xsd" &&
                systemId == "SuministroInformacion.xsd" -> "SuministroInformacion.xsd"
            namespaceURI == "$NS_AEAT/SuministroLR.xsd" &&
                systemId == "SuministroLR.xsd" -> "SuministroLR.xsd"
            namespaceURI == "http://www.w3.org/2000/09/xmldsig#" &&
                systemId == "http://www.w3.org/TR/xmldsig-core/xmldsig-core-schema.xsd" -> "xmldsig-core-schema.xsd"
            else -> throw recursoNoPermitido()
        }
        return DOMInputImpl(null, "$BASE_LOCAL$nombre", null, contenido(nombre), null)
    }

    private fun contenido(nombre: String) = abrirXsd(nombre).use { it.readBytes().inputStream() }
}

private fun recursoNoPermitido() = LSException(LSException.PARSE_ERR, "Recurso XSD no permitido.")

private const val DIRECTORIO = "verifactu/xsd"
private const val BASE_LOCAL = "asset:/$DIRECTORIO/"
private const val NS_AEAT =
    "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws"
private const val XERCES_FEATURES = "http://apache.org/xml/features"
private const val SIN_DOCTYPE = "$XERCES_FEATURES/disallow-doctype-decl"
private val RAICES = listOf(
    "SuministroLR.xsd",
    "ConsultaLR.xsd",
    "RespuestaConsultaLR.xsd",
    "RespuestaSuministro.xsd",
)
