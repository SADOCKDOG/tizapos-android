package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate

/**
 * Qué apunta un movimiento: la existencia inicial, una entrada de mercancía, una corrección, el consumo de una
 * venta, una merma, el ajuste de un recuento, un cambio del coste a mano (`COSTE`, siempre de cantidad 0) o un lote de
 * elaboración propia (`PRODUCCION`: suma en lo elaborado y resta en lo que lleva).
 */
enum class TipoMovimientoStock { INICIAL, ENTRADA, CORRECCION, VENTA, MERMA, RECUENTO, COSTE, PRODUCCION }

/** Motivos de una merma: lista fija. «Otro» obliga a escribir una nota; «Anulación» solo la apunta el sistema. */
enum class MotivoMermaStock(val texto: String, val pideNota: Boolean = false) {
    ROTURA("Rotura"),
    CADUCADO("Caducado o en mal estado"),
    PERSONAL("Consumo del personal"),
    OTRO("Otro", pideNota = true),
    ANULACION("Anulación"),
}

/** Motivos que se ofrecen al apuntar una merma a mano (sin «Anulación»). */
val motivosMermaAMano: List<MotivoMermaStock> = listOf(
    MotivoMermaStock.ROTURA, MotivoMermaStock.CADUCADO, MotivoMermaStock.PERSONAL, MotivoMermaStock.OTRO,
)

/** Motivos de una corrección: lista fija. «Otro» obliga a escribir una nota. */
enum class MotivoCorreccionStock(val texto: String, val pideNota: Boolean = false) {
    ERROR("Error al apuntar"),
    OTRO("Otro", pideNota = true),
}

/** Producto del almacén. El coste es en céntimos por unidad (€/ud, €/kg o €/L). */
data class ProductoStock(
    val id: String,
    val nombre: String,
    val unidad: UnidadStock,
    val coste: Cents,
    val minimo: Milesimas?,
    val activo: Boolean,
    val creadoTs: Long,
    /** Familia de stock, o null en los productos anteriores a la clasificación. */
    val familiaId: String? = null,
    val tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    val proveedorId: String? = null,
    val ubicacionId: String? = null,
)

/**
 * Apunte del libro de un producto. Solo se inserta: nada se edita ni se borra. La cantidad lleva
 * signo (positiva en inicial y entradas; en una corrección, la que ponga quien la apunta).
 */
data class MovimientoStock(
    val id: String,
    val productoId: String,
    val ts: Long,
    val jornada: LocalDate,
    val tipo: TipoMovimientoStock,
    val cantidad: Milesimas,
    val costeUnitario: Cents?,
    val motivo: MotivoCorreccionStock?,
    val nota: String?,
    val porId: String,
    /** Venta que lo originó: solo en los movimientos `VENTA`. */
    val ventaId: String? = null,
    /** Motivo de una merma: solo en los movimientos `MERMA`. */
    val motivoMerma: MotivoMermaStock? = null,
    /** Recuento que lo originó: solo en los movimientos `RECUENTO`. */
    val recuentoId: String? = null,
    /** Motivo de anulación de una merma automática. */
    val motivoAnulacionId: String? = null,
    /** Cuenta en la que se anuló la línea, en una merma automática. */
    val cuentaId: String? = null,
)

/** Existencias de un producto: la suma, con signo, de sus movimientos. Pueden ser negativas. */
fun existencias(movimientos: List<MovimientoStock>): Milesimas =
    Milesimas(movimientos.sumOf { it.cantidad.value })

/**
 * Valor de las existencias: existencias × coste / 1000, al céntimo y con la mitad hacia arriba,
 * todo con enteros. Si las existencias son negativas, vale 0.
 */
fun valor(existencias: Milesimas, coste: Cents): Cents {
    if (existencias.value <= 0 || coste.value <= 0) return Cents.ZERO
    return Cents((existencias.value * coste.value + 500) / 1000)
}

/**
 * Valor de un movimiento: |cantidad| × coste / 1000, al céntimo y con la mitad hacia arriba, con enteros.
 * Vale 0 si no hay coste o es 0.
 */
fun valorMovimiento(cantidad: Milesimas, coste: Cents?): Cents {
    if (coste == null || coste.value <= 0) return Cents.ZERO
    return Cents((Math.abs(cantidad.value) * coste.value + 500) / 1000)
}

/** `true` si hay mínimo y las existencias están estrictamente por debajo. */
fun bajoMinimos(existencias: Milesimas, minimo: Milesimas?): Boolean =
    minimo != null && existencias < minimo

/** Longitud máxima del nombre de un producto de stock. */
const val NOMBRE_STOCK_MAXIMO = 60

/** Lo que puede estar mal al dar de alta, cambiar o mover un producto. */
sealed interface ErrorStock {
    val mensaje: String

    data object NombreVacio : ErrorStock {
        override val mensaje = "Escribe un nombre."
    }

    data object NombreLargo : ErrorStock {
        override val mensaje = "El nombre admite como máximo $NOMBRE_STOCK_MAXIMO caracteres."
    }

    data object NombreRepetido : ErrorStock {
        override val mensaje = "Ya hay un producto con ese nombre."
    }

    data object CantidadNoValida : ErrorStock {
        override val mensaje = "La cantidad no es válida."
    }

    data object CosteNegativo : ErrorStock {
        override val mensaje = "El coste no puede ser negativo."
    }

    data object MinimoNegativo : ErrorStock {
        override val mensaje = "El mínimo no puede ser negativo."
    }

    data object NotaObligatoria : ErrorStock {
        override val mensaje = "Escribe una nota que explique el motivo."
    }

    data object CantidadCero : ErrorStock {
        override val mensaje = "La cantidad no puede ser cero."
    }
}

private fun clave(nombre: String) = nombre.trim().lowercase()

/**
 * Valida los datos de un producto. El nombre debe ser único entre los `activos` sin distinguir
 * mayúsculas ni espacios en los extremos; `ignorarId` excluye al propio producto al cambiarlo.
 * Devuelve la lista de errores, vacía si todo cuadra.
 */
fun erroresProducto(
    nombre: String,
    coste: Cents,
    inicial: Milesimas,
    minimo: Milesimas?,
    activos: List<ProductoStock>,
    ignorarId: String? = null,
): List<ErrorStock> = buildList {
    val limpio = nombre.trim()
    when {
        limpio.isEmpty() -> add(ErrorStock.NombreVacio)
        limpio.length > NOMBRE_STOCK_MAXIMO -> add(ErrorStock.NombreLargo)
        activos.any { it.activo && it.id != ignorarId && clave(it.nombre) == clave(limpio) } ->
            add(ErrorStock.NombreRepetido)
    }
    if (coste.value < 0) add(ErrorStock.CosteNegativo)
    if (inicial.value < 0) add(ErrorStock.CantidadNoValida)
    if (minimo != null && minimo.value < 0) add(ErrorStock.MinimoNegativo)
}
