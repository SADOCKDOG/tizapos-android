package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.textoHorasMinutos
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
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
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
 * [diaSiguiente], del siguiente (un tramo de 20:00 a 02:00). Una hora que no se toca conserva su instante; una
 * hora tocada que cae en la que se repite en octubre toma el desfase del original, y una que no existe (marzo) no
 * se guarda.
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
    /** Al corregir, el tramo tal como estaba: una hora que no se toca conserva su instante. */
    val original: Tramo? = null,
)

/** Una versión del historial de un tramo, de la original a la vigente. */
data class LineaHistorial(val titulo: String, val horas: String, val detalle: String?)

/** El diálogo de exportar: empleado o todos, un mes o un rango, y el aviso de lo hecho. */
data class DialogoExportar(
    val empleadoId: String? = null,
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    /** Nombre final del CSV guardado, o null si aún no se ha guardado. */
    val guardado: String? = null,
    val error: String? = null,
    /** Imprimiendo o guardando: los botones se desactivan y una segunda pulsación no hace nada. */
    val ocupado: Boolean = false,
)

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
    val exportar: DialogoExportar? = null,
)

private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")
private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

internal const val CAMPO_GENERAL = "general"

private const val HORA_INEXISTENTE = "Esa hora no existe ese día (cambio de hora)"

/** «4 h 05 min». */
internal fun textoMinutos(minutos: Long): String = textoHorasMinutos(minutos)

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
        // Al volver, nada de un diálogo o un historial de un tramo que quizá ya cambió.
        _estado.update { it.copy(dialogo = null, historial = null) }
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
                    diaSiguiente = diaSiguiente(t),
                    resumen = "${nombre(t.empleadoId)} · ${horas(t)}",
                    original = t,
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

    private fun diaSiguiente(t: Tramo): Boolean =
        t.salida?.let { momento(it).toLocalDate() > momento(t.entrada).toLocalDate() } == true

    /**
     * El instante de una hora local escrita. En la hora que se repite al pasar al horario de invierno, el desfase de
     * [referencia] (el instante original de esa hora) o, sin él, el primero; null si la hora no existe (marzo).
     */
    private fun resolver(local: LocalDateTime, referencia: Long?): ZonedDateTime? {
        val desfases = casos.zona.rules.getValidOffsets(local)
        if (desfases.isEmpty()) return null
        return ZonedDateTime.ofLocal(local, casos.zona, referencia?.let { momento(it).offset })
    }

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
        val original = d.original
        var entrada: ZonedDateTime? = null
        var salida: ZonedDateTime? = null
        if (d.tipo != TipoDialogoTramo.ANULAR) {
            val hEntrada = horaEscrita(d.entrada)
            when {
                hEntrada == null -> mal += ErrorCampo("entrada", MENSAJE_HORA)
                // Sin tocar: el instante de siempre, también en la hora que se repite.
                original != null && d.entrada == momento(original.entrada).format(HORA) -> entrada = momento(original.entrada)
                else -> {
                    val dia = if (hEntrada < inicio) d.jornada.plusDays(1) else d.jornada
                    entrada = resolver(dia.atTime(hEntrada), original?.entrada)
                    if (entrada == null) mal += ErrorCampo("entrada", HORA_INEXISTENTE)
                }
            }
            val salidaOriginal = original?.salida
            when {
                d.salida.isBlank() && d.tipo == TipoDialogoTramo.ANADIR -> mal += ErrorCampo("salida", "Escribe la hora de salida")
                d.salida.isBlank() -> Unit // Corregir puede dejarlo sin salida.
                horaEscrita(d.salida) == null -> mal += ErrorCampo("salida", MENSAJE_HORA)
                salidaOriginal != null && d.salida == momento(salidaOriginal).format(HORA) && d.diaSiguiente == diaSiguiente(original) ->
                    salida = momento(salidaOriginal)
                entrada != null -> {
                    val dia = entrada.toLocalDate().let { if (d.diaSiguiente) it.plusDays(1) else it }
                    salida = resolver(dia.atTime(horaEscrita(d.salida)), salidaOriginal)
                    if (salida == null) mal += ErrorCampo("salida", HORA_INEXISTENTE)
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

    /** Abre el diálogo de exportar con las fechas y el empleado que se están mirando. */
    fun exportar() {
        val v = _estado.value
        _estado.update { it.copy(exportar = DialogoExportar(empleadoId = v.empleadoId, desde = v.desde, hasta = v.hasta)) }
    }

    fun cerrarExportar() = _estado.update { it.copy(exportar = null) }

    fun cambiarExportar(d: DialogoExportar) = _estado.update {
        if (it.exportar?.ocupado == true) it else it.copy(exportar = d.copy(guardado = null, error = null, ocupado = false))
    }

    /** En el diálogo: un mes entero (el de la jornada de hoy). */
    fun mesExportar() = lanzar {
        val d = _estado.value.exportar ?: return@lanzar
        if (d.ocupado) return@lanzar
        val mes = YearMonth.from(casos.jornada.hoy())
        _estado.update { it.copy(exportar = d.copy(desde = mes.atDay(1), hasta = mes.atEndOfMonth(), guardado = null, error = null)) }
    }

    /** En el diálogo: un rango, en cualquier orden. */
    fun elegirRangoExportar(una: LocalDate, otra: LocalDate) {
        val d = _estado.value.exportar ?: return
        if (d.ocupado) return
        _estado.update { it.copy(exportar = d.copy(desde = minOf(una, otra), hasta = maxOf(una, otra), guardado = null, error = null)) }
    }

    /** Guarda el CSV en Descargas y deja «Guardado en Descargas: fichajes_2026-11.csv». */
    fun guardarCsv() {
        val d = _estado.value.exportar ?: return
        val desde = d.desde
        val hasta = d.hasta
        if (desde == null || hasta == null || d.ocupado) return
        ocuparExportar()
        lanzar {
            try {
                val nombre = casos.exportarFichajes.guardarCsv(d.empleadoId, desde, hasta)
                _estado.update { it.copy(exportar = it.exportar?.copy(guardado = nombre, error = null)) }
                avisar("Guardado en Descargas: $nombre")
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(exportar = it.exportar?.copy(error = e.message)) }
            } finally {
                liberarExportar()
            }
        }
    }

    /** Encola el resumen a papel por la impresora de caja. */
    fun imprimir() {
        val d = _estado.value.exportar ?: return
        val desde = d.desde
        val hasta = d.hasta
        if (desde == null || hasta == null || d.ocupado) return
        ocuparExportar()
        lanzar {
            try {
                casos.exportarFichajes.imprimir(d.empleadoId, desde, hasta)
                avisar("Imprimiendo el resumen de fichajes")
                cerrarExportar()
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(exportar = it.exportar?.copy(error = e.message)) }
            } finally {
                liberarExportar()
            }
        }
    }

    // Se marca antes de lanzar el trabajo, en el mismo hilo: una segunda pulsación ya ve el diálogo ocupado.
    private fun ocuparExportar() = _estado.update { it.copy(exportar = it.exportar?.copy(ocupado = true, error = null, guardado = null)) }

    private fun liberarExportar() = _estado.update { it.copy(exportar = it.exportar?.copy(ocupado = false)) }
}
