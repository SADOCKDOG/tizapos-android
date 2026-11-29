package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.apagado.AlmacenSenal
import es.laterraza.tpv.application.apagado.Bateria
import es.laterraza.tpv.application.apagado.DatosDeArranque
import es.laterraza.tpv.data.apagado.AlmacenSenalAndroid
import es.laterraza.tpv.data.apagado.BateriaAndroid
import es.laterraza.tpv.data.apagado.DatosDeArranqueAndroid
import javax.inject.Singleton

/** Avisos de batería y de apagado: la señal fuera de la base, el arranque de la tablet y su batería. */
@Module
@InstallIn(SingletonComponent::class)
object ApagadoModule {
    @Provides
    @Singleton
    fun almacenSenal(@ApplicationContext context: Context): AlmacenSenal =
        AlmacenSenalAndroid(context.getSharedPreferences(AlmacenSenalAndroid.PREFERENCIAS, Context.MODE_PRIVATE))

    @Provides
    @Singleton
    fun datosDeArranque(@ApplicationContext context: Context): DatosDeArranque = DatosDeArranqueAndroid(context)

    @Provides
    @Singleton
    fun bateria(@ApplicationContext context: Context): Bateria = BateriaAndroid(context)
}
