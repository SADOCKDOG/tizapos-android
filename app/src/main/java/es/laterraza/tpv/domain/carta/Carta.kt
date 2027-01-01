package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Uno de los 14 alérgenos de declaración obligatoria (Reglamento (UE)
 * 1169/2011, anexo II).
 *
 * `value class` sobre el código y no `enum`, por lo mismo que los estados de
 * la base: se guarda como texto y un código desconocido no rompe la lectura.
 */
@JvmInline
value class Alergeno(val codigo: String) {
    companion object {
        val GLUTEN = Alergeno("GLUTEN")
        val CRUSTACEOS = Alergeno("CRUSTACEOS")
        val HUEVOS = Alergeno("HUEVOS")
        val PESCADO = Alergeno("PESCADO")
        val CACAHUETES = Alergeno("CACAHUETES")
        val SOJA = Alergeno("SOJA")
        val LACTEOS = Alergeno("LACTEOS")
        val FRUTOS_CASCARA = Alergeno("FRUTOS_CASCARA")
        val APIO = Alergeno("APIO")
        val MOSTAZA = Alergeno("MOSTAZA")
        val SESAMO = Alergeno("SESAMO")
        val SULFITOS = Alergeno("SULFITOS")
        val ALTRAMUCES = Alergeno("ALTRAMUCES")
        val MOLUSCOS = Alergeno("MOLUSCOS")

        val TODOS = listOf(
            GLUTEN, CRUSTACEOS, HUEVOS, PESCADO, CACAHUETES, SOJA, LACTEOS,
            FRUTOS_CASCARA, APIO, MOSTAZA, SESAMO, SULFITOS, ALTRAMUCES, MOLUSCOS,
        )
    }
}

data class Familia(
    val id: String,
    val nombre: String,
    val orden: Int,
    /** Si sus productos salen en la carta de la web. */
    val enWeb: Boolean = true,
)

/**
 * Donde salen al pedir los platos fuera de carta que se ofrecen hoy. La calcula la caja con cada carta: no está en la
 * base ni en Gestión, y cada plato conserva su familia para las ventas. El orden la pone por delante de todas.
 */
val FAMILIA_FUERA_DE_CARTA = Familia("fam-fuera-de-carta", "Fuera de carta", orden = -1)

/**
 * Una forma de servir un producto: tapa, plato, ración, caña, jarra…
 *
 * El precio está aquí, con IVA incluido; el tipo de IVA está en el producto.
 * [coste] es opcional hasta la fase 5, en la que lo calculará el escandallo.
 */
data class Formato(
    val id: String,
    val productoId: String,
    val nombre: String,
    val precio: Cents,
    val coste: Cents?,
    val orden: Int,
    /** Id del [NombreFormato] maestro; vacío solo en datos que aún no se han resuelto (fichero JSON). */
    val nombreId: String = "",
)

data class Producto(
    val id: String,
    val familiaId: String,
    val nombre: String,
    val iva: VatRate,
    /** Puesto que lo prepara (cocina, barra). */
    val puestoId: String,
    /** Pase por defecto (bebidas, primeros, segundos, postres). */
    val paseId: String,
    val formatos: List<Formato>,
    val alergenos: Set<Alergeno> = emptySet(),
    val orden: Int = 0,
    val descripcion: String = "",
    /** Solo se puede pedir los días que se ofrece. */
    val fueraDeCarta: Boolean = false,
    /** Sin esta marca, una lista vacía de [alergenos] no quiere decir que no tenga. */
    val alergenosRevisados: Boolean = false,
) {
    init {
        require(formatos.isNotEmpty()) { "El producto $nombre no tiene ningún formato" }
    }

    /** Si solo hay un formato, la pantalla lo añade sin preguntar. */
    val formatoUnico: Formato? get() = formatos.singleOrNull()
}

/** Nota rápida para una línea. Sin familia, vale para toda la carta. */
data class NotaRapida(val id: String, val familiaId: String?, val texto: String, val orden: Int)

data class Carta(
    val familias: List<Familia>,
    val productos: List<Producto>,
    val notas: List<NotaRapida>,
) {
    fun productosDe(familiaId: String): List<Producto> =
        productos.filter { it.familiaId == familiaId }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    fun notasPara(familiaId: String): List<NotaRapida> =
        notas.filter { it.familiaId == null || it.familiaId == familiaId }.sortedBy { it.orden }

    companion object {
        val VACIA = Carta(emptyList(), emptyList(), emptyList())
    }
}
