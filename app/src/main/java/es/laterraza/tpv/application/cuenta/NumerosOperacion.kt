package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.normalizarNumeroOperacion
import es.laterraza.tpv.domain.venta.numeroVigente
import javax.inject.Inject

/** Los números de operación de los cobros con tarjeta manual. Solo se añaden filas: nunca se cambian ni se borran. */
interface NumerosOperacionRepository {
    suspend fun insertar(r: ReferenciaOperacion)

    /** Las filas de un cobro, de la más antigua a la más reciente. */
    suspend fun de(origen: OrigenCobroTarjeta, origenId: String): List<ReferenciaOperacion>

    /** Las filas de varios cobros del mismo origen, agrupadas por id; los que no tienen filas no salen. */
    suspend fun deVarios(origen: OrigenCobroTarjeta, ids: Collection<String>): Map<String, List<ReferenciaOperacion>>
}

const val NUMERO_OPERACION_NO_VALIDO = "Número de operación no válido"
const val YA_TIENE_NUMERO_OPERACION = "Ese cobro ya tiene número de operación"

/** El número tal como se guarda (sin espacios), null para «Sin recibo»; uno que no vale lanza [ErrorCuenta.TransicionInvalida]. */
internal fun numeroOperacionValido(texto: String?): String? =
    texto?.let { normalizarNumeroOperacion(it) ?: throw ErrorCuenta.TransicionInvalida(NUMERO_OPERACION_NO_VALIDO) }

/** En el evento del cobro: el número, o que se cobró sin recibo. */
internal fun MutableMap<String, String>.ponerNumeroOperacion(numero: String?) {
    if (numero != null) put("numeroOperacion", numero) else put("sinRecibo", "true")
}

/**
 * Un cobro con tarjeta manual del turno: una venta ([OrigenCobroTarjeta.SALE]) o un pago de fiado
 * ([OrigenCobroTarjeta.FIADO_PAYMENT]). [etiqueta] es el ticket («T-000123») o «Fiado <nombre del cliente>».
 * [numero] es el vigente; null es «Sin recibo».
 */
data class CobroConTarjeta(
    val origen: OrigenCobroTarjeta,
    val origenId: String,
    val ts: Long,
    val etiqueta: String,
    val importe: Cents,
    val numero: String?,
)

/** Los cobros con tarjeta manual de un turno, para cuadrar con el cierre del datáfono (spec §4). */
data class CobrosDelTurno(val cobros: List<CobroConTarjeta>) {
    /** Cuántos cobros: lo que se compara con el número de operaciones del datáfono. */
    val numero: Int get() = cobros.size

    /** Su total: lo que se compara con el total del datáfono. */
    val total: Cents get() = cobros.fold(Cents.ZERO) { a, c -> a + c.importe }

    /** Los que siguen sin número de operación. */
    val sinNumero: Int get() = cobros.count { it.numero == null }
}

/**
 * Las ventas con [MetodoPago.TARJETA_MANUAL] o [MetodoPago.TARJETA] (integrada) y los pagos de fiado con tarjeta manual
 * de un turno, cada uno con su número. El de una venta integrada cobrada por el datáfono es el código de su operación;
 * el de una resuelta a mano, su número vigente en `card_op_refs`. Un cobro sin ninguna fila (anterior a la versión 16)
 * cuenta como «Sin recibo».
 */
