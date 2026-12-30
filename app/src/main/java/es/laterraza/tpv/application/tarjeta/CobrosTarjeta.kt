package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.cuenta.cerrarConVenta
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.domain.MARCA
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.tarjeta.pasarA
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** La cuenta tiene un intento de cobro con tarjeta sin resolver (spec §4.1). */
const val COBRO_TARJETA_EN_CURSO = "Hay un cobro con tarjeta en curso en esta cuenta"

/** Sin datáfono no hay cobro integrado (la pantalla ni enseña el botón). */
const val SIN_DATAFONO = "No hay datáfono"

const val DATAFONO_CAMBIADO = "El datáfono se acaba de cambiar en Gestión. Vuelve a cobrar"

/**
 * Los intentos cuyo `charge` sigue esperando al datáfono en este proceso. Uno solo para la app: lo comparten el cobro
 * ([CobrosTarjeta]), la resolución a mano ([ResolverCobroTarjeta]) y el aviso del cierre ([PendientesTarjetaDelTurno]),
 * para no resolver a mano un cobro que el cliente aún puede pagar en el datáfono.
 */
@Singleton
class EsperasDatafono @Inject constructor() {
    private val ids: MutableSet<String> = ConcurrentHashMap.newKeySet()

    internal fun empieza(intentoId: String) {
        ids += intentoId
    }

    internal fun acaba(intentoId: String) {
        ids -= intentoId
    }

    operator fun contains(intentoId: String): Boolean = intentoId in ids
}

/**
 * Dentro de la transacción del llamador: si la cuenta tiene un intento pendiente (IN_PROGRESS o UNKNOWN), lanza
 * [ErrorCuenta.TransicionInvalida] con [COBRO_TARJETA_EN_CURSO]. Así el importe cobrado es siempre el total de la
 * cuenta al cerrarla. Por la red viaja como el conflicto de siempre: no cambia `PROTOCOLO_LAN`.
 */
class ExigirSinCobroTarjeta @Inject constructor(private val intentos: IntentosCobroRepository) {
    suspend operator fun invoke(cuentaId: String) {
        if (intentos.pendienteDeCuenta(cuentaId) != null) throw ErrorCuenta.TransicionInvalida(COBRO_TARJETA_EN_CURSO)
    }
}

/**
 * Lo que pasa cuando un cobro con tarjeta se da por cobrado, lo diga el datáfono (AUTO) o el encargado que lo ha
 * mirado (MANUAL). Va dentro de la transacción del llamador, que ya ha releído [IntentoCobroTarjeta] y sabe que sigue
 * pendiente. No pasa por [ExigirSinCobroTarjeta]: el propio intento es el pendiente.
 */
