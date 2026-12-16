package es.laterraza.tpv.di

import android.content.Context
import android.security.KeyChain
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.ModoFiscalActual
import es.laterraza.tpv.application.fiscal.ProcesadorFiscal
import es.laterraza.tpv.application.fiscal.TareaFiscal
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.fiscal.AeatPortDePruebas
import es.laterraza.tpv.data.fiscal.AeatPortFalso
import es.laterraza.tpv.data.fiscal.AeatXmlValidator
import es.laterraza.tpv.data.fiscal.EnviosDePruebas
import es.laterraza.tpv.data.fiscal.ModoFiscalDePruebas
import es.laterraza.tpv.data.fiscal.PerfilFiscal
import es.laterraza.tpv.data.fiscal.SesionAeatPruebas
import es.laterraza.tpv.data.fiscal.TareaFiscalDePruebas
import es.laterraza.tpv.data.fiscal.VentasFiscales
import es.laterraza.tpv.data.fiscal.aeat.AeatSoapClient
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.data.fiscal.aeat.AndroidKeyChainCertificateProvider
import es.laterraza.tpv.data.repo.RoomFiscalDeliveryRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.ui.core.gestion.SeccionEnvios
import java.time.ZoneId
import javax.inject.Singleton

/**
 * Lo fiscal de la app de pruebas. Recién instalada está en ENSAYO y con la AEAT de mentira: para emitir facturas hay
 * que activar el perfil sintético, y para salir a la red, además, abrir una sesión.
 */
@Module
@InstallIn(SingletonComponent::class)
object FiscalEnvironmentModule {
    @Provides
    @Singleton
    fun modoDePruebas(@ApplicationContext contexto: Context) =
        ModoFiscalDePruebas(contexto.getSharedPreferences(ModoFiscalDePruebas.PREFERENCIAS, Context.MODE_PRIVATE))

    @Provides
    fun modo(dePruebas: ModoFiscalDePruebas): ModoFiscalActual = dePruebas

    @Provides
    @Singleton
    fun sesion() = SesionAeatPruebas()

    @Provides
    @Singleton
    fun certificado(@ApplicationContext contexto: Context) = AndroidKeyChainCertificateProvider(contexto)

    @Provides
    @Singleton
    fun aeat(sesion: SesionAeatPruebas, certificado: AndroidKeyChainCertificateProvider): AeatPort =
        AeatPortDePruebas(sesion, AeatPortFalso()) { AeatSoapClient.pruebas(certificado) }

    @Provides
    @Singleton
    fun procesador(entrega: RoomFiscalDeliveryRepository, aeat: AeatPort, modo: ModoFiscalActual, reloj: Clock) =
        ProcesadorFiscal(entrega, aeat, AeatXmlBuilder::construirPeticionRemision, modo, reloj)

    @Provides
    fun tarea(procesador: ProcesadorFiscal, modo: ModoFiscalDePruebas, validador: Lazy<AeatXmlValidator>): TareaFiscal =
        TareaFiscalDePruebas(modo.perfil, { validador.get() }, procesador)

    /** Crearlo compila los esquemas, que tarda: se pide siempre con [Lazy]. */
    @Provides
    @Singleton
    fun validador(@ApplicationContext contexto: Context) = AeatXmlValidator(contexto.assets)

    @Provides
    @Singleton
    fun seccionEnvios(
        modo: ModoFiscalDePruebas,
        sesion: SesionAeatPruebas,
        certificado: AndroidKeyChainCertificateProvider,
        entrega: RoomFiscalDeliveryRepository,
        guardarEmisor: GuardarEmisor,
        reloj: Clock,
        zona: ZoneId,
    ): SeccionEnvios =
        EnviosDePruebas(modo, sesion, certificado, entrega, guardarEmisor, reloj, zona) { actividad, alElegir ->
            // El selector es de Android: enseña los certificados instalados y contesta con el nombre del elegido.
            KeyChain.choosePrivateKeyAlias(actividad, alElegir, null, null, null, -1, null)
        }

    @Provides
    @Singleton
    fun ventas(
        room: RoomSaleRepository,
        db: PosDatabase,
        emisores: EmisorRepository,
        modo: ModoFiscalActual,
        reloj: Clock,
        validador: Lazy<AeatXmlValidator>,
    ): SaleRepository =
        VentasFiscales(room, db, emisores, modo, PerfilFiscal.SINTETICO, reloj) { validador.get().validar(it).valido }
}
