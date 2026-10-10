package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion

/** Une cada puerto de `application/` con su adaptador de Room. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun transaccion(impl: RoomTransaccion): Transaccion
    @Binds abstract fun catalogo(impl: RoomCatalogRepository): CatalogRepository
    @Binds abstract fun cuentas(impl: RoomOrderRepository): OrderRepository
    @Binds abstract fun ventas(impl: RoomSaleRepository): SaleRepository
    @Binds abstract fun auditoria(impl: RoomAuditLog): AuditLog
}
