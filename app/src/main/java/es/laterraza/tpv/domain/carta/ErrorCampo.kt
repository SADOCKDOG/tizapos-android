package es.laterraza.tpv.domain.carta

/**
 * Un error de un formulario, ligado a su campo para enseñarlo al lado.
 * [campo] es una clave estable: «nombre», «familia», «formato.0.precio»…
 */
data class ErrorCampo(val campo: String, val texto: String)
