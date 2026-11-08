package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Para quién cuenta una venta: quien abrió su mesa o su cuenta de barra (spec §6), dado el id de quien la abrió. Las
 * cuentas de antes de esta versión (firmadas por el camarero genérico de la tablet) y una venta cuya cuenta no se
 * encuentra ([abiertaPor] null) cuentan para el encargado.
 */
internal fun camareroQueAbrio(abiertaPor: String?): String =
    abiertaPor?.takeUnless { it.isBlank() || it == SesionEncargado.CAMARERO_ID } ?: SesionEncargado.ENCARGADO_ID

/**
 * Gestión › Ventas por camarero: las ventas de las jornadas de negocio de [desde] a [hasta], ambas incluidas, por
 * quien abrió cada cuenta. Una fila por camarero con su nombre, sus tickets y su importe, del que más vende al que
 * menos. El total lo suma la pantalla. Solo cuenta las ventas completadas, como el Z. Solo el encargado: a quien opera
 * como camarero no se le ofrece y, si llega a pedirlo, [ErrorCuenta.SinPermiso].
 */
class VentasPorCamarero @Inject constructor(
    private val ventas: SaleRepository,
    private val cuentas: OrderRepository,
    private val empleados: EmpleadosRepository,
    private val ajustes: AjustesRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val permiso: ExigirPermiso,
    private val quien: QuienOpera,
) {
    suspend operator fun invoke(desde: LocalDate, hasta: LocalDate): List<LineaResumen> {
        permiso(quien.actor(), Permiso.VENTAS_POR_CAMARERO, pin = null)
        if (desde > hasta) return emptyList()
        val inicio = leerHora(ajustes.valor(Ajuste.INICIO_JORNADA))
        // Un día de margen por cada lado (cambio de hora); la jornada de cada venta decide si entra.
        val desdeTs = desde.minusDays(1).atTime(inicio).atZone(zona).toInstant().toEpochMilli()
        val hastaTs = hasta.plusDays(2).atTime(inicio).atZone(zona).toInstant().toEpochMilli()
        val delRango = ventas.completadasEntre(desdeTs, hastaTs).filter { jornadaDe(it.ts, inicio, zona) in desde..hasta }

        // Todas las cuentas del rango de una vez: un mes son cientos de cuentas.
        val abiertaPor = cuentas.quienAbrio(delRango.map { it.cuentaId }.distinct())
        val camareroDe = { cuentaId: String -> camareroQueAbrio(abiertaPor[cuentaId]) }
        val nombre = nombresParaPapel(empleados.todos())
        return delRango.groupBy { camareroDe(it.cuentaId) }
            .map { (id, vs) -> Triple(id, vs.size, vs.fold(Cents.ZERO) { a, v -> a + v.total }) }
            .sortedWith(compareByDescending<Triple<String, Int, Cents>> { it.third.value }.thenBy { it.first })
            .map { (id, tickets, importe) -> LineaResumen(nombre(id), tickets, importe) }
    }

    /** La jornada de negocio en curso: la que la pantalla enseña al entrar. */
    suspend fun hoy(): LocalDate = jornadaDe(reloj.ahora(), leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona)
}
