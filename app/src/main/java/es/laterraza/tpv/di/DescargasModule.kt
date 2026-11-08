package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.data.descargas.GuardarDescargaMediaStore
import javax.inject.Singleton

/** El CSV de fichajes se guarda en Descargas con MediaStore (la data pide Context). */
@Module
@InstallIn(SingletonComponent::class)
object DescargasModule {
    @Provides
    @Singleton
    fun descargas(@ApplicationContext context: Context): GuardarDescarga =
        GuardarDescargaMediaStore(context)
}
