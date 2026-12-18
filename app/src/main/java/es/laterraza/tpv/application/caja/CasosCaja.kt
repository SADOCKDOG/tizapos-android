package es.laterraza.tpv.application.caja

import es.laterraza.tpv.domain.cuenta.totalFiado
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.cuenta.CobrosConTarjeta
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.application.tarjeta.cobrosSinResolver
import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.caja.arqueoDe
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.caja.resumir
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

// Casos de uso de la caja (fase 4, entrega 1). Cobrar y abrir el cajón sin venta exigen un turno
// abierto de la jornada de hoy; mesas, comandas y precuenta no lo necesitan.

/** El fondo fijo de la caja, si el encargado lo ha fijado. */
private suspend fun fondoFijoDe(ajustes: AjustesRepository): Cents? = ajustes.valor(Ajuste.FONDO_FIJO_CENTS)?.leerFondo()

private fun String.leerFondo(): Cents? = toLongOrNull()?.takeIf { it >= 0 }?.let(::Cents)

/** El turno abierto de la jornada de hoy. Sin él no se cobra ni se abre el cajón. */
class ExigirTurno @Inject constructor(
    private val turnos: TurnosRepository,
    private val ajustes: AjustesRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    /** [ErrorCaja.CajaCerrada] sin turno y [ErrorCaja.CajaDeOtraJornada] si el abierto no es de la jornada de [Clock.ahora]. */
    suspend operator fun invoke(): Turno {
        val turno = turnos.abierto() ?: throw ErrorCaja.CajaCerrada()
        val hoy = jornadaDe(reloj.ahora(), leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona)
        if (turno.jornada != hoy) throw ErrorCaja.CajaDeOtraJornada(turno.jornada)
        return turno
    }
}

/** Lo que necesita la pantalla para decidir qué ofrece: el turno, si es de otra jornada y el fondo fijo. */
data class EstadoCaja(val turno: Turno?, val deOtraJornada: Boolean, val fondoFijo: Cents?)

class ObservarCaja @Inject constructor(
    private val turnos: TurnosRepository,
    private val ajustes: AjustesRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    operator fun invoke(): Flow<EstadoCaja> = combine(
        turnos.observarAbierto(),
        ajustes.observar(Ajuste.FONDO_FIJO_CENTS),
        ajustes.observar(Ajuste.INICIO_JORNADA),
    ) { turno, fondo, inicio ->
        val hoy = jornadaDe(reloj.ahora(), leerHora(inicio), zona)
        EstadoCaja(turno, turno != null && turno.jornada != hoy, fondo?.leerFondo())
    }
}

/** Abre el turno de hoy; lo puede hacer cualquiera. */
class AbrirTurno @Inject constructor(
    private val tx: Transaccion,
    private val turnos: TurnosRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    /**
     * [contado] es lo que hay en la caja. Si hay fondo fijo y no coincide, hace falta [motivo].
     * Solo hay un turno abierto a la vez, aunque el abierto sea de otra jornada.
     */
    suspend operator fun invoke(contado: Cents, motivo: String?): Turno = tx.ejecutar {
        val actor = quien.actor()
        if (contado.value < 0) throw ErrorCaja.ImporteNoValido()
        if (turnos.abierto() != null) throw ErrorCaja.YaAbierta()
        val ts = reloj.ahora()
        val fijo = fondoFijoDe(ajustes)
        val motivoLimpio = motivo?.trim()?.takeIf { it.isNotEmpty() }
        val distinto = fijo != null && contado != fijo
        if (distinto && motivoLimpio == null) throw ErrorCaja.MotivoNecesario()
        val turno = Turno(
            id = ids.nuevo(),
            jornada = jornadaDe(ts, leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona),
            abiertoTs = ts,
            abiertoPor = actor.empleadoId,
            fondo = contado,
            fondoEsperado = fijo,
            motivoFondo = if (distinto) motivoLimpio else null,
            cerrado = null,
        )
        if (!turnos.abrir(turno)) throw ErrorCaja.YaAbierta()
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.CAJA_ABIERTA, TipoEntidad.TURNO, turno.id,
                buildMap {
                    put("fondo", contado.value.toString())
                    fijo?.let { put("esperado", it.value.toString()) }
                    turno.motivoFondo?.let { put("motivo", it) }
                },
            ),
        )
        turno
    }
}

