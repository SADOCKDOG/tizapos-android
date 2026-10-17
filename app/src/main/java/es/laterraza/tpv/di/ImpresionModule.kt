package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.data.impresion.EscPosCodificador
import es.laterraza.tpv.data.impresion.EscPosTcpAdapter

/** Une los puertos de impresión con ESC/POS por TCP. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ImpresionModule {
    @Binds abstract fun impresora(impl: EscPosTcpAdapter): PrinterPort
    @Binds abstract fun codificador(impl: EscPosCodificador): CodificadorImpresion
}
