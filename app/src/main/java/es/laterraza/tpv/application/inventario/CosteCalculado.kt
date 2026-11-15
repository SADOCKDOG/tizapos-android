package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.costeEscandallo
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * El único sitio que resuelve el coste de un formato (spec §3 y §7): con escandallo, el calculado con el coste
 * actual de cada producto de stock ([costeEscandallo]) en lugar del manual; sin escandallo, el manual tal cual. No
 * hay columna de coste calculado: se calcula al leer la carta.
 *
 * [escandallos] va por formato; [costeDe] da el coste actual de un producto de stock (null si no existe: cuenta 0).
 */
fun Producto.conCosteCalculado(escandallos: Map<String, List<LineaEscandallo>>, costeDe: (String) -> Cents?): Producto {
    if (formatos.none { escandallos[it.id].orEmpty().isNotEmpty() }) return this
    return copy(
        formatos = formatos.map { f ->
            val calculado = costeEscandallo(escandallos[f.id].orEmpty(), costeDe)
            if (calculado == null) f else f.copy(coste = calculado)
        },
    )
}

/**
 * La carta de la sala con el coste de cada formato ya resuelto por [conCosteCalculado]. Hilt la inyecta como
 * `CatalogRepository` (ver `di/CatalogoModule`), así que todo lo que crea una línea (`AnadirLinea`,
 * `EnviarDesdeComandera`) fotografía el coste calculado del momento de pedir; lo ya pedido conserva el suyo.
 *
 * La carta de Gestión (`GestionCartaRepository`) no pasa por aquí a propósito: allí `Formato.coste` es el coste
 * manual que se edita y se vuelve a guardar, y tiene que seguir ahí para cuando se vacíe el escandallo. La ficha
 * del formato tiene que sacar el calculado que enseña de esta misma función.
 */
class CatalogoConCostes(
    private val base: CatalogRepository,
    private val escandallos: EscandallosRepository,
    private val stock: StockRepository,
) : CatalogRepository by base {

    override suspend fun producto(id: String): Producto? {
        val p = base.producto(id) ?: return null
        val suyos = p.formatos.associate { it.id to escandallos.escandallo(it.id) }.filterValues { it.isNotEmpty() }
        if (suyos.isEmpty()) return p
        val costes = suyos.values.flatten().map { it.productoStockId }.distinct().associateWith { stock.producto(it)?.coste }
        return p.conCosteCalculado(suyos) { costes[it] }
    }

    /**
     * Se reemite al cambiar la carta, un escandallo o el coste de un producto de stock; no con cada movimiento del
     * libro (las existencias no cambian el coste), para no mandar la carta a las comanderas con cada venta.
     */
    override fun observarCarta(): Flow<Carta> = combine(
        base.observarCarta(),
        escandallos.observar(),
        stock.observar().map { l -> l.associate { it.producto.id to it.producto.coste } }.distinctUntilChanged(),
    ) { carta, suyos, costes ->
        carta.copy(productos = carta.productos.map { it.conCosteCalculado(suyos) { id -> costes[id] } })
    }.distinctUntilChanged()
}
