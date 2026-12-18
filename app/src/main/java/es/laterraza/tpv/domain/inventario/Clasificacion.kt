package es.laterraza.tpv.domain.inventario

/** Tipo de artículo de stock. Se guarda por nombre. */
enum class TipoArticulo(val texto: String) {
    MATERIA_PRIMA("Materia prima"),
    ELABORACION_PROPIA("Elaboración propia"),
    MERCANCIA("Mercancía"),
}

/** Los tres maestros con los que se clasifica un producto de stock. */
enum class TipoMaestroStock(val texto: String) {
    FAMILIA("Familia"),
    PROVEEDOR("Proveedor"),
    UBICACION("Ubicación"),
}

/** Una familia, un proveedor o una ubicación. Nunca se borra: la baja es `activo = false`. */
data class MaestroStock(
    val id: String,
    val tipo: TipoMaestroStock,
    val nombre: String,
    val orden: Int,
    val activo: Boolean,
)
