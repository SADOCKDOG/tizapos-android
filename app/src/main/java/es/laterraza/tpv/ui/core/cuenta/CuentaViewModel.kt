package es.laterraza.tpv.ui.core.cuenta

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject

/** Casos de uso de la pantalla de Cuenta. */
class CasosCuenta(
    val anadir: AnadirLinea,
    val anotar: AnotarLinea,
    val enviar: EnviarComanda,
    val marchar: MarcharPase,
    val servir: MarcarServida,
    val precuenta: PedirPrecuenta,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
    val cambiarCantidad: CambiarCantidad,
)

/** Lo que la carta del camarero necesita de la gestión: franja, agotados y permiso. */
class GestionCuenta @Inject constructor(
    val calendario: CalendarioRepository,
    val agotados: AgotadosRepository,
    val ajustes: AjustesRepository,
    val sesion: SesionEncargado,
    val reloj: Clock,
    val zona: ZoneId,
    val marcarAgotado: MarcarAgotado,
    val quitarAgotado: QuitarAgotado,
)

data class VistaCuenta(
    val cuentaId: String? = null,
    /** null si la cuenta no existe. */
    val cuenta: Cuenta? = null,
    val titulo: String = "",
    val carta: Carta = Carta.VACIA,
    val motivos: List<MotivoAnulacion> = emptyList(),
    val pases: Map<String, Pase> = emptyMap(),
    val cargada: Boolean = false,
    /** Platos agotados ahora: salen en la carta, tachados. */
    val agotados: Set<String> = emptySet(),
    val cabeceraFranja: String = "",
    val puedeMarcarAgotado: Boolean = false,
    /** La carta entera, sin filtrar: las líneas ya pedidas buscan aquí su plato, formato y alérgenos. */
    val cartaCompleta: Carta = Carta.VACIA,
) {
    val pendientes: Int get() = cuenta?.lineas?.count { it.estado == EstadoLinea.PENDIENTE } ?: 0

    /** Sin líneas vivas no hay precuenta ni cobro: el dominio los rechaza. */
    val hayQueCobrar: Boolean get() = cuenta?.lineasVivas?.isNotEmpty() == true

    /** Pases con algo en espera, en el orden de la carta, para «Marchar pase». */
    val pasesEnEspera: List<Pase>
        get() = cuenta?.pasesEnEspera().orEmpty().mapNotNull { pases[it] }.sortedBy { it.orden }

    /** Unidades sin enviar de cada producto, para la marca de la carta. */
    val pendientePorProducto: Map<String, Int>
        get() = cuenta?.lineas.orEmpty()
            .filter { it.estado == EstadoLinea.PENDIENTE }
            .groupBy { it.productoId }
            .mapValues { (_, ls) -> ls.sumOf { it.cantidad } }

    /**
     * La línea sin enviar que corrige la ventana de cantidad al tocar un
     * producto. Las que llevan nota o son invitación se corrigen desde su fila.
     */
    fun lineaPendiente(productoId: String, formatoId: String): LineaCuenta? =
        cuenta?.lineas.orEmpty().lastOrNull {
            it.estado == EstadoLinea.PENDIENTE && it.productoId == productoId &&
                it.formatoId == formatoId && it.nota == null && !it.esInvitacion
        }

    fun producto(linea: LineaCuenta): Producto? = cartaCompleta.productos.firstOrNull { it.id == linea.productoId }

    fun alergenosDe(linea: LineaCuenta): Set<Alergeno> = producto(linea)?.alergenos.orEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CuentaViewModel(
    catalogo: CatalogRepository,
    cuentas: OrderRepository,
    private val casos: CasosCuenta,
    private val gestion: GestionCuenta,
    tic: Flow<Long>,
) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)

    /** Motivos y pases no cambian en la fase 1: se leen una vez. */
    private val referencia = flow { emit(catalogo.motivosAnulacion() to catalogo.pases()) }

    /** Los puestos (cocina o no) tampoco cambian: se leen una vez. */
    private val puestos = flow { emit(catalogo.puestos()) }

    /** Franja en curso, agotados vigentes y permiso, recalculados cada minuto. */
    private val servicio = puestos.flatMapLatest { puestos -> tic.flatMapLatest { ahora ->
        combine(
            gestion.calendario.observar(),
            gestion.agotados.observarVigentes(ahora),
            gestion.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO),
            // Al salir o caducar la sesión del encargado el permiso se pierde al instante.
            gestion.sesion.estaActiva,
        ) { cal, agotados, permiso, encargado ->
            Servicio(
                franja = cal.enCurso(ahora, gestion.zona),
                agotados = agotados.filter { it.vigente(ahora) }.map { it.productoId }.toSet(),
                puedeMarcar = encargado || permiso == "1",
                puestos = puestos,
            )
        }
    } }

    private data class Servicio(
        val franja: Franja,
        val agotados: Set<String>,
        val puedeMarcar: Boolean,
        val puestos: Map<String, Puesto>,
    )

    val estado: StateFlow<VistaCuenta> = cuentaId.flatMapLatest { id ->
        if (id == null) {
            flowOf(VistaCuenta())
        } else {
            combine(
                cuentas.observarCuenta(id),
                catalogo.observarCarta(),
                catalogo.observarSala(),
                referencia,
                servicio,
            ) { cuenta, carta, sala, (motivos, pases), s ->
                // Los motivos 1 a 3 no aparecen; el agotado sí, tachado.
                val visibles = carta.productos.filter { p ->
                    disponibilidad(p, activo = true, s.franja, s.puestos, agotados = emptySet()) ==
                        Disponibilidad.Disponible
                }
                VistaCuenta(
                    id, cuenta, tituloDe(cuenta, sala), carta.copy(
                        productos = visibles,
                        // Una familia sin platos que servir no sale en la rejilla.
                        familias = carta.familias.filter { f -> visibles.any { it.familiaId == f.id } },
                    ),
                    motivos, pases,
                    cargada = true,
                    agotados = s.agotados,
                    cabeceraFranja = s.franja.cabecera(),
                    puedeMarcarAgotado = s.puedeMarcar,
                    cartaCompleta = carta,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCuenta())

    private val enFila = Mutex()

    /** Lo que devolvió la última operación; puede ir por delante del `Flow` de la base. */
    private var ultima: Cuenta? = null

    fun abrir(id: String) {
        if (cuentaId.value != id) ultima = null
        cuentaId.value = id
    }

    fun anadir(productoId: String, formatoId: String, cantidad: Int = 1) {
        val v = estado.value
        if (productoId in v.agotados) {
            val nombre = v.carta.productos.firstOrNull { it.id == productoId }?.nombre ?: productoId
            lanzar { throw ErrorCuenta.NoDisponible(nombre, MotivoNoDisponible.AGOTADO) }
            return
        }
        operar { casos.anadir(it.id, it.version, productoId, formatoId, cantidad) }
    }

    fun marcarAgotado(p: Producto) = lanzar { gestion.marcarAgotado(p.id, p.nombre) }

    fun quitarAgotado(p: Producto) = lanzar { gestion.quitarAgotado(p.id, p.nombre) }

    fun cambiarCantidad(lineaId: String, cantidad: Int) =
        operar { casos.cambiarCantidad(it.id, it.version, lineaId, cantidad) }

    fun anotar(lineaId: String, nota: String?) = operar { casos.anotar(it.id, it.version, lineaId, nota) }

    fun enviar() = operar { casos.enviar(it.id, it.version) }

    fun marchar(paseId: String) = operar { casos.marchar(it.id, it.version, paseId) }

    fun servir(lineaId: String) = operar { casos.servir(it.id, it.version, lineaId) }

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** [alCerrar] cierra el diálogo: tras anular o con cualquier error que no sea del PIN. */
    fun anularLinea(lineaId: String, motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { casos.anularLinea(it.id, it.version, lineaId, motivoId, nota, pin) }

    fun invitar(lineaId: String, motivo: String, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { casos.invitar(it.id, it.version, lineaId, motivo, pin) }

    fun pedirPrecuenta(alPedir: (String) -> Unit) = operar {
        casos.precuenta(it.id, it.version).cuenta.also { c -> alPedir(c.id) }
    }

    /** [alAnular] vuelve a la sala tras anular; [alCerrar] cierra el diálogo, como en [anularLinea]. */
    fun anularCuenta(motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit, alAnular: () -> Unit) =
        operarConPin(alCerrar) { casos.anularCuenta(it.id, it.version, motivoId, nota, pin).also { alAnular() } }

    /** Lo pendiente se envía o se anula antes de cobrar; se avisa sin salir de la cuenta. */
    fun irACobro(alIr: (String) -> Unit) = operar {
        val pendientes = it.lineas.count { l -> l.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        if (it.lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        alIr(it.id)
        it
    }

    private fun operar(accion: suspend (Cuenta) -> Cuenta) = lanzar { enCola(accion) }

    private suspend fun enCola(accion: suspend (Cuenta) -> Cuenta) = enFila.withLock {
        val actual = masReciente() ?: return@withLock
        ultima = accion(actual)
    }

    /** Un error del PIN se queda en [errorPin] con el diálogo abierto; el resto va a `mensaje`. */
    private fun operarConPin(alCerrar: () -> Unit, accion: suspend (Cuenta) -> Cuenta) = lanzar {
        _errorPin.value = null
        try {
            enCola(accion)
        } catch (e: ErrorCuenta) {
            if (e.esDelPin()) {
                _errorPin.value = e.message
                return@lanzar
            }
            alCerrar()
            throw e
        }
        alCerrar()
    }

    private fun ErrorCuenta.esDelPin() = this is ErrorCuenta.PinIncorrecto || this is ErrorCuenta.PinBloqueado ||
        this is ErrorCuenta.PinSinCrear || this is ErrorCuenta.PinNecesario

    private fun masReciente(): Cuenta? {
        val deLaBase = estado.value.cuenta?.takeIf { it.id == cuentaId.value }
        val propia = ultima?.takeIf { it.id == cuentaId.value }
        return listOfNotNull(deLaBase, propia).maxByOrNull { it.version }
    }

    private companion object {
        fun tituloDe(cuenta: Cuenta?, sala: PlanoSala): String = when {
            cuenta == null -> "Cuenta"
            cuenta.tipo == TipoCuenta.MESA ->
                "Mesa " + (cuenta.mesaNombre ?: sala.mesas.firstOrNull { it.id == cuenta.mesaId }?.nombre ?: "")
            else -> cuenta.nombre ?: "Barra"
        }
    }
}
