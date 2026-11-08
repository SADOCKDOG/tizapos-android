package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.CAMARERO_GENERICO_ID
import es.laterraza.tpv.domain.personal.ErrorTramo
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.domain.personal.erroresTramo
import es.laterraza.tpv.domain.personal.esEncargado
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.flow.Flow

/** Los tramos de trabajo, en la tabla `work_periods`, como versiones. Nunca se borran. */
interface TramosRepository {
    suspend fun insertar(t: Tramo)

    /**
     * Única escritura sobre un tramo abierto: su salida. Con [relojSospechoso], el tramo queda además con el aviso de
     * reloj (nunca se quita uno que ya tenía).
     */
    suspend fun cerrar(id: String, salida: Long, relojSospechoso: Boolean)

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

/** Un desfase pequeño entre la tablet y lo último apuntado es normal; solo se avisa por encima de esto. */
const val MARGEN_RELOJ_MS = 2 * 60_000L

private const val QUE = "corregir los fichajes"

/** Lo que pasó al fichar: el tramo abierto o cerrado y, si quedó uno sin salida de otra jornada, de cuál. */
data class ResultadoFichaje(val tramo: Tramo, val esEntrada: Boolean, val salidaPendiente: LocalDate?)

/**
 * «Fichar» en la tablet (spec §3), con el nombre y el PIN de la ficha. No abre la sesión de la tablet ni pide
 * permiso de rol; el encargado no ficha. Guarda la hora de la tablet tal cual, con el aviso de reloj si va por
 * detrás de la última venta o del último tramo: no se pierde un fichaje por culpa del reloj.
 */
class Fichar @Inject constructor(
    private val tx: Transaccion,
    private val tramos: TramosRepository,
    private val comprobarPin: ComprobarPinEmpleado,
    private val jornada: JornadaDeNegocio,
    private val ventas: SaleRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    @Named(SesionTablet.ACTOR_CORE) private val base: Actor,
) {
    /**
     * Comprueba el PIN con el bloqueo compartido (sin abrir sesión). Sin tramo abierto de la jornada en curso abre uno;
     * con uno abierto, lo cierra. Un abierto de una jornada anterior se deja «Sin salida» y se avisa en
     * [ResultadoFichaje.salidaPendiente].
     */
    suspend operator fun invoke(empleadoId: String, pin: String): ResultadoFichaje {
        if (esEncargado(empleadoId)) throw ErrorCuenta.TransicionInvalida("El encargado no ficha")
        val op = comprobarPin(empleadoId, pin, base.dispositivoId)
        val actor = base.copy(empleadoId = op.empleadoId)
        return tx.ejecutar {
            val ahora = reloj.ahora()
            val hoy = jornada.de(ahora)
            val referencia = listOfNotNull(ventas.ultimaVentaTs(), tramos.ultimoTs()).maxOrNull()
            val sospechoso = referencia != null && ahora < referencia - MARGEN_RELOJ_MS
            val abierto = tramos.abierto(op.empleadoId)
            // Uno de una jornada posterior a la de la tablet solo puede ser del reloj: también se cierra.
            if (abierto != null && abierto.jornada >= hoy) {
                // Una salida anterior a la entrada no se corrige aquí: se guarda y queda el aviso.
                val atras = sospechoso || ahora < abierto.entrada
                tramos.cerrar(abierto.id, ahora, atras)
                val cerrado = abierto.copy(salida = ahora, relojSospechoso = abierto.relojSospechoso || atras)
                anotar(TipoEvento.FICHAJE_SALIDA, actor, op.nombre, cerrado, ahora, emptyMap())
                ResultadoFichaje(cerrado, esEntrada = false, salidaPendiente = null)
            } else {
                val nuevo = Tramo(
                    id = ids.nuevo(), empleadoId = op.empleadoId, jornada = hoy, entrada = ahora, salida = null,
                    origen = OrigenTramo.FICHADO, relojSospechoso = sospechoso, sustituyeA = null, sustituido = false,
                    estado = EstadoTramo.VIGENTE, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
                )
                tramos.insertar(nuevo)
                val pendiente = abierto?.jornada
                anotar(TipoEvento.FICHAJE_ENTRADA, actor, op.nombre, nuevo, ahora,
                    pendiente?.let { mapOf("salidaPendiente" to it.toString()) }.orEmpty())
                ResultadoFichaje(nuevo, esEntrada = true, salidaPendiente = pendiente)
            }
        }
    }

    private suspend fun anotar(tipo: String, actor: Actor, nombre: String, t: Tramo, ts: Long, extra: Map<String, String>) {
        val datos = mapOf("nombre" to nombre, "jornada" to t.jornada.toString()) +
            (if (t.relojSospechoso) mapOf("relojSospechoso" to "1") else emptyMap()) + extra
        auditoria.registrar(nuevoEvento(ids, ts, actor, tipo, TipoEntidad.TRAMO, t.id, datos))
    }
}

/** El tramo abierto de la jornada en curso, o null: decide «Fichar entrada» o «Fichar salida» y el aviso al entrar. */
class EstadoFichaje @Inject constructor(
    private val tramos: TramosRepository,
    private val jornada: JornadaDeNegocio,
) {
    suspend operator fun invoke(empleadoId: String): Tramo? {
        val abierto = tramos.abierto(empleadoId) ?: return null
        return abierto.takeIf { it.jornada >= jornada.hoy() }
    }
}

/** Gestión › Fichajes: los tramos vigentes (también los anulados) de un empleado o de todos, y el historial de uno. */
class ConsultarTramos @Inject constructor(private val tramos: TramosRepository) {
    fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>> = tramos.observar(empleadoId, desde, hasta)

