package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaCartaGestion(
    val carta: CartaGestion? = null,
    val familiaId: String? = null,
    val borrador: BorradorPlato? = null,
    val errores: List<ErrorCampo> = emptyList(),
    /** Platos agotados ahora: se marcan y se quitan desde aquí aunque la sesión no pase por la Cuenta. */
    val agotados: Set<String> = emptySet(),
) {
    /**
     * El plato de la ficha se muestra con todos sus formatos dados de baja: al guardarlo se
     * activarán, y la ficha lo avisa.
     */
    val reactivaFormatos: Boolean
        get() = borrador?.id?.let { id -> carta?.platos?.firstOrNull { it.producto.id == id }?.formatosDeBaja } == true
}

const val TEXTO_FORMATO_RECHAZADO = "Este formato no se puede guardar: quítalo y añádelo de nuevo"

/** Un formato rechazado por su id (de otro plato o repetido) trae un UUID en el texto: no se enseña. */
private val CAMPO_FORMATO = Regex("""formato\.\d+""")

private fun paraLaPantalla(e: ErrorCampo) =
    if (CAMPO_FORMATO.matches(e.campo)) e.copy(texto = TEXTO_FORMATO_RECHAZADO) else e

class CartaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCartaGestion())

    /** Los agotados vigentes desde que se abre la pantalla; los que caducan a las 6:00 se filtran por hora. */
    private val agotados = casos.agotados.observarVigentes(casos.reloj.ahora())

    val estado: StateFlow<VistaCartaGestion> = combine(casos.gestionCarta.observar(), local, agotados) { carta, l, ag ->
        l.copy(
            carta = carta,
            agotados = ag.filter { it.vigente(casos.reloj.ahora()) }.map { it.productoId }.toSet(),
            familiaId = l.familiaId ?: carta.familias.minByOrNull { it.familia.orden }?.familia?.id,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCartaGestion())

    fun elegirFamilia(id: String) { local.value = local.value.copy(familiaId = id) }

    /** Con [platoId] nulo, un plato nuevo en la familia elegida, con los datos de la familia. */
    fun editar(platoId: String?) {
        val v = estado.value
        val carta = v.carta ?: return
        val b = if (platoId != null) {
            BorradorPlato.desde((carta.platos.firstOrNull { it.producto.id == platoId } ?: return).producto)
        } else {
            val vecino = carta.platos.firstOrNull { it.producto.familiaId == v.familiaId }?.producto
            val maestro = carta.nombresFormato.filter { it.activo }.let { activos ->
                activos.firstOrNull { normalizar(it.nombre) == "plato" } ?: activos.minByOrNull { it.orden }
            }
            BorradorPlato(
                null, "", v.familiaId.orEmpty(),
                vecino?.puestoId ?: carta.puestos.firstOrNull()?.id.orEmpty(),
                vecino?.paseId ?: carta.pases.firstOrNull()?.id.orEmpty(),
                10, listOf(BorradorFormato(null, maestro?.id.orEmpty(), "")), emptySet(),
            )
        }
        local.value = local.value.copy(borrador = b, errores = emptyList())
    }

    fun cerrarFicha() { local.value = local.value.copy(borrador = null, errores = emptyList()) }

    fun cambiarBorrador(b: BorradorPlato) { local.value = local.value.copy(borrador = b) }

    fun guardar() = lanzar {
        val b = local.value.borrador ?: return@lanzar
        try {
            casos.guardarPlato(b)
            cerrarFicha()
        } catch (e: ErrorCuenta.DatosNoValidos) {
            local.value = local.value.copy(errores = e.errores.map(::paraLaPantalla))
        }
    }

    fun darDeBaja(id: String) = lanzar { casos.darDeBajaPlato(id) }
    fun recuperar(id: String) = lanzar { casos.recuperarPlato(id) }
    fun marcarAgotado(id: String, nombre: String) = lanzar { casos.marcarAgotado(id, nombre) }
    fun quitarAgotado(id: String, nombre: String) = lanzar { casos.quitarAgotado(id, nombre) }
    fun guardarFamilia(id: String?, nombre: String) = lanzar { casos.guardarFamilia(id, nombre) }
    fun bajaFamilia(id: String) = lanzar { casos.darDeBajaFamilia(id) }
    fun recuperarFamilia(id: String) = lanzar { casos.recuperarFamilia(id) }
}
