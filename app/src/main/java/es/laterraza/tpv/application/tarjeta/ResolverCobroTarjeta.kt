package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.cuenta.numeroOperacionValido
import es.laterraza.tpv.application.cuenta.ponerNumeroOperacion
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.tarjeta.pasarA
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import javax.inject.Inject

/** El intento ya no está pendiente: otro lo resolvió (el datáfono o el encargado). */
const val COBRO_YA_RESUELTO = "Ese cobro ya está resuelto"

/**
 * El encargado mira el datáfono y dice si se cobró un intento que quedó sin resolver (spec §5). Con permiso
 * [Permiso.RESOLVER_COBRO_TARJETA] (el PIN del encargado si hace falta). Solo con el intento pendiente, releído dentro
 * de la transacción: así un cobro nunca cierra dos veces, ni por el datáfono y a mano, ni al revés.
 */
class ResolverCobroTarjeta @Inject constructor(
    private val tx: Transaccion,
    private val intentos: IntentosCobroRepository,
    private val cerrar: CerrarConTarjeta,
    private val numeros: NumerosOperacionRepository,
    private val exigirTurno: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
) {
    /**
     * [cobrado] = true («Sí se cobró»): cierra la cuenta con una venta TARJETA como el cobro aprobado (intento
     * APPROVED/MANUAL), con la caja abierta de hoy, y guarda en `card_op_refs` el [numeroOperacion] del recibo (null =
     * «Sin recibo»). Si la cuenta ya no admite la venta, el intento queda APPROVED sin venta (como un aprobado
     * tardío) y se avisa para devolverlo en el datáfono. [cobrado] = false («No se cobró»): intento FAILED/MANUAL y la
     * cuenta sigue como estaba, libre. Ambos dejan `resueltoPor` y el evento [TipoEvento.COBRO_TARJETA_RESUELTO],
     * todo en una transacción. Un intento que ya no está pendiente → [ErrorCuenta.TransicionInvalida]
     * ([COBRO_YA_RESUELTO]).
     */
    suspend operator fun invoke(intentoId: String, cobrado: Boolean, numeroOperacion: String?, pin: String? = null) {
        val numero = if (cobrado) numeroOperacionValido(numeroOperacion) else null
        val actor = quien.actor()
        if (cobrado) exigirTurno()
        val autorizadoPor = permiso(actor, Permiso.RESOLVER_COBRO_TARJETA, pin)
        tx.ejecutar<Unit> {
            val intento = intentos.intento(intentoId) ?: throw ErrorCuenta.NoEncontrado("el cobro $intentoId")
            if (!intento.pendiente) throw ErrorCuenta.TransicionInvalida(COBRO_YA_RESUELTO)
            val ts = reloj.ahora()
            val venta = if (cobrado) {
                exigirTurno()
                cerrar(intento, actor, ts, ResolucionIntento.MANUAL, null, null, autorizadoPor)?.also {
                    numeros.insertar(ReferenciaOperacion(ids.nuevo(), OrigenCobroTarjeta.SALE, it.id, numero, ts, actor.empleadoId))
                }
            } else {
                intentos.actualizar(
                    intento.pasarA(EstadoIntento.FAILED, ts, resolucion = ResolucionIntento.MANUAL, resueltoPor = autorizadoPor),
                )
                null
            }
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.COBRO_TARJETA_RESUELTO, TipoEntidad.CUENTA, intento.cuentaId,
                    buildMap {
                        put("intentoId", intento.id)
                        put("importe", intento.importe.value.toString())
                        put("resultado", if (cobrado) "cobrado" else "no cobrado")
                        if (cobrado) {
                            if (venta != null) put("ticket", venta.ticket) else put("sinVenta", "true")
                            ponerNumeroOperacion(numero)
                        }
                        if (autorizadoPor != actor.empleadoId) put("autorizadoPor", autorizadoPor)
                    },
                ),
            )
        }
    }
}

/**
 * Los cobros con tarjeta que piden atención en el cierre: [sinResolver] (con el nombre de su mesa) bloquean el
 * cierre; [sinVenta] (aprobados que no dejaron venta) solo se enseñan, para devolverlos en el datáfono.
 */
data class PendientesTarjeta(
    val sinResolver: List<Pair<IntentoCobroTarjeta, String>>,
    val sinVenta: List<IntentoCobroTarjeta>,
)

/** Cómo se llama la mesa de la cuenta en los avisos: su nombre, el de la barra, o «Barra». */
internal fun nombreDeMesa(cuenta: Cuenta?): String = cuenta?.let { it.mesaNombre ?: it.nombre } ?: "Barra"

class PendientesTarjetaDelTurno @Inject constructor(
    private val turnos: TurnosRepository,
    private val intentos: IntentosCobroRepository,
    private val cuentas: OrderRepository,
) {
    /**
     * Los intentos sin resolver (IN_PROGRESS o UNKNOWN, de cualquier turno: el dinero puede estar cobrado) y los
     * aprobados sin venta desde que se abrió el turno abierto (sin turno, ninguno).
     */
    suspend operator fun invoke(): PendientesTarjeta = PendientesTarjeta(
        sinResolver = sinResolver(),
        sinVenta = turnos.abierto()?.let { intentos.aprobadosSinVenta(it.abiertoTs) }.orEmpty(),
    )

    /** Solo los que bloquean el cierre, con su mesa. */
    internal suspend fun sinResolver(): List<Pair<IntentoCobroTarjeta, String>> =
        intentos.pendientes().map { it to nombreDeMesa(cuentas.cuenta(it.cuentaId)) }
}
