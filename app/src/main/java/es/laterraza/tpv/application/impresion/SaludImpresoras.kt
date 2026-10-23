package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [caidas]: impresoras que agotaron los intentos y aún no han vuelto a responder (§6.4).
 * [estados]: lo último que se sabe de cada una.
 */
data class Salud(val caidas: Set<String> = emptySet(), val estados: Map<String, EstadoImpresora> = emptyMap())

/** Lo que la cola sabe de las impresoras, en memoria: al reiniciar se empieza sin caídas. */
@Singleton
class SaludImpresoras @Inject constructor() {
    private val _estado = MutableStateFlow(Salud())
    val estado: StateFlow<Salud> = _estado.asStateFlow()

    fun caidas(): Set<String> = _estado.value.caidas

    fun caer(id: String) = _estado.update { it.copy(caidas = it.caidas + id) }

    fun recuperar(id: String) = _estado.update { it.copy(caidas = it.caidas - id) }

    fun anotar(id: String, e: EstadoImpresora) = _estado.update { it.copy(estados = it.estados + (id to e)) }
}
