package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto

/** Un producto de la carta que no descuenta todo su inventario: [formatos] son los que no tienen referencia. */
data class SinReferencia(val producto: Producto, val formatos: List<Formato>)

/**
 * Los productos con algún formato fuera de [conReferencia] (ids de formato), con esos formatos en su orden. Solo hay que
 * pasarle productos activos y con formatos activos: lo dado de baja no se vende y no queda pendiente.
 */
fun productosSinReferencia(productos: List<Producto>, conReferencia: Set<String>): List<SinReferencia> =
    productos.mapNotNull { p ->
        p.formatos.filter { it.id !in conReferencia }.takeIf { it.isNotEmpty() }?.let { SinReferencia(p, it) }
    }
