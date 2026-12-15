package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.fiscal.importeFiscal
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.ClasificacionFiscalAeat
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.serieDe
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val NS_LR =
    "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroLR.xsd"
private const val NS_SF =
    "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroInformacion.xsd"
private val FECHA = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT)

/** Generadores puros del contrato de datos AEAT; no crean SOAP, firma ni tráfico de red. */
object AeatXmlBuilder {
    fun construirRegistroFactura(instantanea: InstantaneaFiscal): String {
        require(instantanea.registroAlta.idEmisor == instantanea.emisor.nif.trim()) {
            "La instantánea fiscal contiene un emisor inconsistente."
        }
        val venta = instantanea.venta
        val datos = venta.datosFactura
        val alta = instantanea.registroAlta
        require(alta.tipoFactura == if (datos.tipoDocumento == TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA) "F2" else "F1") {
            "El tipo AEAT no coincide con la naturaleza documental congelada."
        }
        require(venta.serieId == serieDe(datos.tipoDocumento)) {
            "La serie fiscal no coincide con la naturaleza documental congelada."
        }
        require(alta.numSerie == venta.ticket) { "La serie/número no coincide con la venta congelada." }
        require(alta.cuotaTotal == importeFiscal(venta.cuota) && alta.importeTotal == importeFiscal(venta.total)) {
            "Los totales de huella no coinciden con la venta congelada."
        }
        if (datos.tipoDocumento != TipoDocumentoFactura.COMPLETA_ART_6) {
            require(venta.total <= Venta.LIMITE_SIMPLIFICADA) {
                "La tolerancia técnica AEAT no habilita la emisión legal de una factura simplificada sobre 3.000,00 €."
            }
        }
        require(
            ReglasAeat.cumple1150(
                alta.tipoFactura,
                venta.total,
                datos.numeroAcuerdoFacturacion,
                datos.facturaSinIdentifDestinatarioArt61d,
            ),
        ) { "El desglose supera la validación técnica AEAT 1150." }
        require(venta.lineas.none { it.esInvitacion }) {
            "La política fiscal de las invitaciones aún no está definida; no se puede emitir este registro."
        }
        require(venta.lineas.all { it.importe > Cents.ZERO }) {
            "La política fiscal de las líneas con importe cero aún no está definida."
        }
        require(venta.total > Cents.ZERO) {
            "La política fiscal de las facturas con total cero aún no está definida."
        }
        require(alta.huellaAnterior == instantanea.encadenamiento.anterior?.huella.orEmpty()) {
            "La huella anterior no coincide con el encadenamiento congelado."
        }
        if (alta.tipoFactura == "F1") {
            require(datos.destinatario != null) { "AEAT 1189 requiere Destinatarios para TipoFactura F1." }
        } else {
            require(datos.destinatario == null) { "AEAT 1190 prohíbe Destinatarios para TipoFactura F2." }
        }

        return buildString {
            append("<lr:RegistroFactura xmlns:lr=\"$NS_LR\" xmlns:sf=\"$NS_SF\"><sf:RegistroAlta>")
            element("IDVersion", "1.0")
            open("IDFactura")
            element("IDEmisorFactura", alta.idEmisor)
            element("NumSerieFactura", alta.numSerie)
            element("FechaExpedicionFactura", alta.fechaExpedicion)
            close("IDFactura")
            element("NombreRazonEmisor", instantanea.emisor.titular)
            element("TipoFactura", alta.tipoFactura)
            element("DescripcionOperacion", "Venta de hostelería/restauración")
            if (datos.tipoDocumento == TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3) {
                element("FacturaSimplificadaArt7273", "S")
            }
            datos.numeroAcuerdoFacturacion?.trim()?.takeIf(String::isNotEmpty)
                ?.let { element("NumRegistroAcuerdoFacturacion", it) }
            if (datos.facturaSinIdentifDestinatarioArt61d) {
                element("FacturaSinIdentifDestinatarioArt61d", "S")
            }
            datos.destinatario?.let { appendDestinatario(it) }
            open("Desglose")
            val desgloseFiscal = construirDesgloseFiscal(venta.lineas)
            require(desgloseFiscal.fold(Cents.ZERO) { acc, detalle -> acc + detalle.cuota } == venta.cuota) {
                "La suma de cuotas del desglose fiscal no coincide con la cuota congelada de la venta."
            }
            require(
                desgloseFiscal.fold(Cents.ZERO) { acc, detalle -> acc + detalle.base + detalle.cuota } ==
                    venta.total,
            ) {
                "La suma de bases y cuotas del desglose fiscal no coincide con el total congelado de la venta."
            }
            desgloseFiscal.forEach { desglose ->
                open("DetalleDesglose")
                element("Impuesto", "01")
                element(desglose.clasificacion.elementoXml, desglose.clasificacion.codigo)
                if (desglose.clasificacion.requiereTipoImpositivo) {
                    element("TipoImpositivo", porcentaje(requireNotNull(desglose.iva).percent))
                }
                element("BaseImponibleOimporteNoSujeto", importeFiscal(desglose.base))
                if (desglose.clasificacion.requiereTipoImpositivo) {
                    element("CuotaRepercutida", importeFiscal(desglose.cuota))
                }
                close("DetalleDesglose")
            }
            close("Desglose")
            element("CuotaTotal", alta.cuotaTotal)
            element("ImporteTotal", alta.importeTotal)
            appendEncadenamiento(instantanea.encadenamiento)
            appendSistema(instantanea)
            element("FechaHoraHusoGenRegistro", alta.fechaHoraGeneracion)
            element("TipoHuella", "01")
            val huellaCalculada = alta.huella()
            require(huellaCalculada.matches(Regex("[A-F0-9]{64}"))) { "La huella fiscal no es válida." }
            element("Huella", huellaCalculada)
            append("</sf:RegistroAlta></lr:RegistroFactura>")
        }
    }

