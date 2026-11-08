package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.personal.CodificadorPin
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.application.personal.TramosRepository
import es.laterraza.tpv.data.descargas.GuardarDescargaMediaStore
import es.laterraza.tpv.data.personal.CodificadorPinPbkdf2
import es.laterraza.tpv.data.repo.RoomDispositivosRepository
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.data.repo.RoomTramosRepository

/** Empleados y su PIN (fase 3); tramos de trabajo (fase 4). */
@Module
@InstallIn(SingletonComponent::class)
abstract class PersonalModule {
    @Binds abstract fun empleados(impl: RoomEmpleadosRepository): EmpleadosRepository
    @Binds abstract fun codificadorPin(impl: CodificadorPinPbkdf2): CodificadorPin
    @Binds abstract fun dispositivos(impl: RoomDispositivosRepository): DispositivosRepository
    @Binds abstract fun tramos(impl: RoomTramosRepository): TramosRepository
    @Binds abstract fun descargas(impl: GuardarDescargaMediaStore): GuardarDescarga
}
