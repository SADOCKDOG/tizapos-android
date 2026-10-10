package es.laterraza.tpv.domain.cuenta

/**
 * Comanda, marcha o anulación para un puesto. En la fase 1 se guarda sin
 * imprimir; deja constancia de qué se mandó a cada puesto y la fase 2 imprimirá
 * a partir de ella.
 */
data class ComandaPuesto(
    val id: String,
    val cuentaId: String,
    val puestoId: String,
    val tipo: TipoComanda,
    val ts: Long,
    val empleadoId: String,
    val lineas: List<LineaComanda>,
) {
    init {
        require(lineas.isNotEmpty()) { "Una comanda sin líneas no se manda" }
    }

    /** Como se imprimirá: mismo producto, formato y nota en una sola fila, en el orden en que se pidió. */
    fun agrupada(): List<FilaComanda> =
        lineas.groupBy { it.formatoId to it.nota }.values.map { grupo ->
            val primera = grupo.first()
            FilaComanda(primera.nombre, primera.nombreFormato, grupo.sumOf { it.cantidad }, primera.nota)
        }
}

data class LineaComanda(
    val lineaId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val nota: String?,
) {
    companion object {
        fun de(l: LineaCuenta) = LineaComanda(l.id, l.formatoId, l.nombre, l.nombreFormato, l.cantidad, l.nota)
    }
}

data class FilaComanda(val nombre: String, val nombreFormato: String, val cantidad: Int, val nota: String?)

/** Resultado de una operación: la cuenta nueva y lo que hay que avisar a los puestos. */
data class Cambio(val cuenta: Cuenta, val comandas: List<ComandaPuesto> = emptyList())
