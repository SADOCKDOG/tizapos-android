package es.laterraza.tpv.data.copias

import android.content.Context
import android.database.sqlite.SQLiteDatabaseLockedException
import android.os.SystemClock
import android.util.Log
import es.laterraza.tpv.application.copias.FicheroCopia
import es.laterraza.tpv.application.copias.FotoCifrada
import es.laterraza.tpv.data.db.PassphraseManager
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.copias.cabeceraCopia
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * La foto cifrada de toda la base, con SQLCipher y la contraseña de las copias.
 *
 * Se hace en una **conexión propia** sobre `terraza.db`, nunca en la de Room, dentro de una transacción diferida:
 * con la base en WAL es una foto de lectura coherente (una venta entra entera o no entra) que no retiene al
 * escritor, así que un cobro no espera por ella.
 *
 * Detalles de la librería que obligan a abrir la base así (comprobados en sqlcipher-android 4.6.1):
 * - **Sin** `ENABLE_WRITE_AHEAD_LOGGING`: con él la conexión es un grupo de hasta 10 conexiones y las sentencias
 *   de solo lectura (el `ATTACH`, el `SELECT sqlcipher_export`) pueden ir a una secundaria de solo lectura distinta
 *   de la que tiene la copia adjunta. Sin él hay una sola conexión y todo va por ella. Al abrir, la librería intenta
 *   `PRAGMA journal_mode=delete`; con Room abierto la base está bloqueada en WAL, el cambio no se hace y solo deja un
 *   aviso en el log de la librería.
 * - `rawExecSQL`, no `execSQL`: `execSQL("ATTACH …")` desactiva el WAL de la conexión, y `execSQL("BEGIN")` abre
 *   una transacción EXCLUSIVE, que sí retendría a Room. `rawExecSQL` manda la sentencia tal cual.
 * - `NO_LOCALIZED_COLLATORS`: si no, al abrir puede escribir en `android_metadata` y reindexar la base viva.
 * - Un [DatabaseErrorHandler] que no hace nada: el de la librería **borra el fichero** (y los adjuntos) si cree que
 *   está corrupto.
 *
 * El `ATTACH` no puede ir dentro de una transacción, así que va antes del `BEGIN`. La contraseña va como argumento
 * del `ATTACH`, nunca en el texto SQL, y no va al log ni a los mensajes de error: por si acaso, los errores se
 * relanzan con la contraseña tapada y sin la causa original. Si la base no está en WAL, la foto no se hace: la
 * transacción de lectura retendría los cobros.
 *
 * Esta clase usa la librería nativa de SQLCipher y no se puede probar en la JVM: se comprueba en la tablet.
 */
class FotoCifradaSqlcipher(private val context: Context) : FotoCifrada {

    /** Dos exportaciones a la vez se pisarían los temporales de [DIRECTORIO]. */
    private val una = Mutex()

    override suspend fun crear(contrasena: String): FicheroCopia = una.withLock {
        withContext(Dispatchers.IO) { crearYa(contrasena) }
    }