/** Entradas y salidas de efectivo. Una salida de un camarero pide el PIN del encargado; una entrada, no. */
class RegistrarMovimiento @Inject constructor(
    private val tx: Transaccion,
    private val turnos: TurnosRepository,
    private val exigir: ExigirTurno,
    private val permiso: ExigirPermiso,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    suspend operator fun invoke(motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?): Movimiento {
        val actor = quien.actor()
        if (!importe.isPositive()) throw ErrorCaja.ImporteNoValido()
        val notaLimpia = nota?.trim()?.takeIf { it.isNotEmpty() }
        if (motivo.pideNota && notaLimpia == null) throw ErrorCaja.NotaNecesaria()
        // Antes del PIN: sin caja abierta no se gasta un intento.
        exigir()
        val salida = motivo.tipo == TipoMovimiento.SALIDA
        val autorizadoPor = permiso(actor, if (salida) Permiso.SALIDA_CAJA else Permiso.ENTRADA_CAJA, pin)
            // Una entrada no necesita autorización: no se apunta.
            .takeIf { salida }
        return tx.ejecutar {
            val turno = exigir()
            val ts = reloj.ahora()
            val mov = Movimiento(ids.nuevo(), turno.id, ts, motivo, importe, notaLimpia, actor.empleadoId)
            turnos.registrarMovimiento(mov)
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.MOVIMIENTO_CAJA, TipoEntidad.TURNO, turno.id,
                    buildMap {
                        put("tipo", motivo.tipo.name)
                        put("motivo", motivo.name)
                        put("importe", importe.value.toString())
                        notaLimpia?.let { put("nota", it) }
                        autorizadoPor?.let { put("autorizadoPor", it) }
                    },
                ),
            )
            // Como en el cobro: solo se omite el cajón si la caja dice que no lo tiene.
            if (impresoraDeCaja(impresoras, ajustes)?.tieneCajon != false) {
                trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, mov.id, ts, actor.empleadoId)))
            }
            mov
        }
    }
}

/** El informe X: lo mismo que el Z, a esta hora y sin arqueo ni cierre. No se guarda. */
class PedirInformeX @Inject constructor(
    private val tx: Transaccion,
    private val permiso: ExigirPermiso,
    private val exigir: ExigirTurno,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    /** Solo el encargado: a un camarero no se le ofrece ([ErrorCuenta.SinPermiso]). */
    suspend operator fun invoke(pin: String?) {
        val actor = quien.actor()
        val turno = exigir()
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        val autorizadoPor = permiso(actor, Permiso.INFORME_X, pin)
        val ts = reloj.ahora()
        // El trabajo de impresión y el evento del Registro, juntos: no sale papel sin su entrada.
        tx.ejecutar {
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.INFORME_X, turno.id, ts, actor.empleadoId)))
            auditoria.registrar(
                nuevoEvento(ids, ts, actor, TipoEvento.INFORME_X, TipoEntidad.TURNO, turno.id, mapOf("autorizadoPor" to autorizadoPor)),
            )
        }
    }
}

/** Lo que se enseña antes de pedir el recuento. [arqueo] trae el esperado: la pantalla no lo muestra hasta confirmar lo contado. */
data class PreparacionCierre(val cuentasAbiertas: List<String>, val arqueo: Arqueo)

class PrepararCierre @Inject constructor(
    private val turnos: TurnosRepository,
    private val ventas: SaleRepository,
    private val cuentas: OrderRepository,
    private val clientes: CuentasClienteRepository,
) {
    /** Sirve también para el turno abierto de otra jornada: es el modo de desbloquear. */
    suspend operator fun invoke(): PreparacionCierre {
        val turno = turnos.abierto() ?: throw ErrorCaja.CajaCerrada()
        val arqueo = arqueoDe(turno, ventas.ventasDelTurno(turno.id), turnos.movimientos(turno.id), clientes.pagosDelTurno(turno.id))
        val abiertas = cuentas.abiertas().sortedBy { it.abiertaTs }.map { tituloCuenta(it) }
        return PreparacionCierre(abiertas, arqueo)
    }
}

private const val SIN_FAMILIA = "Sin familia"
private const val SIN_ZONA = "Sin zona"

/**
 * El resumen del turno hasta [hastaTs], con los mismos datos que usa `TurnosRepository.cerrar`
 * para sus totales (las ventas completadas del turno y sus movimientos), de modo que el Z y la foto
 * del turno coinciden. Los cobros de fiado del turno salen del libro de clientes ([clientes]): no son
 * ventas, así que la foto del turno no los tiene, pero sí el esperado.
 *
 * - Anulaciones: líneas anuladas de las cuentas cuyas ventas son del turno (la venta solo guarda lo cobrado).
 * - Invitaciones: a precio de carta de hoy, por producto y formato; si ya no existen en la carta, 0.
 * - Por camarero: por quien abrió la cuenta de cada venta ([camareroQueAbrio]), con su id; el nombre lo
 *   guarda `CerrarTurno` en `ResumenCaja.nombres`.
 * - Sin nº de operación: los cobros con tarjeta manual del turno que siguen sin número ([CobrosConTarjeta]).
 */
