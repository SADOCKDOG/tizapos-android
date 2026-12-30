package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.tarjeta.ProveedorDatafono
import es.laterraza.tpv.data.tarjeta.DatafonoConfigurado
import javax.inject.Named

/** La release: solo el datáfono que se configure en Gestión › Tarjeta. Sin configurar, la pantalla de cobro es la de siempre. */
@Module
@InstallIn(SingletonComponent::class)
object DatafonoModule {
    @Provides
    @Named(ModoPruebasTarjeta.APP_DE_PRUEBAS)
    fun appDePruebas(): Boolean = false

    @Provides
    fun datafono(configurado: DatafonoConfigurado): ProveedorDatafono = configurado
}
