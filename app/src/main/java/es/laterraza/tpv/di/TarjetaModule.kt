package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.tarjeta.AlmacenConfigDatafono
import es.laterraza.tpv.data.gestion.CifradorKeystore
import es.laterraza.tpv.data.tarjeta.ConfigDatafonoFichero
import es.laterraza.tpv.data.tarjeta.SimuladorComercia
import java.io.File
import javax.inject.Singleton

/** El datáfono de esta tablet: su configuración, fuera de la base, y el simulado. */
@Module
@InstallIn(SingletonComponent::class)
object TarjetaModule {
    @Provides
    @Singleton
    fun almacen(@ApplicationContext context: Context, cifrador: CifradorKeystore): AlmacenConfigDatafono =
        ConfigDatafonoFichero(context.getSharedPreferences(ConfigDatafonoFichero.PREFERENCIAS, Context.MODE_PRIVATE), cifrador)

    @Provides
    @Singleton
    fun simulador(@ApplicationContext context: Context) = SimuladorComercia(File(context.noBackupFilesDir, "datafono-simulado"))
}
