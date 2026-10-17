package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** La ficha abierta: id null es un alta. */
data class FichaImpresora(val id: String?, val borrador: BorradorImpresora, val errores: List<ErrorCampo> = emptyList())

data class VistaImpresoras(
    val impresoras: List<Impresora> = emptyList(),
    val cajaId: String? = null,
    /** La última prueba de cada impresora en esta visita a Gestión, por id. */
    val pruebas: Map<String, ResultadoPrueba> = emptyMap(),
    val probando: Set<String> = emptySet(),
    val ficha: FichaImpresora? = null,
    val cargada: Boolean = false,
)

private data class LocalImpresoras(
    val pruebas: Map<String, ResultadoPrueba> = emptyMap(),
    val probando: Set<String> = emptySet(),
    val ficha: FichaImpresora? = null,
)

class ImpresorasGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(LocalImpresoras())

    val estado: StateFlow<VistaImpresoras> = combine(casos.consultarImpresoras(), local) { g, l ->
        VistaImpresoras(g.impresoras, g.cajaId, l.pruebas, l.probando, l.ficha, cargada = true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaImpresoras())

    fun nueva() = local.update { it.copy(ficha = FichaImpresora(null, BorradorImpresora())) }

    fun editar(i: Impresora) = local.update { it.copy(ficha = FichaImpresora(i.id, i.borrador())) }

    fun cambiar(b: BorradorImpresora) = local.update { it.copy(ficha = it.ficha?.copy(borrador = b)) }

    fun cerrarFicha() = local.update { it.copy(ficha = null) }

    fun guardar() {
        val f = local.value.ficha ?: return
        lanzar {
            try {
                casos.guardarImpresora(f.id, f.borrador)
                cerrarFicha()
                avisar(if (f.id == null) "Impresora añadida" else "Impresora guardada")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(ficha = it.ficha?.copy(errores = e.errores)) }
            }
        }
    }

    fun probar(i: Impresora) {
        if (i.id in local.value.probando) return
        local.update { it.copy(probando = it.probando + i.id) }
        lanzar {
            try {
                val r = casos.imprimirPrueba(i.id)
                local.update { it.copy(pruebas = it.pruebas + (i.id to r)) }
                avisar(if (r.bien) "Prueba enviada a ${i.nombre}" else "${i.nombre}: ${r.envio.texto}")
            } finally {
                local.update { it.copy(probando = it.probando - i.id) }
            }
        }
    }

    fun hacerCaja(i: Impresora) = lanzar {
        casos.elegirImpresoraCaja(i.id)
        avisar("${i.nombre} es ahora la impresora de caja")
    }

    fun darDeBaja(i: Impresora) = lanzar {
        casos.bajaImpresora(i.id)
        avisar("${i.nombre} dada de baja")
    }

    fun recuperar(i: Impresora) = lanzar {
        casos.recuperarImpresora(i.id)
        avisar("${i.nombre} recuperada")
    }
}
