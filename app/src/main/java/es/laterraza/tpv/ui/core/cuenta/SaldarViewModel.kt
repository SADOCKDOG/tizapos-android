package es.laterraza.tpv.ui.core.cuenta

import es.laterraza.tpv.application.cuenta.ImprimirDetalleFiado
import kotlinx.coroutines.CancellationException
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import es.laterraza.tpv.domain.caja.textoDePago
import es.laterraza.tpv.application.cuenta.ConsultarDetalleFiado
import es.laterraza.tpv.application.cuenta.ApunteFiado
import android.util.Log
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.SaldarCliente
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.cuenta.pendiente
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.cobro.leerImporte
import es.laterraza.tpv.ui.core.esDelPin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Un cliente para elegir a quién se cobra el fiado. [saldo] solo llega si quien mira es el encargado. */
data class OpcionCliente(val id: String, val nombre: String, val apodo: String?, val saldo: EstadoSaldo? = null)

/** Una deuda o un pago del cliente, con sus textos ya escritos. [pendiente] es una deuda que aún no está pagada del todo. */
data class FilaFiado(
    val titulo: String,
    val importe: String,
    /** «Mesa I1 · Atendió Paco · Fió Encargado»; en un pago, «Cobró Paco». */
    val contexto: String,
    /** Cada producto con su cantidad, y su importe. */
    val productos: List<Pair<String, String>>,
    /** «Pagado» o «Quedan 1,20 €»; null si se debe entera o es un pago. */
    val nota: String?,
    val pendiente: Boolean,
)

/**
 * El diálogo de saldar: en la Sala primero se elige el cliente ([clientes]) y luego se ve **su** saldo; en
 * Gestión llega ya elegido ([clientes] es null). Después, el importe, la forma de pago y, con efectivo, lo
 * entregado.
 */
data class VistaSaldar(
    val abierto: Boolean = false,
    /** Los clientes para elegir, sin saldos; null si el diálogo se abrió para un cliente concreto. */
    val clientes: List<OpcionCliente>? = null,
    /** La lista de la Sala aún no ha llegado: no es lo mismo que no haber clientes. */
    val cargando: Boolean = false,
    val cliente: OpcionCliente? = null,
    /** El saldo del cliente elegido; null mientras no hay cliente. */
    val saldo: EstadoSaldo? = null,
    /** Sus deudas con los productos y sus pagos, lo último primero; null si no se ha podido leer. */
    val detalle: List<FilaFiado>? = emptyList(),
    val importe: String = "",
    val metodo: MetodoPago = MetodoPago.EFECTIVO,
    val entregado: String = "",
    val errorImporte: String? = null,
    val errorEntregado: String? = null,
    /** El error del caso de uso (más que el saldo, caja de otra jornada…), dentro del diálogo. */
    val error: String? = null,
    /** Quien cobra necesita el PIN del encargado: el diálogo lo pide. */
    val pidePin: Boolean = false,
    val errorPin: String? = null,
    /** Saldar ha chocado con la caja cerrada: se ofrece abrirla, como al cobrar. */
    val pideCaja: Boolean = false,
    val guardando: Boolean = false,
    /** Se está pidiendo el papel del detalle: un doble toque no lo saca dos veces. */
    val imprimiendo: Boolean = false,
    /** El detalle ya se ha mandado a la impresora: se dice dentro del diálogo, que tapa los avisos. */
    val detalleEnviado: Boolean = false,
    /**
     * Con «Tarjeta (manual)», ya se ha dicho el número de operación del recibo ([numeroOperacion]; null es «Sin
     * recibo»). Sin decirlo, «Saldar» pide antes el número. Otro importe u otra forma de pago lo olvidan.
     */
    val numeroDecidido: Boolean = false,
    val numeroOperacion: String? = null,
) {
    /** Con efectivo, lo que hay que devolver; null si aún no se puede calcular. */
    val cambio: Cents?
        get() {
            if (metodo != MetodoPago.EFECTIVO) return null
            val i = leerImporte(importe) ?: return null
            return leerImporte(entregado)?.let { Pago.cambio(i, it) }
        }

    /** Solo se salda una deuda que cuadra y es mayor que cero. */
    val puedeSaldar: Boolean get() = cliente != null && saldo?.pendiente?.isPositive() == true && !guardando
}

/**
 * Saldar (todo o parte de) un fiado, común a la Sala («Cobrar fiado», cualquiera que pueda cobrar) y a Gestión ›
 * Clientes (spec §4). Es un cobro con justificante: sin la caja abierta se ofrece abrirla y el pago se repite una
 * sola vez al abrirla; un camarero sin permiso pone el PIN del encargado en el propio diálogo.
 */
