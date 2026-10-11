package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.data.gestion.AlmacenPinAndroid
import es.laterraza.tpv.data.gestion.CifradorKeystore
import javax.inject.Singleton

/** El PIN del encargado vive en preferencias cifradas con el Keystore, no en la base. */
@Module
@InstallIn(SingletonComponent::class)
object GestionModule {
    @Provides
    @Singleton
    fun almacenPin(@ApplicationContext context: Context, cifrador: CifradorKeystore): AlmacenPin =
        AlmacenPinAndroid(context.getSharedPreferences(AlmacenPinAndroid.PREFERENCIAS, Context.MODE_PRIVATE), cifrador)
}