class CerrarConTarjeta @Inject constructor(
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val turnos: TurnosRepository,
    private val descontar: DescontarVenta,
    private val intentos: IntentosCobroRepository,
    private val auditoria: AuditLog,
    private val ids: IdGenerator,
) {
    /**
     * Si la cuenta sigue abierta, en la versión y con el importe del intento, y hay caja abierta: la cierra con una
     * venta [MetodoPago.TARJETA] por el total (en el turno abierto), encola su ticket (sin cajón), deja el intento
     * APPROVED con [resolucion], la venta, [codigoTransaccion] y [referenciaProveedor], y el evento
     * [TipoEvento.COBRO_TARJETA]. Devuelve la venta.
     *
     * Si no (spec §4.2): no crea venta ni toca la cuenta; deja el intento APPROVED sin venta y el evento
     * [TipoEvento.COBRO_TARJETA_SIN_VENTA], para devolverlo en el datáfono. Devuelve null.
     *
     * [actor] firma la venta y el evento; [resueltoPor], el empleado que lo resolvió a mano (null si fue el datáfono).
     */
    internal suspend operator fun invoke(
        intento: IntentoCobroTarjeta,
        actor: Actor,
        ts: Long,
        resolucion: ResolucionIntento,
        codigoTransaccion: String?,
        referenciaProveedor: String? = null,
        resueltoPor: String? = null,
    ): Venta? {
        val cuenta = cuentas.cuenta(intento.cuentaId)
        val turno = turnos.abierto()
        val sinVenta = when {
            cuenta == null -> "la cuenta no existe"
            !cuenta.estado.viva -> "la cuenta ya está cerrada"
            cuenta.version != intento.versionCuenta -> "la cuenta ha cambiado"
            cuenta.total() != intento.importe -> "el total de la cuenta no es el cobrado"
            turno == null -> "no hay caja abierta"
            else -> null
        }
        if (sinVenta != null || turno == null) {
            intentos.actualizar(
                intento.pasarA(
                    EstadoIntento.APPROVED, ts, referenciaProveedor, codigoTransaccion,
                    resolucion = resolucion, resueltoPor = resueltoPor,
                ),
            )
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.COBRO_TARJETA_SIN_VENTA, TipoEntidad.CUENTA, intento.cuentaId,
                    buildMap {
                        put("intentoId", intento.id)
                        put("importe", intento.importe.value.toString())
                        put("resolucion", resolucion.name)
                        put("motivo", sinVenta ?: "no hay caja abierta")
                        codigoTransaccion?.let { put("codigoTransaccion", it) }
                    },
                ),
            )
            return null
        }
        val (_, cobrada, venta) = cerrarConVenta(
            cuentas, ventas, emisores, descontar, ids, actor, turno.id, turno.jornada, intento.cuentaId, intento.versionCuenta, ts,
        ) { Pago(MetodoPago.TARJETA, it.total(), null, null) }
        // Solo el ticket: la tarjeta no abre el cajón.
        trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId)))
        cuentas.actualizar(cobrada, intento.versionCuenta)
        intentos.actualizar(
            intento.pasarA(
                EstadoIntento.APPROVED, ts, referenciaProveedor, codigoTransaccion,
                resolucion = resolucion, ventaId = venta.id, resueltoPor = resueltoPor,
            ),
        )
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.COBRO_TARJETA, TipoEntidad.VENTA, venta.id,
                buildMap {
                    put("ticket", venta.ticket)
                    put("cuentaId", intento.cuentaId)
                    put("importe", venta.total.value.toString())
                    put("intentoId", intento.id)
                    put("resolucion", resolucion.name)
                    codigoTransaccion?.let { put("codigoTransaccion", it) }
                },
            ),
        )
        return venta
    }
}

/**
 * El cobro con tarjeta integrado de una cuenta (spec §4 y §5). El cobro corre en un ámbito del Core, no en la
 * pantalla: si el camarero sale, sigue y se aplica solo al acabar; la pantalla solo observa el intento. Si la app
 * muere a mitad, [recuperar] lo retoma al arrancar.
 *
 * El constructor de las pruebas recibe el [alcance] (un `TestScope`); el de Hilt usa uno propio que vive lo que el
 * proceso.
 */
