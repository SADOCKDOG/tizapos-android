package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CadenaFiscalRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.RecuentosRepository
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCadenaFiscal
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.repo.RoomGestionSalaRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomOfertasRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomRecuentosRepository
import es.laterraza.tpv.data.repo.RoomMaestrosStockRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository

/** Une cada puerto de `application/` con su adaptador de Room. La carta de la sala va aparte: `CatalogoModule`. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun transaccion(impl: RoomTransaccion): Transaccion
    @Binds abstract fun cuentas(impl: RoomOrderRepository): OrderRepository
    @Binds abstract fun ventas(impl: RoomSaleRepository): SaleRepository
    @Binds abstract fun emisores(impl: RoomEmisorRepository): EmisorRepository
    @Binds abstract fun cadenaFiscal(impl: RoomCadenaFiscal): CadenaFiscalRepository
    @Binds abstract fun auditoria(impl: RoomAuditLog): AuditLog
    @Binds abstract fun calendario(impl: RoomCalendarioRepository): CalendarioRepository
    @Binds abstract fun agotados(impl: RoomAgotadosRepository): AgotadosRepository
    @Binds abstract fun ofertas(impl: RoomOfertasRepository): OfertasRepository
    @Binds abstract fun ajustes(impl: RoomAjustesRepository): AjustesRepository
    @Binds abstract fun gestionCarta(impl: RoomGestionCartaRepository): GestionCartaRepository
    @Binds abstract fun gestionSala(impl: RoomGestionSalaRepository): GestionSalaRepository
    @Binds abstract fun impresoras(impl: RoomPrinterRepository): PrinterRepository
    @Binds abstract fun trabajos(impl: RoomPrintJobRepository): PrintJobRepository
    @Binds abstract fun turnos(impl: RoomTurnosRepository): TurnosRepository
    @Binds abstract fun cuentasCliente(impl: RoomCuentasClienteRepository): CuentasClienteRepository
    @Binds abstract fun stock(impl: RoomStockRepository): StockRepository
    @Binds abstract fun maestrosStock(impl: RoomMaestrosStockRepository): MaestrosStockRepository
    @Binds abstract fun escandallos(impl: RoomEscandallosRepository): EscandallosRepository
    @Binds abstract fun recuentos(impl: RoomRecuentosRepository): RecuentosRepository
    @Binds abstract fun numerosOperacion(impl: RoomNumerosOperacionRepository): NumerosOperacionRepository
    @Binds abstract fun intentosCobro(impl: RoomIntentosCobroRepository): IntentosCobroRepository
}
