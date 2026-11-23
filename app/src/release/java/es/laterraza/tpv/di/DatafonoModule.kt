package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.tarjeta.ProveedorDatafono

/** La release no lleva datáfono integrado: la pantalla de cobro es la de siempre (spec §3). */
@Module
@InstallIn(SingletonComponent::class)
object DatafonoModule {
    @Provides
    fun datafono(): ProveedorDatafono = ProveedorDatafono { null }
}
