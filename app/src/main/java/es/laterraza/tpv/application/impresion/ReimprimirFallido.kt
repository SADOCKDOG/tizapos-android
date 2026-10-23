package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import javax.inject.Inject

const val CAJON_NO_SE_REIMPRIME = "El cajón no se reimprime: ábrelo otra vez"
const val YA_NO_ESTA_SIN_IMPRIMIR = "Ese papel ya no está sin imprimir"

/**
 * Vuelve a poner en la cola un papel que no salió: el mismo trabajo, desde cero y por la
 * principal (§7). No se audita: no es un papel nuevo. El cajón no: un cajón tardío no sirve.
 */
class ReimprimirFallido @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val consultar: ConsultarSinImprimir,
    private val reloj: Clock,
) {
    suspend operator fun invoke(trabajoId: String) {
        tx.ejecutar {
            val t = trabajos.trabajoPorId(trabajoId) ?: throw ErrorCuenta.NoEncontrado("el trabajo")
            if (t.estado != EstadoTrabajo.FALLIDO) throw ErrorCuenta.TransicionInvalida(YA_NO_ESTA_SIN_IMPRIMIR)
            if (t.tipo == TipoTrabajo.CAJON) throw ErrorCuenta.TransicionInvalida(CAJON_NO_SE_REIMPRIME)
            trabajos.actualizar(t.reencolar(reloj.ahora()))
        }
    }

    /** Reencola los fallidos de hoy de una impresora, salvo los cajones. Devuelve cuántos. */
    suspend fun deImpresora(id: String, caidas: Set<String>): Int {
        val lista = consultar.delDia().filter { it.tipo != TipoTrabajo.CAJON }
        val donde = consultar.impresoraDe(lista, caidas)
        val suyos = lista.filter { donde[it.id] == id }
        if (suyos.isEmpty()) return 0
        // Se vuelve a mirar dentro de la transacción: entre la lectura y aquí un trabajo pudo salir.
        return tx.ejecutar {
            val ahora = reloj.ahora()
            var n = 0
            for (viejo in suyos) {
                val t = trabajos.trabajoPorId(viejo.id)?.takeIf { it.estado == EstadoTrabajo.FALLIDO } ?: continue
                trabajos.actualizar(t.reencolar(ahora))
                n++
            }
            n
        }
    }
}
