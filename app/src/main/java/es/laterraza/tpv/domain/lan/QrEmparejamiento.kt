package es.laterraza.tpv.domain.lan

/**
 * Lo que lleva el QR del Core (spec §5.2): dónde está, qué certificado presenta y
 * el código de un solo uso. Texto plano para que el QR sea pequeño.
 */
data class DatosQr(val host: String, val puerto: Int, val huella: String, val codigo: String) {

    fun texto(): String = "$PREFIJO?h=$host&p=$puerto&f=$huella&c=$codigo"

    companion object {
        private const val PREFIJO = "terraza:1"

        fun leer(texto: String): DatosQr? {
            if (!texto.startsWith("$PREFIJO?")) return null
            val campos = texto.removePrefix("$PREFIJO?").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val host = campos["h"]?.takeIf { it.isNotBlank() } ?: return null
            val puerto = campos["p"]?.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null
            val huella = campos["f"]?.takeIf { f -> f.length == 64 && f.all { it in '0'..'9' || it in 'a'..'f' } } ?: return null
            val codigo = campos["c"]?.takeIf { it.isNotBlank() } ?: return null
            return DatosQr(host, puerto, huella, codigo)
        }
    }
}
