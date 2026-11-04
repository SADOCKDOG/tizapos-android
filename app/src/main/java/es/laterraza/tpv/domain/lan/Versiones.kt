package es.laterraza.tpv.domain.lan

/** Se sube a mano solo cuando un cambio rompe la compatibilidad entre móvil y caja (spec de la entrega 5, §3). */
const val PROTOCOLO_LAN = 1

data class VersionCaja(val versionCode: Int, val protocolo: Int)

enum class ResultadoVersion { SIN_CAMBIOS, HAY_NUEVA, ACTUALIZAR_MOVIL, ACTUALIZAR_CAJA }

/** [caja] es null si no se ha podido leer: lectura fallida o caja antigua sin la ruta. */
fun decidirVersion(versionCodeMovil: Int, protocoloMovil: Int, caja: VersionCaja?): ResultadoVersion = when {
    caja == null -> ResultadoVersion.SIN_CAMBIOS
    caja.protocolo > protocoloMovil -> ResultadoVersion.ACTUALIZAR_MOVIL
    caja.protocolo < protocoloMovil -> ResultadoVersion.ACTUALIZAR_CAJA
    caja.versionCode > versionCodeMovil -> ResultadoVersion.HAY_NUEVA
    else -> ResultadoVersion.SIN_CAMBIOS
}
