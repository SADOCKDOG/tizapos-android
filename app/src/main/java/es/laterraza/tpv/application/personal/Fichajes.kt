package es.laterraza.tpv.application.personal

import es.laterraza.tpv.domain.personal.Tramo
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Los tramos de trabajo, en la tabla `work_periods`, como versiones. Nunca se borran. */
interface TramosRepository {
    suspend fun insertar(t: Tramo)

    /** Única escritura sobre un tramo abierto: su salida. */
    suspend fun cerrar(id: String, salida: Long)

    /** Marca una versión como sustituida al insertar la siguiente. */
    suspend fun marcarSustituido(id: String)
    suspend fun tramo(id: String): Tramo?

    /** El tramo vigente y abierto de [empleadoId], el más reciente, o null. */
    suspend fun abierto(empleadoId: String): Tramo?

    /** Versiones vigentes (no sustituidas) de [empleadoId] (o de todos si es null) entre jornadas, ambas incluidas. */
    suspend fun vigentes(empleadoId: String?, desde: LocalDate, hasta: LocalDate): List<Tramo>

    /** Todas las versiones de un tramo, de la original a la vigente. */
    suspend fun historial(id: String): List<Tramo>
    suspend fun ultimoTs(): Long?
    fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>>
}
