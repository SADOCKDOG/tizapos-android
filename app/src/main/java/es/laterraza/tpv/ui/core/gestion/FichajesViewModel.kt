package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.CAMARERO_GENERICO_ID
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.domain.personal.minutosPorJornada
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Un tramo en la lista de Gestión › Fichajes, con sus horas ya escritas. */
data class FilaTramo(
    val tramo: Tramo,
    /** «12:00», o «00:30 del 09/11» si no es el día de la jornada. */
    val entrada: String,
    /** La hora, «Sin salida» (abierto de una jornada pasada) o «En curso» (abierto de la jornada de hoy). */
    val salida: String,
    /** «4 h 00 min», o «—» si está abierto. La de un anulado se enseña tachada y no suma. */
    val duracion: String,
    /** Abierto de una jornada pasada: un olvido que el encargado tiene que corregir. */
    val sinSalida: Boolean,
    val anulado: Boolean,
    /** «añadido», «corregido», «anulado» y «reloj dudoso», las que tenga. */
    val marcas: List<String>,
    /** Tiene versiones anteriores: al tocarlo se ve su historial. */
    val conHistorial: Boolean,
) {
    val id: String get() = tramo.id
}

/** Los tramos de un empleado en una jornada, con el total del día (sin los anulados). */
data class BloqueEmpleado(val empleadoId: String, val nombre: String, val filas: List<FilaTramo>, val total: String)

data class JornadaFichajes(val jornada: LocalDate, val bloques: List<BloqueEmpleado>)

enum class TipoDialogoTramo { CORREGIR, ANULAR, ANADIR }

/**
 * El diálogo de corregir, anular o añadir. Las horas se escriben «HH:mm»: la entrada es de [jornada] (antes de la hora
 * de inicio de jornada, la madrugada del día siguiente) y la salida, del mismo día que la entrada o, con
 * [diaSiguiente], del siguiente (un tramo de 20:00 a 02:00).
 */
data class DialogoTramo(
    val tipo: TipoDialogoTramo,
    val tramoId: String? = null,
    val empleadoId: String? = null,
    val jornada: LocalDate,
    val entrada: String = "",
    val salida: String = "",
    val diaSiguiente: Boolean = false,
    val motivo: MotivoCorreccion? = null,
    val nota: String = "",
    /** Al anular: a quién y qué horas («Paco · 17:00–19:30»). */
    val resumen: String? = null,
    val errores: List<ErrorCampo> = emptyList(),
)

/** Una versión del historial de un tramo, de la original a la vigente. */
data class LineaHistorial(val titulo: String, val horas: String, val detalle: String?)

data class VistaFichajes(
    /** Las jornadas elegidas; null hasta que se abre la pestaña. */
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    /** El empleado del filtro, o null para todos. */
    val empleadoId: String? = null,
    /** Los camareros que se pueden elegir (también los de baja: sus tramos se conservan). */
    val empleados: List<Empleado> = emptyList(),
    val jornadas: List<JornadaFichajes> = emptyList(),
    /** La hora a la que empieza la jornada: lo anterior es la madrugada del día siguiente. */
    val inicioJornada: LocalTime = LocalTime.of(6, 0),
    val dialogo: DialogoTramo? = null,
    val historial: List<LineaHistorial>? = null,
)

private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")
private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

internal const val CAMPO_GENERAL = "general"

/** «4 h 05 min». */
internal fun textoMinutos(minutos: Long): String = "${minutos / 60} h ${(minutos % 60).toString().padStart(2, '0')} min"

/**
 * Gestión › Fichajes (spec §5): los tramos de un empleado o de todos en un día o un rango de jornadas, y corregir,
 * anular y añadir con motivo. Crearlo no consulta nada; la pestaña empieza a mirar los tramos al abrirse
 * ([abrir]) y deja de hacerlo al cerrarse ([cerrar]). Solo se ve dentro de Gestión, es decir, el encargado.
 */
class FichajesViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaFichajes())
    val estado: StateFlow<VistaFichajes> = _estado.asStateFlow()

    /** Lo que se está mirando: una elección nueva lo sustituye. */
    private var carga: Job? = null
    private var guardando = false

    /** Al abrir la pestaña: la primera vez, hoy; después, las mismas fechas y el mismo filtro. */
    fun abrir() {
        val v = _estado.value
        if (v.desde == null || v.hasta == null) hoy() else consultar(v.desde, v.hasta, v.empleadoId)
    }

    /** Al salir de la pestaña deja de mirar los tramos. */
    fun cerrar() {
        carga?.cancel()
        carga = null
    }

    fun hoy() {
        carga?.cancel()
        carga = lanzar {
            val d = casos.jornada.hoy()
            mirar(d, d, _estado.value.empleadoId)
        }
    }

    fun elegirDia(dia: LocalDate) = elegirRango(dia, dia)

    /** Las dos fechas en cualquier orden. */
    fun elegirRango(una: LocalDate, otra: LocalDate) = consultar(minOf(una, otra), maxOf(una, otra), _estado.value.empleadoId)

    fun diaAnterior() {
        val desde = _estado.value.desde ?: return
        elegirDia(desde.minusDays(1))
    }

    fun diaSiguiente() {
        val hasta = _estado.value.hasta ?: return
        elegirDia(hasta.plusDays(1))
    }

    /** Un empleado, o null para todos. */
    fun elegirEmpleado(id: String?) {
        val v = _estado.value
        if (v.desde == null || v.hasta == null) return
        consultar(v.desde, v.hasta, id)
    }

    private fun consultar(desde: LocalDate, hasta: LocalDate, empleadoId: String?) {
        carga?.cancel()
        carga = lanzar { mirar(desde, hasta, empleadoId) }
    }

    private suspend fun mirar(desde: LocalDate, hasta: LocalDate, empleadoId: String?) {
        val todos = casos.empleados.todos()
        val inicio = leerHora(casos.ajustes.valor(Ajuste.INICIO_JORNADA))
        val camareros = todos.filter { it.rol == RolEmpleado.CAMARERO && it.id != CAMARERO_GENERICO_ID }
        _estado.update { it.copy(desde = desde, hasta = hasta, empleadoId = empleadoId, empleados = camareros, inicioJornada = inicio) }
        casos.consultarTramos.observar(empleadoId, desde, hasta).collect { tramos ->
            val hoy = casos.jornada.hoy()
            _estado.update { it.copy(jornadas = agrupar(tramos, todos, hoy)) }
        }
    }

    private fun agrupar(tramos: List<Tramo>, todos: List<Empleado>, hoy: LocalDate): List<JornadaFichajes> {
        val orden = todos.withIndex().associate { (i, e) -> e.id to i }
        val nombres = todos.associate { it.id to it.nombre }
        return tramos.groupBy { it.jornada }.toSortedMap().map { (jornada, delDia) ->
            val bloques = delDia.groupBy { it.empleadoId }.entries
                .sortedWith(compareBy({ orden[it.key] ?: Int.MAX_VALUE }, { it.key }))
                .map { (empleadoId, suyos) ->
                    val ordenados = suyos.sortedWith(compareBy({ it.entrada }, { it.id }))
                    BloqueEmpleado(
                        empleadoId, nombres[empleadoId] ?: empleadoId, ordenados.map { fila(it, hoy) },
                        textoMinutos(minutosPorJornada(ordenados)[jornada] ?: 0),
                    )
                }
            JornadaFichajes(jornada, bloques)
        }
    }

    private fun momento(ts: Long): ZonedDateTime = Instant.ofEpochMilli(ts).atZone(casos.zona)

    /** La hora, con el día si no es el de la jornada. */
    private fun horaEn(ts: Long, jornada: LocalDate): String {
        val m = momento(ts)
        return if (m.toLocalDate() == jornada) m.format(HORA) else "${m.format(HORA)} del ${m.format(DIA_MES)}"
    }

    private fun fila(t: Tramo, hoy: LocalDate): FilaTramo {
        val anulado = t.estado == EstadoTramo.ANULADO
        val salida = t.salida
        val sinSalida = salida == null && !anulado && t.jornada < hoy
        val marcas = buildList {
            if (t.origen == OrigenTramo.ANADIDO) add("añadido")
            if (t.sustituyeA != null && !anulado) add("corregido")
            if (anulado) add("anulado")
            if (t.relojSospechoso) add("reloj dudoso")
        }
        return FilaTramo(
            tramo = t,
            entrada = horaEn(t.entrada, t.jornada),
            salida = when {
                salida != null -> horaEn(salida, t.jornada)
                sinSalida || anulado -> "Sin salida"
                else -> "En curso"
            },
            duracion = salida?.let { textoMinutos(((it - t.entrada) / 60_000).coerceAtLeast(0)) } ?: "—",
            sinSalida = sinSalida,
            anulado = anulado,
            marcas = marcas,
            conHistorial = t.sustituyeA != null,
        )
    }

    private fun tramo(id: String): Tramo? =
        _estado.value.jornadas.flatMap { it.bloques }.flatMap { it.filas }.firstOrNull { it.id == id }?.tramo

    private fun nombre(empleadoId: String?): String =
        _estado.value.empleados.firstOrNull { it.id == empleadoId }?.nombre ?: empleadoId.orEmpty()

    private fun horas(t: Tramo): String {
        val entrada = momento(t.entrada).format(HORA)
        return "$entrada–" + (t.salida?.let { momento(it).format(HORA) } ?: "Sin salida")
    }

    /** Corregir la entrada y la salida (también poner la que falta), con las horas del tramo ya escritas. */
    fun corregir(id: String) {
        val t = tramo(id) ?: return
        val salida = t.salida
        _estado.update {
            it.copy(
                dialogo = DialogoTramo(
                    TipoDialogoTramo.CORREGIR, tramoId = t.id, empleadoId = t.empleadoId, jornada = t.jornada,
                    entrada = momento(t.entrada).format(HORA), salida = salida?.let { s -> momento(s).format(HORA) }.orEmpty(),
                    diaSiguiente = salida != null && momento(salida).toLocalDate() > momento(t.entrada).toLocalDate(),
                    resumen = "${nombre(t.empleadoId)} · ${horas(t)}",
                ),
            )
        }
    }

    fun anular(id: String) {
        val t = tramo(id) ?: return
        _estado.update {
            it.copy(
                dialogo = DialogoTramo(
                    TipoDialogoTramo.ANULAR, tramoId = t.id, empleadoId = t.empleadoId, jornada = t.jornada,
                    resumen = "${nombre(t.empleadoId)} · ${horas(t)}",
                ),
            )
        }
    }

    /** Añadir un tramo para quien olvidó fichar: el del filtro, si hay uno, y la última jornada que se ve. */
    fun anadir() {
        val v = _estado.value
        val jornada = v.hasta ?: return
        _estado.update { it.copy(dialogo = DialogoTramo(TipoDialogoTramo.ANADIR, empleadoId = v.empleadoId, jornada = jornada)) }
    }

    /** Lo que se escribe o elige en el diálogo; borra los errores de antes. */
    fun cambiar(d: DialogoTramo) = _estado.update { it.copy(dialogo = d.copy(errores = emptyList())) }

    fun cerrarDialogo() = _estado.update { it.copy(dialogo = null) }

    private fun errores(lista: List<ErrorCampo>) = _estado.update { it.copy(dialogo = it.dialogo?.copy(errores = lista)) }

    /** El instante de una hora de [jornada]: antes de la hora de inicio es la madrugada del día siguiente. */
    private fun instante(jornada: LocalDate, hora: LocalTime, inicio: LocalTime): ZonedDateTime =
        (if (hora < inicio) jornada.plusDays(1) else jornada).atTime(hora).atZone(casos.zona)

    /**
     * Comprueba lo que se puede comprobar aquí (motivo, horas bien escritas, a quién) y llama al caso. Los errores
     * del dominio se quedan en el diálogo y no se guarda nada.
     */
    fun guardar() {
        val d = _estado.value.dialogo ?: return
        if (guardando) return
        val inicio = _estado.value.inicioJornada
        val mal = mutableListOf<ErrorCampo>()
        if (d.tipo == TipoDialogoTramo.ANADIR && d.empleadoId == null) mal += ErrorCampo("empleado", "Elige a quién")
        var entrada: ZonedDateTime? = null
        var salida: ZonedDateTime? = null
        if (d.tipo != TipoDialogoTramo.ANULAR) {
            val hEntrada = horaEscrita(d.entrada)
            if (hEntrada == null) mal += ErrorCampo("entrada", MENSAJE_HORA) else entrada = instante(d.jornada, hEntrada, inicio)
            when {
                d.salida.isBlank() && d.tipo == TipoDialogoTramo.ANADIR -> mal += ErrorCampo("salida", "Escribe la hora de salida")
                d.salida.isBlank() -> Unit // Corregir puede dejarlo sin salida.
                else -> {
                    val hSalida = horaEscrita(d.salida)
                    if (hSalida == null) {
                        mal += ErrorCampo("salida", MENSAJE_HORA)
                    } else if (entrada != null) {
                        val dia = entrada.toLocalDate().let { if (d.diaSiguiente) it.plusDays(1) else it }
                        salida = dia.atTime(hSalida).atZone(casos.zona)
                    }
                }
            }
        }
        val motivo = d.motivo
        if (motivo == null) mal += ErrorCampo("motivo", "Elige un motivo")
        if (mal.isNotEmpty() || motivo == null) return errores(mal)

        val msEntrada = entrada?.toInstant()?.toEpochMilli()
        val msSalida = salida?.toInstant()?.toEpochMilli()
        guardando = true
        lanzar {
            try {
                when (d.tipo) {
                    TipoDialogoTramo.CORREGIR -> {
                        casos.corregirTramo(d.tramoId!!, msEntrada!!, msSalida, motivo, d.nota)
                        avisar("Fichaje corregido")
                    }
                    TipoDialogoTramo.ANULAR -> {
                        casos.anularTramo(d.tramoId!!, motivo, d.nota)
                        avisar("Fichaje anulado")
                    }
                    TipoDialogoTramo.ANADIR -> {
                        casos.anadirTramo(d.empleadoId!!, msEntrada!!, msSalida!!, motivo, d.nota)
                        avisar("Fichaje añadido")
                    }
                }
                cerrarDialogo()
            } catch (e: ErrorCuenta.DatosNoValidos) {
                errores(e.errores)
            } catch (e: ErrorCuenta) {
                errores(listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))
            } finally {
                guardando = false
            }
        }
    }

    /** Todas las versiones del tramo, de la original a la vigente, con quién, cuándo y por qué cambió cada una. */
    fun verHistorial(id: String) = lanzar {
        val nombres = casos.empleados.todos().associate { it.id to it.nombre }
        val lineas = casos.consultarTramos.historial(id).map { v ->
            val titulo = when {
                v.sustituyeA == null && v.origen == OrigenTramo.ANADIDO -> "Añadido"
                v.sustituyeA == null -> "Fichado"
                v.estado == EstadoTramo.ANULADO -> "Anulado"
                else -> "Corregido"
            }
            val detalle = v.corregidoPor?.let { quien ->
                listOfNotNull(
                    nombres[quien] ?: quien,
                    v.corregidoTs?.let { momento(it).format(FECHA_HORA) },
                    v.motivo?.texto,
                    v.nota,
                ).joinToString(" · ")
            }
            LineaHistorial(titulo, horas(v), detalle)
        }
        _estado.update { it.copy(historial = lineas) }
    }

    fun cerrarHistorial() = _estado.update { it.copy(historial = null) }
}
