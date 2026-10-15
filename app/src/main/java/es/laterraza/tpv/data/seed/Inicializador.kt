package es.laterraza.tpv.data.seed

import androidx.room.withTransaction
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject

/** Carta y sala de partida. En debug es la de ejemplo; en release, la del fichero de carta. */
interface SemillaInicial {
    suspend fun cargar(db: PosDatabase)
}

/** Sin carta ni sala: para las pruebas que no la necesitan. */
class SemillaVacia @Inject constructor() : SemillaInicial {
    override suspend fun cargar(db: PosDatabase) = Unit
}

/** Se llama en cada arranque, antes de enseñar la sala. */
class Inicializador @Inject constructor(
    private val db: PosDatabase,
    private val semilla: SemillaInicial,
) {
    suspend fun asegurarDatos(): Unit = db.withTransaction {
        DatosDeReferencia.cargar(db)
        // Solo la primera vez: en cuanto hay un producto o una zona con mesas (aunque esté
        // dada de baja), la carta y la sala son del bar.
        val catalogo = db.catalog()
        val salaMontada = catalogo.allAreas().any { it.hasTables }
        if (catalogo.countProducts() == 0 && !salaMontada) semilla.cargar(db)
        DatosDeReferencia.asegurarBarra(db)
    }
}
