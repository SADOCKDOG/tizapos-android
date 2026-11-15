package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.cobro.leerImporte
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalTime

/** Lo que enseña Gestión › Caja: el texto de cada campo (lo escrito o, si no, lo guardado) y sus errores. */
data class VistaCajaGestion(
    val fondo: String = "",
    val inicio: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

private data class EdicionCaja(val fondo: String? = null, val inicio: String? = null, val errores: List<ErrorCampo> = emptyList())

private val HORA_VALIDA = Regex("""([01]\d|2[0-3]):[0-5]\d""")

/** Lo que se dice si una hora no se entiende; lo comparten Caja y Fichajes. */
internal const val MENSAJE_HORA = "Escribe la hora como HH:mm, por ejemplo 06:00"

/** Una hora escrita como «HH:mm», o null si no lo es: en Gestión una hora mal escrita es un error, no un valor por defecto. */
internal fun horaEscrita(texto: String): LocalTime? = texto.trim().takeIf { HORA_VALIDA.matches(it) }?.let(LocalTime::parse)

private const val CAMPO_FONDO = "fondo"
private const val CAMPO_INICIO = "inicio"

/** Un importe tal como se teclearía: «150» o «150,50». Lo usa también Gestión › Stock. */
internal fun textoEuros(c: Cents): String =
    if (c.value % 100 == 0L) "${c.value / 100}" else "${c.value / 100},${(c.value % 100).toString().padStart(2, '0')}"

/** Fondo fijo de la caja y hora de inicio de la jornada. Un valor no válido da error en su campo y no se guarda. */
class CajaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(EdicionCaja())

    val estado: StateFlow<VistaCajaGestion> = combine(
        casos.ajustes.observar(Ajuste.FONDO_FIJO_CENTS),
        casos.ajustes.observar(Ajuste.INICIO_JORNADA),
        local,
    ) { fondo, inicio, l ->
        VistaCajaGestion(
            fondo = l.fondo ?: fondo?.toLongOrNull()?.takeIf { it >= 0 }?.let { textoEuros(Cents(it)) }.orEmpty(),
            inicio = l.inicio ?: leerHora(inicio).toString(),
            errores = l.errores,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCajaGestion())

    fun cambiarFondo(texto: String) {
        local.value = local.value.copy(fondo = texto, errores = local.value.errores.filter { it.campo != CAMPO_FONDO })
    }

    fun cambiarInicio(texto: String) {
        local.value = local.value.copy(inicio = texto, errores = local.value.errores.filter { it.campo != CAMPO_INICIO })
    }

    fun guardarFondo() {
        val importe = leerImporte(estado.value.fondo)
        if (importe == null) {
            error(CAMPO_FONDO, "Escribe un importe en euros, por ejemplo 150 o 150,50")
            return
        }
        lanzar {
            try {
                val antes = casos.ajustes.valor(Ajuste.FONDO_FIJO_CENTS)?.toLongOrNull()
                casos.cambiarAjustesCaja.fondoFijo(importe)
                terminar(CAMPO_FONDO, cambiado = antes != importe.value, aviso = "Fondo fijo guardado")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.value = local.value.copy(errores = local.value.errores.filter { it.campo != CAMPO_FONDO } + e.errores)
            }
        }
    }

    fun guardarInicio() {
        // `leerHora` da 06:00 a lo que no entiende: aquí un valor malo es un error, no un cambio en silencio.
        val hora = horaEscrita(estado.value.inicio)
        if (hora == null) {
            error(CAMPO_INICIO, MENSAJE_HORA)
            return
        }
        lanzar {
            try {
                val antes = leerHora(casos.ajustes.valor(Ajuste.INICIO_JORNADA))
                casos.cambiarAjustesCaja.inicioJornada(hora)
                terminar(CAMPO_INICIO, cambiado = antes != hora, aviso = "Hora de inicio guardada")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.value = local.value.copy(errores = local.value.errores.filter { it.campo != CAMPO_INICIO } + e.errores)
            }
        }
    }

    private fun error(campo: String, texto: String) {
        local.value = local.value.copy(errores = local.value.errores.filter { it.campo != campo } + ErrorCampo(campo, texto))
    }

    /** Guardado: el campo vuelve a enseñar lo guardado, ya normalizado. */
    private fun terminar(campo: String, cambiado: Boolean, aviso: String) {
        local.value = if (campo == CAMPO_FONDO) local.value.copy(fondo = null) else local.value.copy(inicio = null)
        local.value = local.value.copy(errores = local.value.errores.filter { it.campo != campo })
        avisar(if (cambiado) aviso else "No hay cambios que guardar")
    }
}
