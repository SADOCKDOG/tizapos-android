package es.laterraza.tpv.data.inicio

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.copias.Restauracion
import es.laterraza.tpv.application.inicio.BaseDemo
import es.laterraza.tpv.application.inicio.NO_ES_DEMO
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.gestion.AlmacenPinAndroid
import es.laterraza.tpv.data.tarjeta.ConfigDatafonoFichero
import es.laterraza.tpv.data.web.ConfigWebFichero
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * No borra nada con la app en marcha: el servidor, la cola y el vigía siguen usando la base. Comprueba la marca, deja la
 * orden de borrar y reinicia; lo hace [borrarDemoAlArrancar], antes de que nadie la abra.
 */
class BaseDemoRoom @Inject constructor(
    @ApplicationContext private val contexto: Context,
    private val db: PosDatabase,
    private val restauracion: Restauracion,
) : BaseDemo {

    // Sin cancelación: con la orden puesta hay que reiniciar, aunque se cierre la pantalla.
    override suspend fun borrarYReiniciar(): Unit = withContext(NonCancellable) {
        // La orden se escribe dentro de la transacción que comprueba la marca: nadie puede cambiar la base entre medias.
        db.withTransaction {
            val esDemo = db.query("SELECT value FROM settings WHERE `key` = ?", arrayOf<Any>(Ajuste.DEMO))
                .use { it.moveToFirst() && it.getString(0) == "1" }
            if (!esDemo) throw ErrorCuenta.TransicionInvalida(NO_ES_DEMO)
            if (!ordenDeBorrar(contexto).createNewFile() && !ordenDeBorrar(contexto).isFile) throw IOException("No se ha podido dejar la orden")
        }
        restauracion.reiniciar()
    }
}

/** Lo que el encargado puso en la tablet mientras probaba. */
internal fun olvidarAjustesDelEjemplo(contexto: Context) {
    // Ni el datáfono ni la carta en la web con los que se probó: el bar de verdad los configura de nuevo.
    val sitios = listOf(
        AlmacenPinAndroid.PREFERENCIAS to "el PIN",
        ConfigDatafonoFichero.PREFERENCIAS to "el datáfono",
        ConfigWebFichero.PREFERENCIAS to "la carta en la web",
    )
    sitios.forEach { (preferencias, que) ->
        val olvidado = contexto.getSharedPreferences(preferencias, Context.MODE_PRIVATE).edit().clear().commit()
        check(olvidado) { "No se ha podido olvidar $que" }
    }
}

/** Fuera de la caché, que Android puede vaciar, y de la carpeta de la base. */
internal fun ordenDeBorrar(contexto: Context): File = File(contexto.noBackupFilesDir, "borrar-demostracion")

/**
 * Con la [orden] dada, borra [base] y sus acompañantes antes de que nadie la abra; devuelve si la borró. Primero la aparta
 * de un solo golpe: si no se puede, olvida la orden y queda el ejemplo entero. Cortado después, la orden sigue y se acaba
 * al arrancar otra vez; la base nueva no se crea hasta entonces. [olvidarPin] va antes de quitar la orden: la caja nueva no
 * puede nacer con el PIN del ejemplo. El rol, la clave y el certificado se conservan: son de la tablet, no del ejemplo.
 */
internal fun borrarDemoAlArrancar(
    base: File,
    orden: File,
    olvidarPin: () -> Unit,
    renombrar: (File, File) -> Boolean = File::renameTo,
): Boolean {
    if (!orden.isFile) return false
    val apartada = File(base.path + ".borrar")
    if (base.exists()) {
        apartada.delete()
        if (!renombrar(base, apartada)) {
            orden.delete()
            throw IOException("No se ha podido apartar la base de la demostración")
        }
    }
    (listOf("-journal", "-wal", "-shm").map { File(base.path + it) } + apartada).forEach { f ->
        if (f.exists() && !f.delete()) throw IOException("No se ha podido borrar ${f.name}")
    }
    olvidarPin()
    if (!orden.delete()) throw IOException("No se ha podido quitar la orden de borrar")
    asentar(orden.parentFile)
    return true
}

/**
 * Lleva al disco que la orden ya no está. Sin esto, un corte de luz podría devolverla con la base nueva ya en uso. Mejor
 * esfuerzo: donde un directorio no se puede abrir (Windows, en las pruebas) no hay nada que hacer.
 */
private fun asentar(carpeta: File?) {
    try {
        carpeta?.let { FileChannel.open(it.toPath(), StandardOpenOption.READ).use { c -> c.force(true) } }
    } catch (e: IOException) {
        Log.w("Inicio", "No se ha podido asentar el borrado de la demostración", e)
    }
}
