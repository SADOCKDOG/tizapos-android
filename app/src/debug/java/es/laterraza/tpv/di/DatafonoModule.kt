package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.tarjeta.ProveedorDatafono

/** La app de pruebas: de momento sin datáfono; el adaptador del sandbox de SumUp llega con su entrega. */
@Module
@InstallIn(SingletonComponent::class)
object DatafonoModule {
    @Provides
    fun datafono(): ProveedorDatafono = ProveedorDatafono { null }
}