    suspend fun historial(id: String): List<Tramo> = tramos.historial(id)
}

private val DIA_HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm")
private val HORA = DateTimeFormatter.ofPattern("HH:mm")

/** Un tramo para el Registro: «08/11 12:00–16:00», «08/11 12:00–Sin salida» o «Anulado». */
internal fun textoTramo(t: Tramo, zona: ZoneId): String {
    if (t.estado == EstadoTramo.ANULADO) return "Anulado"
    val entrada = Instant.ofEpochMilli(t.entrada).atZone(zona).format(DIA_HORA)
    val salida = t.salida?.let { Instant.ofEpochMilli(it).atZone(zona).format(HORA) } ?: "Sin salida"
    return "$entrada–$salida"
}

/** La nota sin espacios de más; con «Otro» es obligatoria. */
private fun notaDe(motivo: MotivoCorreccion, nota: String?): String? {
    val limpia = nota?.trim()?.takeIf { it.isNotEmpty() }
    if (motivo.pideNota && limpia == null) {
        throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nota", ErrorTramo.MotivoSinNota.mensaje)))
    }
    return limpia
}

/**
 * Lo común a corregir, anular y añadir (spec §5): solo el encargado, con motivo; la versión nueva y su evento en la
 * misma transacción. Nunca se borra nada.
 */
class CambiosDeTramo @Inject constructor(
    private val tramos: TramosRepository,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val ids: IdGenerator,
) {
    fun exigir() = exigirEncargado(sesion, QUE)

    fun nuevoId(): String = ids.nuevo()

    fun ahora(): Long = reloj.ahora()

    suspend fun jornadaDe(ts: Long): LocalDate = jornada.de(ts)

    /** La versión vigente que se quiere cambiar: ni sustituida (otro la cambió antes) ni anulada. */
    suspend fun vigente(id: String): Tramo {
        val t = tramos.tramo(id) ?: throw ErrorCuenta.NoEncontrado("ese fichaje")
        if (t.sustituido) throw ErrorCuenta.TransicionInvalida(YA_CAMBIADO)
        if (t.estado == EstadoTramo.ANULADO) throw ErrorCuenta.TransicionInvalida("Ese fichaje está anulado")
        return t
    }

    /**
     * La salida es posterior a la entrada, no hay horas futuras y no se solapa con los demás tramos vigentes del
     * empleado (excluido [ignorarId]). Un «Sin salida» de una jornada anterior no tiene fin conocido: cuenta solo su
     * entrada, en lugar de ocupar hasta ahora.
     */
    suspend fun comprobarHoras(empleadoId: String, entrada: Long, salida: Long?, ahora: Long, ignorarId: String?) {
        val hoy = jornada.de(ahora)
        val otros = tramos.vigentes(empleadoId, jornada.de(entrada).minusDays(1), jornada.de(maxOf(entrada, salida ?: ahora)).plusDays(1))
            .map { if (it.abierto && it.jornada < hoy) it.copy(salida = it.entrada + 1) else it }
        val fin = if (salida == null && jornada.de(entrada) < hoy) entrada + 1 else salida
        val errores = erroresTramo(entrada, fin, ahora, otros, ignorarId)
        if (errores.isEmpty()) return
        throw ErrorCuenta.DatosNoValidos(
            errores.map {
                val campo = when (it) {
                    ErrorTramo.SalidaAntesDeEntrada -> "salida"
                    ErrorTramo.HoraFutura -> if (entrada > ahora) "entrada" else "salida"
                    ErrorTramo.MotivoSinNota -> "nota"
                    is ErrorTramo.Solape -> "entrada"
                }
                ErrorCampo(campo, it.mensaje)
            },
        )
    }

    /** Marca [anterior] como sustituida e inserta [nueva]. Si otro la sustituyó antes, no crea dos vigentes. */
    suspend fun sustituir(anterior: Tramo, nueva: Tramo) {
        try {
            tramos.marcarSustituido(anterior.id)
        } catch (e: IllegalStateException) {
            throw ErrorCuenta.TransicionInvalida(YA_CAMBIADO)
        }
        tramos.insertar(nueva)
    }

    suspend fun insertar(t: Tramo) = tramos.insertar(t)

    suspend fun nombre(empleadoId: String): String? = empleados.empleado(empleadoId)?.nombre

    fun actor(): Actor = sesion.actor()

    suspend fun anotar(tipo: String, ts: Long, nueva: Tramo, anterior: Tramo?) {
        val datos = buildMap {
            put("empleadoId", nueva.empleadoId)
            nombre(nueva.empleadoId)?.let { put("nombre", it) }
            put("jornada", nueva.jornada.toString())
            anterior?.let {
                put("anteriorId", it.id)
                put("antes", textoTramo(it, zona))
            }
            put("despues", textoTramo(nueva, zona))
            nueva.nota?.let { put("nota", it) }
        }
        auditoria.registrar(nuevoEvento(ids, ts, sesion.actor(), tipo, TipoEntidad.TRAMO, nueva.id, datos, motivo = nueva.motivo?.name))
    }

    private companion object {
        const val YA_CAMBIADO = "Ese fichaje ya se ha cambiado: vuelve a abrirlo para ver cómo está"
    }
}

/** Corrige la entrada o la salida (también pone la que falta). Crea una versión nueva y devuelve su id. */
class CorregirTramo @Inject constructor(
    private val tx: Transaccion,
    private val cambios: CambiosDeTramo,
) {
    suspend operator fun invoke(id: String, entrada: Long, salida: Long?, motivo: MotivoCorreccion, nota: String?): String = tx.ejecutar {
        cambios.exigir()
        val limpia = notaDe(motivo, nota)
        val t = cambios.vigente(id)
        val ahora = cambios.ahora()
        cambios.comprobarHoras(t.empleadoId, entrada, salida, ahora, ignorarId = t.id)
        val nueva = t.copy(
            id = cambios.nuevoId(), jornada = cambios.jornadaDe(entrada), entrada = entrada, salida = salida,
            sustituyeA = t.id, sustituido = false, motivo = motivo, nota = limpia,
            corregidoPor = cambios.actor().empleadoId, corregidoTs = ahora,
        )
        cambios.sustituir(t, nueva)
        cambios.anotar(TipoEvento.TRAMO_CORREGIDO, ahora, nueva, t)
        nueva.id
    }
}

/** Anula un tramo fichado por error: la versión nueva queda anulada y no suma. Devuelve su id. */
class AnularTramo @Inject constructor(
    private val tx: Transaccion,
    private val cambios: CambiosDeTramo,
) {
    suspend operator fun invoke(id: String, motivo: MotivoCorreccion, nota: String?): String = tx.ejecutar {
        cambios.exigir()
        val limpia = notaDe(motivo, nota)
        val t = cambios.vigente(id)
        val ahora = cambios.ahora()
        val nueva = t.copy(
            id = cambios.nuevoId(), sustituyeA = t.id, sustituido = false, estado = EstadoTramo.ANULADO,
            motivo = motivo, nota = limpia, corregidoPor = cambios.actor().empleadoId, corregidoTs = ahora,
        )
        cambios.sustituir(t, nueva)
        cambios.anotar(TipoEvento.TRAMO_ANULADO, ahora, nueva, t)
        nueva.id
    }
}

/** Añade un tramo para quien olvidó fichar, marcado «añadido por el encargado». Devuelve su id. */
class AnadirTramo @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val cambios: CambiosDeTramo,
) {
    suspend operator fun invoke(empleadoId: String, entrada: Long, salida: Long, motivo: MotivoCorreccion, nota: String?): String = tx.ejecutar {
        cambios.exigir()
        if (esEncargado(empleadoId)) throw ErrorCuenta.TransicionInvalida("El encargado no ficha")
        // Puede estar de baja o fuera de su vigencia: se corrige el pasado.
        empleados.empleado(empleadoId)?.takeIf { it.id != CAMARERO_GENERICO_ID } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        val limpia = notaDe(motivo, nota)
        val ahora = cambios.ahora()
        cambios.comprobarHoras(empleadoId, entrada, salida, ahora, ignorarId = null)
        val nueva = Tramo(
            id = cambios.nuevoId(), empleadoId = empleadoId, jornada = cambios.jornadaDe(entrada), entrada = entrada, salida = salida,
            origen = OrigenTramo.ANADIDO, relojSospechoso = false, sustituyeA = null, sustituido = false,
            estado = EstadoTramo.VIGENTE, motivo = motivo, nota = limpia, corregidoPor = cambios.actor().empleadoId, corregidoTs = ahora,
        )
        cambios.insertar(nueva)
        cambios.anotar(TipoEvento.TRAMO_ANADIDO, ahora, nueva, anterior = null)
        nueva.id
    }
}