@Singleton
class CobrosTarjeta internal constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val intentos: IntentosCobroRepository,
    private val cerrar: CerrarConTarjeta,
    private val exigirTurno: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
    private val proveedor: ProveedorDatafono,
    private val emisores: EmisorRepository,
    /** El Core: su dispositivo firma los cobros que se aplican solos, a nombre de quien los empezó. */
    private val core: Actor,
    /** Los intentos cuyo `charge` sigue esperando al datáfono en este proceso. */
    private val enCurso: EsperasDatafono,
    private val alcance: CoroutineScope,
) {
    @Inject constructor(
        tx: Transaccion,
        cuentas: OrderRepository,
        intentos: IntentosCobroRepository,
        cerrar: CerrarConTarjeta,
        exigirTurno: ExigirTurno,
        reloj: Clock,
        ids: IdGenerator,
        quien: QuienOpera,
        permiso: ExigirPermiso,
        auditoria: AuditLog,
        proveedor: ProveedorDatafono,
        emisores: EmisorRepository,
        @Named(SesionTablet.ACTOR_CORE) core: Actor,
        enCurso: EsperasDatafono,
    ) : this(
        tx, cuentas, intentos, cerrar, exigirTurno, reloj, ids, quien, permiso, auditoria, proveedor, emisores, core, enCurso,
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val sinCobro = ExigirSinCobroTarjeta(intentos)

    /** false sin datáfono: la pantalla de cobro es la de siempre. */
    fun observarDisponible(): Flow<Boolean> = proveedor.observarDisponible()

    /**
     * El `charge` de [intentoId] sigue esperando al datáfono en este proceso: el cliente aún puede pagar. Un
     * IN_PROGRESS que no lo está se quedó colgado (falló al aplicarse o al recuperarlo) y se puede resolver a mano.
     */
    fun enCurso(intentoId: String): Boolean = intentoId in enCurso

    /**
     * Comprueba antes, como el resto de cobros, la caja abierta de hoy y el permiso `COBRAR` (con el [pin] del
     * encargado si hace falta). Después, en su propia transacción, la cuenta (sin otro intento pendiente, en
     * [version], con todo enviado y algo que cobrar) y guarda el intento IN_PROGRESS con su total; si hizo falta el
     * PIN, deja [TipoEvento.COBRO_AUTORIZADO]. Solo entonces lanza el cobro en el ámbito del Core. Devuelve el id
     * del intento.
     */
    suspend fun empezar(cuentaId: String, version: Long, pin: String? = null): String {
        val d = proveedor.datafono() ?: throw ErrorCuenta.TransicionInvalida(SIN_DATAFONO)
        val actor = quien.actor()
        exigirTurno()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        // En curso desde antes de guardarlo: `recuperar` (al arrancar) no lo toma por un cobro cortado.
        val intentoId = ids.nuevo()
        enCurso.empieza(intentoId)
        val intento = try {
            guardarIntento(intentoId, cuentaId, version, actor, autorizadoPor, d)
        } catch (e: Throwable) {
            enCurso.acaba(intentoId)
            throw e
        }
        lanzar(intento, d)
        return intento.id
    }

    private suspend fun guardarIntento(
        intentoId: String,
        cuentaId: String,
        version: Long,
        actor: Actor,
        autorizadoPor: String,
        d: CardPaymentPort,
    ): IntentoCobroTarjeta =
        tx.ejecutar {
            // Gestión pudo cambiar el datáfono justo ahora: el intento tiene que quedar en el que lo va a cobrar.
            if (proveedor.datafono() !== d) throw ErrorCuenta.TransicionInvalida(DATAFONO_CAMBIADO)
            exigirTurno()
            sinCobro(cuentaId)
            val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
            cuenta.exigirVersion(version)
            val ts = reloj.ahora()
            // Las reglas del cobro (nada sin enviar, algo que cobrar) antes de llamar al datáfono. No se guarda.
            cuenta.cobrar("", ts)
            val total = cuenta.total()
            if (!total.isPositive()) throw ErrorCuenta.TransicionInvalida("Una cuenta a cero no se cobra con tarjeta")
            val nuevo = IntentoCobroTarjeta(
                id = intentoId, cuentaId = cuentaId, versionCuenta = version, importe = total, proveedor = d.proveedor,
                referenciaCliente = ids.nuevo(), referenciaProveedor = null, estado = EstadoIntento.IN_PROGRESS,
                codigoTransaccion = null, motivoDenegacion = null, resolucion = null, ventaId = null,
                creadoTs = ts, actualizadoTs = ts, empleadoId = actor.empleadoId, resueltoPor = null,
            )
            intentos.insertar(nuevo)
            if (autorizadoPor != actor.empleadoId) {
                auditoria.registrar(
                    nuevoEvento(
                        ids, ts, actor, TipoEvento.COBRO_AUTORIZADO, TipoEntidad.CUENTA, cuentaId,
                        mapOf("cuentaId" to cuentaId, "intentoId" to nuevo.id, "autorizadoPor" to autorizadoPor),
                    ),
                )
            }
            nuevo
        }

    /** El intento más reciente de la cuenta, según cambia. */
    fun observar(cuentaId: String): Flow<IntentoCobroTarjeta?> = intentos.observarDeCuenta(cuentaId)

    /**
     * Pregunta al datáfono por un intento pendiente y aplica lo que diga. Sin datáfono, o con un error de red, sigue
     * como estaba. No toca un intento resuelto ni uno cuyo cobro aún espera al datáfono en este proceso.
     */
    suspend fun comprobar(intentoId: String) {
        if (intentoId in enCurso) return
        val i = intentos.intento(intentoId) ?: return
        if (!i.pendiente) return
        val d = proveedor.datafono() ?: return
        // Otro proveedor no sabe nada de este cobro.
        if (d.proveedor != i.proveedor) return
        val r = try {
            d.queryStatus(i.referenciaCliente, i.referenciaProveedor?.let { ProviderRef(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ChargeResult.Unknown(null)
        }
        aplicar(intentoId, r)
    }

    /**
     * Pide al datáfono que cancele un cobro en curso. Devuelve lo que contesta: solo con true se espera el
     * `Cancelled` del cobro; con false (el cliente ya pasó la tarjeta, o error) no cambia nada y se sigue esperando.
     * Nunca se da por cancelado sin que lo diga el datáfono.
     */
    suspend fun cancelar(intentoId: String): Boolean {
        val i = intentos.intento(intentoId) ?: return false
        if (i.estado != EstadoIntento.IN_PROGRESS) return false
        val d = proveedor.datafono() ?: return false
        return try {
            d.cancel(i.referenciaProveedor?.let { ProviderRef(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Al arrancar el Core: un intento IN_PROGRESS es un cobro cortado (la app murió esperando), así que pasa a
     * UNKNOWN; después se comprueba cada pendiente. Un fallo con uno no impide seguir con los demás; al acabar se
     * lanza el primero, para el registro.
     */
    suspend fun recuperar() {
        var primerFallo: Exception? = null
        for (i in intentos.pendientes()) {
            if (i.id in enCurso) continue
            try {
                if (i.estado == EstadoIntento.IN_PROGRESS) {
                    tx.ejecutar<Unit> {
                        val actual = intentos.intento(i.id)
                        if (actual?.estado == EstadoIntento.IN_PROGRESS && actual.id !in enCurso) {
                            intentos.actualizar(actual.pasarA(EstadoIntento.UNKNOWN, reloj.ahora()))
                        }
                    }
                }
                comprobar(i.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (primerFallo == null) primerFallo = e
            }
        }
        revisarNoCobrados()
        primerFallo?.let { throw it }
    }

    /**
     * Pregunta por los «No se cobró» a mano de los dos últimos días: si el banco aprobó después, el cliente ha pagado de
     * más y queda el evento para devolverlo (ver [aplicar]). Una sola vez por cobro, y nunca falla.
     */
    private suspend fun revisarNoCobrados() {
        try {
            val d = proveedor.datafono() ?: return
            for (i in intentos.noCobradosAMano(reloj.ahora() - DOS_DIAS_MS)) {
                val ref = i.referenciaProveedor ?: continue
                if (d.proveedor != i.proveedor) continue
                val yaApuntado = auditoria.eventosDe(TipoEntidad.CUENTA, i.cuentaId)
                    .any { it.tipo == TipoEvento.COBRO_TARJETA_SIN_VENTA && it.datos["intentoId"] == i.id }
                if (yaApuntado) continue
                val r = d.queryStatus(i.referenciaCliente, ProviderRef(ref))
                if (r is ChargeResult.Approved) aplicar(i.id, r)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Se vuelve a mirar en el siguiente cobro o al arrancar.
        }
    }

    /**
     * Lo que el cliente lee en el datáfono: el nombre comercial del bar y, sin él, la marca. No poder leerlo nunca
     * impide cobrar.
     */
    private suspend fun concepto(): String = try {
        emisores.vigente()?.nombreComercial?.trim()?.takeIf { it.isNotEmpty() } ?: MARCA
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        MARCA
    }

    /** Ya está en [enCurso]; lo quita al acabar. */
    private fun lanzar(intento: IntentoCobroTarjeta, d: CardPaymentPort) {
        alcance.launch {
            try {
                val r = try {
                    d.charge(ChargeRequest(intento.referenciaCliente, intento.importe, concepto())) { ref ->
                        guardarReferencia(intento.id, ref)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Un error inesperado no dice si se cobró.
                    ChargeResult.Unknown(null)
                }
                try {
                    aplicar(intento.id, r)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No se ha podido aplicar (la base, el ticket…): nada quedó a medias. Queda desconocido para
                    // comprobarlo o resolverlo a mano; si ni eso se puede, `recuperar` lo retoma al arrancar.
                    dejarDesconocido(intento.id)
                }
                // El datáfono acaba de contestar: buen momento para preguntar por lo que se dio por no cobrado.
                if (r !is ChargeResult.Unknown) revisarNoCobrados()
            } finally {
                enCurso.acaba(intento.id)
            }
        }
    }

    /** La referencia del proveedor en cuanto llega, para poder consultarlo aunque se pierda el resultado. */
    private suspend fun guardarReferencia(intentoId: String, ref: ProviderRef) {
        // Si falla, lanza: sin ella no se podría preguntar por el cobro. El conector decide si aún está a tiempo de no cobrar.
        tx.ejecutar<Unit> {
            val i = intentos.intento(intentoId)
            if (i != null && i.estado == EstadoIntento.IN_PROGRESS && i.referenciaProveedor == null) {
                intentos.actualizar(i.copy(referenciaProveedor = ref.valor, actualizadoTs = reloj.ahora()))
            }
        }
    }

    private suspend fun dejarDesconocido(intentoId: String) {
        try {
            tx.ejecutar<Unit> {
                val i = intentos.intento(intentoId)
                if (i?.estado == EstadoIntento.IN_PROGRESS) intentos.actualizar(i.pasarA(EstadoIntento.UNKNOWN, reloj.ahora()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sigue IN_PROGRESS en la base: `recuperar` lo pasa a UNKNOWN al arrancar.
        }
    }

    /**
     * Aplica un resultado en una transacción. Relee el intento dentro y no lo cambia si ya no está pendiente (lo
     * aplicó otra consulta o se resolvió a mano): un cobro nunca cierra dos veces. Pero un aprobado que llega para un
     * intento resuelto a mano como «No se cobró» no se descarta sin rastro: el datáfono sí cobró y no hay venta, así
     * que deja el evento [TipoEvento.COBRO_TARJETA_SIN_VENTA] para devolverlo en el datáfono.
     */
    private suspend fun aplicar(intentoId: String, resultado: ChargeResult) = tx.ejecutar<Unit> {
        val i = intentos.intento(intentoId) ?: return@ejecutar
        // Aprobado por otro importe: no dice que se cobrara esta cuenta. Se comprueba o se resuelve a mano.
        val r = if (resultado is ChargeResult.Approved && resultado.importe != null && resultado.importe != i.importe) {
            ChargeResult.Unknown(resultado.ref)
        } else {
            resultado
        }
        val ts = reloj.ahora()
        if (!i.pendiente) {
            if (r is ChargeResult.Approved && i.noCobradoAMano) aprobadoTrasNoCobrado(i, r, ts)
            return@ejecutar
        }
        when (r) {
            is ChargeResult.Approved ->
                cerrar(i, Actor(i.empleadoId, core.dispositivoId), ts, ResolucionIntento.AUTO, r.codigoTransaccion, r.ref.valor)
            is ChargeResult.Declined -> intentos.actualizar(
                i.pasarA(EstadoIntento.DECLINED, ts, r.ref?.valor, motivoDenegacion = r.motivo, resolucion = ResolucionIntento.AUTO),
            )
            is ChargeResult.Cancelled -> intentos.actualizar(
                i.pasarA(EstadoIntento.CANCELLED, ts, r.ref?.valor, resolucion = ResolucionIntento.AUTO),
            )
            is ChargeResult.Unknown -> when {
                i.estado == EstadoIntento.IN_PROGRESS -> intentos.actualizar(i.pasarA(EstadoIntento.UNKNOWN, ts, r.ref?.valor))
                r.ref != null && i.referenciaProveedor == null ->
                    intentos.actualizar(i.copy(referenciaProveedor = r.ref.valor, actualizadoTs = ts))
            }
        }
    }

    /**
     * El datáfono aprobó un intento que el encargado ya dio por no cobrado. El intento no cambia (su estado es final),
     * pero queda el evento [TipoEvento.COBRO_TARJETA_SIN_VENTA], con el motivo, el importe y el código, para que
     * salga en el Registro y en el cierre y se devuelva en el datáfono.
     */
    private suspend fun aprobadoTrasNoCobrado(i: IntentoCobroTarjeta, r: ChargeResult.Approved, ts: Long) {
        auditoria.registrar(
            nuevoEvento(
                ids, ts, Actor(i.empleadoId, core.dispositivoId), TipoEvento.COBRO_TARJETA_SIN_VENTA, TipoEntidad.CUENTA,
                i.cuentaId,
                mapOf(
                    "intentoId" to i.id,
                    "importe" to i.importe.value.toString(),
                    "resolucion" to ResolucionIntento.AUTO.name,
                    "motivo" to MOTIVO_APROBADO_TRAS_NO_COBRADO,
                    "codigoTransaccion" to r.codigoTransaccion,
                ),
            ),
        )
    }
}

private const val DOS_DIAS_MS = 2L * 24 * 60 * 60 * 1000

/** El motivo del evento sin venta de un aprobado que llega después de «No se cobró». */
const val MOTIVO_APROBADO_TRAS_NO_COBRADO = "resuelto a mano como no cobrado"
