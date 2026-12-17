package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.cuenta.totalFiado
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.application.cuenta.clienteAnonimizado
import es.laterraza.tpv.domain.caja.textoDePago
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.saldoDe
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Una fila de la lista de Gestión › Clientes: la ficha con su saldo y su último movimiento. */
data class FilaCliente(
    val cliente: CuentaCliente,
    val saldo: EstadoSaldo,
    /** «Alta 1,50 € · 08/11 20:00», o null si aún no tiene movimientos. */
    val ultimoMovimiento: String?,
)

/** Un movimiento en la ficha, con sus textos ya escritos; los pagos llevan su número de justificante, para reimprimirlo. */
data class LineaMovimiento(
    val titulo: String,
    val detalle: String,
    val justificante: Long? = null,
)

/** La ficha de un cliente: su saldo y sus movimientos, del más antiguo al más reciente. */
data class FichaCliente(
    val cliente: CuentaCliente,
    val saldo: EstadoSaldo,
    val movimientos: List<LineaMovimiento>,
    /** Ya anonimizada: no se puede volver a poner un nombre ni anonimizar otra vez. */
    val anonimizada: Boolean = false,
)

/** El diálogo de alta de un cliente: nombre y, opcionalmente, un apodo. */
data class AltaClienteDialogo(
    val nombre: String = "",
    val apodo: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

/** El diálogo de cambiar el nombre de la ficha abierta: nombre y apodo. */
data class RenombrarDialogo(
    val nombre: String,
    val apodo: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaClientes(
    /** Las fichas, activas primero y después las de baja, con su saldo. */
    val clientes: List<FilaCliente> = emptyList(),
    val ficha: FichaCliente? = null,
    val alta: AltaClienteDialogo? = null,
    val renombrar: RenombrarDialogo? = null,
    /** Se está pidiendo confirmar que se anonimiza la ficha abierta. */
    val confirmarAnonimizar: Boolean = false,
    /** Lo que deben todos los clientes, también los de baja. */
    val total: TotalFiado = TotalFiado(Cents.ZERO, 0),
)

private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * Gestión › Clientes: alta de clientes «a cuenta» (lista cerrada, a mano), baja
 * lógica y reactivación, la ficha con su saldo y sus movimientos (los pagos con
 * su justificante, que se puede reimprimir), cambiar el nombre y anonimizar.
 * Solo se ve dentro de Gestión, es decir, el encargado. Saldar se hace con el
 * diálogo común ([es.laterraza.tpv.ui.core.cuenta.SaldarViewModel]).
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
        _estado.update { it.copy(ficha = null, alta = null, renombrar = null, confirmarAnonimizar = false) }
    }

    /** Las fichas y el libro entero: la lista cambia al fiar o saldar (en la Sala o en la ficha), no solo al tocar una ficha. */
    private suspend fun mirar() {
        val cuentas = casos.cuentasCliente
        combine(cuentas.observar(), cuentas.observarTodosLosMovimientos()) { fichas, libro ->
            val porCliente = libro.groupBy { it.clienteId }
            fichas.map { fila(it, porCliente[it.id].orEmpty()) } to totalFiado(libro)
        }.collect { (filas, total) -> _estado.update { it.copy(clientes = filas, total = total) } }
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

    /** Abre la ficha del cliente: su saldo y sus movimientos. Sigue la ficha: se ve al momento si cambia de nombre. */
    fun verFicha(clienteId: String) {
        cargaFicha?.cancel()
        cargaFicha = lanzar {
            val nombres = casos.empleados.todos().associate { it.id to it.nombre }
            val ficha = casos.cuentasCliente.observar().map { l -> l.firstOrNull { it.id == clienteId } }
            combine(ficha, casos.cuentasCliente.observarMovimientos(clienteId)) { c, m -> c to m }.collect { (cliente, movimientos) ->
                if (cliente == null) return@collect
                val lineas = movimientos.map { linea(it, nombres) }
                val anonimizada = casos.auditoria.clienteAnonimizado(clienteId)
                _estado.update { it.copy(ficha = FichaCliente(cliente, saldoDe(clienteId, movimientos), lineas, anonimizada)) }
            }
        }
    }

    private suspend fun linea(m: MovimientoFiado, nombres: Map<String, String>): LineaMovimiento {
        val ticket = m.ventaId?.let { casos.ventas.venta(it)?.ticket }
        val detalle = listOfNotNull(
            ticket,
            m.formaPago?.let(::textoDePago),
            nombres[m.empleadoId] ?: m.empleadoId,
        ).joinToString(" · ")
        val titulo = listOfNotNull(
            if (m.tipo == TipoMovimientoFiado.ALTA) "Alta de deuda" else "Pago",
            m.importe.format(),
            m.justificante?.let(::numeroJustificante),
        ).joinToString(" · ")
        return LineaMovimiento(titulo, "${fecha(m.ts)} · $detalle", m.justificante)
    }

    /** Vuelve a sacar el justificante [numero] del cliente de la ficha: COPIA si el original ya salió. */
    fun reimprimir(numero: Long) {
        val f = ficha() ?: return
        lanzar {
            casos.reimprimirJustificante(f.cliente.id, numero)
            avisar("Justificante ${numeroJustificante(numero)} enviado a la impresora")
        }
    }

    fun cerrarFicha() {
        cargaFicha?.cancel()
        cargaFicha = null
        _estado.update { it.copy(ficha = null) }
    }

    private fun ficha(): FichaCliente? = _estado.value.ficha

    // --- Cambiar el nombre ---

    /** Una ficha anonimizada no se renombra: no vuelve a tener un nombre real. */
    fun pedirRenombrar() {
        val f = ficha()?.takeUnless { it.anonimizada } ?: return
        _estado.update { it.copy(renombrar = RenombrarDialogo(f.cliente.nombre, f.cliente.apodo.orEmpty())) }
    }

    fun cambiarRenombrar(d: RenombrarDialogo) = _estado.update { it.copy(renombrar = d.copy(errores = emptyList())) }

    fun cerrarRenombrar() = _estado.update { it.copy(renombrar = null) }

    fun guardarRenombrar() {
        val d = _estado.value.renombrar ?: return
        val f = ficha() ?: return
        if (guardando) return
        if (d.nombre.trim().isEmpty()) {
            _estado.update { it.copy(renombrar = d.copy(errores = listOf(ErrorCampo("nombre", "El cliente necesita un nombre")))) }
            return
        }
        guardando = true
        lanzar {
            try {
                casos.renombrarCliente(f.cliente.id, d.nombre, d.apodo)
                avisar("Nombre cambiado")
                cerrarRenombrar()
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(renombrar = it.renombrar?.copy(errores = listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))) }
            } finally {
                guardando = false
            }
        }
    }

    // --- Anonimizar ---

    /** Pide confirmar: anonimizar no se puede deshacer. Una ficha ya anonimizada no lo ofrece. */
    fun pedirAnonimizar() {
        if (ficha()?.anonimizada != false) return
        _estado.update { it.copy(confirmarAnonimizar = true) }
    }

    fun cancelarAnonimizar() = _estado.update { it.copy(confirmarAnonimizar = false) }

    /** Solo con el saldo a 0; si no, el caso de uso lo dice en el aviso y no cambia nada. */
    fun anonimizar() {
        val f = ficha() ?: return
        _estado.update { it.copy(confirmarAnonimizar = false) }
        lanzar {
            casos.anonimizarCliente(f.cliente.id)
            // La ficha se marca ya: su nuevo nombre puede llegar antes que el evento del Registro.
            _estado.update { v -> v.copy(ficha = v.ficha?.let { if (it.cliente.id == f.cliente.id) it.copy(anonimizada = true) else it }) }
            avisar("Cliente anonimizado")
        }
    }
}
