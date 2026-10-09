package es.laterraza.tpv.domain.cart

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Línea de carrito: un producto en una cantidad concreta.
 *
 * Guarda una **instantánea** del nombre y del precio en el momento de añadirla.
 * Es deliberado: si mañana sube el precio del café, los tickets ya emitidos deben
 * seguir diciendo lo que el cliente pagó ese día, y el histórico fiscal no puede
 * cambiar porque alguien editó la carta.
 */
data class CartLine(
    val productId: String,
    val productName: String,
    val unitPrice: Cents,
    val vatRate: VatRate,
    val quantity: Int,
    val discountPercent: Int = 0,
) {
    init {
        require(quantity > 0) { "La cantidad debe ser mayor que cero, era $quantity" }
        require(discountPercent in 0..100) {
            "El descuento debe estar entre 0 y 100, era $discountPercent"
        }
    }

    /** Bruto de la línea antes de descuento. */
    val grossBeforeDiscount: Cents get() = unitPrice * quantity

    /** Importe del descuento en dinero, no en porcentaje. */
    val discountAmount: Cents get() = grossBeforeDiscount.percent(discountPercent)

    /** Bruto de la línea ya descontado. Es el importe que paga el cliente. */
    val gross: Cents get() = grossBeforeDiscount - discountAmount

    /** Base imponible de la línea, con el IVA ya descontado de la base. */
    val net: Cents get() = vatRate.splitIncludingVat(gross).net

    /** Cuota de IVA de la línea. */
    val tax: Cents get() = vatRate.splitIncludingVat(gross).tax
}

/**
 * Carrito de la venta en curso.
 *
 * Es un valor inmutable: cada operación devuelve un carrito nuevo. Así el estado
 * de la pantalla es siempre explícito, se puede deshacer y se puede probar sin
 * mocks. En una app de venta, el carrito es el estado que más se manipula; hacerlo
 * inmutable evita una clase entera de errores de «seactualizó a medias».
 */
data class Cart(val lines: List<CartLine> = emptyList()) {

    /** Añade un producto. Si ya estaba en el carrito, acumula cantidad. */
    fun add(
        productId: String,
        productName: String,
        unitPrice: Cents,
        vatRate: VatRate,
        quantity: Int = 1,
    ): Cart {
        require(quantity > 0) { "La cantidad debe ser mayor que cero, era $quantity" }
        val existing = lines.firstOrNull { it.productId == productId }
        return if (existing == null) {
            copy(lines = lines + CartLine(productId, productName, unitPrice, vatRate, quantity))
        } else {
            copy(
                lines = lines.map {
                    if (it.productId == productId) it.copy(quantity = it.quantity + quantity) else it
                },
            )
        }
    }

    /** Fija la cantidad de una línea. Si llega a cero, la elimina. */
    fun setQuantity(productId: String, quantity: Int): Cart = when {
        quantity < 0 -> copy(lines = lines.filterNot { it.productId == productId })
        quantity == 0 -> copy(lines = lines.filterNot { it.productId == productId })
        else -> copy(
            lines = lines.map {
                if (it.productId == productId) it.copy(quantity = quantity) else it
            },
        )
    }

    fun remove(productId: String): Cart = copy(lines = lines.filterNot { it.productId == productId })

    fun clear(): Cart = Cart()

    fun isEmpty(): Boolean = lines.isEmpty()

    val itemCount: Int get() = lines.sumOf { it.quantity }

    /** Bruto total. Es el importe que ve el cliente. */
    val gross: Cents get() = lines.fold(Cents.ZERO) { acc, line -> acc + line.gross }

    /** Suma de las bases imponibles de todas las líneas. */
    val net: Cents get() = lines.fold(Cents.ZERO) { acc, line -> acc + line.net }

    /** Suma de las cuotas de IVA de todas las líneas. */
    val tax: Cents get() = lines.fold(Cents.ZERO) { acc, line -> acc + line.tax }

    init {
        // Invariante que se comprueba en cada construcción, no solo en pruebas.
        // Si alguna vez un total no cuadra, es un fallo de desarrollo, no un
        // descuadre de caja que descubre el camarero a las tres de la mañana.
        require(net + tax == gross) {
            "Totales incoherentes: base $net + IVA $tax != bruto $gross"
        }
    }
}