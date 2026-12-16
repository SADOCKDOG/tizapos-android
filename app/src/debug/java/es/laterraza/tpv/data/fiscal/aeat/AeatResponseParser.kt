package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.application.fiscal.ResultadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

private const val NS_SOAP = "http://schemas.xmlsoap.org/soap/envelope/"
private const val MENSAJE_MAXIMO = 200

/**
 * Lee las respuestas SOAP de la AEAT. Lo que no se entiende, o no casa con lo enviado, es
 * [ErrorEnvioFiscal.RespuestaInvalida]: nunca se da por bueno un registro que la respuesta no nombra. Ni el XML ni
 * sus datos salen de aquí: solo estados, códigos y mensajes sin identificaciones fiscales.
 */
object AeatResponseParser {

    /** La AEAT identifica cada línea por su factura, no por nuestro id: se empareja con los registros de [lote]. */
    fun registro(xml: String, lote: LoteFiscal): ResultadoEnvio<RespuestaRemision> = leer(xml) { cuerpo ->
        exigir(cuerpo.localName == "RespuestaRegFactuSistemaFacturacion")
        val idPorFactura = lote.registros.associate { idFactura(documento(it.xml)) to it.id }
        val lineas = cuerpo.hijos("RespuestaLinea").map { linea ->
            ResultadoRegistroAeat(
                recordId = idPorFactura[idFactura(linea)] ?: ilegible(),
                estado = estadoRegistro(linea.texto("EstadoRegistro")),
                codigosError = listOfNotNull(linea.textoONulo("CodigoErrorRegistro")),
                mensajesMinimizados = listOfNotNull(linea.textoONulo("DescripcionErrorRegistro")?.let(::minimizar)),
                duplicado = linea.hijo("RegistroDuplicado")?.let { estadoEnAeat(it.texto("EstadoRegistroDuplicado")) },
            )
        }
        exigir(lineas.size == lote.registros.size && lineas.distinctBy { it.recordId }.size == lineas.size)
        RespuestaRemision(
            // Solo lo trae la consulta: la respuesta al envío se identifica por su CSV.
            idPeticion = null,
            csv = cuerpo.textoONulo("CSV"),
            tiempoEsperaEnvio = cuerpo.textoONulo("TiempoEsperaEnvio")?.let { it.toIntOrNull() ?: ilegible() },
            resultadoGlobal = when (cuerpo.texto("EstadoEnvio")) {
                "Correcto" -> EstadoGlobalAeat.CORRECTO
                "ParcialmenteCorrecto" -> EstadoGlobalAeat.PARCIALMENTE_CORRECTO
                "Incorrecto" -> EstadoGlobalAeat.INCORRECTO
                else -> ilegible()
            },
            registros = lineas,
        )
    }

