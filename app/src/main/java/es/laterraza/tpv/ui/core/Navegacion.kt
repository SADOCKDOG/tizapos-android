package es.laterraza.tpv.ui.core

import androidx.lifecycle.ViewModel
import es.laterraza.tpv.ui.core.gestion.Pestana
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface Destino {
    data object Sala : Destino
    data class Cuenta(val cuentaId: String) : Destino
    data class Cobro(val cuentaId: String) : Destino
    /** [deLaLista]: se llegó desde Tickets, y «volver» regresa a la lista en vez de a la Sala. */
    data class Ticket(val ventaId: String, val deLaLista: Boolean = false) : Destino
    data object Tickets : Destino
    /**
     * [pestana] null abre Gestión en la primera pestaña. [exportarCopia]: con la pestaña Copias, abre el «Guardar como»
     * al llegar (el aviso tras cerrar la caja).
     */
    data class Gestion(val pestana: Pestana? = null, val exportarCopia: Boolean = false) : Destino
}

/**
 * Pila de pantallas del Core. Está en un ViewModel para sobrevivir a un giro.
 * Si Android mata el proceso se vuelve a la Sala: todo lo demás está en la base.
 */
class Navegacion : ViewModel() {

    private var pila: List<Destino> = listOf(Destino.Sala)
    private val _actual = MutableStateFlow<Destino>(Destino.Sala)
    val actual: StateFlow<Destino> = _actual.asStateFlow()

    fun ir(destino: Destino) = cambiar(pila + destino)

    /** Desde la Sala no hay atrás. */
    fun volver() {
        if (pila.size > 1) cambiar(pila.dropLast(1))
    }

    /** Tras cobrar, la cuenta está cerrada: «atrás» desde el ticket lleva a la Sala. */
    fun desdeLaSala(destino: Destino) = cambiar(listOf(Destino.Sala, destino))

    /** Atrás dentro de una cuenta pide confirmación (spec de la entrega 2, §8). */
    val enCuenta: Boolean get() = _actual.value is Destino.Cuenta

    fun aLaSala() = cambiar(listOf(Destino.Sala))

    private fun cambiar(nueva: List<Destino>) {
        pila = nueva
        _actual.value = nueva.last()
    }
}
