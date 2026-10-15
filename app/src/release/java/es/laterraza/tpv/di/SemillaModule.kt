package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.seed.SemillaDesdeFichero
import es.laterraza.tpv.data.seed.SemillaInicial
import java.io.File

@Module
@InstallIn(SingletonComponent::class)
object SemillaModule {
    /**
     * `Android/data/<paquete>/files/carta-sala.json`: la carpeta propia de la
     * app, que se ve por USB y no pide permisos de almacenamiento.
     */
    @Provides
    fun semilla(@ApplicationContext contexto: Context): SemillaInicial =
        SemillaDesdeFichero(File(contexto.getExternalFilesDir(null) ?: contexto.filesDir, SemillaDesdeFichero.NOMBRE))
}