class CobrosConTarjeta @Inject constructor(
    private val turnos: TurnosRepository,
    private val ventas: SaleRepository,
    private val clientes: CuentasClienteRepository,
    private val numeros: NumerosOperacionRepository,
    private val intentos: IntentosCobroRepository,
) {
    /** Los del turno abierto (aunque sea de otra jornada: el cierre lo usa para desbloquear); sin turno, [ErrorCaja.CajaCerrada]. */
    suspend operator fun invoke(): CobrosDelTurno = deTurno((turnos.abierto() ?: throw ErrorCaja.CajaCerrada()).id)

    /** Los «Sin recibo» primero; después, todos por hora. */
    suspend fun deTurno(turnoId: String): CobrosDelTurno {
        val delTurno = ventas.ventasDelTurno(turnoId).filter {
            it.pago.metodo == MetodoPago.TARJETA_MANUAL || it.pago.metodo == MetodoPago.TARJETA
        }
        val pagos = clientes.pagosDelTurno(turnoId).filter { it.formaPago == MetodoPago.TARJETA_MANUAL }
        val deVentas = numeros.deVarios(OrigenCobroTarjeta.SALE, delTurno.map { it.id })
        val dePagos = numeros.deVarios(OrigenCobroTarjeta.FIADO_PAYMENT, pagos.map { it.id })
        val integrados = intentos.deVentas(delTurno.filter { it.pago.metodo == MetodoPago.TARJETA }.map { it.id })
        val nombres = pagos.map { it.clienteId }.distinct().associateWith { clientes.cliente(it)?.nombre ?: it }
        val cobros = delTurno.map { v ->
            val intento = integrados[v.id]
            // Del datáfono: su código. A mano (o sin intento): el número vigente que escribió el encargado.
            val numero = if (intento?.resolucion == ResolucionIntento.AUTO) intento.codigoTransaccion
            else numeroVigente(deVentas[v.id].orEmpty())
            CobroConTarjeta(OrigenCobroTarjeta.SALE, v.id, v.ts, v.ticket, v.total, numero)
        } + pagos.map { p ->
            CobroConTarjeta(
                OrigenCobroTarjeta.FIADO_PAYMENT, p.id, p.ts, "Fiado ${nombres[p.clienteId]}", p.importe,
                numeroVigente(dePagos[p.id].orEmpty()),
            )
        }
        return CobrosDelTurno(cobros.sortedWith(compareBy<CobroConTarjeta>({ it.numero != null }, { it.ts }, { it.origenId })))
    }
}

/**
 * «Añadir nº» en el cierre: completa el número de operación de un cobro con tarjeta manual (o integrado resuelto a mano)
 * que quedó «Sin recibo» (spec §4 y §6). Un número ya puesto no se cambia. Lo puede hacer quien tenga el permiso `COBRAR` sin PIN: a mitad del
 * cierre no se pide. La fila y su evento van en una sola transacción.
 */
class AnadirNumeroOperacion @Inject constructor(
    private val tx: Transaccion,
    private val ventas: SaleRepository,
    private val clientes: CuentasClienteRepository,
    private val numeros: NumerosOperacionRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val intentos: IntentosCobroRepository,
) {
    suspend operator fun invoke(origen: OrigenCobroTarjeta, origenId: String, numero: String) {
        val actor = quien.actor()
        permiso.sinPin(actor, Permiso.COBRAR) ?: throw ErrorCuenta.SinPermiso("añadir el número de operación")
        val normalizado = numeroOperacionValido(numero)!!
        tx.ejecutar {
            // De qué cobro se trata y a quién va el evento: la venta, o el cliente del pago con su movimiento.
            val (tipoEntidad, entidadId, datos) = when (origen) {
                OrigenCobroTarjeta.SALE -> {
                    val venta = ventas.venta(origenId) ?: throw ErrorCuenta.NoEncontrado("el cobro $origenId")
                    // La integrada solo si la resolvió el encargado a mano; la del datáfono ya trae su código.
                    val aMano = venta.pago.metodo == MetodoPago.TARJETA &&
                        intentos.deVentas(listOf(venta.id))[venta.id]?.resolucion == ResolucionIntento.MANUAL
                    if (venta.pago.metodo != MetodoPago.TARJETA_MANUAL && !aMano) throw ErrorCuenta.TransicionInvalida(NO_ES_TARJETA_MANUAL)
                    Triple(TipoEntidad.VENTA, venta.id, mapOf("ticket" to venta.ticket))
                }
                OrigenCobroTarjeta.FIADO_PAYMENT -> {
                    val pago = clientes.movimiento(origenId)?.takeIf { it.tipo == TipoMovimientoFiado.PAGO }
                        ?: throw ErrorCuenta.NoEncontrado("el cobro $origenId")
                    if (pago.formaPago != MetodoPago.TARJETA_MANUAL) throw ErrorCuenta.TransicionInvalida(NO_ES_TARJETA_MANUAL)
                    Triple(TipoEntidad.CLIENTE, pago.clienteId, mapOf("movimientoId" to pago.id))
                }
            }
            // Dentro de la transacción: si dos lo completan a la vez, gana el primero.
            if (numeroVigente(numeros.de(origen, origenId)) != null) throw ErrorCuenta.TransicionInvalida(YA_TIENE_NUMERO_OPERACION)
            val ts = reloj.ahora()
            numeros.insertar(ReferenciaOperacion(ids.nuevo(), origen, origenId, normalizado, ts, actor.empleadoId))
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.NUMERO_OPERACION_ANADIDO, tipoEntidad, entidadId,
                    datos + ("numeroOperacion" to normalizado),
                ),
            )
        }
    }

    private companion object {
        const val NO_ES_TARJETA_MANUAL = "Ese cobro no es con tarjeta (manual)"
    }
}
