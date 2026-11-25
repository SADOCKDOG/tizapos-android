package es.laterraza.tpv.data.copias

import es.laterraza.tpv.data.db.PosDatabase
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Lo que pasó con el cambio de base al arrancar. */
enum class ResultadoCambio { NADA, APLICADO, FALLIDO }

/**
 * El cambio de la base por la de una copia importada, que se hace **al arrancar**, antes de que nadie abra la base.
 *
 * La importación deja en un directorio de trabajo de la caché `nueva.db` (ya cifrada con la clave de esta tablet y
 * migrada) y, al final, la marca `listo`. Con la marca:
 *
 * 1. Se crea [ANTERIOR] **junto a `databases/`, fuera de la caché** (el sistema puede vaciar la caché), con la marca
 *    [CAMBIANDO] dentro, y se apartan allí `terraza.db` (la primera), `-wal`, `-shm` y `-journal`.
 * 2. Se pone `nueva.db` como `terraza.db`. Desde ese momento el cambio está hecho.
 * 3. Se borran la marca `listo`, la marca [CAMBIANDO], [ANTERIOR] y el directorio de trabajo.
 *
 * Si falla el 1 o el 2, se devuelve lo apartado a su sitio y se borra el directorio de trabajo → `FALLIDO`. Si ni
 * eso se puede, [ANTERIOR] se queda con su marca: no depende de la caché y el siguiente arranque lo devuelve
 * ([recuperar]). Mientras la base esté apartada y no en su sitio ([baseApartada]) no hay que abrirla: Room crearía
 * una vacía encima.
 *
 * Solo mueve ficheros (sin SQLCipher), para poder probarlo en la JVM.
 */
object CambioDeBase {
    /** Directorio de `cacheDir` donde la importación deja sus temporales, uno por copia leída. */
    const val DIRECTORIO = "importar"
    const val NUEVA = "nueva.db"
    const val LISTO = "listo"

    /** Directorio hermano de `databases/` donde se aparta la base vieja mientras se cambia. */
    const val ANTERIOR = "base-anterior"

    /** Marca dentro de [ANTERIOR]: lo que hay ahí es la base buena hasta que el cambio termine. */
    const val CAMBIANDO = "cambiando"

    /** La base y los ficheros que SQLite deja a su lado; se mueven juntos, la base primero. */
    private val FICHEROS = listOf("", "-wal", "-shm", "-journal").map { PosDatabase.NOMBRE_BASE + it }

    /** Mueve un fichero; lanza si no se puede. Se cambia en las pruebas para simular fallos. */
    internal fun interface Mover {
        fun mover(origen: File, destino: File)
    }

    /** Renombra [origen] (un fichero) a [destino] (que no puede existir); lanza si no se hace. */
    internal val RENOMBRAR = Mover { origen, destino ->
        if (!origen.isFile) throw IOException("${origen.name} no es un fichero")
        if (destino.exists()) throw IOException("${destino.name} ya existe")
        if (!origen.renameTo(destino)) throw IOException("No se pudo mover ${origen.name} a ${destino.name}")
    }

    /** Si en [dir] hay un cambio listo para aplicar. */
    fun pendiente(dir: File): Boolean = File(dir, LISTO).isFile

    /** Dónde se aparta la base vieja: junto a [dirBases], fuera de la caché. */
    fun dirAnterior(dirBases: File): File = File(dirBases.absoluteFile.parentFile, ANTERIOR)

    /**
     * True si `terraza.db` no está y sigue apartada en [ANTERIOR]: no hay que abrir la base (se crearía vacía), hay
     * que recuperarla.
     */
    fun baseApartada(dirBases: File): Boolean =
        !File(dirBases, PosDatabase.NOMBRE_BASE).exists() && File(dirAnterior(dirBases), PosDatabase.NOMBRE_BASE).exists()

    /**
     * Aplica el cambio de [dirTrabajo] a la base de [dirBases]. Sin marca no hace nada. Nunca lanza: un fallo es
     * [ResultadoCambio.FALLIDO] con la base de antes en su sitio o, si no se pudo devolver, en [ANTERIOR].
     */
    fun aplicar(dirBases: File, dirTrabajo: File): ResultadoCambio = aplicar(dirBases, dirTrabajo, RENOMBRAR)

