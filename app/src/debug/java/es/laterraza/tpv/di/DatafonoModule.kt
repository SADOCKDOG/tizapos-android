package es.laterraza.tpv.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.BuildConfig
import es.laterraza.tpv.application.tarjeta.CardPaymentPort
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.tarjeta.ProveedorDatafono
import es.laterraza.tpv.data.tarjeta.DatafonoConfigurado
import es.laterraza.tpv.data.tarjeta.SumUpCloudAdapter
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/**
 * La app de pruebas: el datáfono de Gestión › Tarjeta (también el simulado) y, sin él, el lector del sandbox de SumUp si `local.properties` trae las tres claves
 * (`sumup.apiKey`, `sumup.merchantCode`, `sumup.readerId`); si no, sin datáfono.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatafonoModule {
    @Provides
    @Named(ModoPruebasTarjeta.APP_DE_PRUEBAS)
    fun appDePruebas(): Boolean = true

    @Provides
    @Singleton
    fun datafono(configurado: DatafonoConfigurado): ProveedorDatafono {
        val adaptador: CardPaymentPort? =
            if (BuildConfig.SUMUP_API_KEY.isNotEmpty() && BuildConfig.SUMUP_MERCHANT_CODE.isNotEmpty() &&
                BuildConfig.SUMUP_READER_ID.isNotEmpty()
            ) {
                SumUpCloudAdapter(
                    cliente = HttpClient(Android),
                    base = "https://api.sumup.com",
                    apiKey = BuildConfig.SUMUP_API_KEY,
                    comercio = BuildConfig.SUMUP_MERCHANT_CODE,
                    lector = BuildConfig.SUMUP_READER_ID,
                )
            } else {
                null
            }
        return object : ProveedorDatafono {
            override suspend fun datafono(): CardPaymentPort? = configurado.datafono() ?: adaptador
            override fun observarDisponible() = configurado.observarDisponible().map { it || adaptador != null }
        }
    }
}
