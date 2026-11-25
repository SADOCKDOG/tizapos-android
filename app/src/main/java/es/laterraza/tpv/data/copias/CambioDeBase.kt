package es.laterraza.tpv.data.copias

import es.laterraza.tpv.data.db.PosDatabase
import java.io.File
import java.io.IOException

/** Lo que pasó con el cambio de base al arrancar. */
enum class ResultadoCambio { NADA, APLICADO, FALLIDO }

/**
 * El cambio de la base por la de una copia importada, que se hace **al arrancar**, antes de que nadie abra la base.
 *
 * La importación deja en un directorio de trabajo `nueva.db` (ya cifrada con la clave de esta tablet y migrada) y,
 * al final, la marca `listo`. Con la marca, aquí se apartan `terraza.db`, `-wal`, `-shm` y `-journal` a `anterior/`
 * (dentro del directorio de trabajo), se pone `nueva.db` como `terraza.db` y se borra la marca: ese borrado es el
 * momento en que la nueva pasa a ser la buena. Después se borra lo demás.
 *
 * Si algo falla antes, se devuelve lo apartado a su sitio y se borran la marca y `nueva.db`: la tablet arranca con
 * la base de antes, entera. Si el arranque anterior se cortó a mitad, la marca sigue y aquí se retoma.
 *
 * Solo mueve ficheros (sin SQLCipher), para poder probarlo en la JVM.
 */
object CambioDeBase {
    /** Directorio de `cacheDir` donde la importación deja sus temporales, uno por copia leída. */
    const val DIRECTORIO = "importar"
    const val NUEVA = "nueva.db"
    const val LISTO = "listo"
    const val ANTERIOR = "anterior"

    /** La base y los ficheros que SQLite deja a su lado; se mueven juntos. */
    private val FICHEROS = listOf("", "-wal", "-shm", "-journal").map { PosDatabase.NOMBRE_BASE + it }

    /** Si en [dir] hay un cambio listo para aplicar. */
    fun pendiente(dir: File): Boolean = File(dir, LISTO).isFile

    /**
     * Aplica el cambio de [dirTrabajo] a la base de [dirBases]. Sin marca no hace nada. Nunca lanza: un fallo es
     * [ResultadoCambio.FALLIDO] con la base de antes en su sitio.
     */
    fun aplicar(dirBases: File, dirTrabajo: File): ResultadoCambio {
        if (!pendiente(dirTrabajo)) return ResultadoCambio.NADA
        val marca = File(dirTrabajo, LISTO)
        val nueva = File(dirTrabajo, NUEVA)
        val anterior = File(dirTrabajo, ANTERIOR)
        val base = File(dirBases, PosDatabase.NOMBRE_BASE)

        // Un arranque anterior se cortó con la nueva ya puesta y la marca sin borrar: solo falta terminar.
        if (!nueva.exists() && base.isFile && tieneFicheros(anterior)) {
            marca.delete()
            dirTrabajo.deleteRecursively()
            return ResultadoCambio.APLICADO
        }

        val movidos = mutableListOf<Pair<File, File>>()
        try {
            // Lo que un arranque cortado a mitad dejó apartado vuelve a su sitio antes de empezar.
            anterior.listFiles()?.forEach { f ->
                val destino = File(dirBases, f.name)
                if (!destino.exists()) mover(f, destino)
            }
            if (!anterior.isDirectory && !anterior.mkdirs()) throw IOException("No se pudo crear ${anterior.name}")
            // 1. La base vieja y sus ficheros, juntos, a `anterior/`.
            for (nombre in FICHEROS) {
                val f = File(dirBases, nombre)
                if (!f.exists()) continue
                val destino = File(anterior, nombre)
                mover(f, destino)
                movidos += f to destino
            }
            // 2. La nueva en su sitio.
            mover(nueva, base)
            movidos += nueva to base
            // Desde aquí la nueva es la buena.
            if (!marca.delete()) throw IOException("No se pudo borrar la marca del cambio")
        } catch (e: Exception) {
            return deshacer(movidos, dirTrabajo, e)
        }
        // 3. Lo demás sobra; si no se puede borrar ahora, se borra en el próximo arranque.
        dirTrabajo.deleteRecursively()
        return ResultadoCambio.APLICADO
    }

    /**
     * Al arrancar: aplica el cambio pendiente de [dirImportar] (si hay varios, el último preparado) y borra los
     * temporales de otras veces. Un directorio que siga con la marca tras un fallo se deja para retomarlo.
     */
    fun alArrancar(dirBases: File, dirImportar: File): ResultadoCambio {
        val hijos = dirImportar.listFiles()?.filter { it.isDirectory }.orEmpty()
        val elegido = hijos.filter { pendiente(it) }.maxByOrNull { File(it, LISTO).lastModified() }
        val resultado = elegido?.let { aplicar(dirBases, it) } ?: ResultadoCambio.NADA
        dirImportar.listFiles()?.forEach { if (it != elegido || !pendiente(it)) it.deleteRecursively() }
        if (dirImportar.list()?.isEmpty() == true) dirImportar.delete()
        return resultado
    }

    private fun deshacer(movidos: List<Pair<File, File>>, dirTrabajo: File, causa: Exception): ResultadoCambio {
        var deshecho = true
        for ((origen, destino) in movidos.asReversed()) {
            try {
                mover(destino, origen)
            } catch (e: Exception) {
                deshecho = false
            }
        }
        if (deshecho) {
            // La base de antes está entera en su sitio: fuera la marca y la nueva.
            File(dirTrabajo, LISTO).delete()
            File(dirTrabajo, NUEVA).deleteRecursively()
            val anterior = File(dirTrabajo, ANTERIOR)
            if (!tieneFicheros(anterior)) anterior.deleteRecursively()
        }
        // Si no se pudo deshacer, todo se queda (marca incluida) para retomarlo al arrancar otra vez: borrar
        // `anterior/` sería perder la base.
        registrar("El cambio de base falló (${causa.message}); deshecho: $deshecho")
        return ResultadoCambio.FALLIDO
    }

    /** Renombra [origen] (un fichero) a [destino] (que no puede existir); lanza si no se hace. */
    private fun mover(origen: File, destino: File) {
        if (!origen.isFile) throw IOException("${origen.name} no es un fichero")
        if (destino.exists()) throw IOException("${destino.name} ya existe")
        if (!origen.renameTo(destino)) throw IOException("No se pudo mover ${origen.name} a ${destino.name}")
    }

    private fun tieneFicheros(dir: File): Boolean = dir.listFiles()?.isNotEmpty() == true

    /** Al log de Android si está; en las pruebas de la JVM, nada. */
    private fun registrar(mensaje: String) {
        try {
            android.util.Log.w("Copias", mensaje)
        } catch (e: RuntimeException) {
            // Sin Android (pruebas en la JVM).
        }
    }
}
