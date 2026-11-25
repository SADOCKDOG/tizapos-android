package es.laterraza.tpv.data.copias

import android.content.Context
import android.content.Intent
import android.database.SQLException
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.copias.CopiaLeida
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.application.copias.Restauracion
import es.laterraza.tpv.data.db.PassphraseManager
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.copias.ProblemaCabecera
import es.laterraza.tpv.domain.copias.comprobarCabecera
import es.laterraza.tpv.domain.copias.leerCabecera
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Importar una copia con SQLCipher. Todo pasa en `cacheDir/importar/<id>/`:
 *
 * - [leer]: la copia elegida se copia a `copia.ltcopia`, se comprueba la cabecera y la base cifrada de detrás se
 *   abre con la contraseña en una **conexión propia** (como [FotoCifradaSqlcipher]: sin WAL, `NO_BORRAR`,
 *   `rawExecSQL` y la contraseña como argumento enlazado, nunca en el texto SQL). Con `sqlcipher_export` se vuelca a
 *   `nueva.db`, cifrada con la clave de esta tablet; después se abre con Room y las mismas migraciones que la base
 *   (una copia de una versión anterior se migra aquí, **antes** del cambio), se pasa `quick_check` y se lee la
 *   numeración. Al terminar solo queda `nueva.db`: nada en claro, y la contraseña ya no hace falta.
 * - [preparar]: escribe en `nueva.db` la numeración, las comanderas revocadas y los eventos, y deja la marca
 *   `listo`. El cambio de ficheros lo hace [CambioDeBase] al arrancar.
 *
 * Usa la librería nativa de SQLCipher y no se puede probar en la JVM: se comprueba en el emulador y en la tablet.
 * Lo que no necesita SQLCipher está en [BaseImportada] y [CambioDeBase], que sí se prueban.
 */
class RestauracionSqlcipher(private val context: Context) : Restauracion {

    /** Leer, preparar y descartar comparten los temporales: uno detrás de otro. */
    private val una = Mutex()

    private val dirImportar get() = File(context.cacheDir, CambioDeBase.DIRECTORIO)

    override suspend fun cajaVacia(): Boolean = withContext(Dispatchers.IO) {
        cajaVaciaEn(PosDatabase.obtener(context).openHelper.readableDatabase)
    }

    override suspend fun leer(origen: String, contrasena: String): CopiaLeida = una.withLock {
        val id = UUID.randomUUID().toString()
        try {
            withContext(Dispatchers.IO) { leerYa(id, origen, contrasena) }
        } catch (e: CancellationException) {
            // Cancelada aunque la lectura hubiera terminado: nadie recibe la copia, así que fuera sus temporales.
            withContext(NonCancellable + Dispatchers.IO) { dirDe(id).deleteRecursively() }
            throw e
        }
    }

    private suspend fun leerYa(id: String, origen: String, contrasena: String): CopiaLeida {
        val inicio = SystemClock.elapsedRealtime()
        val dir = dirDe(id)
        try {
            if (!dir.mkdirs()) throw IOException("No se pudo crear el directorio temporal de la importación")
            val uri = Uri.parse(origen)
            val fichero = nombreDe(uri)

            // 1. La copia, tal cual (sigue cifrada), a los temporales.
            val ltcopia = File(dir, COPIA)
            val entrada = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el fichero")
            entrada.use { i -> ltcopia.outputStream().use { i.copyTo(it) } }

            // 2. La cabecera en claro.
            val principio = primeros(ltcopia, MAXIMO_CABECERA)
            val cabecera = leerCabecera(principio)
            when (comprobarCabecera(cabecera, PosDatabase.MIGRACIONES.last().endVersion)) {
                ProblemaCabecera.NO_ES_COPIA -> throw ErrorImportar.NoEsCopia()
                ProblemaCabecera.MAS_NUEVA -> throw ErrorImportar.MasNueva()
                null -> Unit
            }
            val esquema = checkNotNull(cabecera).esquema
            // La base cifrada es lo que va detrás del salto de línea de la cabecera.
            val cifrada = File(dir, CIFRADA)
            ltcopia.inputStream().use { i ->
                i.channel.position((principio.indexOf('\n'.code.toByte()) + 1).toLong())
                cifrada.outputStream().use { i.copyTo(it) }
            }
            ltcopia.delete()

            // 3–4. Se abre con la contraseña y se vuelca a `nueva.db` con la clave de esta tablet.
            System.loadLibrary("sqlcipher")
            val nueva = File(dir, CambioDeBase.NUEVA)
            volcar(cifrada, nueva, contrasena, esquema)
            cifrada.delete()
            Log.i(TAG, "Copia descifrada y vuelta a cifrar en ${SystemClock.elapsedRealtime() - inicio} ms")

            // 5–6. Migrada, comprobada y leída con Room.
            val (numeracion, datosHasta) = conRoom(nueva) { room ->
                val sql = room.openHelper.writableDatabase
                val resultado = sql.query("PRAGMA quick_check").use { c -> if (c.moveToFirst()) c.getString(0) else null }
                check(resultado == "ok") { "La copia no pasa quick_check" }
                numeracionDe(sql) to datosHastaDe(sql)
            }
            Log.i(TAG, "Copia leída en ${SystemClock.elapsedRealtime() - inicio} ms (esquema $esquema)")
            // 7.
            return CopiaLeida(id, fichero, datosHasta, numeracion)
        } catch (e: Throwable) {
            dir.deleteRecursively()
            val relanzado = when {
                e is ErrorImportar || e is CancellationException || e !is Exception -> e
                else -> ErrorImportar.Danada(sinContrasena(e, contrasena, "leer la copia"))
            }
            // El motivo sin la contraseña ni datos del bar.
            Log.w(TAG, "No se pudo leer la copia tras ${SystemClock.elapsedRealtime() - inicio} ms: ${relanzado.message} (${relanzado.cause?.message})")
            throw relanzado
        }
    }