    fun construirPeticionRemision(cabecera: CabeceraRemision, registros: List<String>): String {
        require(registros.isNotEmpty() && registros.size <= 1000) {
            "La petición debe contener entre 1 y 1.000 registros."
        }
        require(cabecera.tipo == TipoRemision.VOLUNTARIA) {
            "La remisión por requerimiento no está modelada todavía y no se puede serializar."
        }
        return buildString {
            append("<lr:RegFactuSistemaFacturacion xmlns:lr=\"$NS_LR\" xmlns:sf=\"$NS_SF\">")
            append("<lr:Cabecera><sf:ObligadoEmision>")
            element("NombreRazon", cabecera.obligado.nombreRazon)
            element("NIF", cabecera.obligado.nif)
            append("</sf:ObligadoEmision><sf:RemisionVoluntaria>")
            cabecera.incidencia?.let { element("Incidencia", if (it) "S" else "N") }
            append("</sf:RemisionVoluntaria></lr:Cabecera>")
            registros.forEach {
                require(it.trimStart().startsWith("<lr:RegistroFactura")) {
                    "Cada registro debe ser un fragmento RegistroFactura generado localmente."
                }
                append(it)
            }
            append("</lr:RegFactuSistemaFacturacion>")
        }
    }

    data class CriterioConsultaAeat(
        val idEmisor: String,
        val numSerie: String,
        val fechaExpedicion: String,
    )

    fun construirSolicitudConsulta(
        obligado: DatosObligadoAeat,
        criterios: List<CriterioConsultaAeat>,
    ): String {
        require(criterios.isNotEmpty()) { "La consulta debe incluir al menos un criterio." }
        require(criterios.size == 1) { "El XSD fija una única factura por filtro NumSerieFactura." }
        require(obligado.nombreRazon.isNotBlank() && obligado.nif.isNotBlank()) {
            "La consulta requiere los datos fiscales del obligado de emisión."
        }
        val c = criterios.single()
        val fecha = runCatching { LocalDate.parse(c.fechaExpedicion, FECHA) }
            .getOrElse { throw IllegalArgumentException("La fecha debe tener formato dd-MM-yyyy.") }
        return buildString {
            append("<c:ConsultaFactuSistemaFacturacion xmlns:c=\"$NS_CONSULTA\" xmlns:sf=\"$NS_SF\">")
            append("<c:Cabecera><sf:IDVersion>1.0</sf:IDVersion><sf:ObligadoEmision>")
            append("<sf:NombreRazon>${escape(obligado.nombreRazon)}</sf:NombreRazon>")
            append("<sf:NIF>${escape(obligado.nif)}</sf:NIF></sf:ObligadoEmision></c:Cabecera>")
            append("<c:FiltroConsulta><c:PeriodoImputacion>")
            append("<sf:Ejercicio>${fecha.year}</sf:Ejercicio>")
            append("<sf:Periodo>${fecha.monthValue.toString().padStart(2, '0')}</sf:Periodo>")
            append("</c:PeriodoImputacion>")
            append("<c:NumSerieFactura>${escape(c.numSerie)}</c:NumSerieFactura>")
            append("<c:FechaExpedicionFactura><sf:FechaExpedicionFactura>")
            append(escape(c.fechaExpedicion))
            append("</sf:FechaExpedicionFactura></c:FechaExpedicionFactura>")
            append("</c:FiltroConsulta></c:ConsultaFactuSistemaFacturacion>")
        }
    }