    internal fun aplicar(dirBases: File, dirTrabajo: File, m: Mover): ResultadoCambio {
        if (!pendiente(dirTrabajo)) return ResultadoCambio.NADA
        val anterior = dirAnterior(dirBases)
        // Queda una base apartada sin devolver: no se aparta otra encima.
        if (tieneFicheros(anterior)) {
            dirTrabajo.deleteRecursively()
            registrar("Cambio de base no aplicado: queda una base apartada sin devolver")
            return ResultadoCambio.FALLIDO
        }
        val movidos = mutableListOf<Pair<File, File>>()
        try {
            // 1.
            if (!anterior.isDirectory && !anterior.mkdirs()) throw IOException("No se pudo crear $ANTERIOR")
            FileOutputStream(File(anterior, CAMBIANDO)).use { it.fd.sync() }
            for (nombre in FICHEROS) {
                val f = File(dirBases, nombre)
                if (!f.exists()) continue
                val destino = File(anterior, nombre)
                m.mover(f, destino)
                movidos += f to destino
            }
            // 2.
            m.mover(File(dirTrabajo, NUEVA), File(dirBases, PosDatabase.NOMBRE_BASE))
        } catch (e: Exception) {
            return deshacer(movidos, anterior, dirTrabajo, m, e)
        }
        // 3. El cambio está hecho; si algo no se borra ahora, lo termina [recuperar] en el próximo arranque.
        File(dirTrabajo, LISTO).delete()
        File(anterior, CAMBIANDO).delete()
        anterior.deleteRecursively()
        dirTrabajo.deleteRecursively()
        return ResultadoCambio.APLICADO
    }

    /**
     * Al arrancar, antes de abrir la base: termina o deshace un cambio cortado ([recuperar]), aplica el pendiente
     * de [dirImportar] (el último preparado si hubiera varios) y borra los temporales de la caché.
     */
    fun alArrancar(dirBases: File, dirImportar: File): ResultadoCambio = alArrancar(dirBases, dirImportar, RENOMBRAR)

    internal fun alArrancar(dirBases: File, dirImportar: File, m: Mover): ResultadoCambio {
        val resultado = if (recuperar(dirBases, m)) {
            ResultadoCambio.APLICADO
        } else {
            val elegido = dirImportar.listFiles()?.filter { it.isDirectory && pendiente(it) }
                ?.maxByOrNull { File(it, LISTO).lastModified() }
            val r = elegido?.let { aplicar(dirBases, it, m) } ?: ResultadoCambio.NADA
            // Si al deshacer algo no volvió, se intenta otra vez ahora.
            if (r == ResultadoCambio.FALLIDO) recuperar(dirBases, m)
            r
        }
        // En la caché ya solo quedan temporales: la base apartada vive fuera.
        dirImportar.deleteRecursively()
        return resultado
    }

    /**
     * Lo que dejó en [ANTERIOR] un arranque cortado o un fallo al deshacer:
     * - sin la marca [CAMBIANDO], es la base ya sustituida: se borra;
     * - con la marca, la base vieja apartada y la nueva en su sitio: el cambio se hizo; se termina y devuelve true;
     * - con la marca y sin eso: lo apartado vuelve a su sitio (solo lo que falte allí).
     */
    internal fun recuperar(dirBases: File, m: Mover = RENOMBRAR): Boolean {
        val anterior = dirAnterior(dirBases)
        if (!anterior.exists()) return false
        val marca = File(anterior, CAMBIANDO)
        if (!marca.exists()) {
            anterior.deleteRecursively()
            return false
        }
        if (File(anterior, PosDatabase.NOMBRE_BASE).exists() && File(dirBases, PosDatabase.NOMBRE_BASE).exists()) {
            marca.delete()
            anterior.deleteRecursively()
            registrar("Cambio de base cortado tras poner la nueva: terminado")
            return true
        }
        var todo = true
        anterior.listFiles()?.filter { it.name != CAMBIANDO }?.forEach { f ->
            val destino = File(dirBases, f.name)
            try {
                if (destino.exists()) throw IOException("${f.name} ya está en su sitio")
                m.mover(f, destino)
            } catch (e: Exception) {
                todo = false
            }
        }
        if (todo) {
            marca.delete()
            anterior.deleteRecursively()
        }
        registrar("Base apartada devuelta a su sitio; completa: $todo")
        return false
    }

    private fun deshacer(
        movidos: List<Pair<File, File>>,
        anterior: File,
        dirTrabajo: File,
        m: Mover,
        causa: Exception,
    ): ResultadoCambio {
        var deshecho = true
        for ((origen, destino) in movidos.asReversed()) {
            try {
                m.mover(destino, origen)
            } catch (e: Exception) {
                deshecho = false
            }
        }
        // La copia preparada ya no se usa; la base de antes depende solo de [ANTERIOR], que no está en la caché.
        dirTrabajo.deleteRecursively()
        if (deshecho) anterior.deleteRecursively()
        registrar("El cambio de base falló (${causa.message}); deshecho: $deshecho")
        return ResultadoCambio.FALLIDO
    }

    private fun tieneFicheros(dir: File): Boolean = dir.listFiles()?.any { it.name != CAMBIANDO } == true

    /** Al log de Android si está; en las pruebas de la JVM, nada. */
    private fun registrar(mensaje: String) {
        try {
            android.util.Log.w("Copias", mensaje)
        } catch (e: RuntimeException) {
            // Sin Android (pruebas en la JVM).
        }
    }
}
