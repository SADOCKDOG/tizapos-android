package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.pendiente
import es.laterraza.tpv.domain.cuenta.saldoDe
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.cobro.leerImporte
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Una fila de la lista de Gestión › Clientes: la ficha con su saldo y su último movimiento. */
data class FilaCliente(
    val cliente: CuentaCliente,
    val saldo: EstadoSaldo,
    /** «Alta 1,50 € · 08/11 20:00», o null si aún no tiene movimientos. */
    val ultimoMovimiento: String?,
)

/** Un movimiento en la ficha, con sus textos ya escritos. */
data class LineaMovimiento(
    val titulo: String,
    val detalle: String,
)

/** La ficha de un cliente: su saldo y sus movimientos, del más antiguo al más reciente. */
data class FichaCliente(
    val cliente: CuentaCliente,
    val saldo: EstadoSaldo,
    val movimientos: List<LineaMovimiento>,
)

/** El diálogo de alta de un cliente: nombre y, opcionalmente, un apodo. */
data class AltaClienteDialogo(
    val nombre: String = "",
    val apodo: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

/**
 * El diálogo de saldar: el importe a saldar (con atajo «Todo»), el método
 * (efectivo o tarjeta manual) y, con efectivo, lo entregado. El cambio sale solo.
 */
data class SaldarDialogo(
    val clienteId: String,
    val saldo: Cents,
    val importe: String = "",
    val metodo: MetodoPago = MetodoPago.EFECTIVO,
    val entregado: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaClientes(
    /** Las fichas, activas primero y después las de baja, con su saldo. */
    val clientes: List<FilaCliente> = emptyList(),
    val ficha: FichaCliente? = null,
    val alta: AltaClienteDialogo? = null,
    val saldar: SaldarDialogo? = null,
)

private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * Gestión › Clientes: alta de clientes «a cuenta» (lista cerrada, a mano), baja
 * lógica y reactivación, la ficha con su saldo y sus movimientos, y saldar el
 * saldo desde la ficha. Solo se ve dentro de Gestión, es decir, el encargado:
 * saldar no pide el PIN del encargado porque quien opera ya es él.
 *
 * Como en [FichajesViewModel], crear el ViewModel no consulta nada; la pestaña
 * empieza a mirar al abrirse ([abrir]) y deja de hacerlo al cerrarse ([cerrar]).
 */
class ClientesViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaClientes())
    val estado: StateFlow<VistaClientes> = _estado.asStateFlow()

    /** Lo que se está mirando: las fichas y, si hay ficha abierta, sus movimientos. */
    private var carga: Job? = null
    private var cargaFicha: Job? = null
    private var guardando = false

    /** Al abrir la pestaña: empieza a mirar las fichas. */
    fun abrir() {
        if (carga != null) return
        carga = lanzar { mirar() }
    }

    /** Al salir de la pestaña deja de mirar las fichas y cierra diálogos y ficha. */
    fun cerrar() {
        carga?.cancel()
        carga = null
        cargaFicha?.cancel()
        cargaFicha = null
        _estado.update { it.copy(ficha = null, alta = null, saldar = null) }
    }

    private suspend fun mirar() {
        casos.cuentasCliente.observar().collect { fichas ->
            _estado.update {
                it.copy(clientes = fichas.map { fila(it, casos.cuentasCliente.movimientos(it.id)) })
            }
        }
    }

    private fun fila(cliente: CuentaCliente, movimientos: List<MovimientoFiado>): FilaCliente {
        val ultimo = movimientos.lastOrNull()
        return FilaCliente(
            cliente,
            saldoDe(cliente.id, movimientos),
            ultimo?.let { "${tipo(it)} ${it.importe.format()} · ${fecha(it.ts)}" },
        )
    }

    private fun fecha(ts: Long): String = Instant.ofEpochMilli(ts).atZone(casos.zona).format(FECHA_HORA)

    private fun tipo(m: MovimientoFiado): String = when (m.tipo) {
        TipoMovimientoFiado.ALTA -> "Alta"
        TipoMovimientoFiado.PAGO -> "Pago"
    }

    // --- Alta ---

    fun nuevo() = _estado.update { it.copy(alta = AltaClienteDialogo()) }

    fun cambiarAlta(d: AltaClienteDialogo) = _estado.update { it.copy(alta = d.copy(errores = emptyList())) }

    fun cerrarAlta() = _estado.update { it.copy(alta = null) }

    fun guardarAlta() {
        val d = _estado.value.alta ?: return
        if (guardando) return
        if (d.nombre.trim().isEmpty()) {
            _estado.update { it.copy(alta = d.copy(errores = listOf(ErrorCampo("nombre", "El cliente necesita un nombre")))) }
            return
        }
        guardando = true
        lanzar {
            try {
                casos.altaCliente(d.nombre, d.apodo)
                avisar("Cliente dado de alta")
                cerrarAlta()
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(alta = it.alta?.copy(errores = listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))) }
            } finally {
                guardando = false
            }
        }
    }

    // --- Baja y reactivación ---

    fun darDeBaja(clienteId: String) = lanzar {
        casos.bajaCliente(clienteId)
        avisar("Cliente dado de baja")
    }

    fun recuperar(clienteId: String) = lanzar {
        casos.recuperarCliente(clienteId)
        avisar("Cliente recuperado")
    }

    // --- Ficha ---

    /** Abre la ficha del cliente: su saldo y sus movimientos. */
    fun verFicha(clienteId: String) {
        cargaFicha?.cancel()
        cargaFicha = lanzar {
            val cliente = casos.cuentasCliente.cliente(clienteId) ?: return@lanzar
            val nombres = casos.empleados.todos().associate { it.id to it.nombre }
            casos.cuentasCliente.observarMovimientos(clienteId).collect { movimientos ->
                _estado.update {
                    it.copy(
                        ficha = FichaCliente(
                            cliente,
                            saldoDe(clienteId, movimientos),
                            movimientos.map { linea(it, nombres) },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun linea(m: MovimientoFiado, nombres: Map<String, String>): LineaMovimiento {
        val ticket = m.ventaId?.let { casos.ventas.venta(it)?.ticket }
        val detalle = listOfNotNull(
            ticket,
            nombres[m.empleadoId] ?: m.empleadoId,
        ).joinToString(" · ")
        return LineaMovimiento(
            "${if (m.tipo == TipoMovimientoFiado.ALTA) "Alta de deuda" else "Pago"} · ${m.importe.format()}",
            "${fecha(m.ts)} · $detalle",
        )
    }

    fun cerrarFicha() {
        cargaFicha?.cancel()
        cargaFicha = null
        _estado.update { it.copy(ficha = null) }
    }

    private fun ficha(): FichaCliente? = _estado.value.ficha

    // --- Saldar ---

    /** Abre el diálogo de saldar del cliente de la ficha, con el saldo entero puesto. */
    fun pedirSaldar() {
        val f = ficha() ?: return
        // Con el saldo por revisar no se salda: primero hay que revisar el libro.
        val saldo = f.saldo.pendiente ?: return
        _estado.update {
            it.copy(saldar = SaldarDialogo(f.cliente.id, saldo, importe = editable(saldo)))
        }
    }

    fun cambiarSaldar(d: SaldarDialogo) = _estado.update { it.copy(saldar = d.copy(errores = emptyList())) }

    fun cerrarSaldar() = _estado.update { it.copy(saldar = null) }

    /** El atajo «Todo»: salda el saldo entero que queda. */
    fun todoSaldar() {
        val d = _estado.value.saldar ?: return
        _estado.update { it.copy(saldar = d.copy(importe = editable(d.saldo), errores = emptyList())) }
    }

    /**
     * Salda el importe escrito con el método elegido: en efectivo pide lo
     * entregado (el cambio sale solo) y abre el cajón; con tarjeta manual no pide nada.
     * Los errores del dominio (más que el saldo, sin turno…) quedan en el diálogo.
     */
    fun guardarSaldar() {
        val d = _estado.value.saldar ?: return
        if (guardando) return
        val mal = mutableListOf<ErrorCampo>()
        val importe = leerImporte(d.importe)
        if (importe == null || !importe.isPositive()) mal += ErrorCampo("importe", "Escribe el importe a saldar")
        val entregado = when (d.metodo) {
            MetodoPago.EFECTIVO -> leerImporte(d.entregado).also {
                if (it == null) mal += ErrorCampo("entregado", "Escribe lo que entrega el cliente")
            }
            else -> null
        }
        if (mal.isNotEmpty()) {
            _estado.update { it.copy(saldar = d.copy(errores = mal)) }
            return
        }
        guardando = true
        lanzar {
            try {
                val numero = casos.saldarCliente(d.clienteId, importe!!, d.metodo, entregado)
                // Con efectivo se recuerda el cambio que hay que dar.
                val cambio = entregado?.let { it - importe }?.takeIf { it.isPositive() }
                avisar("Cobrado con el justificante ${numeroJustificante(numero)}" + (cambio?.let { " · cambio ${it.format()}" } ?: ""))
                cerrarSaldar()
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(saldar = it.saldar?.copy(errores = listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))) }
            } finally {
                guardando = false
            }
        }
    }
}

/** Un importe tal como se teclearía: «25» o «21,50» (como en el cobro). */
private fun editable(c: Cents): String =
    if (c.value % 100 == 0L) "${c.value / 100}" else "${c.value / 100},${(c.value % 100).toString().padStart(2, '0')}"
