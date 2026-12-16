package es.laterraza.tpv.domain.fiscal

import es.laterraza.tpv.domain.money.Cents
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private const val RUTA_VERIFICACION_AEAT = "/wlpl/TIKE-CONT/ValidarQR"
private val BASE_VERIFICACION_AEAT_PRUEBAS = "https://prewww2.aeat.es$RUTA_VERIFICACION_AEAT"
private val FECHA_QR = DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT)

/** Datos QR congelados en la instantánea fiscal de la factura. */
data class QrFiscal(
    val nifEmisor: String,
    val numSerie: String,
    val fechaExpedicion: String,
    val importeTotal: Cents,
) {
    companion object {
        fun desde(instantanea: InstantaneaFiscal) = QrFiscal(
            nifEmisor = instantanea.registroAlta.idEmisor,
            numSerie = instantanea.registroAlta.numSerie,
            fechaExpedicion = instantanea.registroAlta.fechaExpedicion,
            importeTotal = instantanea.venta.total,
        )
    }
}

/**
 * Construye la URL de verificación sin cambiar la ruta base. Los componentes se codifican individualmente como
 * UTF-8 y los espacios se representan como `%20` (no `+`, que en una URL URI sería un signo literal).
 */
fun construirUrlVerificacion(qr: QrFiscal, baseOficial: URI): URI {
    require(datosQrValidos(qr)) {
        "Los datos fiscales del QR no cumplen el formato requerido."
    }
    require(baseOficial.toASCIIString() == BASE_VERIFICACION_AEAT_PRUEBAS) {
        "Esta versión solo admite el servicio AEAT de pruebas."
    }
    val query = listOf(
        "nif" to qr.nifEmisor,
        "numserie" to qr.numSerie,
        "fecha" to qr.fechaExpedicion,
        "importe" to importeFiscal(qr.importeTotal),
    ).joinToString("&") { (nombre, valor) ->
        "${nombre}=${codificar(valor)}"
    }
    val base = baseOficial.toASCIIString()
    val sinFragmento = base.substringBefore('#')
    val fragmento = base.substringAfter('#', "").takeIf { '#' in base }?.let { "#$it" }.orEmpty()
    val separador = when {
        baseOficial.rawQuery == null -> "?"
        baseOficial.rawQuery.isEmpty() -> ""
        else -> "&"
    }
    return URI.create("$sinFragmento$separador$query$fragmento")
}

/**
 * Comprueba que la URL persistida sea exactamente la URL AEAT construida con los datos fiscales congelados.
 * Acepta únicamente la base de pruebas configurada; rechaza destinos externos, rutas alternativas y
 * parámetros duplicados, ausentes o adicionales.
 */
fun urlVerificacionCorresponde(url: String, qr: QrFiscal): Boolean = runCatching {
    val uri = URI(url)
    require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.port == -1)
    require(uri.rawQuery != null && uri.fragment == null)
    val base = URI(uri.scheme, uri.authority, uri.path, null, null)
    construirUrlVerificacion(qr, base).toASCIIString() == uri.toASCIIString()
}.getOrDefault(false)

private fun datosQrValidos(qr: QrFiscal): Boolean {
    val nifValido = qr.nifEmisor.matches(Regex("[A-Za-z0-9]{9}"))
    val serieValida = qr.numSerie.length in 1..60
    val fechaValida = runCatching { LocalDate.parse(qr.fechaExpedicion, FECHA_QR) }.isSuccess
    val importeValido = qr.importeTotal.value >= 0
    return nifValido && serieValida && fechaValida && importeValido
}

private fun codificar(valor: String): String =
    URLEncoder.encode(valor, StandardCharsets.UTF_8).replace("+", "%20")
