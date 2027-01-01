package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.SIN_COSTES
import es.laterraza.tpv.application.inventario.CatalogoConCostes
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import javax.inject.Named

/**
 * La carta de la sala: la de Room con el coste de los formatos con escandallo ya calculado. Todo el que pide
 * `CatalogRepository` a secas recibe esta, así que ninguna línea nueva fotografía el coste manual de un formato con
 * escandallo.
 */
@Module
@InstallIn(SingletonComponent::class)
object CatalogoModule {
    @Provides
    fun catalogo(room: RoomCatalogRepository, escandallos: EscandallosRepository, stock: StockRepository): CatalogRepository =
        CatalogoConCostes(room, escandallos, stock)

    @Provides
    @Named(SIN_COSTES)
    fun sinCostes(room: RoomCatalogRepository): CatalogRepository = room
}
