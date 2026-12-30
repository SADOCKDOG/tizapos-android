package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.copias.CopiaLeida
import es.laterraza.tpv.application.copias.ErrorCopias
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.domain.copias.ErrorContrasena
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.copias.nombreCopia
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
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
    val puedeImportar: Boolean = false,
    /** El bar de ejemplo: no se hacen ni se importan copias. */
    val demo: Boolean = false,
    val importacion: VistaImportacion? = null,
)

/** En qué paso va la importación: la contraseña, leyendo la copia, el resumen con los números o ya importando. */
enum class PasoImportar { CONTRASENA, LEYENDO, RESUMEN, IMPORTANDO }

/**
 * Lo que enseña la importación en curso. [error] va bajo la contraseña o bajo el resumen según el [paso];
 * [resumen] son las líneas ya escritas y [copia] los números que trae la copia (los campos nacen con ellos).
 */
data class VistaImportacion(
    val paso: PasoImportar,
    val error: String? = null,
    val resumen: List<String> = emptyList(),
    val copia: Numeracion = Numeracion(0, 0, 0),
)

/** Los tres números escritos: [escrita] solo si los tres valen; [malos] no son un número válido y [menores] bajan de la copia. */
data class NumerosEscritos(
    val escrita: Numeracion?,
    val malos: Set<CampoNumeracion>,
    val menores: Set<CampoNumeracion>,
)

/** Tope de los números escritos: de sobra para una caja, y deja que «+1» nunca desborde. */
internal const val MAXIMO_TICKET_JUSTIFICANTE = 999_999L
internal const val MAXIMO_Z = 9_999L

/** Un número escrito: solo cifras, sin signo ni espacios; null si no lo es o pasa de [maximo]. */
internal fun numeroEscrito(texto: String, maximo: Long): Long? =
    texto.takeIf { it.isNotEmpty() && it.length <= 9 && it.all { c -> c in '0'..'9' } }?.toLongOrNull()?.takeIf { it <= maximo }

/** Interpreta lo escrito sin lanzar nunca: un campo que no es un entero ≥ 0 que quepa en su tipo es «malo». */
internal fun numerosEscritos(copia: Numeracion, ticket: String, z: String, justificante: String): NumerosEscritos {
    val t = numeroEscrito(ticket, MAXIMO_TICKET_JUSTIFICANTE)
    val zz = numeroEscrito(z, MAXIMO_Z)?.toInt()
    val j = numeroEscrito(justificante, MAXIMO_TICKET_JUSTIFICANTE)
    val malos = buildSet {
        if (t == null) add(CampoNumeracion.TICKET)
        if (zz == null) add(CampoNumeracion.Z)
        if (j == null) add(CampoNumeracion.JUSTIFICANTE)
    }
    val menores = buildSet {
        if (t != null && t < copia.ultimoTicket) add(CampoNumeracion.TICKET)
        if (zz != null && zz < copia.ultimoZ) add(CampoNumeracion.Z)
        if (j != null && j < copia.ultimoJustificante) add(CampoNumeracion.JUSTIFICANTE)
    }
    val escrita = if (t != null && zz != null && j != null) Numeracion(t, zz, j) else null
    return NumerosEscritos(escrita, malos, menores)
}