class SaldarViewModel(
    private val clientes: CuentasClienteRepository,
    private val saldarCaso: SaldarCliente,
    private val consultarDetalle: ConsultarDetalleFiado,
    private val imprimir: ImprimirDetalleFiado,
    private val zona: ZoneId,
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaSaldar())
    val estado: StateFlow<VistaSaldar> = _estado.asStateFlow()

    /**
     * Sala › Cobrar fiado: la lista de clientes, solo con sus nombres. Salen las fichas activas y las de baja que
     * aún deben algo (pueden saldar); una de baja sin deuda no tiene nada que hacer aquí. El saldo se lee para
     * filtrar y solo llega a la pantalla [conSaldos], que es para el encargado.
     */
    fun abrirEnSala(conSaldos: Boolean = false) {
        _estado.value = VistaSaldar(abierto = true, clientes = emptyList(), cargando = true)
        lanzar {
            try {
                val lista = clientes.todos()
                    .map { it to estadoSaldo(clientes.movimientos(it.id)) }
                    .filter { (c, saldo) -> c.activa || saldo.pendiente?.isPositive() == true }
                    .map { (c, saldo) -> OpcionCliente(c.id, c.nombre, c.apodo, saldo.takeIf { conSaldos }) }
                _estado.update { if (it.abierto && it.cliente == null) it.copy(clientes = lista) else it }
            } finally {
                _estado.update { it.copy(cargando = false) }
            }
        }
    }

    /** Gestión › Clientes › ficha › Saldar: el diálogo de ese cliente, sin lista. */
    fun abrirPara(clienteId: String) {
        _estado.value = VistaSaldar(abierto = true)
        cargar(clienteId)
    }

    /** En la Sala: el cliente elegido, con su saldo y el importe entero puesto. */
    fun elegir(clienteId: String) {
        _estado.update { it.copy(error = null) }
        cargar(clienteId)
    }

    /** En la Sala: vuelve a la lista para elegir otro cliente. */
    fun otroCliente() = _estado.update {
        VistaSaldar(abierto = true, clientes = it.clientes, cargando = it.cargando)
    }

    private fun cargar(clienteId: String) = lanzar {
        val c = clientes.cliente(clienteId) ?: return@lanzar
        val saldo = estadoSaldo(clientes.movimientos(clienteId))
        val detalle = detalleDe(clienteId)
        _estado.update {
            it.copy(
                cliente = OpcionCliente(c.id, c.nombre, c.apodo),
                saldo = saldo,
                detalle = detalle,
                detalleEnviado = false,
                importe = saldo.pendiente?.takeIf { s -> s.isPositive() }?.let(::editable).orEmpty(),
                metodo = MetodoPago.EFECTIVO,
                entregado = "",
                errorImporte = null,
                errorEntregado = null,
                error = null,
                pidePin = false,
                errorPin = null,
                numeroDecidido = false,
                numeroOperacion = null,
            )
        }
    }

    /** El detalle informa, no manda: si no se puede leer, se cobra igual. */
    private suspend fun detalleDe(clienteId: String): List<FilaFiado>? = try {
        consultarDetalle(clienteId).map(::fila)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("SaldarViewModel", "No se ha podido leer el detalle del fiado", e)
        null
    }

    /** El papel con lo que debe, para que el cliente lo revise antes de pagar. No cobra. */
    fun imprimirDetalle() {
        val cliente = _estado.value.cliente ?: return
        if (_estado.value.imprimiendo) return
        _estado.update { it.copy(imprimiendo = true, detalleEnviado = false, error = null) }
        lanzar {
            try {
                imprimir(cliente.id)
                _estado.update { it.copy(detalleEnviado = true) }
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(error = e.message ?: MENSAJE_FALLO_INESPERADO) }
            } finally {
                _estado.update { it.copy(imprimiendo = false) }
            }
        }
    }

    private fun fila(a: ApunteFiado): FilaFiado {
        val m = a.movimiento
        val fecha = Instant.ofEpochMilli(m.ts).atZone(zona).format(FECHA_HORA)
        val queda = a.pendiente
        return FilaFiado(
            titulo = if (a.esDeuda) {
                listOfNotNull(fecha, a.ticket).joinToString(" · ")
            } else {
                listOfNotNull(fecha, m.justificante?.let { "Pago ${numeroJustificante(it)}" } ?: "Pago", m.formaPago?.let(::textoDePago)).joinToString(" · ")
            },
            importe = if (a.esDeuda) m.importe.format() else "-${m.importe.format()}",
            contexto = if (a.esDeuda) {
                listOfNotNull(a.lugar, a.atendio?.let { "Atendió $it" }, "Fió ${a.apuntadoPor}").joinToString(" · ")
            } else {
                "Cobró ${a.apuntadoPor}"
            },
            productos = a.lineas.map { l ->
                val formato = if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else ""
                "${l.cantidad} × ${l.nombre}$formato${if (l.esInvitacion) " (invitación)" else ""}" to l.importe.format()
            },
            nota = when {
                queda == null || queda == m.importe -> null
                queda.isPositive() -> "Quedan ${queda.format()}"
                else -> "Pagado"
            },
            pendiente = queda?.isPositive() == true,
        )
    }

    fun cambiarImporte(texto: String) = _estado.update {
        it.copy(importe = soloImporte(texto), errorImporte = null, error = null, numeroDecidido = false, numeroOperacion = null)
    }

    fun cambiarEntregado(texto: String) = _estado.update { it.copy(entregado = soloImporte(texto), errorEntregado = null, error = null) }

    fun cambiarMetodo(metodo: MetodoPago) = _estado.update {
        it.copy(metodo = metodo, errorEntregado = null, error = null, numeroDecidido = false, numeroOperacion = null)
    }

    /** El atajo «Todo»: el saldo entero que queda. */
    fun todo() = _estado.update { v ->
        v.saldo?.pendiente?.let {
            v.copy(importe = editable(it), errorImporte = null, error = null, numeroDecidido = false, numeroOperacion = null)
        } ?: v
    }

    /**
     * Salda con «Tarjeta (manual)» y el [numero] del recibo (null es «Sin recibo»). El número se queda para
     * repetir con el PIN del encargado o tras abrir la caja.
     */
    fun saldarConTarjeta(numero: String?) {
        _estado.update { it.copy(numeroDecidido = true, numeroOperacion = numero) }
        saldar()
    }

    fun descartarPin() = _estado.update { it.copy(pidePin = false, errorPin = null) }

    fun descartarCaja() = _estado.update { it.copy(pideCaja = false) }

    fun cerrar() {
        _estado.value = VistaSaldar()
    }

    /**
     * Salda el importe escrito con la forma elegida. Con [pin], el del encargado. Sin la caja abierta de hoy se
     * ofrece abrirla (`pideCaja`) y el pago espera a [saldarTrasAbrirCaja].
     */
    fun saldar(pin: String? = null) = saldarYa(pin, puedePedirCaja = true)

    /** Repite el pago una vez abierta la caja; si sigue cerrada lo dice y no la vuelve a pedir. */
    fun saldarTrasAbrirCaja() {
        _estado.update { it.copy(pideCaja = false) }
        saldarYa(pin = null, puedePedirCaja = false)
    }

    private fun saldarYa(pin: String?, puedePedirCaja: Boolean) {
        val v = _estado.value
        val cliente = v.cliente ?: return
        if (!v.puedeSaldar) return
        val importe = leerImporte(v.importe)?.takeIf { it.isPositive() }
        val entregado = if (v.metodo == MetodoPago.EFECTIVO) leerImporte(v.entregado) else null
        val faltaEntregado = v.metodo == MetodoPago.EFECTIVO && entregado == null
        if (importe == null || faltaEntregado) {
            _estado.update {
                it.copy(
                    errorImporte = if (importe == null) "Escribe el importe a saldar" else null,
                    errorEntregado = if (faltaEntregado) "Escribe lo que entrega el cliente" else null,
                )
            }
            return
        }
        _estado.update { it.copy(guardando = true, error = null) }
        lanzar {
            try {
                val numeroOperacion = v.numeroOperacion.takeIf { v.metodo == MetodoPago.TARJETA_MANUAL }
                val numero = saldarCaso(cliente.id, importe, v.metodo, entregado, numeroOperacion, pin)
                val cambio = entregado?.let { it - importe }?.takeIf { it.isPositive() }
                _estado.value = VistaSaldar()
                // Encolado, no impreso: con la impresora caída aún no ha salido (se reimprime desde la ficha).
                avisar("Justificante ${numeroJustificante(numero)} enviado a la impresora" + (cambio?.let { " · cambio ${it.format()}" } ?: ""))
            } catch (e: ErrorCuenta.PinNecesario) {
                _estado.update { it.copy(pidePin = true, errorPin = null) }
            } catch (e: ErrorCuenta) {
                _estado.update {
                    if (e.esDelPin()) it.copy(pidePin = true, errorPin = e.message) else it.copy(error = e.message ?: MENSAJE_FALLO_INESPERADO)
                }
            } catch (e: ErrorCaja.CajaCerrada) {
                _estado.update { if (puedePedirCaja) it.copy(pideCaja = true) else it.copy(error = e.message) }
            } catch (e: ErrorCaja) {
                // La caja de otra jornada sin cerrar: el aviso de siempre, dentro del diálogo.
                _estado.update { it.copy(error = e.message) }
            } finally {
                _estado.update { it.copy(guardando = false) }
            }
        }
    }
}

private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Solo cifras, coma y punto, como en el cobro. */
private fun soloImporte(texto: String) = texto.filter { it.isDigit() || it == ',' || it == '.' }.take(10)

/** Un importe tal como se teclearía: «25» o «21,50». */
private fun editable(c: Cents): String =
    if (c.value % 100 == 0L) "${c.value / 100}" else "${c.value / 100},${(c.value % 100).toString().padStart(2, '0')}"
