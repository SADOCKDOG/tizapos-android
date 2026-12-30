package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.inicio.BaseDemo
import es.laterraza.tpv.application.inicio.CajaSinDatos
import es.laterraza.tpv.application.inicio.FuenteDemo
import es.laterraza.tpv.data.inicio.BaseDemoRoom
import es.laterraza.tpv.data.inicio.CajaSinDatosRoom
import es.laterraza.tpv.data.inicio.FuenteDemoAssets

/** La caja sin estrenar y el bar de ejemplo. */
@Module
@InstallIn(SingletonComponent::class)
abstract class InicioModule {
    @Binds abstract fun sinDatos(impl: CajaSinDatosRoom): CajaSinDatos
    @Binds abstract fun baseDemo(impl: BaseDemoRoom): BaseDemo
    @Binds abstract fun fuenteDemo(impl: FuenteDemoAssets): FuenteDemo
}
