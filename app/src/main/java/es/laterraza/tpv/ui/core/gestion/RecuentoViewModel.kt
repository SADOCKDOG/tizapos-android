package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.inventario.ResumenRecuento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.leerCantidad
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Una fila del recuento: el producto, su unidad y lo escrito. Nunca las existencias del TPV: el recuento es ciego. */
data class FilaRecuento(
    val productoId: String,
    val nombre: String,
    val unidad: UnidadStock,
    /** Lo que hay escrito en el campo, guardado o no. */
    val texto: String = "",
    /** Lo que ha fallado al guardarlo, o null. */
    val error: String? = null,
)

/** Una fila de las diferencias o del detalle de un recuento pasado, con sus textos ya escritos. */
data class FilaDiferencia(
    val productoId: String,
    val nombre: String,
    /** «0,8 kg». */
    val contado: String,
    val teorico: String,
    /** Con signo: «+0,5 kg», «-0,1 kg». */
    val diferencia: String,
    /** Se pinta en rojo. */
    val negativa: Boolean,
    /** Con signo: «-0,30 €». */
    val valor: String,
    /** Hubo movimientos del producto después de escribir su cantidad. */
    val cambio: Boolean = false,
)

/** «Ver diferencias»: lo contado frente al TPV, los no contados y el total; [confirmar] mientras se pregunta. */
data class DiferenciasVista(
    val filas: List<FilaDiferencia>,
    val noContados: List<String>,
    val total: Cents,
    /** Los productos con diferencia distinta de 0: los ajustes que se apuntarán. */
    val ajustes: Int,
    /** Cuentas abiertas con algo ya enviado: si se confirma con ellas, lo servido se resta dos veces. */
    val cuentasAbiertas: Int = 0,
    val confirmar: Boolean = false,
    val confirmando: Boolean = false,
) {
    /** La pregunta de «Confirmar». */
    val textoConfirmar: String get() = "Se apuntarán $ajustes ajustes por ${total.format()}."

    /** El aviso de las cuentas abiertas con lo servido sin cobrar; null si no hay ninguna. */
    val avisoCuentasAbiertas: String?
        get() = when {
            cuentasAbiertas <= 0 -> null
            cuentasAbiertas == 1 ->
                "Hay 1 cuenta abierta con lo servido sin cobrar. Cóbrala o anúlala antes de confirmar: " +
                    "si no, el recuento restará dos veces lo servido."
            else ->
                "Hay $cuentasAbiertas cuentas abiertas con lo servido sin cobrar. Cóbralas o anúlalas antes de confirmar: " +
                    "si no, el recuento restará dos veces lo servido."
        }
}

data class VistaRecuento(
    /** El recuento abierto; null hasta abrir la pantalla. */
    val recuentoId: String? = null,
    /** Los productos activos, por nombre. */
    val filas: List<FilaRecuento> = emptyList(),
    val busqueda: String = "",
    /** Mientras se ven las diferencias, en lugar de la lista. */
    val diferencias: DiferenciasVista? = null,
    /** Se está preguntando «¿Descartar el recuento?». */
    val confirmarDescarte: Boolean = false,
    /** Confirmado o descartado: la pantalla vuelve a Stock. */
    val terminado: Boolean = false,
) {
    /** Las que casan con el buscador, sin distinguir mayúsculas ni tildes. */
    val visibles: List<FilaRecuento>
        get() {
            val buscado = sinTildesRecuento(busqueda.trim())
            return filas.filter { sinTildesRecuento(it.nombre).contains(buscado) }
        }
}

private val ESPANOL: Locale = Locale.forLanguageTag("es-ES")

