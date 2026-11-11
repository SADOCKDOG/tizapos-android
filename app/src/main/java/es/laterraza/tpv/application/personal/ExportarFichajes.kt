package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.Tramo
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Mensaje si la tablet no puede guardar en Descargas (API 29 o más). */
const val NECESITA_ANDROID_10 = "Exportar CSV necesita Android 10 o superior"

/** Guarda [contenido] en Descargas con [nombre] y devuelve el nombre final (Android puede añadir « (1)»). */
interface GuardarDescarga {
    suspend fun guardar(nombre: String, mime: String, contenido: ByteArray): String
}

const val CABECERA_CSV = "Empleado;Jornada;Entrada;Salida;Minutos;Estado;Entrada original;Salida original;Motivo;Nota;Corregido por;Corregido el"

private val FECHA_CSV = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val FECHA_HORA_CSV = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Mes completo → `fichajes_2026-11.csv`; si no, `fichajes_2026-11-01_2026-11-30.csv`. */
fun nombreCsv(desde: LocalDate, hasta: LocalDate): String {
    val mes = YearMonth.from(desde)
    val esMesEntero = desde == mes.atDay(1) && hasta == mes.atEndOfMonth() && YearMonth.from(hasta) == mes
    return if (esMesEntero) "fichajes_${mes}.csv" else "fichajes_${desde}_${hasta}.csv"
}

/**
 * Exportar los fichajes a papel y CSV (spec §6): solo el encargado, un empleado o todos,
 * un mes o un rango de jornadas. La impresión encola un trabajo de caja y deja su evento;
 * el CSV va a Descargas y deja el mismo evento con el fichero final.
 */
class ExportarFichajes @Inject constructor(
    private val tx: Transaccion,
    private val tramos: TramosRepository,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val descargas: GuardarDescarga,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val ids: IdGenerator,
) {
    /**
     * El CSV en bytes: BOM UTF-8, separador `;` y una fila por tramo vigente o anulado.
     * [historial] es el historial de cada tramo con corrección (de la original a la vigente);
     * [hoy] decide «Sin salida» frente a «En curso» en un tramo abierto.
     */
    fun csv(tramos: List<Tramo>, historial: Map<String, List<Tramo>>, nombre: (String) -> String, hoy: LocalDate): ByteArray {
        fun campo(valor: String): String =
            if (valor.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + valor.replace("\"", "\"\"") + "\""
            } else valor

        fun fechaHora(ts: Long): String = FECHA_HORA_CSV.format(Instant.ofEpochMilli(ts).atZone(zona))

        val lineas = mutableListOf(CABECERA_CSV)
        for (t in tramos) {
            val historico = historial[t.id].orEmpty()
            val original = historico.firstOrNull()
            // Solo se muestran los originales si hubo corrección o anulación (hay versión anterior).
            val corregido = t.sustituyeA != null || historico.size > 1
            val salida = when {
                t.salida == null && t.jornada < hoy -> "Sin salida"
                t.salida == null -> "En curso"
                else -> fechaHora(t.salida)
            }
            val minutos = if (t.salida == null) "" else t.minutos().toString()
            val estado = if (t.estado == EstadoTramo.ANULADO) "Anulado" else "Vigente"
            val fila = listOf(
                nombre(t.empleadoId),
                FECHA_CSV.format(t.jornada),
                fechaHora(t.entrada),
                salida,
                minutos,
                estado,
                if (corregido && original != null) fechaHora(original.entrada) else "",
                if (corregido && original != null) original.salida?.let(::fechaHora) ?: "" else "",
                t.motivo?.texto ?: "",
                t.nota ?: "",
                t.corregidoPor?.let(nombre) ?: "",
                t.corregidoTs?.let(::fechaHora) ?: "",
            ).joinToString(";") { campo(it) }
            lineas += fila
        }
        val texto = lineas.joinToString("\r\n") + "\r\n"
        return byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + texto.toByteArray(Charsets.UTF_8)
    }

    /**
     * Guarda el CSV en Descargas y devuelve el nombre final. Los datos se leen en una transacción, el fichero se
     * escribe fuera de ella y el evento del Registro se anota después, en la suya: si no se puede guardar, no
     * queda ningún evento y el error dice por qué.
     */
    suspend fun guardarCsv(empleadoId: String?, desde: LocalDate, hasta: LocalDate): String {
        exigirEncargado(sesion, QUE)
        val nombre = nombreCsv(desde, hasta)
        val nombreDe = nombresParaPapel(empleados.todos())
        val bytes = tx.ejecutar {
            val vigentes = tramos.vigentes(empleadoId, desde, hasta)
            val historial = vigentes.filter { it.sustituyeA != null }
                .associate { it.id to tramos.historial(it.id) }
            csv(vigentes, historial, nombreDe, jornada.hoy())
        }
        val final = try {
            descargas.guardar(nombre, "text/csv", bytes)
        } catch (e: ErrorCuenta) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val motivo = e.message?.takeIf { it.isNotBlank() }
            throw ErrorCuenta.TransicionInvalida(if (motivo == null) "No se pudo guardar el CSV" else "No se pudo guardar el CSV: $motivo")
        }
        val ts = reloj.ahora()
        val idEmpleado = empleadoId ?: "*"
        val nombreEmpleado = empleadoId?.let { nombreDe(it) } ?: "Todos"
        tx.ejecutar {
            auditoria.registrar(
                nuevoEvento(ids, ts, sesion.actor(), TipoEvento.FICHAJES_EXPORTADOS, TipoEntidad.TRAMO, idEmpleado,
                    mapOf(
                        "formato" to "CSV",
                        "desde" to desde.toString(),
                        "hasta" to hasta.toString(),
                        "empleadoId" to idEmpleado,
                        "nombre" to nombreEmpleado,
                        "fichero" to final,
                    )),
            )
        }
        return final
    }

    /** Encola el resumen a papel por la impresora de caja y deja su evento. */
    suspend fun imprimir(empleadoId: String?, desde: LocalDate, hasta: LocalDate) {
        exigirEncargado(sesion, QUE)
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        val ts = reloj.ahora()
        val idEmpleado = empleadoId ?: "*"
        val origenId = "$idEmpleado|$desde|$hasta"
        val nombreDe = nombresParaPapel(empleados.todos())
        val nombreEmpleado = empleadoId?.let { nombreDe(it) } ?: "Todos"
        tx.ejecutar {
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.FICHAJES, origenId, ts, sesion.actor().empleadoId)))
            auditoria.registrar(
                nuevoEvento(ids, ts, sesion.actor(), TipoEvento.FICHAJES_EXPORTADOS, TipoEntidad.TRAMO, idEmpleado,
                    mapOf(
                        "formato" to "Papel",
                        "desde" to desde.toString(),
                        "hasta" to hasta.toString(),
                        "empleadoId" to idEmpleado,
                        "nombre" to nombreEmpleado,
                    )),
            )
        }
    }

    private companion object {
        const val QUE = "exportar los fichajes"
    }
}
