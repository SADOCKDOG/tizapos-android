package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.personal.Permiso
import javax.inject.Inject

const val CAJON_SIN_IMPRESORA = "Sin impresora configurada: abre el cajón con la llave"
const val CAJA_SIN_CAJON = "La impresora de caja no tiene cajón"
const val CAJON_NO_ABIERTO = "No se ha podido abrir el cajón: usa la llave"
const val CAJA_NO_RESPONDE = "La impresora de caja no responde: abre el cajón con la llave"

/**
 * Abrir el cajón sin venta pide una caja abierta de hoy y un motivo de la lista ([MotivoCajon]; «Otro», con
 * nota), y deja el evento (con el turno, el motivo y quién lo autorizó) en la auditoría. El encargado lo abre
 * sin más; un camarero, según «Los camareros pueden abrir el cajón sin cobrar», o con el PIN del encargado.
 * Sin impresora de caja, sin cajón en ella o con la caja caída, se avisa antes de pedir el PIN, para no gastar un intento.
 * Devuelve el id del evento, que es el `origenId` del trabajo.
 */
class AbrirCajon @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val trabajos: PrintJobRepository,
    private val salud: SaludImpresoras,
    private val auditoria: AuditLog,
    private val permiso: ExigirPermiso,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    suspend operator fun invoke(motivo: MotivoCajon, nota: String?, pin: String?): String {
        val actor = quien.actor()
        // Antes que nada y antes del PIN: sin nota con «Otro» o sin caja abierta no se abre el cajón ni se gasta un intento.
        val notaLimpia = nota?.trim()?.takeIf { it.isNotEmpty() }
        if (motivo.pideNota && notaLimpia == null) throw ErrorCaja.NotaNecesaria()
        val turno = exigir()
        val caja = impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(CAJON_SIN_IMPRESORA)
        if (!caja.tieneCajon) throw ErrorCuenta.TransicionInvalida(CAJA_SIN_CAJON)
        // §6.4: sin respuesta, el cajón no se abriría; mejor la llave que esperar a un cajón que no se abrirá.
        if (caja.id in salud.caidas()) throw ErrorCuenta.TransicionInvalida(CAJA_NO_RESPONDE)
        val autorizadoPor = permiso(actor, Permiso.CAJON_SIN_COBRO, pin)
        return tx.ejecutar {
            val ts = reloj.ahora()
            val ev = nuevoEvento(
                ids, ts, actor, TipoEvento.CAJON_ABIERTO, TipoEntidad.CAJON, "cajon",
                buildMap {
                    put("autorizadoPor", autorizadoPor)
                    put("turnoId", turno.id)
                    put("motivoCajon", motivo.name)
                    notaLimpia?.let { put("nota", it) }
                },
                motivo = motivo.texto,
            )
            auditoria.registrar(ev)
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, ev.id, ts, actor.empleadoId)))
            ev.id
        }
    }
}
