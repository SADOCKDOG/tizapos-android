package es.laterraza.tpv.domain

/**
 * El nombre del programa. El del bar sale siempre de sus datos ([es.laterraza.tpv.domain.emisor.Emisor]): los tickets
 * no llevan la marca. Los nombres internos de antes (paquete, base, claves, anuncio en la red) no se cambian: sin ellos
 * no se abrirían los datos ni conectarían los móviles. El nombre del icono está en `res/values/strings.xml`.
 */
const val MARCA = "TizaPOS"

const val LEMA = "TPV y gestión de sala que funciona sin internet"

/** Con este nombre se descarga la app en los móviles: `http://<caja>:8080/tizapos.apk`. */
const val FICHERO_APK = "tizapos.apk"
