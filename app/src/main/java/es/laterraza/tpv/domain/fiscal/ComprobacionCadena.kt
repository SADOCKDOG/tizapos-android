package es.laterraza.tpv.domain.fiscal

/** Un registro leído de la base, en el orden de la cadena, con la huella que se guardó al escribirlo. */
data class RegistroEncadenado(val ticket: String, val registro: RegistroAlta, val huellaGuardada: String)

enum class MotivoRotura { HUELLA_NO_CUADRA, NO_ENLAZA, SIN_NIF }

sealed interface ResultadoCadena {
    data object Vacia : ResultadoCadena
    data class Bien(val registros: Int, val ventasSinRegistro: Int) : ResultadoCadena
    data class Rota(val ticket: String, val motivo: MotivoRotura, val ventasSinRegistro: Int) : ResultadoCadena
}

/**
 * Recorre la cadena en orden y devuelve el primer fallo: el enlace con el anterior (el primero debe tener la
 * huella anterior vacía), la huella recalculada frente a la guardada, y el NIF del emisor.
 */
fun comprobarCadena(registros: List<RegistroEncadenado>, ventasSinRegistro: Int): ResultadoCadena {
    if (registros.isEmpty()) return ResultadoCadena.Vacia
    var anterior = ""
    for (r in registros) {
        val motivo = when {
            r.registro.huellaAnterior != anterior -> MotivoRotura.NO_ENLAZA
            r.registro.huella() != r.huellaGuardada -> MotivoRotura.HUELLA_NO_CUADRA
            r.registro.idEmisor.isBlank() -> MotivoRotura.SIN_NIF
            else -> null
        }
        if (motivo != null) return ResultadoCadena.Rota(r.ticket, motivo, ventasSinRegistro)
        anterior = r.huellaGuardada
    }
    return ResultadoCadena.Bien(registros.size, ventasSinRegistro)
}
