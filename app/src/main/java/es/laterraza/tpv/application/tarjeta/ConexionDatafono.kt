package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.gestion.SesionEncargado
import javax.inject.Inject

/** Un datáfono al que se quiere preguntar, todavía sin guardar. */
data class DatosConexion(val base: String, val huella: String, val clave: String) {
    /** Sin la clave. */
    override fun toString() = "DatosConexion()"
}

/** Lo que el asistente de Gestión › Tarjeta pregunta al datáfono antes de guardar nada. */
interface ConexionDatafono {
    /** La `https://…` de un terminal en [direccion]. */
    fun base(direccion: String): String

    /** La huella del certificado de lo que contesta en [direccion]; null si no contesta. No manda la clave. */
    suspend fun huella(direccion: String): String?

    suspend fun version(d: DatosConexion): PruebaConexion

    suspend fun modelo(d: DatosConexion): String?

    /** 1,00 € en las pantallas de prueba del terminal: ni mueve dinero ni crea ninguna venta. */
    suspend fun cobroDePrueba(d: DatosConexion): ChargeResult

    suspend fun cancelarPrueba(d: DatosConexion)

    /** Pone en marcha el datáfono simulado y dice cómo hablar con él. */
    suspend fun simulado(): DatosConexion
}

/** Lo que Comercia pide para cobrar acercando la tarjeta a un móvil, mirado en este aparato. */
data class AptitudMovil(val nfc: Boolean, val android: String, val androidVale: Boolean, val bits64: Boolean, val huellaFirma: String)

fun interface MirarAptitudMovil {
    suspend operator fun invoke(): AptitudMovil
}

/** Lo que necesita Gestión › Tarjeta. */
class CasosTarjeta @Inject constructor(
    val almacen: AlmacenConfigDatafono,
    val guardar: GuardarConfigDatafono,
    val pruebas: ModoPruebasTarjeta,
    val conexion: ConexionDatafono,
    val aptitud: MirarAptitudMovil,
    val intentos: IntentosCobroRepository,
    val sesion: SesionEncargado,
)
