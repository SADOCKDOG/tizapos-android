package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.domain.fiscal.MotivoRotura
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lo que enseña Gestión › Fiscal: el resumen (null mientras carga) y, tras comprobar, el resultado en texto. */
data class VistaFiscal(
    val resumen: ResumenCadena? = null,
    val ultimo: String? = null,
    val resultado: List<String> = emptyList(),
)

internal const val TEXTO_SIN_REGISTROS = "Aún no hay registros"

/** Lo que contesta el botón con la cadena vacía: sin esto, pulsarlo no cambiaba nada en la pantalla. */
internal const val TEXTO_NADA_QUE_COMPROBAR = "Comprobado: todavía no hay ningún ticket que revisar"

/** El motivo de la rotura, tal como se lee tras «La cadena se rompe en el ticket …:». */
internal fun textoMotivo(m: MotivoRotura): String = when (m) {
    MotivoRotura.HUELLA_NO_CUADRA -> "la huella no cuadra"
    MotivoRotura.NO_ENLAZA -> "no enlaza con el anterior"
    MotivoRotura.SIN_NIF -> "falta el NIF del emisor"
}

/** El resultado de comprobar la cadena, en líneas; las ventas sin registro, aparte y solo si las hay. */
internal fun textosResultado(r: ResultadoCadena): List<String> = when (r) {
    ResultadoCadena.Vacia -> listOf(TEXTO_SIN_REGISTROS)
    is ResultadoCadena.Bien -> listOfNotNull(
        "La cadena está bien: ${r.registros} ${if (r.registros == 1) "registro" else "registros"}",
        textoSinRegistro(r.ventasSinRegistro),
    )
    is ResultadoCadena.Rota -> listOfNotNull(
        "La cadena se rompe en el ticket ${r.ticket}: ${textoMotivo(r.motivo)}",
        textoSinRegistro(r.ventasSinRegistro),
    )
}

private fun textoSinRegistro(n: Int): String? = "Ventas sin registro: $n".takeIf { n > 0 }

/**
 * Gestión › Fiscal (spec §5.3): el resumen de la cadena de ensayo y su comprobación. Solo se ve dentro de Gestión,
 * es decir, el encargado. Crearlo no consulta nada: se crea al arrancar la app.
 */
class FiscalViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaFiscal())
    val estado: StateFlow<VistaFiscal> = _estado.asStateFlow()

    /** Los envíos a la AEAT, donde los hay. */
    val envios: SeccionEnvios get() = casos.seccionEnvios

    private val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    /** Al abrir la pestaña: el resumen de ahora, sin el resultado de una comprobación anterior. */
    fun abrir() = lanzar {
        _estado.value = vista(casos.consultarCadenaFiscal())
    }

    /** La comprobación en marcha: un segundo toque mientras tanto no apunta otra en el Registro. */
    private var comprobando: Job? = null

    /** Comprueba la cadena y vuelve a leer el resumen, por si se ha cobrado algo desde que se abrió. */
    fun comprobar() {
        if (comprobando?.isActive == true) return
        comprobando = lanzar { comprobarYa() }
    }

    private suspend fun comprobarYa() {
        val resultado = casos.comprobarCadenaFiscal()
        val resumen = casos.consultarCadenaFiscal()
        // Sin registros no se repite el texto del resumen, pero el botón contesta.
        val textos =
            if (resultado == ResultadoCadena.Vacia) listOf(TEXTO_NADA_QUE_COMPROBAR) else textosResultado(resultado)
        _estado.value = vista(resumen).copy(resultado = textos)
    }

    private fun vista(r: ResumenCadena) =
        VistaFiscal(r, r.ultimoTs?.let { Instant.ofEpochMilli(it).atZone(casos.zona).format(formato) })
}
