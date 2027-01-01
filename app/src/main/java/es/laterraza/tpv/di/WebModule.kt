package es.laterraza.tpv.di

import android.content.Context
import android.security.NetworkSecurityPolicy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.application.web.Cartero
import es.laterraza.tpv.application.web.DireccionesWeb
import es.laterraza.tpv.application.web.HttpPermitido
import es.laterraza.tpv.data.gestion.CifradorKeystore
import es.laterraza.tpv.data.web.CarteroHttp
import es.laterraza.tpv.data.web.ConfigWebFichero
import es.laterraza.tpv.data.web.clienteWeb
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

/** La carta en la web: su configuración, fuera de la base, y quien la lleva. */
@Module
@InstallIn(SingletonComponent::class)
object WebModule {
    @Provides
    @Singleton
    fun almacen(@ApplicationContext context: Context, cifrador: CifradorKeystore): AlmacenConfigWeb = ConfigWebFichero(
        context.getSharedPreferences(ConfigWebFichero.PREFERENCIAS, Context.MODE_PRIVATE),
        cifrador,
        // Un hilo aparte de los de Dispatchers.IO, que son los del cobro, la cola de impresión y los móviles.
        Dispatchers.IO.limitedParallelism(1),
    )

    @Provides
    @Singleton
    fun cartero(almacen: AlmacenConfigWeb, direcciones: DireccionesWeb): Cartero = CarteroHttp(almacen, direcciones, clienteWeb())

    /** Lo que diga `network_security_config.xml` de esta variante. */
    @Provides
    fun httpPermitido() = HttpPermitido { host -> NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host) }
}
