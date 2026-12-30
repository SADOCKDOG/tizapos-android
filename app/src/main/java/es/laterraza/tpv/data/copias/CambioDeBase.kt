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
 * 1. Se apartan a [ANTERIOR], **junto a `databases/` y fuera de la caché** (el sistema puede vaciar la caché),
 *    `-journal`, `-shm`, `-wal` y, **la última**, `terraza.db`.
 * 2. Se pone `nueva.db` como `terraza.db`.
 * 3. Se escribe (y se lleva al disco) la marca [HECHO] en [ANTERIOR]: solo con ella el cambio cuenta como hecho.
 * 4. Se borran la marca `listo`, la base vieja de [ANTERIOR], la marca [HECHO], [ANTERIOR] y el directorio de trabajo.
 *
 * Si falla el 1 o el 2, lo apartado vuelve a su sitio, `terraza.db` la primera (si ella no vuelve, no se devuelve
 * nada más), y se borra el directorio de trabajo → `FALLIDO`.
 *
 * La regla: la base apartada solo se borra con la marca [HECHO] o cuando ya ha vuelto entera. Mientras quede algún
 * fichero suyo en [ANTERIOR] sin [HECHO] ([baseApartada]) la base no se abre: Room crearía una vacía o la abriría sin
 * su `-wal`. Cada arranque intenta devolverla ([recuperar]), sin depender de la caché.
 *
 * Por el orden de 1 y de la vuelta, si `terraza.db` está en [ANTERIOR] todo lo de la base vieja está allí, y lo que
 * haya en `databases/` es de la nueva (o de una base que no es la buena): se quita antes de devolverla.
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

    /** Marca en [ANTERIOR], escrita después de poner la nueva: el cambio está hecho y la base apartada sobra. */
    const val HECHO = "hecho"

    private val BASE = PosDatabase.NOMBRE_BASE

    /** Los ficheros de la base en el orden en que se apartan: `terraza.db` la última. */
    private val FICHEROS = listOf("-journal", "-shm", "-wal", "").map { BASE + it }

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

    /** Los cambios listos de [dirImportar]: cada importación tiene su carpeta. */
    private fun pendientesEn(dirImportar: File): List<File> = dirImportar.listFiles().orEmpty().filter { it.isDirectory && pendiente(it) }

    /** Si al próximo arranque entrará una copia importada. */
    fun hayPendientes(dirImportar: File): Boolean = pendientesEn(dirImportar).isNotEmpty()

    /** Dónde se aparta la base vieja: junto a [dirBases], fuera de la caché. */
    fun dirAnterior(dirBases: File): File = File(dirBases.absoluteFile.parentFile, ANTERIOR)

    /**
     * True si queda algún fichero de la base apartado sin la marca [HECHO]: la base no está entera en su sitio y no
     * hay que abrirla.
     */
    fun baseApartada(dirBases: File): Boolean {
        val anterior = dirAnterior(dirBases)
        return !File(anterior, HECHO).exists() && apartados(anterior).isNotEmpty()
    }

    /**
     * Aplica el cambio de [dirTrabajo] a la base de [dirBases]. Sin marca no hace nada. Nunca lanza: un fallo es
     * [ResultadoCambio.FALLIDO] con la base de antes en su sitio o, si no se pudo devolver, en [ANTERIOR].
     */
    fun aplicar(dirBases: File, dirTrabajo: File): ResultadoCambio = aplicar(dirBases, dirTrabajo, RENOMBRAR)

    internal fun aplicar(dirBases: File, dirTrabajo: File, m: Mover): ResultadoCambio {
        if (!pendiente(dirTrabajo)) return ResultadoCambio.NADA
        val anterior = dirAnterior(dirBases)
        // Queda algo en [ANTERIOR]: no se aparta otra base encima.
        if (anterior.exists() && !anterior.list().isNullOrEmpty()) {
            dirTrabajo.deleteRecursively()
            registrar("Cambio de base no aplicado: queda una base apartada sin devolver")
            return ResultadoCambio.FALLIDO
        }
        val movidos = mutableListOf<Pair<File, File>>()
        try {
            // 1.
            if (!anterior.isDirectory && !anterior.mkdirs()) throw IOException("No se pudo crear $ANTERIOR")
            for (nombre in FICHEROS) {
                val f = File(dirBases, nombre)
                if (!f.exists()) continue
                val destino = File(anterior, nombre)
                m.mover(f, destino)
                movidos += f to destino
            }
            // 2.
            m.mover(File(dirTrabajo, NUEVA), File(dirBases, BASE))
        } catch (e: Exception) {
            return deshacer(movidos, anterior, dirTrabajo, m, e)
        }
        // 3. Desde aquí, si algo falla, el siguiente arranque ve la nueva sin [HECHO] y devuelve la vieja.
        try {
            FileOutputStream(File(anterior, HECHO)).use { it.fd.sync() }
        } catch (e: Exception) {
            registrar("No se pudo apuntar el cambio de base como hecho (${e.message}); se deshace al arrancar")
            dirTrabajo.deleteRecursively()
            return if (recuperar(dirBases, m)) ResultadoCambio.APLICADO else ResultadoCambio.FALLIDO
        }
        // 4.
        File(dirTrabajo, LISTO).delete()
        terminar(anterior)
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
            val elegido = pendientesEn(dirImportar).maxByOrNull { File(it, LISTO).lastModified() }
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
     * Lo que haya en [ANTERIOR]:
     * - con la marca [HECHO], el cambio se hizo: se borra la base apartada y devuelve true;
     * - sin ficheros de la base, solo quedan restos: se borra;
     * - con ficheros de la base y sin [HECHO], es la base buena: vuelve a su sitio. Si `terraza.db` está entre ellos,
     *   antes se quita lo que haya en `databases/` (no es de la base buena). [ANTERIOR] solo se borra si todo volvió.
     */
    internal fun recuperar(dirBases: File, m: Mover = RENOMBRAR): Boolean {
        val anterior = dirAnterior(dirBases)
        if (!anterior.exists()) return false
        if (File(anterior, HECHO).exists()) {
            terminar(anterior)
            registrar("Cambio de base cortado tras ponerla: terminado")
            return true
        }
        val apartados = apartados(anterior)
        if (apartados.isEmpty()) {
            anterior.deleteRecursively()
            return false
        }
        var todo = true
        try {
            if (apartados.any { it.name == BASE }) {
                for (nombre in FICHEROS) {
                    val f = File(dirBases, nombre)
                    if (f.exists() && !f.delete()) throw IOException("No se pudo quitar ${f.name}")
                }
            }
            // `terraza.db` la primera: sin ella no se devuelve nada más.
            for (f in apartados.sortedByDescending { FICHEROS.indexOf(it.name) }) {
                m.mover(f, File(dirBases, f.name))
            }
        } catch (e: Exception) {
            todo = false
        }
        if (todo) anterior.deleteRecursively()
        registrar("Base apartada devuelta a su sitio; completa: $todo")
        return false
    }

    /** Borra la base apartada, después la marca [HECHO] y después el directorio: la marca sigue mientras quede algo. */
    private fun terminar(anterior: File) {
        apartados(anterior).forEach { it.delete() }
        if (apartados(anterior).isEmpty()) {
            File(anterior, HECHO).delete()
            anterior.deleteRecursively()
        }
    }

    private fun deshacer(
        movidos: List<Pair<File, File>>,
        anterior: File,
        dirTrabajo: File,
        m: Mover,
        causa: Exception,
    ): ResultadoCambio {
        var deshecho = true
        // Al revés de como se apartaron: `terraza.db` la primera; si ella no vuelve, nada más.
        for ((origen, destino) in movidos.asReversed()) {
            try {
                m.mover(destino, origen)
            } catch (e: Exception) {
                deshecho = false
                break
            }
        }
        // La copia preparada ya no se usa; la base de antes depende solo de [ANTERIOR], que no está en la caché.
        dirTrabajo.deleteRecursively()
        if (deshecho) anterior.deleteRecursively()
        registrar("El cambio de base falló (${causa.message}); deshecho: $deshecho")
        return ResultadoCambio.FALLIDO
    }

    /** Los ficheros de la base que hay en [anterior]. */
    private fun apartados(anterior: File): List<File> =
        anterior.listFiles()?.filter { it.name in FICHEROS }.orEmpty()

    /** Al log de Android si está; en las pruebas de la JVM, nada. */
    private fun registrar(mensaje: String) {
        try {
            android.util.Log.w("Copias", mensaje)
        } catch (e: RuntimeException) {
            // Sin Android (pruebas en la JVM).
        }
    }
}