suspend fun calcularResumen(
    turno: Turno,
    hastaTs: Long,
    turnos: TurnosRepository,
    ventas: SaleRepository,
    cuentas: OrderRepository,
    catalogo: CatalogRepository,
    auditoria: AuditLog,
    clientes: CuentasClienteRepository,
    numeros: NumerosOperacionRepository,
    intentos: IntentosCobroRepository,
): ResumenCaja {
    val delTurno = ventas.ventasDelTurno(turno.id)
    val movimientos = turnos.movimientos(turno.id)
    val lineas = delTurno.flatMap { it.lineas }

    val cuentasDelTurno = delTurno.map { it.cuentaId }.distinct().mapNotNull { cuentas.cuenta(it) }
    val anuladas = cuentasDelTurno.flatMap { it.lineas }.filter { it.estado == EstadoLinea.ANULADA }
    val anulaciones = anuladas.sumOf { it.cantidad } to anuladas.fold(Cents.ZERO) { a, l -> a + l.precioUnitario * l.cantidad }

    val familias = lineas.map { it.productoId }.distinct().associateWith { id ->
        lineas.first { it.productoId == id }.nombreFamilia
            ?: catalogo.producto(id)?.let { catalogo.familia(it.familiaId)?.nombre }
            ?: SIN_FAMILIA
    }
    val zonas = catalogo.observarSala().first().zonas.associate { it.id to it.nombre }
    val zonaDeCuenta = cuentasDelTurno.associate { it.id to (zonas[it.zonaId] ?: SIN_ZONA) }
    val camareroDeCuenta = cuentasDelTurno.associate { it.id to camareroQueAbrio(it.abiertaPor.empleadoId) }

    val precios = lineas.filter { it.esInvitacion }.associate { l ->
        (l.productoId to l.formatoId) to
            (catalogo.producto(l.productoId)?.formatos?.firstOrNull { it.id == l.formatoId }?.precio ?: Cents.ZERO)
    }
    val aperturas = auditoria.eventosDe(TipoEntidad.CAJON, "cajon")
        .filter { it.tipo == TipoEvento.CAJON_ABIERTO && it.datos["turnoId"] == turno.id }
        .sortedBy { it.ts }
        .map { it.ts to it.motivo.orEmpty() }

    return resumir(
        turno = turno,
        ventas = delTurno,
        movimientos = movimientos,
        aperturasCajon = aperturas,
        familiaDe = { familias[it] ?: SIN_FAMILIA },
        zonaDe = { zonaDeCuenta[it] ?: SIN_ZONA },
        camareroDe = { camareroDeCuenta[it] ?: camareroQueAbrio(null) },
        hastaTs = hastaTs,
        anulaciones = anulaciones,
        precioDeCarta = { precios[it.productoId to it.formatoId] ?: Cents.ZERO },
        pagosFiado = clientes.pagosDelTurno(turno.id),
        sinNumeroOperacion = CobrosConTarjeta(turnos, ventas, clientes, numeros, intentos).deTurno(turno.id).sinNumero,
        fiado = totalFiado(clientes.observarTodosLosMovimientos().first()),
    )
}

/**
 * Cierra el turno abierto (aunque sea de otra jornada: así se desbloquea la caja). Su jornada no cambia.
 * Cierre, recuento y Z se guardan juntos; después ya nada los modifica.
 */
