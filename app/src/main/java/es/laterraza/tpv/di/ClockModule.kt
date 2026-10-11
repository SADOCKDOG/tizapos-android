package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.IdsAleatorios
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.cuenta.Actor
import java.time.ZoneId
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ClockModule {
    @Binds abstract fun reloj(impl: RelojDelSistema): Clock
    @Binds abstract fun ids(impl: IdsAleatorios): IdGenerator

    companion object {
        /** Fase 1: quien opera es siempre el encargado, en la tablet de barra. */
        @Provides
        fun actor(): Actor = Actor(DatosDeReferencia.ENCARGADO_ID, DatosDeReferencia.DISPOSITIVO_CORE)

        @Provides
        fun zona(): ZoneId = RelojDelSistema.ZONA_BAR

        @Provides
        @Singleton
        fun sesion(reloj: Clock, actor: Actor): SesionEncargado = SesionEncargado(reloj, actor)
    }
}
