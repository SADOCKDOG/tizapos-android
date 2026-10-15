package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.emisor.erroresEmisor
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

private const val QUE = "cambiar los datos del bar"

/** Los datos del bar vigentes, o null si aún no se han escrito. */
class ConsultarEmisor @Inject constructor(private val emisores: EmisorRepository) {
    operator fun invoke(): Flow<Emisor?> = emisores.observar()
}

class GuardarEmisor @Inject constructor(
    private val tx: Transaccion,
    private val emisores: EmisorRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /** Guarda una versión nueva si cambia algo. Devuelve false si no había cambios. */
    suspend operator fun invoke(borrador: BorradorEmisor): Boolean = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val errores = erroresEmisor(borrador)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val antes = emisores.vigente()
        if (antes?.borrador() == borrador.normalizado()) return@ejecutar false
        // La vigente es la de mayor ts: aunque el reloj se atrase, la nueva va detrás.
        val ts = maxOf(reloj.ahora(), antes?.ts?.plus(1) ?: Long.MIN_VALUE)
        val actor = sesion.actor()
        val nuevo = borrador.aEmisor(ids.nuevo(), ts, actor.empleadoId)
        emisores.insertar(nuevo)
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.EMISOR_CAMBIADO, TipoEntidad.EMISOR, nuevo.id,
                mapOf("nombre" to nuevo.titular, "antes" to (antes?.resumen() ?: ""), "despues" to nuevo.resumen()),
            ),
        )
        true
    }
}