class CerrarTurno @Inject constructor(
    private val tx: Transaccion,
    private val turnos: TurnosRepository,
    private val ventas: SaleRepository,
    private val permiso: ExigirPermiso,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val emisores: EmisorRepository,
    private val empleados: EmpleadosRepository,
    private val clientes: CuentasClienteRepository,
    private val numeros: NumerosOperacionRepository,
    private val intentos: IntentosCobroRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    /**
     * Solo el encargado: a un camarero no se le ofrece ([ErrorCuenta.SinPermiso]). Con un cobro con tarjeta sin
     * resolver no se cierra: [ErrorCaja.CobroTarjetaSinResolver] con la mesa del primero.
     */
    suspend operator fun invoke(pin: String?, recuento: Recuento, motivo: MotivoDescuadre?, nota: String?): Turno {
        val actor = quien.actor()
        // Sin turno abierto no se gasta un intento de PIN.
        if (turnos.abierto() == null) throw ErrorCaja.CajaCerrada()
        val autorizadoPor = permiso(actor, Permiso.CERRAR_CAJA, pin)
        return tx.ejecutar {
            val turno = turnos.abierto() ?: throw ErrorCaja.CajaCerrada()
            cobrosSinResolver(intentos, cuentas).firstOrNull()?.let { (_, mesa) ->
                throw ErrorCaja.CobroTarjetaSinResolver(mesa)
            }
            val ts = reloj.ahora()
            val arqueo = arqueoDe(turno, ventas.ventasDelTurno(turno.id), turnos.movimientos(turno.id), clientes.pagosDelTurno(turno.id))
            val esperado = arqueo.esperado
            val descuadre = arqueo.descuadre(recuento.total)
            val notaLimpia = nota?.trim()?.takeIf { it.isNotEmpty() }
            val motivoFinal = if (descuadre.isZero()) {
                null
            } else {
                val m = motivo ?: throw ErrorCaja.MotivoNecesario()
                if (m.pideNota && notaLimpia == null) throw ErrorCaja.NotaNecesaria()
                m
            }
            val numeroZ = turnos.siguienteNumeroZ()
            val calculado = calcularResumen(turno, ts, turnos, ventas, cuentas, catalogo, auditoria, clientes, numeros, intentos)
            // Los nombres de hoy quedan en la foto del Z: su copia no cambia aunque después se cambie una ficha.
            val nombre = nombresParaPapel(empleados.todos())
            val conNombre = listOf(turno.abiertoPor, actor.empleadoId) + calculado.porCamarero.map { it.nombre }
            val resumen = calculado.copy(emisorId = emisores.vigente()?.id, nombres = conNombre.distinct().associateWith(nombre))
            check(resumen.arqueo == arqueo) { "El Z y el cierre cuentan cosas distintas" }
            val cierre = Cierre(ts, actor.empleadoId, recuento, esperado, descuadre, motivoFinal, notaLimpia, numeroZ)
            turnos.cerrar(turno.id, cierre, Json.encodeToString(ResumenCaja.serializer(), resumen))
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.CAJA_CERRADA, TipoEntidad.TURNO, turno.id,
                    buildMap {
                        put("numeroZ", numeroZ.toString())
                        put("esperado", esperado.value.toString())
                        put("contado", recuento.total.value.toString())
                        put("descuadre", descuadre.value.toString())
                        motivoFinal?.let { put("motivo", it.name) }
                        notaLimpia?.let { put("nota", it) }
                        put("autorizadoPor", autorizadoPor)
                    },
                    motivo = motivoFinal?.texto,
                ),
            )
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CIERRE, turno.id, ts, actor.empleadoId)))
            turnos.turno(turno.id) ?: throw IllegalStateException("El turno cerrado no se encuentra")
        }
    }
}

const val CIERRE_AUN_IMPRIMIENDO = "El cierre aún se está imprimiendo"

/**
 * Vuelve a sacar el Z de un turno cerrado, igual que [es.laterraza.tpv.application.impresion.Reimprimir]
 * con los tickets: el mismo Z otra vez, como COPIA si el original ya salió. Devuelve si sale como COPIA.
 */
class ReimprimirCierre @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val turnos: TurnosRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
) {
    /** Solo el encargado: a un camarero no se le ofrece ([ErrorCuenta.SinPermiso]). */
    suspend operator fun invoke(turnoId: String): Boolean {
        val actor = quien.actor()
        permiso(actor, Permiso.REIMPRIMIR_Z, null)
        val turno = turnos.turno(turnoId)?.takeIf { it.cerrado != null } ?: throw ErrorCuenta.NoEncontrado("el cierre")
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        val cierres = trabajos.observarDe(turnoId).first().filter { it.tipo == TipoTrabajo.CIERRE }
        if (cierres.any { it.estado == EstadoTrabajo.PENDIENTE }) throw ErrorCuenta.TransicionInvalida(CIERRE_AUN_IMPRIMIENDO)
        val fallido = cierres.lastOrNull()?.takeIf { it.estado == EstadoTrabajo.FALLIDO }
        val copia = fallido?.esCopia ?: cierres.any { it.estado == EstadoTrabajo.IMPRESO }
        val ts = reloj.ahora()
        // El trabajo de impresión y el evento del Registro, juntos: no sale papel sin su entrada.
        tx.ejecutar {
            if (fallido != null) {
                trabajos.actualizar(fallido.reencolar(ts))
            } else {
                trabajos.insertar(
                    listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CIERRE, turnoId, ts, actor.empleadoId, esCopia = copia)),
                )
            }
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.CIERRE_REIMPRESO, TipoEntidad.TURNO, turnoId,
                    mapOf("numeroZ" to turno.cerrado!!.numeroZ.toString(), "copia" to if (copia) "1" else "0"),
                ),
            )
        }
        return copia
    }
}