private fun sinTildesRecuento(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(ESPANOL)

/** Una diferencia del dominio con sus textos; [nombre] y [unidad] del producto. */
internal fun filaDiferencia(
    productoId: String,
    nombre: String,
    unidad: UnidadStock,
    contado: Milesimas,
    teorico: Milesimas,
    valor: Cents,
    cambio: Boolean = false,
): FilaDiferencia {
    val diferencia = contado - teorico
    return FilaDiferencia(
        productoId, nombre, textoCantidad(contado, unidad), textoCantidad(teorico, unidad), textoConSigno(diferencia, unidad),
        negativa = diferencia.value < 0, valor = valor.format(), cambio = cambio,
    )
}

/**
 * Gestión › Stock › Recuento (spec §4): el recuento del almacén entero, a ciegas. Al abrir la pantalla ([abrir]) toma
 * el recuento abierto o empieza uno, y trae lo ya escrito; crear el ViewModel no consulta nada. Cada campo se guarda al
 * salir de él ([salirDelCampo]); «Ver diferencias» guarda antes lo que quede por guardar. Confirmar o descartar
 * terminan el recuento ([VistaRecuento.terminado]) y la pantalla vuelve a Stock.
 *
 * Los guardados van de uno en uno ([guardando]), para que «Ver diferencias» no se adelante a uno en marcha.
 */
class RecuentoViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaRecuento())
    val estado: StateFlow<VistaRecuento> = _estado.asStateFlow()

    private var carga: Job? = null
    private val guardando = Mutex()

    /** Lo último guardado de cada producto, tal como se escribió («» si no está contado). */
    private val guardados = HashMap<String, String>()

    /**
     * Al abrir la pantalla: el recuento abierto (o uno nuevo), los productos activos y lo ya escrito. Espera a los
     * guardados en marcha, para traer también lo último que se escribió.
     */
    fun abrir() {
        if (carga != null) return
        carga = lanzar {
            guardando.withLock {
                val recuento = casos.abrirRecuento()
                val lineas = casos.consultarRecuentos.detalle(recuento.id).associateBy { it.productoId }
                val filas = activos().map { p ->
                    val texto = lineas[p.id]?.contado?.let { textoEditable(it, p.unidad) }.orEmpty()
                    FilaRecuento(p.id, p.nombre, p.unidad, texto)
                }
                guardados.clear()
                filas.forEach { guardados[it.productoId] = it.texto }
                _estado.value = VistaRecuento(recuento.id, filas)
            }
        }
    }

    /**
     * Al salir de la pantalla: lo escrito y aún sin guardar (un campo que no llegó a perder el foco) se guarda, salvo
     * que el recuento ya haya terminado; lo guardado se queda en el recuento abierto y aquí no queda nada.
     */
    fun cerrar() {
        carga?.cancel()
        carga = null
        val v = _estado.value
        val recuentoId = v.recuentoId
        val pendientes = v.filas.filter { guardados[it.productoId] != it.texto.trim() }
        _estado.value = VistaRecuento()
        if (recuentoId == null || v.terminado || pendientes.isEmpty()) return
        lanzar { guardando.withLock { pendientes.forEach { guardar(recuentoId, it) } } }
    }

    private suspend fun activos(): List<ProductoStock> {
        val collator = Collator.getInstance(ESPANOL).apply { strength = Collator.PRIMARY }
        return casos.stock.todos().filter { it.activo }.sortedWith { a, b -> collator.compare(a.nombre, b.nombre) }
    }

    fun buscar(texto: String) = _estado.update { it.copy(busqueda = texto) }

    fun escribir(productoId: String, texto: String) = _estado.update { v ->
        v.copy(filas = v.filas.map { if (it.productoId == productoId) it.copy(texto = texto, error = null) else it })
    }

    /** Al salir del campo: si ha cambiado, se guarda. Vacío lo deja sin contar. */
    fun salirDelCampo(productoId: String) {
        lanzar {
            guardando.withLock {
                val v = _estado.value
                val recuentoId = v.recuentoId ?: return@withLock
                v.filas.firstOrNull { it.productoId == productoId }?.let { guardar(recuentoId, it) }
            }
        }
    }

    /** Guarda [fila] si lo escrito no es lo último guardado. Devuelve false si no se ha podido (y lo dice en la fila). */
    private suspend fun guardar(recuentoId: String, fila: FilaRecuento): Boolean {
        val productoId = fila.productoId
        val texto = fila.texto.trim()
        if (guardados[productoId] == texto) return true
        val cantidad = if (texto.isEmpty()) null else leerCantidad(texto, fila.unidad)
        if (texto.isNotEmpty() && cantidad == null) {
            marcarError(productoId, MENSAJE_CANTIDAD)
            return false
        }
        try {
            casos.anotarRecuento(recuentoId, productoId, cantidad)
        } catch (e: ErrorCuenta.DatosNoValidos) {
            marcarError(productoId, e.errores.firstOrNull()?.texto ?: MENSAJE_CANTIDAD)
            return false
        }
        guardados[productoId] = texto
        return true
    }

    private fun marcarError(productoId: String, texto: String) = _estado.update { v ->
        v.copy(filas = v.filas.map { if (it.productoId == productoId) it.copy(error = texto) else it })
    }

    // --- Diferencias ---

    /** Guarda lo pendiente y, si todo ha ido bien, enseña las diferencias en lugar de la lista. */
    fun verDiferencias() {
        val recuentoId = _estado.value.recuentoId ?: return
        lanzar {
            guardando.withLock {
                // Todas, aunque falle una: así cada fila mal escrita dice su error.
                val bien = _estado.value.filas.map { guardar(recuentoId, it) }.all { it }
                if (!bien) return@withLock
                val resumen = casos.diferenciasRecuento(recuentoId)
                _estado.update { it.copy(diferencias = vista(resumen)) }
            }
        }
    }

    private suspend fun vista(r: ResumenRecuento): DiferenciasVista {
        val productos = casos.stock.todos().associateBy { it.id }
        val filas = r.diferencias.map { d ->
            val p = productos[d.productoId]
            filaDiferencia(d.productoId, p?.nombre ?: d.productoId, p?.unidad ?: UnidadStock.UD, d.contado, d.teorico, d.valor, d.cambioDuranteRecuento)
        }
        val noContados = r.noContados.map { productos[it]?.nombre ?: it }
        return DiferenciasVista(filas, noContados, r.total, r.diferencias.count { it.diferencia.value != 0L }, r.cuentasAbiertas)
    }

    /** «Volver a contar»: la lista otra vez, con lo escrito y sin las existencias. */
    fun volverAContar() = _estado.update { it.copy(diferencias = null) }

    fun pedirConfirmar() = _estado.update { v -> v.copy(diferencias = v.diferencias?.copy(confirmar = true)) }

    fun cancelarConfirmar() = _estado.update { v -> v.copy(diferencias = v.diferencias?.copy(confirmar = false)) }

    /** Tras «Se apuntarán…»: confirma una sola vez y termina. */
    fun confirmar() {
        val recuentoId = _estado.value.recuentoId ?: return
        var marcado = false
        _estado.update { v ->
            val d = v.diferencias
            if (d == null || !d.confirmar || d.confirmando) v else v.copy(diferencias = d.copy(confirmar = false, confirmando = true)).also { marcado = true }
        }
        if (!marcado) return
        lanzar {
            try {
                casos.confirmarRecuento(recuentoId)
                avisar("Recuento confirmado")
                _estado.update { it.copy(terminado = true) }
            } finally {
                _estado.update { v -> v.copy(diferencias = v.diferencias?.copy(confirmando = false)) }
            }
        }
    }

    // --- Descartar ---

    fun pedirDescarte() = _estado.update { it.copy(confirmarDescarte = true) }

    fun cancelarDescarte() = _estado.update { it.copy(confirmarDescarte = false) }

    /** Tras «¿Descartar el recuento?»: la pregunta se cierra al primer toque, así que se descarta una sola vez. */
    fun descartar() {
        val recuentoId = _estado.value.recuentoId ?: return
        var confirmado = false
        _estado.update { v -> if (v.confirmarDescarte) v.copy(confirmarDescarte = false).also { confirmado = true } else v }
        if (!confirmado) return
        lanzar {
            casos.descartarRecuento(recuentoId)
            avisar("Recuento descartado")
            _estado.update { it.copy(terminado = true) }
        }
    }
}
