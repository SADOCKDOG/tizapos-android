package es.laterraza.tpv.domain.gestion

/** Formato del PIN del encargado (especificación, §4). */
object ReglasPin {
    const val MINIMO = 4
    const val MAXIMO = 6

    fun errorDeFormato(pin: String): String? = when {
        !pin.all { it in '0'..'9' } -> "Solo cifras"
        pin.length !in MINIMO..MAXIMO -> "Entre 4 y 6 cifras"
        else -> null
    }
}

/**
 * Los fallos seguidos y la espera. Tras [FALLOS_POR_BLOQUEO] fallos, la espera
 * es de 1 minuto y se dobla en cada bloqueo, hasta [ESPERA_MAXIMA_MIN].
 * Se guarda fuera de la base para que sobreviva a reiniciar la app.
 */
data class EstadoPin(val fallosSeguidos: Int = 0, val bloqueos: Int = 0, val bloqueadoHasta: Long = 0) {

    fun bloqueado(ahora: Long): Boolean = ahora < bloqueadoHasta

    /**
     * Una espera nunca pasa de [ESPERA_MAXIMA_MIN]. Si queda más (el reloj se
     * atrasó después de bloquear), se trata como la máxima en vez de dejar días.
     */
    fun normalizado(ahora: Long): EstadoPin =
        if (bloqueadoHasta - ahora > ESPERA_MAXIMA_MIN * 60_000L) copy(bloqueadoHasta = ahora + ESPERA_MAXIMA_MIN * 60_000L) else this

    fun fallo(ahora: Long): EstadoPin {
        val fallos = fallosSeguidos + 1
        if (fallos < FALLOS_POR_BLOQUEO) return copy(fallosSeguidos = fallos)
        val minutos = minOf(1L shl minOf(bloqueos, 10), ESPERA_MAXIMA_MIN)
        return EstadoPin(0, bloqueos + 1, ahora + minutos * 60_000L)
    }

    fun acierto(): EstadoPin = EstadoPin()

    companion object {
        const val FALLOS_POR_BLOQUEO = 5
        const val ESPERA_MAXIMA_MIN = 30L
    }
}
