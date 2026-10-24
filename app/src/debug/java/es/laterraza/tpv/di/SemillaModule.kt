package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.data.seed.SemillaDesdeFichero
import es.laterraza.tpv.data.seed.SemillaInicial
import java.io.File

@Module
@InstallIn(SingletonComponent::class)
object SemillaModule {
    /**
     * Con `carta-sala.json` en la carpeta propia de la app (copiado con adb), la
     * debug arranca con esa carta, como la release; sin fichero, con la de pruebas.
     */
    @Provides
    fun semilla(@ApplicationContext contexto: Context): SemillaInicial {
        val fichero = File(contexto.getExternalFilesDir(null) ?: contexto.filesDir, SemillaDesdeFichero.NOMBRE)
        return if (fichero.isFile) SemillaDesdeFichero(fichero) else SemillaDebug()
    }
}
