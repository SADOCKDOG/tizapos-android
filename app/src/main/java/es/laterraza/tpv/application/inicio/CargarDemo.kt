package es.laterraza.tpv.application.inicio

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.cuenta.AltaCliente
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.application.gestion.GuardarFranja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.personal.AltaEmpleado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/** El PIN del encargado en el bar de ejemplo. Se enseña en pantalla: no protege nada. */
const val PIN_DEMO = "1234"

data class CamareroDemo(val nombre: String, val pin: String)

/** [clave] solo sirve para que las referencias lo nombren; el id se da al crearlo. */
data class GeneroDemo(
    val clave: String,
    val nombre: String,
    val unidad: UnidadStock,
    val familia: String,
    val ubicacion: String,
    val tipo: TipoArticulo,
    val coste: Cents,
    val hay: Milesimas,
    val minimo: Milesimas?,
)

data class ReferenciaDemo(val clave: String, val cantidad: Milesimas, val rendimientoMilli: Int)

/** Lo que el ejemplo tiene además de la carta y la sala; todo inventado salvo el nombre del bar. */
data class BarDemo(
    val emisor: BorradorEmisor,
    val camareros: List<CamareroDemo>,
    val clientes: List<String>,
    val stock: List<GeneroDemo>,
    /** Por id de formato de la carta. */
    val referencias: Map<String, List<ReferenciaDemo>>,
)

/** De dónde sale el ejemplo: los ficheros que lleva la app. */
interface FuenteDemo {
    /** Escribe la carta y la sala, dentro de la transacción de quien llama. */
    suspend fun sembrarCarta()
    suspend fun bar(): BarDemo
}

/**
 * Convierte una caja **sin estrenar** en el bar de ejemplo, entero o nada: la marca [Ajuste.DEMO] es lo primero que se
 * escribe y va en la misma transacción que lo demás. Se carga con los casos de uso de siempre, así que el Registro y
 * el libro de existencias cuadran. En cualquier otra caja lanza y no toca nada.
 */
class CargarDemo @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sinEstrenar: SinEstrenar,
    private val fuente: FuenteDemo,
    private val sesion: SesionEncargado,
    private val guardarEmisor: GuardarEmisor,
    private val altaEmpleado: AltaEmpleado,
    private val altaCliente: AltaCliente,
    private val altaStock: AltaProductoStock,
    private val guardarFranja: GuardarFranja,
    private val maestros: MaestrosStockRepository,
    private val escandallos: EscandallosRepository,
    private val calendario: CalendarioRepository,
    private val crearPin: CrearPin,
    private val pin: AlmacenPin,
) {
    suspend operator fun invoke() {
        val bar = fuente.bar()
        var abierta = false
        try {
            tx.ejecutar {
                if (!sinEstrenar()) throw ErrorCuenta.TransicionInvalida("El ejemplo solo se carga en una caja sin estrenar.")
                ajustes.guardar(Ajuste.DEMO, "1")
                sesion.abrir()
                abierta = true
                fuente.sembrarCarta()
                guardarEmisor(bar.emisor)
                bar.camareros.forEach { altaEmpleado(it.nombre, it.pin, it.pin) }
                bar.clientes.forEach { altaCliente(it) }
                inventario(bar)
                cocinaTodoElDia()
            }
            // Fuera de la transacción: el PIN no está en la base.
            ponerPin()
        } finally {
            if (abierta) sesion.cerrar()
        }
    }

    /**
     * El PIN del ejemplo, si le falta: por un corte al cargarlo o al empezar a borrarlo. En cualquier otra base no hace
     * nada. Nunca lanza, tampoco si no puede leer la base: el ejemplo ya está cargado y la tablet pedirá crear uno.
     * Devuelve si lo ha puesto.
     */
    suspend fun ponerPin(): Boolean {
        val estaba = sesion.activa()
        return try {
            if (!ajustes.esDemo() || pin.hayPin()) return false
            crearPin(PIN_DEMO, PIN_DEMO)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Se queda sin PIN: «¿Quién eres?» pide crearlo.
            false
        } finally {
            if (!estaba) sesion.cerrar()
        }
    }

    private suspend fun inventario(bar: BarDemo) {
        val familias = maestros.todos(TipoMaestroStock.FAMILIA).associate { it.nombre to it.id }
        val ubicaciones = maestros.todos(TipoMaestroStock.UBICACION).associate { it.nombre to it.id }
        val ids = bar.stock.associate { g ->
            g.clave to altaStock(
                g.nombre, g.unidad, g.coste, g.hay, g.minimo, familias.getValue(g.familia), g.tipo,
                ubicacionId = ubicaciones.getValue(g.ubicacion),
            )
        }
        bar.referencias.forEach { (formatoId, lineas) ->
            escandallos.guardar(formatoId, lineas.map { LineaEscandallo(ids.getValue(it.clave), it.cantidad, it.rendimientoMilli) })
        }
    }

    /** Las dos franjas de partida se reparten el día: con el horario normal, a media tarde no se podría pedir comida. */
    private suspend fun cocinaTodoElDia() {
        val (comidas, cenas) = calendario.calendario().normales.sortedBy { it.orden }
        guardarFranja(comidas.copy(inicioMin = SEIS, finMin = DIECISIETE, conCocina = true))
        guardarFranja(cenas.copy(inicioMin = DIECISIETE, finMin = SEIS, conCocina = true))
    }

    private companion object {
        const val SEIS = 6 * 60
        const val DIECISIETE = 17 * 60
    }
}
