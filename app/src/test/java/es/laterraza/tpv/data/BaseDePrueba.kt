package es.laterraza.tpv.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.db.PosDatabase

/**
 * Base Room en memoria y **sin SQLCipher**: lo que se prueba es el esquema y las
 * consultas, no el cifrado, que ya cubre PassphraseManager en el dispositivo.
 */
fun baseEnMemoria(): PosDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        PosDatabase::class.java,
    ).build()
