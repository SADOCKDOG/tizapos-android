package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.inventario.FuenteGeneros
import es.laterraza.tpv.application.inventario.LectorGeneros
import es.laterraza.tpv.data.inventario.FuenteGenerosFichero
import es.laterraza.tpv.data.inventario.leerFicheroGeneros
import java.io.File

/** La importación de géneros: el fichero y su lector, iguales en la versión de pruebas y en la de producción. */
@Module
@InstallIn(SingletonComponent::class)
object GenerosModule {
    /** `Android/data/<paquete>/files/generos.json`. */
    @Provides
    fun fuente(@ApplicationContext contexto: Context): FuenteGeneros =
        FuenteGenerosFichero(File(contexto.getExternalFilesDir(null) ?: contexto.filesDir, FuenteGenerosFichero.NOMBRE))

    @Provides
    fun lector(): LectorGeneros = LectorGeneros(::leerFicheroGeneros)
}
