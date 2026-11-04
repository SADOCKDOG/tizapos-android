package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.Secretos
import es.laterraza.tpv.data.gestion.CifradorKeystore
import es.laterraza.tpv.data.lan.AlmacenClaveAndroid
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.FuenteApk
import es.laterraza.tpv.data.lan.FuenteApkAndroid
import es.laterraza.tpv.data.lan.SecretosSeguros
import es.laterraza.tpv.data.lan.ServidorLan
import java.io.File
import javax.inject.Singleton

/** El servidor de comanderas y su certificado (spec §6). */
@Module
@InstallIn(SingletonComponent::class)
object LanModule {
    @Provides
    @Singleton
    fun certificado(@ApplicationContext context: Context, cifrador: CifradorKeystore): CertificadoLan = CertificadoLan(
        File(context.filesDir, "lan/core.p12"),
        AlmacenClaveAndroid(context.getSharedPreferences(AlmacenClaveAndroid.PREFERENCIAS, Context.MODE_PRIVATE), cifrador),
    )

    @Provides
    @Singleton
    fun servidor(certificado: CertificadoLan): ServidorLan = ServidorLan(certificado)

    @Provides
    fun infoServidor(servidor: ServidorLan): InfoServidor = servidor

    @Provides
    @Singleton
    fun fuenteApk(@ApplicationContext c: Context): FuenteApk = FuenteApkAndroid(c)

    @Provides
    fun secretos(): Secretos = SecretosSeguros()
}
