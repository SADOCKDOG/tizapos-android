package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CadenaFiscalRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.fiscal.MotivoRotura
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.domain.fiscal.comprobarCadena
import javax.inject.Inject

/*
 * Gestión › Fiscal (spec §5.3): la cadena de ensayo solo se lee y se comprueba, y solo el encargado. Comprobar no
 * cambia nada; deja su apunte en el Registro con el resultado.
 */

private const val QUE_FISCAL = "ver la cadena fiscal"

/** Id fijo de la entidad del evento: hay una sola cadena, la de ensayo. */
const val CADENA_ENSAYO_ID = "ensayo"

/**
 * El resultado en los datos del evento: `resultado` («vacia», «bien» o «rota»), y según el caso `registros`,
 * `ticket`, `motivo` (el nombre de [MotivoRotura]) y `ventasSinRegistro`.
 */
fun datosResultado(r: ResultadoCadena): Map<String, String> = when (r) {
    ResultadoCadena.Vacia -> mapOf("resultado" to "vacia")
    is ResultadoCadena.Bien -> mapOf(
        "resultado" to "bien",
        "registros" to r.registros.toString(),
        "ventasSinRegistro" to r.ventasSinRegistro.toString(),
    )
    is ResultadoCadena.Rota -> mapOf(
        "resultado" to "rota",
        "ticket" to r.ticket,
        "motivo" to r.motivo.name,
        "ventasSinRegistro" to r.ventasSinRegistro.toString(),
    )
}

/** Lo contrario de [datosResultado]; unos datos que no se entienden dan null. */
fun resultadoDeDatos(d: Map<String, String>): ResultadoCadena? {
    val sinRegistro = d["ventasSinRegistro"]?.toIntOrNull() ?: 0
    return when (d["resultado"]) {
        "vacia" -> ResultadoCadena.Vacia
        "bien" -> d["registros"]?.toIntOrNull()?.let { ResultadoCadena.Bien(it, sinRegistro) }
        "rota" -> {
            val ticket = d["ticket"] ?: return null
            val motivo = MotivoRotura.entries.firstOrNull { it.name == d["motivo"] } ?: return null
            ResultadoCadena.Rota(ticket, motivo, sinRegistro)
        }
        else -> null
    }
}

/** Cuántos registros hay, el primer y el último ticket encadenados y la hora de la venta del último. */
class ConsultarCadenaFiscal @Inject constructor(
    private val cadena: CadenaFiscalRepository,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(): ResumenCadena {
        exigirEncargado(sesion, QUE_FISCAL)
        return cadena.resumen()
    }
}

/**
 * Recalcula cada huella desde los valores guardados y su enlace con la anterior, y cuenta las ventas sin registro.
 * Lee los registros y las ventas en una sola transacción (para que una venta cobrada en medio no descuadre la
 * cuenta), calcula los SHA-256 fuera de ella para no retener el bloqueo de escritura y anota el evento en otra.
 */
class ComprobarCadenaFiscal @Inject constructor(
    private val tx: Transaccion,
    private val cadena: CadenaFiscalRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(): ResultadoCadena {
        val (registros, sinRegistro) = tx.ejecutar {
            exigirEncargado(sesion, QUE_FISCAL)
            cadena.registros() to cadena.ventasSinRegistro()
        }
        val resultado = comprobarCadena(registros, sinRegistro)
        tx.ejecutar {
            auditoria.registrar(
                nuevoEvento(
                    ids, reloj.ahora(), sesion.actor(), TipoEvento.CADENA_FISCAL_COMPROBADA, TipoEntidad.CADENA_FISCAL,
                    CADENA_ENSAYO_ID, datosResultado(resultado),
                ),
            )
        }
        return resultado
    }
}
