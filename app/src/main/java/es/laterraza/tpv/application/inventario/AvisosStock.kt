package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.bajoMinimos

/** Qué le pasa a un producto de stock. El orden de declaración es el orden en el que se enseñan los avisos. */
enum class TipoAvisoStock { SIN_EXISTENCIAS, BAJO_MINIMO, HAY_OTRA_VEZ }

/**
 * Un aviso de stock. [platos] son los que se proponen marcar como agotados (en `SIN_EXISTENCIAS`) o quitar el
 * agotado (en `HAY_OTRA_VEZ`); en `BAJO_MINIMO` va vacío.
 */
data class AvisoStock(
    val tipo: TipoAvisoStock,
    val producto: ProductoStock,
    val existencias: Milesimas,
    val platos: List<Producto>,
)

/**
 * Calcula los avisos de stock (spec fase 5, entrega 4, §3.1). Un aviso como mucho por producto activo:
 *
 * - `existencias ≤ 0` y (algún plato lo gasta o tiene mínimo): `SIN_EXISTENCIAS`, con los platos que lo gastan y
 *   que no están ya agotados.
 * - `existencias > 0` y algún plato que lo gasta está agotado: `HAY_OTRA_VEZ`, con esos platos (aunque además
 *   esté bajo mínimo). Quedan fuera los que gastan otro producto activo a 0 o por debajo, que siguen sin poder
 *   hacerse; si no queda ninguno, no hay `HAY_OTRA_VEZ` y se sigue con la regla siguiente.
 * - Si no, `existencias > 0` y por debajo del mínimo: `BAJO_MINIMO`, sin platos.
 *
 * Un plato gasta el producto si algún formato suyo tiene una línea de escandallo con ese producto. [escandallos]
 * va por id de formato y [carta] es la activa, sin filtrar por franja. El sistema solo propone: nunca marca ni
 * quita un agotado. Orden: por tipo y, dentro, por nombre del producto; los platos, por nombre.
 */
fun avisosDeStock(
    productos: List<ProductoConExistencias>,
    escandallos: Map<String, List<LineaEscandallo>>,
    carta: Carta,
    agotados: Set<String>,
): List<AvisoStock> {
    fun gastan(productoId: String): List<Producto> = carta.productos
        .filter { plato ->
            plato.formatos.any { f -> escandallos[f.id].orEmpty().any { it.productoStockId == productoId } }
        }
        .sortedBy { it.nombre }

    val activos = productos.filter { it.producto.activo }
    val sinExistencias = activos.filter { it.existencias.value <= 0 }.map { it.producto.id }.toSet()

    /** Si el plato gasta algún producto activo, distinto de [productoId], que está a 0 o por debajo. */
    fun faltaOtro(plato: Producto, productoId: String): Boolean = plato.formatos.any { f ->
        escandallos[f.id].orEmpty().any { it.productoStockId != productoId && it.productoStockId in sinExistencias }
    }

    val avisos = activos.mapNotNull { (p, existencias) ->
        val platos = gastan(p.id)
        // «Hay otra vez» solo propone los platos que se pueden volver a hacer: no los que siguen sin otro producto.
        val quitables = platos.filter { it.id in agotados && !faltaOtro(it, p.id) }
        when {
            existencias.value <= 0 ->
                if (platos.isNotEmpty() || p.minimo != null) {
                    AvisoStock(TipoAvisoStock.SIN_EXISTENCIAS, p, existencias, platos.filter { it.id !in agotados })
                } else {
                    null
                }
            quitables.isNotEmpty() -> AvisoStock(TipoAvisoStock.HAY_OTRA_VEZ, p, existencias, quitables)
            bajoMinimos(existencias, p.minimo) -> AvisoStock(TipoAvisoStock.BAJO_MINIMO, p, existencias, emptyList())
            else -> null
        }
    }
    return avisos.sortedWith(compareBy({ it.tipo }, { it.producto.nombre }))
}