internal const val TEXTO_SIN_COPIAS = "Aún no hay ninguna copia"
internal const val TEXTO_CONTRASENA_GUARDADA = "Contraseña guardada"
internal const val TEXTO_CONTRASENA_CAMBIADA = "Contraseña cambiada. Las copias anteriores siguen con la contraseña antigua."
internal const val TEXTO_IMPORTACION_FALLIDA = "No se pudo importar la copia. La caja sigue como estaba."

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
        // Lo que pasó al arrancar se dice una vez: leerlo lo olvida. Si salió bien, los eventos están en el Registro.
        val fallida = casos.tomarResultadoImportar() == ResultadoImportar.FALLIDO
        _estado.value = _estado.value.copy(
            cargado = true,
            hayContrasena = e.hayContrasena,
            ultima = textoUltima(e.ultima),
            aviso = TEXTO_IMPORTACION_FALLIDA.takeIf { fallida },
            avisoEsError = fallida,
            errorUna = null,
            errorOtra = null,
            puedeImportar = casos.puedeImportar(),
            demo = e.demo,
        )
    }

    /** En la ventana de inicio, con la caja sin estrenar: solo importar. Lo de exportar no se consulta. */
    fun abrirEnInicio() = lanzar {
        val fallida = casos.tomarResultadoImportar() == ResultadoImportar.FALLIDO
        // Sin `cargado`: la pestaña de Gestión tiene que hacer su propia consulta.
        _estado.value = _estado.value.copy(
            aviso = TEXTO_IMPORTACION_FALLIDA.takeIf { fallida },
            avisoEsError = fallida,
            puedeImportar = casos.puedeImportar(),
        )
    }

    // --- Importar ---

    /** El fichero elegido, a la espera de la contraseña. */
    private var origenElegido: String? = null

    /** La copia ya leída y la contraseña con la que se abrió; solo en memoria, nunca en el estado. */
    private var copiaLeida: CopiaLeida? = null
    private var contrasenaImportar: String? = null

    /** Sube con cada importación cancelada: una lectura que acaba tarde ya no es de nadie. */
    private var generacion = 0

    /** El encargado eligió el fichero de la copia: se le pide la contraseña. */
    fun elegirCopia(origen: String) {
        if (!_estado.value.puedeImportar || _estado.value.importacion != null) return
        origenElegido = origen
        _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.CONTRASENA), aviso = null, avisoEsError = false)
    }

    /** Lee y comprueba la copia elegida con [contrasena]. Un error de la copia se queda bajo el campo. */
    fun leerCopia(contrasena: String) {
        val origen = origenElegido ?: return
        if (_estado.value.importacion?.paso != PasoImportar.CONTRASENA) return
        _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.LEYENDO))
        val mia = generacion
        lanzar {
            try {
                val copia = casos.leerCopia(origen, contrasena)
                if (mia != generacion) {
                    // Se canceló mientras leía: nadie va a usar esta copia.
                    descartarSinFallar(copia)
                    return@lanzar
                }
                copiaLeida = copia
                contrasenaImportar = contrasena
                _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.RESUMEN, resumen = resumenDe(copia), copia = copia.numeracion))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Un error de la copia se queda bajo el campo; cualquier otro fallo al leer es una copia que no se pudo leer.
                if (mia == generacion) {
                    val texto = (e as? ErrorImportar)?.message ?: ErrorImportar.Danada(e).message
                    _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.CONTRASENA, error = texto))
                }
            }
        }
    }

    /**
     * Importa la copia leída con los últimos números emitidos que se escribieron. Si no son enteros ≥ 0 o bajan de los
     * de la copia no hace nada. Al acabar bien la app se reinicia y el cambio se hace al arrancar.
     */
    fun importar(ultimoTicket: String, ultimoZ: String, ultimoJustificante: String) {
        val copia = copiaLeida ?: return
        val contrasena = contrasenaImportar ?: return
        if (_estado.value.importacion?.paso != PasoImportar.RESUMEN) return
        val numeros = numerosEscritos(copia.numeracion, ultimoTicket, ultimoZ, ultimoJustificante)
        val escrita = numeros.escrita ?: return
        if (numeros.menores.isNotEmpty()) return
        val resumen = _estado.value.importacion?.resumen.orEmpty()
        _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.IMPORTANDO, resumen = resumen, copia = copia.numeracion))
        lanzar {
            try {
                casos.importarCopia(copia, escrita, contrasena)
                // Sigue «importando»: la app se reinicia y la base se cambia al arrancar.
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorImportar.NumerosMenores) {
                // Nada se tocó: la copia sigue leída para corregirlo.
                _estado.value = _estado.value.copy(importacion = VistaImportacion(PasoImportar.RESUMEN, error = e.message, resumen = resumen, copia = copia.numeracion))
            } catch (e: Exception) {
                // La importación ya descartó lo suyo o no llegó a preparar nada: la caja sigue como estaba.
                descartarSinFallar(copia)
                terminarImportacion()
                // Con ventas ya lo dice el texto fijo bajo el botón, que se desactiva.
                val conVentas = e is ErrorImportar.CajaConVentas
                _estado.value = _estado.value.copy(
                    aviso = if (conVentas) null else (e as? ErrorImportar)?.message ?: TEXTO_IMPORTACION_FALLIDA,
                    avisoEsError = !conVentas,
                    puedeImportar = _estado.value.puedeImportar && !conVentas,
                )
            }
        }
    }

    /**
     * Cancelar o salir de la pestaña: si ya se leyó la copia, se borran sus temporales y la base no cambia. Con la
     * importación ya preparada no hace nada (cerrar la pantalla al reiniciar no puede deshacerla).
     */
    fun cancelarImportacion() {
        val importacion = _estado.value.importacion ?: return
        if (importacion.paso == PasoImportar.IMPORTANDO) return
        val copia = copiaLeida
        generacion++
        terminarImportacion()
        if (copia != null) lanzar { casos.descartarCopia(copia) }
    }

    private fun terminarImportacion() {
        origenElegido = null
        copiaLeida = null
        contrasenaImportar = null
        _estado.value = _estado.value.copy(importacion = null)
    }

    private suspend fun descartarSinFallar(copia: CopiaLeida) {
        try {
            casos.descartarCopia(copia)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Mejor esfuerzo: los temporales se borran también al arrancar.
        }
    }

    private fun resumenDe(copia: CopiaLeida): List<String> = listOfNotNull(
        copia.datosHasta?.let { "Datos hasta: ${Instant.ofEpochMilli(it).atZone(casos.zona).format(formato)}" },
        "Último ticket: " + (copia.numeracion.ultimoTicket.takeIf { it > 0 }?.let { Venta.numeroDeTicket("T", it) } ?: "ninguno"),
        "Último Z: " + (copia.numeracion.ultimoZ.takeIf { it > 0 }?.let { numeroZ(it) } ?: "ninguno"),
        "Último justificante: " + (copia.numeracion.ultimoJustificante.takeIf { it > 0 }?.let { numeroJustificante(it) } ?: "ninguno"),
    )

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
