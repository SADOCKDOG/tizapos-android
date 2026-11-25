package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.copias.AlmacenCopias
import es.laterraza.tpv.application.copias.DestinoCopia
import es.laterraza.tpv.application.copias.FotoCifrada
import es.laterraza.tpv.application.copias.Restauracion
import es.laterraza.tpv.data.copias.AlmacenCopiasAndroid
import es.laterraza.tpv.data.copias.DestinoCopiaAndroid
import es.laterraza.tpv.data.copias.FotoCifradaSqlcipher
import es.laterraza.tpv.data.copias.RestauracionSqlcipher
import es.laterraza.tpv.data.gestion.CifradorKeystore
import javax.inject.Singleton

/**
 * Copias de seguridad: la contraseña fuera de la base, la foto con SQLCipher, el destino por el ContentResolver y la
 * importación con SQLCipher.
 */
@Module
@InstallIn(SingletonComponent::class)
object CopiasModule {
    @Provides
    @Singleton
    fun almacenCopias(@ApplicationContext context: Context, cifrador: CifradorKeystore): AlmacenCopias =
        AlmacenCopiasAndroid(context.getSharedPreferences(AlmacenCopiasAndroid.PREFERENCIAS, Context.MODE_PRIVATE), cifrador)

    @Provides
    @Singleton
    fun destinoCopia(@ApplicationContext context: Context): DestinoCopia = DestinoCopiaAndroid(context.contentResolver)

    @Provides
    @Singleton
    fun fotoCifrada(@ApplicationContext context: Context): FotoCifrada = FotoCifradaSqlcipher(context)

    @Provides
    @Singleton
    fun restauracion(@ApplicationContext context: Context): Restauracion = RestauracionSqlcipher(context)
}