    fun consulta(xml: String, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta> = leer(xml) { cuerpo ->
        exigir(cuerpo.localName == "RespuestaConsultaFactuSistemaFacturacion")
        val registros = cuerpo.hijos("RegistroRespuestaConsultaFactuSistemaFacturacion")
        when (cuerpo.texto("ResultadoConsulta")) {
            "SinDatos" -> RespuestaConsulta(null, null)
            "ConDatos" -> {
                val suyo = registros.singleOrNull { idFactura(it) == factura } ?: ilegible()
                RespuestaConsulta(
                    estadoEnAeat((suyo.hijo("EstadoRegistro") ?: ilegible()).texto("EstadoRegistro")),
                    suyo.hijo("DatosRegistroFacturacion")?.textoONulo("Huella"),
                )
            }
            else -> ilegible()
        }
    }

    /** Si [xml] es un SOAP Fault, el fallo que cuenta; si no, null. */
    fun fault(xml: String): ErrorEnvioFiscal? = runCatching { cuerpoSoap(xml).comoFault() }.getOrNull()

    private fun <T> leer(xml: String, interpretar: (Element) -> T): ResultadoEnvio<T> = try {
        val cuerpo = cuerpoSoap(xml)
        val fault = cuerpo.comoFault()
        if (fault != null) ResultadoEnvio.Fallo(fault) else ResultadoEnvio.Recibida(interpretar(cuerpo))
    } catch (e: Exception) {
        // El motivo podría llevar trozos de la respuesta: no se guarda.
        ResultadoEnvio.Fallo(ErrorEnvioFiscal.RespuestaInvalida)
    }

    private fun cuerpoSoap(xml: String): Element {
        val sobre = documento(xml)
        exigir(sobre.localName == "Envelope" && sobre.namespaceURI == NS_SOAP)
        val body = sobre.hijo("Body") ?: ilegible()
        return body.hijos().singleOrNull() ?: ilegible()
    }

    private fun Element.comoFault(): ErrorEnvioFiscal? {
        if (localName != "Fault" || namespaceURI != NS_SOAP) return null
        val codigo = Regex("""Codigo\[(\d+)]""").find(textoONulo("faultstring").orEmpty())?.groupValues?.get(1)?.toIntOrNull()
        return when (texto("faultcode").substringAfter(':')) {
            "Client" -> ErrorEnvioFiscal.SoapClient(codigo)
            "Server" -> ErrorEnvioFiscal.SoapServer(codigo)
            else -> ErrorEnvioFiscal.RespuestaInvalida
        }
    }

    /**
     * Sin DOCTYPE no hay entidades que resolver. Se mira el texto, y no una opción del lector, porque el de Android no
     * admite las que lo prohíben.
     */
    private fun documento(xml: String): Element {
        exigir("<!DOCTYPE" !in xml)
        val fabrica = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val lector = fabrica.newDocumentBuilder().apply { setErrorHandler(null) }
        return lector.parse(InputSource(StringReader(xml))).documentElement
    }

    /** La factura de una línea, de un registro consultado o de nuestro propio `RegistroFactura`. */
    private fun idFactura(e: Element): FacturaEnAeat {
        val id = e.hijo("IDFactura") ?: e.hijo("RegistroAlta")?.hijo("IDFactura") ?: ilegible()
        return FacturaEnAeat(id.texto("IDEmisorFactura"), id.texto("NumSerieFactura"), id.texto("FechaExpedicionFactura"))
    }

    private fun estadoRegistro(texto: String) = when (texto) {
        "Correcto" -> EstadoRegistroAeat.CORRECTO
        "AceptadoConErrores" -> EstadoRegistroAeat.ACEPTADO_CON_ERRORES
        "Incorrecto" -> EstadoRegistroAeat.INCORRECTO
        else -> ilegible()
    }

    /** Los XSD de la AEAT lo escriben en masculino en la consulta y en femenino en los duplicados. */
    private fun estadoEnAeat(texto: String) = when (texto) {
        "Correcto", "Correcta" -> EstadoEnAeat.CORRECTO
        "AceptadoConErrores", "AceptadaConErrores" -> EstadoEnAeat.ACEPTADO_CON_ERRORES
        "Anulado", "Anulada" -> EstadoEnAeat.ANULADO
        else -> ilegible()
    }

    private val identificacion = Regex("""\b(?:[A-Za-z]\d{7}[A-Za-z0-9]|\d{8}[A-Za-z])\b""")

    private fun minimizar(mensaje: String) = mensaje.replace(identificacion, "***").take(MENSAJE_MAXIMO)

    private fun Element.hijos(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun Element.hijos(nombre: String) = hijos().filter { it.localName == nombre }
    private fun Element.hijo(nombre: String) = hijos(nombre).firstOrNull()
    private fun Element.textoONulo(nombre: String) = hijo(nombre)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    private fun Element.texto(nombre: String) = textoONulo(nombre) ?: ilegible()

    private fun exigir(condicion: Boolean) {
        if (!condicion) ilegible()
    }

    private fun ilegible(): Nothing = throw IllegalArgumentException("Respuesta ilegible")
}
