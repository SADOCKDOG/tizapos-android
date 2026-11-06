package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Para quién cuenta una venta: quien abrió su mesa o su cuenta de barra (spec §6). Las cuentas de antes de esta
 * versión (firmadas por el camarero genérico de la tablet) y una venta cuya cuenta no se encuentra cuentan para el
 * encargado.
 */
internal fun camareroQueAbrio(cuenta: Cuenta?): String =
    cuenta?.abiertaPor?.empleadoId?.takeUnless { it.isBlank() || it == SesionEncargado.CAMARERO_ID }
        ?: SesionEncargado.ENCARGADO_ID

/**
 * Gestión › Ventas por camarero: las ventas de las jornadas de negocio de [desde] a [hasta], ambas incluidas, por
 * quien abrió cada cuenta. Una fila por camarero con su nombre, sus tickets y su importe, del que más vende al que
 * menos. El total lo suma la pantalla.
 */
class VentasPorCamarero @Inject constructor(
    private val ventas: SaleRepository,
    private val cuentas: OrderRepository,
    private val empleados: EmpleadosRepository,
    private val ajustes: AjustesRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend operator fun invoke(desde: LocalDate, hasta: LocalDate): List<LineaResumen> {
        if (desde > hasta) return emptyList()
        val inicio = leerHora(ajustes.valor(Ajuste.INICIO_JORNADA))
        // Un día de margen por cada lado (cambio de hora); la jornada de cada venta decide si entra.
        val desdeTs = desde.minusDays(1).atTime(inicio).atZone(zona).toInstant().toEpochMilli()
        val hastaTs = hasta.plusDays(2).atTime(inicio).atZone(zona).toInstant().toEpochMilli()
        val delRango = ventas.ventasEntre(desdeTs, hastaTs).filter { jornadaDe(it.ts, inicio, zona) in desde..hasta }

        val camareroDe = delRango.map { it.cuentaId }.distinct().associateWith { camareroQueAbrio(cuentas.cuenta(it)) }
        val nombre = nombresParaPapel(empleados.todos())
        return delRango.groupBy { camareroDe.getValue(it.cuentaId) }
            .map { (id, vs) -> Triple(id, vs.size, vs.fold(Cents.ZERO) { a, v -> a + v.total }) }
            .sortedWith(compareByDescending<Triple<String, Int, Cents>> { it.third.value }.thenBy { it.first })
            .map { (id, tickets, importe) -> LineaResumen(nombre(id), tickets, importe) }
    }

    /** La jornada de negocio en curso: la que la pantalla enseña al entrar. */
    suspend fun hoy(): LocalDate = jornadaDe(reloj.ahora(), leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona)
}
