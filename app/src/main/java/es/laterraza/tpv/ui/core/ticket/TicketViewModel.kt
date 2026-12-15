package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscalActual
import es.laterraza.tpv.application.fiscal.emiteFacturas
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.domain.impresion.EstadoImpresion
import es.laterraza.tpv.domain.impresion.estadoImpresion
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.numeroVigente
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class VistaTicket(
    val ventaId: String? = null,
    val venta: Venta? = null,
    val emisor: Emisor? = null,
    val cargada: Boolean = false,
    /** Con tarjeta, el número de operación (o el código del datáfono) al abrirlo; null es «Sin recibo» o no aplica. */
    val numeroOperacion: String? = null,
    /** URL QR fiscal congelada en el registro; nula si la venta no la tiene y siempre en ENSAYO. */
    val qrPayload: String? = null,
)

/**
 * La venta no cambia una vez emitida: se lee una vez, sin observarla, con el emisor de su momento y, si se cobró
 * con tarjeta, su número de operación como en la reimpresión.
 */
class TicketViewModel(
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val reimprimirCaso: Reimprimir,
    private val numeros: NumerosOperacionRepository,
    private val intentos: IntentosCobroRepository,
    private val modoFiscal: ModoFiscalActual = ModoFiscalActual { ModoFiscal.ENSAYO },
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTicket())
    val estado: StateFlow<VistaTicket> = _estado.asStateFlow()

    private val _impresion = MutableStateFlow<EstadoImpresion?>(null)

    /** Cómo va el papel de este ticket, según la cola; null si nunca se ha encolado. */
    val impresion: StateFlow<EstadoImpresion?> = _impresion.asStateFlow()

    private var observando: Job? = null

    fun abrir(ventaId: String) {
        if (_estado.value.ventaId == ventaId) return
        _estado.value = VistaTicket(ventaId)
        _impresion.value = null
        observando?.cancel()
        observando = lanzar { trabajos.observarDe(ventaId).map(::estadoImpresion).collect { _impresion.value = it } }
        lanzar {
            val (venta, emisor, numero) = try {
                val v = ventas.venta(ventaId)?.let { conCliente(it) }
                val numero = v?.let { numeroDe(it) }
                Triple(v, v?.emisorId?.let { emisores.emisor(it) }, numero)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin venta la pantalla enseña «No se encuentra este ticket» en vez del spinner sin fin.
                if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, cargada = true)
                throw e
            }
            if (_estado.value.ventaId == ventaId) {
                _estado.value = VistaTicket(
                    ventaId,
                    venta,
                    emisor,
                    cargada = true,
                    numeroOperacion = numero,
                    qrPayload = venta?.qrPayload?.takeIf { modoFiscal.emiteFacturas && it.isNotBlank() },
                )
            }
        }
    }

    /**
     * Como en el papel: con «Tarjeta (manual)», el número vigente; con la tarjeta integrada, el código que dio el
     * datáfono (resuelto por él) o, resuelto a mano, el número vigente que se escribió del recibo.
     */
    private suspend fun numeroDe(v: Venta): String? = when (v.pago.metodo) {
        MetodoPago.TARJETA_MANUAL -> numeroVigente(numeros.de(OrigenCobroTarjeta.SALE, v.id))
        MetodoPago.TARJETA -> {
            val intento = intentos.deVentas(listOf(v.id))[v.id]
            if (intento?.resolucion == ResolucionIntento.AUTO) intento.codigoTransaccion
            else numeroVigente(numeros.de(OrigenCobroTarjeta.SALE, v.id))
        }
        else -> null
    }

    /** «A cuenta»: el nombre del cliente no está en la venta, sino en el trabajo del ticket, tal como era al cobrar. */
    private suspend fun conCliente(v: Venta): Venta {
        if (v.pago.metodo != MetodoPago.A_CUENTA) return v
        val tickets = trabajos.observarDe(v.id).first().filter { it.tipo == TipoTrabajo.TICKET }
        val original = tickets.firstOrNull { !it.esCopia } ?: tickets.firstOrNull()
        return v.copy(clienteNombre = original?.textoExtra)
    }

    private val _reimprimiendo = MutableStateFlow(false)

    /** Hay una reimpresión en curso: el botón se deshabilita hasta que existe el trabajo. */
    val reimprimiendo: StateFlow<Boolean> = _reimprimiendo.asStateFlow()

    fun reimprimir() {
        val id = _estado.value.ventaId ?: return
        if (!_reimprimiendo.compareAndSet(false, true)) return
        lanzar {
            val copia = try {
                reimprimirCaso(id)
            } finally {
                _reimprimiendo.value = false
            }
            avisar(if (copia) "Copia enviada a la impresora" else "Ticket enviado a la impresora")
        }
    }
}
