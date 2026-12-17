package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.LineaFiadoImpresa
import es.laterraza.tpv.domain.impresion.DeudaImpresa
import es.laterraza.tpv.domain.impresion.DatosDetalleFiado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.pendientePorDeuda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.LineaVenta
import javax.inject.Inject

/**
 * Un apunte del fiado de un cliente: una deuda, con su [ticket] y lo que se llevó ([lineas]), o un pago. [pendiente] es
 * lo que queda por pagar de esa deuda; null en los pagos. Una deuda cuya venta no se encuentra va sin ticket ni líneas.
 */
data class ApunteFiado(
    val movimiento: MovimientoFiado,
    val ticket: String? = null,
    val lineas: List<LineaVenta> = emptyList(),
    val pendiente: Cents? = null,
    /** «Mesa I1» o «Barra»: de dónde salió el ticket. El nombre de barra se olvida al cobrar (dato personal). */
    val lugar: String? = null,
    /** Quién atendió: el que abrió la cuenta, como en «Ventas por camarero». */
    val atendio: String? = null,
    /** Quién lo dejó a deber o, en un pago, quién lo cobró. */
    val apuntadoPor: String = "",
) {
    val esDeuda: Boolean get() = movimiento.tipo == TipoMovimientoFiado.ALTA
}

/** Qué debe un cliente y desde cuándo: sus deudas con los productos de cada ticket, y sus pagos. Lo último, primero. */
class ConsultarDetalleFiado @Inject constructor(
    private val clientes: CuentasClienteRepository,
    private val ventas: SaleRepository,
    private val cuentas: OrderRepository,
    private val empleados: EmpleadosRepository,
) {
    suspend operator fun invoke(clienteId: String): List<ApunteFiado> {
        val libro = clientes.movimientos(clienteId)
        val quedan = pendientePorDeuda(libro)
        val nombre = nombresParaPapel(empleados.todos())
        return libro.asReversed().map { m ->
            val venta = m.ventaId?.let { ventas.venta(it) }
            val cuenta = venta?.let { cuentas.cuenta(it.cuentaId) }
            ApunteFiado(
                movimiento = m,
                ticket = venta?.ticket,
                lineas = venta?.lineas.orEmpty(),
                pendiente = quedan[m.id],
                lugar = cuenta?.let { if (it.tipo == TipoCuenta.MESA) "Mesa ${it.mesaNombre.orEmpty()}".trim() else "Barra" },
                atendio = cuenta?.let { nombre(it.abiertaPor.empleadoId) },
                apuntadoPor = nombre(m.empleadoId),
            )
        }
    }
}

/**
 * Imprime lo que debe un cliente para que lo revise antes de pagar. No cobra, no abre el cajón ni cambia nada. Solo lo
 * pendiente, de lo más antiguo a lo más reciente.
 */
class ImprimirDetalleFiado @Inject constructor(
    private val consultar: ConsultarDetalleFiado,
    private val clientes: CuentasClienteRepository,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val emisores: EmisorRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    suspend operator fun invoke(clienteId: String) {
        val cliente = clientes.cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        val deudas = consultar(clienteId).filter { it.pendiente?.isPositive() == true }.asReversed()
        if (deudas.isEmpty()) throw ErrorCuenta.TransicionInvalida("${cliente.nombre} no tiene nada pendiente")
        val ts = reloj.ahora()
        val datos = DatosDetalleFiado(
            ts = ts,
            cliente = cliente.nombre,
            deudas = deudas.map { a ->
                DeudaImpresa(
                    ts = a.movimiento.ts,
                    ticket = a.ticket,
                    contexto = listOfNotNull(a.lugar, a.atendio?.let { "Atendió $it" }).joinToString(" · "),
                    lineas = a.lineas.map { LineaFiadoImpresa(it.cantidad, it.nombre, it.nombreFormato, it.esInvitacion, it.importe) },
                    importe = a.movimiento.importe,
                    pendiente = a.pendiente ?: a.movimiento.importe,
                )
            },
            emisorId = emisores.vigente()?.id,
        )
        trabajos.insertar(
            listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.DETALLE_FIADO, clienteId, ts, quien.actor().empleadoId, textoExtra = datos.comoTexto())),
        )
    }
}
