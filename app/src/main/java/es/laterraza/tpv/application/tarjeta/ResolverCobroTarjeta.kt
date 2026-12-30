package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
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

/** El `charge` del intento sigue esperando al datáfono: el cliente aún puede pagar, no se resuelve a mano. */
const val DATAFONO_ESPERANDO = "El datáfono aún está esperando este cobro"

/** Se perdió la comunicación hace poco: el cliente puede estar aún con la tarjeta y el banco aprobar después. */
const val COBRO_AUN_POSIBLE =
    "Aún es pronto: el datáfono puede estar terminando este cobro. Espera 3 minutos desde que se empezó y míralo otra vez"

/**
 * El encargado mira el datáfono y dice si se cobró un intento que quedó sin resolver (spec §5). Con permiso
 * [Permiso.RESOLVER_COBRO_TARJETA] (el PIN del encargado si hace falta). Solo con el intento pendiente, releído dentro
 * de la transacción: así un cobro nunca cierra dos veces, ni por el datáfono y a mano, ni al revés. Tampoco uno cuyo
 * cobro aún espera al datáfono en este proceso ([EsperasDatafono]): el cliente podría pagar justo después y se
 * cobraría dos veces. Un IN_PROGRESS que ya no espera (se quedó colgado) sí se resuelve.
 */
class ResolverCobroTarjeta @Inject constructor(
    private val tx: Transaccion,
    private val intentos: IntentosCobroRepository,
    private val cerrar: CerrarConTarjeta,
    private val numeros: NumerosOperacionRepository,
    private val esperas: EsperasDatafono,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
) {
    /**
     * [cobrado] = true («Sí se cobró»): cierra la cuenta con una venta TARJETA como el cobro aprobado (intento
     * APPROVED/MANUAL), con la caja abierta (como el aprobado del datáfono: puede ser de otro día, para poder
     * cerrarla), y guarda en `card_op_refs` el [numeroOperacion] del recibo (null = «Sin recibo»). Si la cuenta ya no admite la venta, el intento queda APPROVED sin venta (como un aprobado
     * tardío) y se avisa para devolverlo en el datáfono. [cobrado] = false («No se cobró»): intento FAILED/MANUAL y la
     * cuenta sigue como estaba, libre. Ambos dejan `resueltoPor` y el evento [TipoEvento.COBRO_TARJETA_RESUELTO],
     * todo en una transacción. Un intento que ya no está pendiente → [ErrorCuenta.TransicionInvalida]
     * ([COBRO_YA_RESUELTO]); uno que el datáfono aún espera → [ErrorCuenta.TransicionInvalida] ([DATAFONO_ESPERANDO]).
     * Sin caja abierta, «Sí se cobró» deja el intento aprobado sin venta, como el aprobado del datáfono.
     */
    suspend operator fun invoke(intentoId: String, cobrado: Boolean, numeroOperacion: String?, pin: String? = null) {
        val numero = if (cobrado) numeroOperacionValido(numeroOperacion) else null
        val actor = quien.actor()
        val autorizadoPor = permiso(actor, Permiso.RESOLVER_COBRO_TARJETA, pin)
        tx.ejecutar<Unit> {
            val intento = intentos.intento(intentoId) ?: throw ErrorCuenta.NoEncontrado("el cobro $intentoId")
            if (!intento.pendiente) throw ErrorCuenta.TransicionInvalida(COBRO_YA_RESUELTO)
            if (intento.id in esperas) throw ErrorCuenta.TransicionInvalida(DATAFONO_ESPERANDO)
            val ts = reloj.ahora()
            if (!cobrado && ts - intento.creadoTs in 0 until intento.proveedor.vidaCobroMs) {
                throw ErrorCuenta.TransicionInvalida(COBRO_AUN_POSIBLE)
            }
            val venta = if (cobrado) {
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
 * cierre; [sinVenta] (aprobados que no dejaron venta) solo se enseñan, para devolverlos en el datáfono. [esperando]:
 * los ids de [sinResolver] cuyo cobro aún espera al datáfono (no se resuelven a mano; bloquean igual).
 */
data class PendientesTarjeta(
    val sinResolver: List<Pair<IntentoCobroTarjeta, String>>,
    val sinVenta: List<IntentoCobroTarjeta>,
    val esperando: Set<String> = emptySet(),
)

/** Cómo se llama la mesa de la cuenta en los avisos: su nombre, el de la barra, o «Barra». */
internal fun nombreDeMesa(cuenta: Cuenta?): String = cuenta?.let { it.mesaNombre ?: it.nombre } ?: "Barra"

class PendientesTarjetaDelTurno @Inject constructor(
    private val turnos: TurnosRepository,
    private val intentos: IntentosCobroRepository,
    private val cuentas: OrderRepository,
    private val esperas: EsperasDatafono,
    private val auditoria: AuditLog,
) {
    /**
     * Los intentos sin resolver (IN_PROGRESS o UNKNOWN, de cualquier turno: el dinero puede estar cobrado), cuáles
     * de ellos aún esperan al datáfono, y los cobrados sin venta desde que se abrió el turno abierto (sin turno,
     * ninguno): los aprobados sin venta y los «No se cobró» que el datáfono aprobó después (su evento
     * [TipoEvento.COBRO_TARJETA_SIN_VENTA]; el intento no cambia).
     */
    suspend operator fun invoke(): PendientesTarjeta {
        val sinResolver = sinResolver()
        val sinVenta = turnos.abierto()?.let { t ->
            (intentos.aprobadosSinVenta(t.abiertoTs) + aprobadosTrasNoCobrado(t.abiertoTs)).sortedBy { it.actualizadoTs }
        }.orEmpty()
        return PendientesTarjeta(sinResolver, sinVenta, sinResolver.map { it.first.id }.filter { it in esperas }.toSet())
    }

    /** Los «No se cobró» desde [desdeTs] con un aprobado tardío del datáfono, según su evento sin venta. */
    private suspend fun aprobadosTrasNoCobrado(desdeTs: Long): List<IntentoCobroTarjeta> =
        intentos.noCobradosAMano(desdeTs).filter { i ->
            auditoria.eventosDe(TipoEntidad.CUENTA, i.cuentaId).any {
                it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA && it.datos["intentoId"] == i.id
            }
        }

    private suspend fun sinResolver(): List<Pair<IntentoCobroTarjeta, String>> = cobrosSinResolver(intentos, cuentas)
}

/** Los cobros con tarjeta que bloquean el cierre (IN_PROGRESS o UNKNOWN, también los que aún esperan), con su mesa. */
internal suspend fun cobrosSinResolver(
    intentos: IntentosCobroRepository,
    cuentas: OrderRepository,
): List<Pair<IntentoCobroTarjeta, String>> = intentos.pendientes().map { it to nombreDeMesa(cuentas.cuenta(it.cuentaId)) }