    private suspend fun crearYa(contrasena: String): FicheroCopia {
        val inicio = SystemClock.elapsedRealtime()
        val dir = File(context.cacheDir, DIRECTORIO)
        try {
            // 1. Lo que quedara de otra vez fuera, y los temporales nuevos.
            dir.deleteRecursively()
            if (!dir.mkdirs()) throw IOException("No se pudo crear el directorio temporal de la copia")
            val foto = File(dir, FOTO).apply { createNewFile() }
            val copia = File(dir, COPIA).apply { createNewFile() }

            System.loadLibrary("sqlcipher")
            // 2–5. La foto, en la conexión propia.
            val esquema = exportar(foto, contrasena)
            // 6. Se abre aparte, con la contraseña, para ver que se puede leer y está sana.
            comprobar(foto, contrasena, esquema)
            // 7. Cabecera en claro y la base cifrada detrás; el SHA, de lo que quedó en el disco.
            copia.outputStream().use { out ->
                out.write(cabeceraCopia(esquema))
                foto.inputStream().use { it.copyTo(out) }
                out.fd.sync()
            }
            val sha = copia.inputStream().use { sha256Hex(it) }
            dir.listFiles()?.filter { it.name != COPIA }?.forEach { it.delete() }
            Log.i(TAG, "Foto de la copia hecha en ${SystemClock.elapsedRealtime() - inicio} ms")
            // 8. Cerrar el fichero lo borra.
            return Temporal(copia, sha)
        } catch (e: Throwable) {
            // 9. Sin temporales, y sin la contraseña en lo que se relanza.
            dir.deleteRecursively()
            val relanzado = if (e is Exception && e !is CancellationException) sinContrasena(e, contrasena) else e
            // El mensaje dice el paso y el error de SQLite; sin la contraseña ni datos del bar.
            Log.w(TAG, "La foto de la copia falló tras ${SystemClock.elapsedRealtime() - inicio} ms: ${relanzado.message}")
            throw relanzado
        }
    }

    /** Pasos 2 a 5. Devuelve el `user_version` de la base, que es el de la copia. */
    private suspend fun exportar(foto: File, contrasena: String): Int {
        val ruta = context.getDatabasePath(PosDatabase.NOMBRE_BASE).path
        val passphrase = PassphraseManager.obtener(context)
        val clave = PassphraseManager.claveEnBruto(passphrase)
        // La clave solo hace falta para abrir: con una sola conexión la librería no vuelve a abrir otra.
        val inicioApertura = SystemClock.elapsedRealtime()
        val db = try {
            SQLiteDatabase.openDatabase(
                ruta, clave, null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                NO_BORRAR, null,
            )
        } finally {
            clave.fill(0)
            passphrase.fill(0)
        }
        // Solo la duración: ni la ruta ni la clave ni datos del bar.
        Log.i(TAG, "Conexión de la copia abierta en ${SystemClock.elapsedRealtime() - inicioApertura} ms")
        try {
            // Solo en WAL la transacción de lectura no retiene a Room; si no, mejor fallar que bloquear los cobros.
            val modo = db.rawQuery("PRAGMA main.journal_mode", arrayOf<String>())
                .use { c -> if (c.moveToFirst()) c.getString(0) else null }
            Log.i(TAG, "Modo del diario de la base: $modo")
            check(modo.equals("wal", ignoreCase = true)) { "La base no está en WAL ($modo)" }
            // Ruta y contraseña como argumentos: la contraseña nunca está en el texto SQL. Va como bytes UTF-8, los
            // mismos con los que se abre en la comprobación (paso 6).
            val clavecopia = contrasena.toByteArray(Charsets.UTF_8)
            try {
                db.rawExecSQL("ATTACH DATABASE ? AS copia KEY ?", foto.path, clavecopia)
            } finally {
                clavecopia.fill(0)
            }
            try {
                return fotoEnTransaccion(db)
            } finally {
                try {
                    db.rawExecSQL("DETACH DATABASE copia")
                } catch (e: Exception) {
                    // Al cerrar se suelta igual; la copia se comprueba aparte en el paso 6.
                }
            }
        } finally {
            db.close()
        }
    }

