package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscalActual
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.application.fiscal.TareaFiscal
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.ui.core.gestion.SeccionEnvios

/** La caja real: siempre en ENSAYO y sin forma de enviar nada. El cliente de la AEAT no está en esta app. */
@Module
@InstallIn(SingletonComponent::class)
object FiscalEnvironmentModule {
    @Provides
    fun modo(): ModoFiscalActual = ModoFiscalActual { ModoFiscal.ENSAYO }

    @Provides
    fun aeat(): AeatPort = AeatPortDeshabilitado

    /** No hay nada que enviar: la caja real ni arranca el procesador. */
    @Provides
    fun tarea() = TareaFiscal { }

    @Provides
    fun seccionEnvios(): SeccionEnvios = SeccionEnvios.Ninguna

    /** Las de siempre, con su registro de ensayo. */
    @Provides
    fun ventas(room: RoomSaleRepository): SaleRepository = room
}

internal object AeatPortDeshabilitado : AeatPort {
    override suspend fun registrar(lote: LoteFiscal) = ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)

    override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat) =
        ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)
}
