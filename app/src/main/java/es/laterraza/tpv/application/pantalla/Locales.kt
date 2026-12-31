package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.impresion.AbrirCajon
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.personal.esEncargado
import es.laterraza.tpv.domain.sala.PlanoSala
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Lo que solo tiene la caja en la Sala: emisor, cajón y su cola de impresión. */
class ExtrasCaja(
    val consultarEmisor: ConsultarEmisor,
    val abrirCajon: AbrirCajon,
    val trabajos: PrintJobRepository,
    /** Los clientes de fiado, para la barra; null si no se ofrecen. */
    val consultarClientes: ConsultarClientes? = null,
)

class PuertoSalaLocal(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val abrirCuentaMesa: AbrirCuentaMesa,
    private val abrirCuentaBarra: AbrirCuentaBarra,
) : PuertoSala {
    override fun observarSala(): Flow<PlanoSala> = catalogo.observarSala()
    override fun observarAbiertas(): Flow<List<Cuenta>> = cuentas.observarAbiertas()
    override fun observarPases(): Flow<Map<String, Pase>> = catalogo.observarPases()
    override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = abrirCuentaMesa(mesaId, comensales)
    override suspend fun abrirBarra(nombre: String): Cuenta = abrirCuentaBarra(nombre)
}

/**
 * La Cuenta de la tablet: los casos de uso de siempre, contra la base. [quien] firma lo que se hace y
 * [operador] es quien está identificado en la tablet: con el encargado, anular e invitar no piden PIN y
 * siempre se ofrece marcar agotado; con un camarero, según el interruptor. La sesión de Gestión no cuenta.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PuertoCuentaLocal(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val casos: CasosCuenta,
    private val gestion: GestionCuenta,
    private val tic: Flow<Long>,
    private val quien: QuienOpera,
    private val operador: StateFlow<Operador?>,
) : PuertoCuenta {

    /** Los puestos (cocina o no) no cambian durante el servicio: se leen una vez. */
    private val puestos = flow { emit(catalogo.puestos()) }

    override fun observarCuenta(id: String): Flow<Cuenta?> = cuentas.observarCuenta(id)
    override fun observarSala(): Flow<PlanoSala> = catalogo.observarSala()

    /** Franja en curso, agotados y ofertas vigentes y permiso, recalculados cada minuto. */
    override fun observarCarta(): Flow<CartaVigente> = puestos.flatMapLatest { puestos ->
        tic.flatMapLatest { ahora ->
            combine(
                catalogo.observarCarta(),
                gestion.calendario.observar(),
                combine(gestion.agotados.observarVigentes(ahora), gestion.ofertas.observarVigentes(ahora), ::Pair),
                gestion.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO),
                // Sigue a quien está en la tablet: al cambiar de persona o caducar, cambia al instante.
                operador.map(::esElEncargado),
            ) { carta, cal, (agotados, ofertas), permiso, encargado ->
                cartaVigente(
                    carta,
                    cal.enCurso(ahora, gestion.zona),
                    puestos,
                    agotados.filter { it.vigente(ahora) }.map { it.productoId }.toSet(),
                    ofertas.filter { it.vigente(ahora) }.map { it.productoId }.toSet(),
                    puedeMarcar = encargado || permiso == "1",
                )
            }
        }
    }

    override fun observarRechazos(): Flow<Map<String, String>> = flowOf(emptyMap())

    /** La tablet es la caja: siempre está conectada. */
    override val conexion: StateFlow<EstadoConexion> = MutableStateFlow(EstadoConexion.CONECTADO).asStateFlow()

    override val avisos: Flow<String> = emptyFlow()

    /** El encargado identificado en la tablet anula e invita sin PIN; un camarero necesita el del encargado. */
    override fun autorizaSinPin() = esElEncargado(operador.value)

    override suspend fun referencia(): Referencia = Referencia(catalogo.motivosAnulacion(), catalogo.pases())

    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta =
        casos.anadir(c.id, c.version, productoId, formatoId, cantidad)

    override suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta = casos.anotar(c.id, c.version, lineaId, nota)

    override suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta =
        casos.cambiarCantidad(c.id, c.version, lineaId, cantidad)

    override suspend fun quitar(c: Cuenta, lineaId: String): Cuenta =
        throw ErrorCuenta.TransicionInvalida("La cantidad es al menos 1: para quitarla, anúlala")

    override suspend fun enviar(c: Cuenta): Cuenta = casos.enviar(c.id, c.version)
    override suspend fun marchar(c: Cuenta, paseId: String): Cuenta = casos.marchar(c.id, c.version, paseId)
    override suspend fun servir(c: Cuenta, lineaId: String): Cuenta = casos.servir(c.id, c.version, lineaId)
    override suspend fun precuenta(c: Cuenta): Cuenta = casos.precuenta(c.id, c.version).cuenta

    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta =
        casos.anularLinea(c.id, c.version, lineaId, motivoId, nota, pin)

    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta =
        casos.invitar(c.id, c.version, lineaId, motivo, pin)

    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta =
        casos.anularCuenta(c.id, c.version, motivoId, nota, pin)

    /** A nombre de quien está en la tablet y con su rol, igual que una orden del móvil. */
    override suspend fun marcarAgotado(p: Producto) {
        val actor = quien.actor()
        gestion.marcarAgotado(p.id, p.nombre, por = actor, esEncargado = esEncargado(actor.empleadoId))
    }

    override suspend fun quitarAgotado(p: Producto) {
        val actor = quien.actor()
        gestion.quitarAgotado(p.id, p.nombre, por = actor, esEncargado = esEncargado(actor.empleadoId))
    }

    private fun esElEncargado(op: Operador?): Boolean = op != null && esEncargado(op.empleadoId)
}
