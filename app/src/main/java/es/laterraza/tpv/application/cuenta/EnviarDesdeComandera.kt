package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.carta.Disponibles
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import javax.inject.Inject

/** Una línea del borrador del móvil, con el UUID que le puso el móvil. */
data class LineaBorrador(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String?)

/**
 * «Enviar» desde la comandera (spec §3.3): añade las líneas del borrador y envía todo lo
 * pendiente de la cuenta en una sola transacción.
 *
 * - Solo añade: no exige la versión de la cuenta, y una línea cuyo UUID ya está se salta
 *   (repetir el envío tras un corte no duplica nada).
 * - Comprueba cada plato con la misma regla que `AnadirLinea`; si uno falla, no se añade
 *   ni se envía nada y se dice cuál.
 * - Rechaza ids repetidos en el mismo pedido y ids que ya pertenecen a otra cuenta.
 * - Sin líneas nuevas (reintento de un envío que ya entró) no envía nada: lo pendiente de la
 *   tablet solo sale junto a alguna línea nueva del móvil, como el «Enviar» de la tablet.
 * - El actor es el camarero de la sesión, no la tablet.
 * - Con un cobro con tarjeta pendiente en la cuenta no se añade ni se envía nada.
 */
class EnviarDesdeComandera @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
    private val disponibles: Disponibles,
    private val trabajos: PrintJobRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val sinCobroTarjeta: ExigirSinCobroTarjeta,
) {
    suspend operator fun invoke(cuentaId: String, lineas: List<LineaBorrador>, actor: Actor): Cuenta = tx.ejecutar {
        if (lineas.map { it.id }.distinct().size != lineas.size) {
            throw ErrorCuenta.TransicionInvalida("El pedido trae líneas repetidas")
        }
        val actual = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        if (!actual.estado.viva) throw ErrorCuenta.CuentaCerrada(actual.estado)
        val nuevas = lineas.filter { l -> actual.lineas.none { it.id == l.id } }
        // Sin líneas nuevas es un reintento de un envío que ya entró: no se envía nada.
        if (nuevas.isEmpty()) return@ejecutar actual
        // Con un cobro con tarjeta pendiente no se cambia la cuenta (el reintento de arriba no la cambia).
        sinCobroTarjeta(cuentaId)
        val ts = reloj.ahora()
        var cuenta = actual
        for (l in nuevas) {
            if (l.cantidad !in 1..99) throw ErrorCuenta.TransicionInvalida("Cantidad no válida: ${l.cantidad}")
            // `actualizar` hace upsert por id: sin esta comprobación una línea de otra cuenta
            // (viva o cerrada) se movería a esta.
            if (cuentas.cuentaDeLinea(l.id) != null) {
                throw ErrorCuenta.LineaNoDisponible(l.id, "Esa línea ya está en otra cuenta: quítala y pídela de nuevo")
            }
            val nota = l.nota?.trim()?.takeIf { it.isNotEmpty() }
            if (nota != null && nota.length > 140) throw ErrorCuenta.TransicionInvalida("La nota es demasiado larga")
            val producto = catalogo.producto(l.productoId)
                ?: throw ErrorCuenta.LineaNoDisponible(l.id, "Un producto del pedido ya no está en la carta")
            try {
                disponibles.comprobar(producto)
            } catch (e: ErrorCuenta.NoDisponible) {
                throw ErrorCuenta.LineaNoDisponible(l.id, e.message.orEmpty())
            }
            val formato = producto.formatos.firstOrNull { it.id == l.formatoId }
                ?: throw ErrorCuenta.LineaNoDisponible(l.id, "${producto.nombre}: ese formato ya no existe")
            val familia = catalogo.familia(producto.familiaId)
            cuenta = cuenta.anadirLinea(LineaCuenta.nueva(l.id, producto, formato, l.cantidad, nota, ts, actor, familia))
        }
        registrarSiReabre(actual, ts, auditoria, ids, actor)
        val cambio = cuenta.enviar(catalogo.pases(), catalogo.puestos(), ts, actor, ids::nuevo)
        // Primero la cuenta y sus líneas: las comandas apuntan a ellas (como `EditorCuenta`).
        cuentas.actualizar(cambio.cuenta, actual.version)
        if (cambio.comandas.isNotEmpty()) {
            cuentas.insertarComandas(cambio.comandas)
            trabajos.insertar(cambio.comandas.map { TrabajoImpresion.deComanda(it, ids.nuevo()) })
        }
        cambio.cuenta
    }
}