    private fun StringBuilder.appendDestinatario(destinatario: DestinatarioFiscal) {
        val identificacion = requireNotNull(destinatario.identificacion) {
            "El destinatario incluido en el XML debe tener identificación fiscal."
        }
        open("Destinatarios")
        open("IDDestinatario")
        element("NombreRazon", destinatario.nombreRazon)
        when {
            !identificacion.nif.isNullOrBlank() -> element("NIF", identificacion.nif)
            else -> {
                val tipo = requireNotNull(identificacion.tipoIdOtro) { "Falta el tipo de identificador alternativo." }
                open("IDOtro")
                identificacion.codigoPais?.takeIf(String::isNotBlank)?.let { element("CodigoPais", it.uppercase()) }
                element("IDType", tipo.codigo)
                element("ID", requireNotNull(identificacion.idFiscalAlternativo))
                close("IDOtro")
            }
        }
        close("IDDestinatario")
        close("Destinatarios")
    }

    private fun StringBuilder.appendEncadenamiento(encadenamiento: EncadenamientoFiscal) {
        open("Encadenamiento")
        val anterior = encadenamiento.anterior
        if (anterior == null) {
            element("PrimerRegistro", "S")
        } else {
            open("RegistroAnterior")
            element("IDEmisorFactura", anterior.idEmisor)
            element("NumSerieFactura", anterior.numSerie)
            element("FechaExpedicionFactura", anterior.fechaExpedicion)
            element("Huella", anterior.huella)
            close("RegistroAnterior")
        }
        close("Encadenamiento")
    }

    private fun StringBuilder.appendSistema(snapshot: InstantaneaFiscal) {
        val sistema = snapshot.sistema
        open("SistemaInformatico")
        element("NombreRazon", sistema.nombreRazonProductor)
        element("NIF", sistema.nifProductor)
        element("NombreSistemaInformatico", sistema.nombreSistemaInformatico)
        element("IdSistemaInformatico", sistema.idSistemaInformatico)
        element("Version", sistema.version)
        element("NumeroInstalacion", sistema.numeroInstalacion)
        element("TipoUsoPosibleSoloVerifactu", siNo(sistema.tipoUsoSoloVerifactu))
        element("TipoUsoPosibleMultiOT", siNo(sistema.tipoUsoMultiOT))
        element("IndicadorMultiplesOT", siNo(sistema.indicadorMultiplesOT))
        close("SistemaInformatico")
    }

    private fun StringBuilder.open(name: String) { append("<sf:$name>") }
    private fun StringBuilder.close(name: String) { append("</sf:$name>") }
    private fun StringBuilder.element(name: String, value: String) {
        open(name); append(escape(value)); close(name)
    }

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach {
            append(when (it) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                '\'' -> "&apos;"
                else -> it
            })
        }
    }

    private fun porcentaje(value: Int): String = String.format(Locale.ROOT, "%d.00", value)

    private fun siNo(value: Boolean) = if (value) "S" else "N"

    /**
     * El porcentaje no determina la calificación fiscal. Solo los tipos positivos
     * legacy tienen la política explícita S1; un tipo 0 debe traer clasificación.
     * Exentas y no sujetas usan base bruta y no informan tipo ni cuota repercutida.
     */
    private fun construirDesgloseFiscal(lineas: List<LineaVenta>): List<DetalleDesgloseFiscal> {
        require(lineas.isNotEmpty()) { "La factura requiere al menos una línea fiscal." }
        val clasificadas = lineas.map { linea ->
            val clasificacion = linea.clasificacionFiscal
                ?: if (linea.iva.percent > 0) {
                    ClasificacionFiscalAeat.SUJETA_NO_EXENTA_SIN_INVERSION
                } else {
                    throw IllegalArgumentException(
                        "Un tipo impositivo 0 requiere clasificación fiscal explícita.",
                    )
                }
            if (!clasificacion.requiereTipoImpositivo) {
                require(linea.iva.percent == 0) {
                    "Las operaciones exentas o no sujetas no pueden llevar un tipo de IVA en este modelo."
                }
            }
            val tipo = if (clasificacion.requiereTipoImpositivo) linea.iva else null
            Triple(clasificacion, tipo, linea)
        }
        return clasificadas
            .groupBy { (clasificacion, tipo, _) -> clasificacion to tipo?.percent }
            .map { (clave, grupo) ->
                val (clasificacion, porcentaje) = clave
                val bruto = grupo.fold(Cents.ZERO) { acc, (_, _, linea) -> acc + linea.importe }
                val iva = porcentaje?.let(::VatRate)
                val breakdown = iva?.splitIncludingVat(bruto)
                DetalleDesgloseFiscal(
                    clasificacion = clasificacion,
                    iva = iva,
                    base = breakdown?.net ?: bruto,
                    cuota = breakdown?.tax ?: Cents.ZERO,
                )
            }
            .sortedWith(compareBy({ it.clasificacion.codigo }, { it.iva?.percent ?: -1 }))
    }

    private data class DetalleDesgloseFiscal(
        val clasificacion: ClasificacionFiscalAeat,
        val iva: VatRate?,
        val base: Cents,
        val cuota: Cents,
    )

    private const val NS_CONSULTA =
        "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/ConsultaLR.xsd"
}
