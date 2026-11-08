package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.finDeAgotado
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.time.ZoneId
import javax.inject.Inject

/** Con la sesión del encargado, siempre; sin ella, si el encargado lo permite a los camareros. */
suspend fun puedeMarcarAgotado(sesion: SesionEncargado, ajustes: AjustesRepository): Boolean =
    sesion.activa() || ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO) == "1"

/**
 * Con [por] (una orden del móvil o la cuenta de la tablet) decide el rol de ese empleado y la sesión de Gestión no
 * cuenta; sin él (desde Gestión), la sesión del encargado.
 */
private suspend fun exigirPermisoAgotado(sesion: SesionEncargado, ajustes: AjustesRepository, por: Actor?, esEncargado: Boolean) {
    val puede = if (por == null) puedeMarcarAgotado(sesion, ajustes)
    else esEncargado || ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO) == "1"
    if (!puede) throw ErrorCuenta.SinPermiso("marcar agotados")
}

/** Marca un plato agotado hasta las 6:00 siguientes. Si ya lo está, no hace nada. */
class MarcarAgotado @Inject constructor(
    private val tx: Transaccion,
    private val agotados: AgotadosRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val zona: ZoneId,
) {
    suspend operator fun invoke(productoId: String, nombre: String, por: Actor? = null, esEncargado: Boolean = false): Unit = tx.ejecutar {
        exigirPermisoAgotado(sesion, ajustes, por, esEncargado)
        val ahora = reloj.ahora()
        if (agotados.vigente(productoId, ahora) != null) return@ejecutar
        val actor = por ?: sesion.actor()
        val a = Agotado(ids.nuevo(), productoId, ahora, finDeAgotado(ahora, zona), actor.empleadoId)
        agotados.marcar(a)
        auditoria.registrar(
            nuevoEvento(ids, ahora, actor, TipoEvento.AGOTADO_MARCADO, TipoEntidad.PRODUCTO, productoId,
                mapOf("producto" to nombre, "hasta" to a.hasta.toString())),
        )
    }
}

/** «Ya hay otra vez»: cierra el agotado vigente con la hora y quién lo hizo. */
class QuitarAgotado @Inject constructor(
    private val tx: Transaccion,
    private val agotados: AgotadosRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, nombre: String, por: Actor? = null, esEncargado: Boolean = false): Unit = tx.ejecutar {
        exigirPermisoAgotado(sesion, ajustes, por, esEncargado)
        val ahora = reloj.ahora()
        val a = agotados.vigente(productoId, ahora) ?: return@ejecutar
        val actor = por ?: sesion.actor()
        agotados.quitar(a.id, ahora, actor.empleadoId)
        auditoria.registrar(
            nuevoEvento(ids, ahora, actor, TipoEvento.AGOTADO_QUITADO, TipoEntidad.PRODUCTO, productoId,
                mapOf("producto" to nombre, "marcadoPor" to a.marcadoPor)),
        )
    }
}
