package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.JSON_LAN
import java.io.File
import kotlinx.serialization.Serializable

/** Pasado este tiempo desde la última línea, un borrador sin enviar se descarta (spec de la entrega 2, §5). */
const val VIDA_BORRADOR_MS = 12 * 60 * 60_000L

private val NOMBRE_FICHERO = Regex("borrador-([A-Za-z0-9_-]{1,64})\\.bin")

@Serializable data class LineaGuardada(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val cantidad: Int,
    val nota: String? = null,
    val ts: Long,
    /** Instantánea de la carta al pedir: si el plato desaparece, la línea se sigue viendo y se puede quitar. */
    val nombre: String = "",
    val nombreFormato: String = "",
    val precioCents: Long = 0,
)

@Serializable data class Borrador(val cuentaId: String, val lineas: List<LineaGuardada>, val actualizadoTs: Long)

/**
 * Las líneas sin enviar de cada cuenta, cifradas con el Keystore en la carpeta privada de
 * la app: sobreviven a que Android cierre la app o a un reinicio del móvil.
 * Hace E/S: no llamarlo desde el hilo principal.
 */
class AlmacenBorradores(private val carpeta: File, private val cifrador: Cifrador, private val ahora: () -> Long) {

    private fun fichero(cuentaId: String): File {
        require(cuentaId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Id de cuenta no válido" }
        return File(carpeta, "borrador-$cuentaId.bin")
    }

    @Synchronized
    fun leer(cuentaId: String): Borrador? {
        val f = fichero(cuentaId)
        if (!f.isFile) return null
        // Si no se puede descifrar (un fallo pasajero del Keystore) el fichero se deja: puede leerse más tarde.
        val claro = try {
            cifrador.descifrar(f.readBytes())
        } catch (e: Exception) {
            return null
        }
        val b = try {
            JSON_LAN.decodeFromString(Borrador.serializer(), String(claro))
        } catch (e: Exception) {
            // Descifrado pero roto: no hay forma de recuperarlo.
            f.delete()
            return null
        }
        if (ahora() - b.actualizadoTs > VIDA_BORRADOR_MS) {
            f.delete()
            return null
        }
        return b
    }

    /** Las cuentas que tienen fichero, sin abrir ninguno: no descifra ni caduca nada. */
    @Synchronized
    fun ids(): List<String> = carpeta.list().orEmpty().mapNotNull { NOMBRE_FICHERO.matchEntire(it)?.groupValues?.get(1) }

    @Synchronized
    fun guardar(b: Borrador) {
        carpeta.mkdirs()
        val f = fichero(b.cuentaId)
        val tmp = File(carpeta, f.name + ".tmp")
        tmp.writeBytes(cifrador.cifrar(JSON_LAN.encodeToString(Borrador.serializer(), b).toByteArray()))
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "No se pudo guardar el borrador" }
        }
    }

    @Synchronized
    fun borrar(cuentaId: String) {
        fichero(cuentaId).delete()
    }

    @Synchronized
    fun borrarTodos() {
        carpeta.listFiles()?.filter { it.name.startsWith("borrador-") }?.forEach { it.delete() }
    }
}