    /**
     * Pasos 3 y 4: abre [cifrada] con la contraseña (si no abre, [ErrorImportar.ContrasenaMala]), comprueba que su
     * versión es la de la cabecera y la vuelca entera a [nueva] con la clave de esta tablet y la misma versión.
     */
    private fun volcar(cifrada: File, nueva: File, contrasena: String, esquema: Int) {
        val db = try {
            val clave = contrasena.toByteArray(Charsets.UTF_8)
            try {
                SQLiteDatabase.openDatabase(
                    cifrada.path, clave, null,
                    SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    NO_BORRAR, null,
                ).also { abierta ->
                    // Con otra contraseña SQLCipher no da error al abrir sino al leer la primera página.
                    try {
                        entero(abierta, "SELECT count(*) FROM sqlite_master")
                    } catch (e: Exception) {
                        abierta.close()
                        throw e
                    }
                }
            } finally {
                clave.fill(0)
            }
        } catch (e: SQLException) {
            // SQLite no la puede leer con esta contraseña. Lo que no venga de SQLite (un IOException, por ejemplo)
            // sigue hacia arriba y acaba como copia dañada.
            Log.w(TAG, "La copia no abre con la contraseña: ${sinContrasena(e, contrasena, "abrir la copia").message}")
            throw ErrorImportar.ContrasenaMala()
        }
        try {
            val version = entero(db, "PRAGMA main.user_version").toInt()
            check(version == esquema) { "La copia tiene la versión $version y la cabecera $esquema" }
            if (!nueva.createNewFile()) throw IOException("Ya había una base nueva")
            val passphrase = PassphraseManager.obtener(context)
            val clave = PassphraseManager.claveEnBruto(passphrase)
            try {
                db.rawExecSQL("ATTACH DATABASE ? AS nueva KEY ?", nueva.path, clave)
            } finally {
                clave.fill(0)
                passphrase.fill(0)
            }
            try {
                db.rawExecSQL("SELECT sqlcipher_export('nueva')")
                db.rawExecSQL("PRAGMA nueva.user_version = $version")
            } finally {
                try {
                    db.rawExecSQL("DETACH DATABASE nueva")
                } catch (e: Exception) {
                    // Al cerrar se suelta igual; `nueva.db` se abre y se comprueba aparte.
                }
            }
        } finally {
            db.close()
        }
    }

    /**
     * Abre [nueva] con Room, la clave de esta tablet y las migraciones de la base (una copia anterior se migra aquí),
     * hace [bloque] y la cierra. Sin WAL: al cerrar, todo queda en el fichero de la base.
     */
    private suspend fun <T> conRoom(nueva: File, bloque: suspend (PosDatabase) -> T): T {
        val passphrase = PassphraseManager.obtener(context)
        val clave = PassphraseManager.claveEnBruto(passphrase)
        passphrase.fill(0)
        val room = Room.databaseBuilder(context.applicationContext, PosDatabase::class.java, nueva.path)
            .openHelperFactory(SupportOpenHelperFactory(clave))
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addMigrations(*PosDatabase.MIGRACIONES)
            .build()
        try {
            return bloque(room)
        } finally {
            room.close()
            clave.fill(0)
        }
    }

    override suspend fun preparar(copia: CopiaLeida, escrita: Numeracion, eventos: List<EventoAuditoria>): Unit = una.withLock {
        withContext(Dispatchers.IO) {
            val inicio = SystemClock.elapsedRealtime()
            val dir = dirDe(copia)
            val nueva = File(dir, CambioDeBase.NUEVA)
            check(nueva.isFile) { "No está la copia leída" }
            val ts = eventos.firstOrNull()?.ts ?: System.currentTimeMillis()
            conRoom(nueva) { room -> escribirImportacion(room, escrita, eventos, ts) }
            File(dir, COPIA).delete()
            // La marca, al final y en el disco: sin ella, al arrancar no se cambia nada.
            FileOutputStream(File(dir, CambioDeBase.LISTO)).use { it.fd.sync() }
            Log.i(TAG, "Importación preparada en ${SystemClock.elapsedRealtime() - inicio} ms")
        }
    }

    override suspend fun descartar(copia: CopiaLeida): Unit = una.withLock {
        withContext(Dispatchers.IO) { dirDe(copia).deleteRecursively() }
    }

    /** Relanza la actividad principal en una tarea nueva y termina el proceso: al arrancar se cambia la base. */
    override fun reiniciar() {
        val lanzar = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)) {
            "No hay actividad principal"
        }
        context.startActivity(Intent.makeRestartActivityTask(lanzar.component))
        exitProcess(0)
    }

    private fun dirDe(copia: CopiaLeida): File = dirDe(copia.id)

    private fun dirDe(id: String): File {
        require(id.isNotEmpty() && id.none { it == '/' || it == '\\' } && id != "." && id != "..") {
            "Identificador de copia no válido"
        }
        return File(dirImportar, id)
    }

    /** Los primeros [n] bytes de [fichero], o menos si es más corto. */
    private fun primeros(fichero: File, n: Int): ByteArray = fichero.inputStream().use { i ->
        val bytes = ByteArray(n)
        var leidos = 0
        while (leidos < n) {
            val r = i.read(bytes, leidos, n - leidos)
            if (r < 0) break
            leidos += r
        }
        bytes.copyOf(leidos)
    }

    /** El nombre del fichero elegido, si el proveedor lo da. */
    private fun nombreDe(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val TAG = "Copias"
        const val COPIA = "copia.ltcopia"
        const val CIFRADA = "copia.db"
        const val MAXIMO_CABECERA = 64
    }
}