    private suspend fun fotoEnTransaccion(db: SQLiteDatabase): Int {
        // BEGIN a secas es diferido: la foto de lectura empieza con la primera lectura de `main` y no bloquea al
        // escritor de Room. La única base en la que se escribe es `copia`.
        db.rawExecSQL("BEGIN")
        var hecha = false
        try {
            val esquema = entero(db, "PRAGMA main.user_version").toInt()
            db.rawExecSQL("SELECT sqlcipher_export('copia')")
            db.rawExecSQL("PRAGMA copia.user_version = $esquema")
            val tablas = db.rawQuery("SELECT name FROM main.sqlite_master WHERE type = 'table'", arrayOf<String>())
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
                .filterNot { it.startsWith("sqlite_") }
            check(tablas.isNotEmpty()) { "La base no tiene tablas" }
            for (tabla in tablas) {
                val t = identificador(tabla)
                val enBase = entero(db, "SELECT count(*) FROM main.$t")
                val enCopia = entero(db, "SELECT count(*) FROM copia.$t")
                check(enBase == enCopia) { "La copia de $tabla tiene $enCopia filas y la base $enBase" }
            }
            var intentos = 0
            while (true) {
                try {
                    db.rawExecSQL("COMMIT")
                    break
                } catch (e: SQLiteDatabaseLockedException) {
                    if (++intentos > REINTENTOS_COMMIT) throw e
                    delay(ESPERA_COMMIT_MS)
                }
            }
            hecha = true
            return esquema
        } finally {
            if (!hecha) {
                try {
                    db.rawExecSQL("ROLLBACK")
                } catch (e: Exception) {
                    // Al cerrar la conexión se deshace igual.
                }
            }
        }
    }

    /** Paso 6: la copia se abre sola, con la contraseña y en solo lectura; versión y `quick_check`. */
    private fun comprobar(foto: File, contrasena: String, esquema: Int) {
        val clave = contrasena.toByteArray(Charsets.UTF_8)
        val db = try {
            SQLiteDatabase.openDatabase(
                foto.path, clave, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                NO_BORRAR, null,
            )
        } finally {
            clave.fill(0)
        }
        try {
            val version = entero(db, "PRAGMA user_version").toInt()
            check(version == esquema) { "La copia tiene la versión $version y la base $esquema" }
            val resultado = db.rawQuery("PRAGMA quick_check", arrayOf<String>())
                .use { c -> if (c.moveToFirst()) c.getString(0) else null }
            check(resultado == "ok") { "La copia no pasa quick_check" }
        } finally {
            db.close()
        }
    }

    /** El temporal ya comprobado; cerrarlo lo borra. */
    private class Temporal(private val fichero: File, override val sha256: String) : FicheroCopia {
        override fun abrir(): InputStream = FileInputStream(fichero)
        override fun close() {
            fichero.delete()
        }
    }

    private companion object {
        const val TAG = "Copias"
        const val DIRECTORIO = "copias"
        const val FOTO = "foto.db"
        const val COPIA = "copia.ltcopia"
        const val REINTENTOS_COMMIT = 3
        const val ESPERA_COMMIT_MS = 200L
    }
}

/** El manejador de la librería borraría la base (y sus adjuntos) si la creyera corrupta; este no hace nada. */
internal val NO_BORRAR = DatabaseErrorHandler { }

/** El primer entero de la primera fila de [sql]; lanza si no hay fila. */
internal fun entero(db: SQLiteDatabase, sql: String): Long =
    db.rawQuery(sql, arrayOf<String>()).use { c ->
        check(c.moveToFirst()) { "Sin resultado" }
        c.getLong(0)
    }

/** Texto como literal SQL entre comillas simples, con las comillas simples dobladas. */
internal fun literal(texto: String): String = "'" + texto.replace("'", "''") + "'"

/** Nombre como identificador SQL entre comillas dobles, con las comillas dobles dobladas. */
internal fun identificador(nombre: String): String = "\"" + nombre.replace("\"", "\"\"") + "\""

/**
 * El error sin la contraseña: el mensaje de SQLite puede llevar el SQL entero (con el `KEY '…'`), así que se tapa la
 * contraseña (tal cual y como literal) y no se encadena la causa. Se conserva la traza. [que] es lo que no se pudo
 * hacer, para el mensaje.
 */
internal fun sinContrasena(e: Exception, contrasena: String, que: String = "hacer la foto de la copia"): IOException {
    var mensaje = e.message ?: ""
    for (secreto in listOf(literal(contrasena), contrasena.replace("'", "''"), contrasena)) {
        if (secreto.isNotEmpty()) mensaje = mensaje.replace(secreto, "***")
    }
    return IOException("No se pudo $que (${e.javaClass.name}: $mensaje)").apply {
        stackTrace = e.stackTrace
    }
}
