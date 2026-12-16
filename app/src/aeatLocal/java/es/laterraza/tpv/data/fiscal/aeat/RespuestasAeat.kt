package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.RegistroFiscalPendiente
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.TipoRemision

/** Sobres SOAP sintéticos como los de la AEAT, con sus espacios de nombres y en el orden del XSD. */
internal object RespuestasAeat {
    private const val WS =
        "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws"
    const val NIF = "X0000000T"
    const val FECHA = "15-12-2026"

    fun sobre(cuerpo: String) =
        """<?xml version="1.0" encoding="UTF-8"?><env:Envelope xmlns:env="http://schemas.xmlsoap.org/soap/envelope/"><env:Header/><env:Body>$cuerpo</env:Body></env:Envelope>"""

    fun idFactura(numSerie: String, nif: String = NIF) =
        "<sf:IDEmisorFactura>$nif</sf:IDEmisorFactura><sf:NumSerieFactura>$numSerie</sf:NumSerieFactura>" +
            "<sf:FechaExpedicionFactura>$FECHA</sf:FechaExpedicionFactura>"

    fun linea(numSerie: String, estado: String, resto: String = "", nif: String = NIF) =
        "<r:RespuestaLinea><r:IDFactura>${idFactura(numSerie, nif)}</r:IDFactura>" +
            "<r:Operacion><sf:TipoOperacion>Alta</sf:TipoOperacion></r:Operacion>" +
            "<r:EstadoRegistro>$estado</r:EstadoRegistro>$resto</r:RespuestaLinea>"

    fun error(codigo: Int, texto: String) =
        "<r:CodigoErrorRegistro>$codigo</r:CodigoErrorRegistro><r:DescripcionErrorRegistro>$texto</r:DescripcionErrorRegistro>"

    fun registro(estado: String, vararg lineas: String, csv: String? = "A-CSVSINTETICO", espera: String = "60") =
        """<r:RespuestaRegFactuSistemaFacturacion xmlns:r="$WS/RespuestaSuministro.xsd" xmlns:sf="$WS/SuministroInformacion.xsd">""" +
            csv?.let { "<r:CSV>$it</r:CSV>" }.orEmpty() +
            "<r:Cabecera><sf:ObligadoEmision><sf:NombreRazon>Obligado test</sf:NombreRazon><sf:NIF>$NIF</sf:NIF></sf:ObligadoEmision></r:Cabecera>" +
            "<r:TiempoEsperaEnvio>$espera</r:TiempoEsperaEnvio><r:EstadoEnvio>$estado</r:EstadoEnvio>" +
            lineas.joinToString("") + "</r:RespuestaRegFactuSistemaFacturacion>"

    fun consulta(registros: String) =
        """<c:RespuestaConsultaFactuSistemaFacturacion xmlns:c="$WS/RespuestaConsultaLR.xsd" xmlns:sf="$WS/SuministroInformacion.xsd">""" +
            "<c:Cabecera><sf:IDVersion>1.0</sf:IDVersion><sf:ObligadoEmision><sf:NombreRazon>Obligado test</sf:NombreRazon>" +
            "<sf:NIF>$NIF</sf:NIF></sf:ObligadoEmision></c:Cabecera>" +
            "<c:PeriodoImputacion><c:Ejercicio>2026</c:Ejercicio><c:Periodo>12</c:Periodo></c:PeriodoImputacion>" +
            "<c:IndicadorPaginacion>N</c:IndicadorPaginacion>" +
            "<c:ResultadoConsulta>${if (registros.isEmpty()) "SinDatos" else "ConDatos"}</c:ResultadoConsulta>" +
            registros + "</c:RespuestaConsultaFactuSistemaFacturacion>"

    fun consultado(numSerie: String, estado: String, huella: String) =
        "<c:RegistroRespuestaConsultaFactuSistemaFacturacion><c:IDFactura>${idFactura(numSerie)}</c:IDFactura>" +
            "<c:DatosRegistroFacturacion><c:Huella>$huella</c:Huella></c:DatosRegistroFacturacion>" +
            "<c:EstadoRegistro><c:TimestampUltimaModificacion>2026-12-15T10:00:00+01:00</c:TimestampUltimaModificacion>" +
            "<c:EstadoRegistro>$estado</c:EstadoRegistro></c:EstadoRegistro></c:RegistroRespuestaConsultaFactuSistemaFacturacion>"

    fun fault(codigo: String, texto: String) =
        "<env:Fault><faultcode>env:$codigo</faultcode><faultstring>$texto</faultstring></env:Fault>"

    /** Un lote con una factura por número; el id de cada registro es `id-<número>`. */
    fun lote(vararg numeros: String, requestXml: String? = "<Peticion/>") = LoteFiscal(
        id = "lote-1",
        leaseToken = "token",
        cabecera = CabeceraRemision(DatosObligadoAeat("Obligado test", NIF), TipoRemision.VOLUNTARIA),
        registros = numeros.mapIndexed { i, n ->
            RegistroFiscalPendiente(
                "id-$n",
                """<lr:RegistroFactura xmlns:lr="$WS/SuministroLR.xsd" xmlns:sf="$WS/SuministroInformacion.xsd"><sf:RegistroAlta>""" +
                    "<sf:IDVersion>1.0</sf:IDVersion><sf:IDFactura>${idFactura(n)}</sf:IDFactura></sf:RegistroAlta></lr:RegistroFactura>",
                i.toLong(),
                FacturaEnAeat(NIF, n, FECHA),
                huella = "A".repeat(64),
            )
        },
        requestXml = requestXml,
    )
}
