package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.data.seed.SemillaInicial

@Module
@InstallIn(SingletonComponent::class)
abstract class SemillaModule {
    @Binds
    abstract fun semilla(impl: SemillaDebug): SemillaInicial
}
