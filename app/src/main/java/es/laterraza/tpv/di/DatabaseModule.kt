package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** La base cifrada. Los repositorios sacan de ella los DAO y las transacciones. */
    @Provides
    @Singleton
    fun base(@ApplicationContext context: Context): PosDatabase = PosDatabase.obtener(context)
}
