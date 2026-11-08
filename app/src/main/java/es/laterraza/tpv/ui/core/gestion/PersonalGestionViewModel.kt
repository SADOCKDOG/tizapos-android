package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.personal.CasosPersonal
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Alta (id null), cambio de PIN de un empleado ya dado de alta (el nombre no se toca) o, con [soloFechas], cambio de su
 * vigencia. [desde] y [hasta] son jornadas de negocio; [hasta] null es indefinido.
 */
data class FichaEmpleado(
    val id: String?,
    val nombre: String,
    val pin: String = "",
    val repetido: String = "",
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    val soloFechas: Boolean = false,
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaPersonal(
    val empleados: List<Empleado> = emptyList(),
    val ficha: FichaEmpleado? = null,
    val cargada: Boolean = false,
    /** La jornada en curso, para el estado de cada ficha; null mientras carga. */
    val hoy: LocalDate? = null,
    val ocultarVencidos: Boolean = false,
)

private fun Empleado.vencido(hoy: LocalDate) = validoHasta?.let { hoy > it } == true

class PersonalGestionViewModel(private val casos: CasosPersonal) : VistaModeloBase() {

    private val ficha = MutableStateFlow<FichaEmpleado?>(null)
    private val ocultar = MutableStateFlow(false)

    /** Los vencidos van al final (el orden de dentro se conserva) y, si se pide, se esconden. */
    val estado: StateFlow<VistaPersonal> =
        combine(casos.consultar().map { it to casos.jornada.hoy() }, ficha, ocultar) { (l, hoy), f, o ->
            val (vigentes, vencidos) = l.partition { !it.vencido(hoy) }
            VistaPersonal(if (o) vigentes else vigentes + vencidos, f, cargada = true, hoy = hoy, ocultarVencidos = o)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaPersonal())

    /** Alta nueva: empieza en la jornada en curso y sin fecha de fin. */
    fun nuevo() = lanzar { val hoy = casos.jornada.hoy(); ficha.update { FichaEmpleado(null, "", desde = hoy) } }

    fun cambiarPin(e: Empleado) = ficha.update { FichaEmpleado(e.id, e.nombre) }

    /** Cambiar Desde y Hasta de un camarero; el encargado no tiene vigencia. */
    fun cambiarFechas(e: Empleado) {
        if (e.rol == RolEmpleado.ENCARGADO) return
        ficha.update { FichaEmpleado(e.id, e.nombre, desde = e.validoDesde, hasta = e.validoHasta, soloFechas = true) }
    }

    fun cambiar(f: FichaEmpleado) = ficha.update { f }

    fun cerrarFicha() = ficha.update { null }

    fun ocultarVencidos(ocultar: Boolean) = this.ocultar.update { ocultar }

    fun elegirDesde(dia: LocalDate) = ficha.update { it?.copy(desde = dia, errores = emptyList()) }

    fun elegirHasta(dia: LocalDate) = ficha.update { it?.copy(hasta = dia, errores = emptyList()) }

    fun hastaIndefinido() = ficha.update { it?.copy(hasta = null, errores = emptyList()) }

    /** Hasta la jornada en curso. */
    fun hastaSoloHoy() = lanzar { elegirHasta(casos.jornada.hoy()) }

    /** Hasta el próximo domingo, o hoy si hoy es domingo, contando por la jornada en curso. */
    fun hastaFinDeSemana() = lanzar { elegirHasta(casos.jornada.hoy().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))) }

    private var guardando = false

    fun guardar() {
        val f = ficha.value ?: return
        if (guardando) return
        guardando = true
        lanzar {
            try {
                if (f.id == null) {
                    casos.alta(f.nombre, f.pin, f.repetido, f.desde, f.hasta)
                    avisar("Empleado añadido")
                } else if (f.soloFechas) {
                    casos.cambiarVigencia(f.id, f.desde ?: LocalDate.MIN, f.hasta)
                    avisar("Fechas de ${f.nombre} cambiadas")
                } else {
                    casos.cambiarPin(f.id, f.pin, f.repetido)
                    avisar("PIN de ${f.nombre} cambiado")
                }
                cerrarFicha()
            } catch (e: ErrorCuenta.DatosNoValidos) {
                ficha.update { it?.copy(errores = e.errores) }
            } finally {
                guardando = false
            }
        }
    }

    fun darDeBaja(e: Empleado) = lanzar {
        casos.baja(e.id)
        avisar("${e.nombre} dado de baja")
    }

    fun recuperar(e: Empleado) = lanzar {
        casos.recuperar(e.id)
        avisar("${e.nombre} recuperado")
    }
}
