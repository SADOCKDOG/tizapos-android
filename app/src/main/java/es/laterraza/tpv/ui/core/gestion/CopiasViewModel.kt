package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.copias.ErrorCopias
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.domain.copias.ErrorContrasena
import es.laterraza.tpv.domain.copias.nombreCopia
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lo que enseña Gestión › Copias. [cargado] es falso hasta la primera consulta. [ultima] es la línea ya escrita
 * («Última copia: …»), o null si nunca hubo. [errorUna] y [errorOtra] van bajo su campo; [aviso] es el resultado de
 * la última acción (nunca lleva la contraseña). [guardadas] sube con cada contraseña guardada: la pantalla vacía
 * entonces los campos.
 */
data class VistaCopias(
    val cargado: Boolean = false,
    val hayContrasena: Boolean = false,
    val ultima: String? = null,
    val errorUna: String? = null,
    val errorOtra: String? = null,
    val aviso: String? = null,
    val avisoEsError: Boolean = false,
    val exportando: Boolean = false,
    val guardadas: Int = 0,
)

internal const val TEXTO_SIN_COPIAS = "Aún no hay ninguna copia"
internal const val TEXTO_CONTRASENA_GUARDADA = "Contraseña guardada"
internal const val TEXTO_CONTRASENA_CAMBIADA = "Contraseña cambiada. Las copias anteriores siguen con la contraseña antigua."

/**
 * Gestión › Copias: la contraseña de las copias, la exportación y la «Última copia». Solo se ve dentro de Gestión, es
 * decir, el encargado. Crearlo no consulta nada: se crea al arrancar la app.
 */
class CopiasViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaCopias())
    val estado: StateFlow<VistaCopias> = _estado.asStateFlow()

    private val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    /**
     * Al abrir la pestaña: si hay contraseña y la última copia de ahora. Los mensajes y errores de la visita anterior
     * (aviso, errorUna, errorOtra) se borran para que no se queden de una visita a otra.
     */
    fun abrir() = lanzar {
        val e = casos.consultarCopias()
        _estado.value = _estado.value.copy(
            cargado = true,
            hayContrasena = e.hayContrasena,
            ultima = textoUltima(e.ultima),
            aviso = null,
            avisoEsError = false,
            errorUna = null,
            errorOtra = null,
        )
    }

    /** El nombre que se propone en «Guardar como», con la hora de ahora. */
    fun nombrePropuesto(): String = nombreCopia(casos.reloj.ahora(), casos.zona)

    /** El nombre con el que se lanzó el «Guardar como» que sigue abierto; null si no hay ninguno. */
    private var nombreDelSelector: String? = null

    /**
     * Al lanzar el «Guardar como»: devuelve el nombre que se propone y lo recuerda (será el de reserva si el destino no
     * dice el real), o null si ya hay un selector abierto (un segundo toque no abre otro). El selector termina con
     * [exportar] o, si se cancela, con [selectorCerrado].
     */
    fun abrirSelector(): String? {
        if (nombreDelSelector != null) return null
        return nombrePropuesto().also { nombreDelSelector = it }
    }

    /** El «Guardar como» se cerró sin elegir nada. */
    fun selectorCerrado() {
        nombreDelSelector = null
    }

    /** Guarda la contraseña escrita dos veces; si no vale, el error queda bajo su campo y no se guarda nada. */
    fun guardarContrasena(una: String, otra: String) = lanzar {
        try {
            val cambio = casos.fijarContrasenaCopias(una, otra)
            _estado.value = _estado.value.copy(
                hayContrasena = true,
                errorUna = null,
                errorOtra = null,
                aviso = if (cambio) TEXTO_CONTRASENA_CAMBIADA else TEXTO_CONTRASENA_GUARDADA,
                avisoEsError = false,
                guardadas = _estado.value.guardadas + 1,
            )
        } catch (e: ErrorCopias.Contrasena) {
            _estado.value = _estado.value.copy(
                errorUna = e.message.takeIf { e.error == ErrorContrasena.CORTA },
                errorOtra = e.message.takeIf { e.error == ErrorContrasena.NO_COINCIDEN },
                aviso = null,
            )
        }
    }

    /**
     * Exporta la copia a [destino] (el URI que eligió el encargado, en texto). Un segundo toque mientras tanto no hace
     * nada. Si no lo dice el destino, el nombre apuntado es el que se propuso al lanzar el selector, no uno recalculado.
     */
    fun exportar(destino: String) {
        val propuesto = nombreDelSelector ?: nombrePropuesto()
        nombreDelSelector = null
        if (_estado.value.exportando) return
        _estado.value = _estado.value.copy(exportando = true, aviso = null)
        lanzar {
            try {
                val copia = casos.exportarCopia(destino, propuesto)
                _estado.value = _estado.value.copy(
                    ultima = textoUltima(copia),
                    aviso = "Copia guardada: ${copia.fichero}",
                    avisoEsError = false,
                )
            } catch (e: ErrorCopias) {
                _estado.value = _estado.value.copy(aviso = e.message, avisoEsError = true)
            } finally {
                _estado.value = _estado.value.copy(exportando = false)
            }
        }
    }

    private fun textoUltima(u: UltimaCopia?): String? =
        u?.let { "Última copia: ${Instant.ofEpochMilli(it.ts).atZone(casos.zona).format(formato)} · ${it.fichero}" }
}
