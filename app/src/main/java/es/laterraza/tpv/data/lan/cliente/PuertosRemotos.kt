package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.application.pantalla.estadoConexion
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.ImpresoraLanDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.aDominio
import es.laterraza.tpv.data.lan.cuentas
import es.laterraza.tpv.data.lan.motivosAnulacion
import es.laterraza.tpv.data.lan.pasesPorId
import es.laterraza.tpv.data.lan.plano
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val AVISO_CUENTA_CERRADA = "Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado"
private const val DE_LA_CAJA = "Esa línea se pidió en la caja: cámbiala allí"
private const val RESPUESTA_RARA = "Respuesta no válida de la caja: inténtalo de nuevo"
private const val SIN_ENVIAR = "Sin conexión con la caja. El pedido sigue guardado en el móvil"
private const val SIN_RED_ORDEN = "Sin conexión con la caja: inténtalo cuando vuelva"

/** Tras una lectura no se vuelve a leer antes de esto: una ráfaga de eventos no da una lectura por evento. */
private const val AGRUPAR_MS = 200L

/** Con el canal abierto, el sondeo es solo la red de seguridad. */
private const val CADA_MS_CON_CANAL = 30_000L

/**
 * La sesión del camarero en la caja. Una sesión caducada o un móvil revocado se avisan con
 * [alPerder] (los recoge `ComanderaViewModel`) y llegan a la pantalla como un `ErrorCuenta`.
 */
class SesionRemota(
    val servicio: ServicioComandera,
    val sesion: () -> SesionDto?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    val alPerder: (ErrorComandera) -> Unit,
) {

    @Volatile private var dispositivo: String? = null

    private val _ultimaLlamadaBien = MutableStateFlow(true)

    /**
     * Si la caja responde a las lecturas y a las órdenes: pasa a falso con un `SIN_CONEXION` o un
     * `CAJA_DISTINTA` y vuelve a verdadero con cualquier respuesta de la caja. El canal de eventos no cuenta: ver [escuchar]. Lo que se
     * enseña sale de esto y del canal juntos: [PuertoCuentaRemoto.conexion].
     */
    val ultimaLlamadaBien: StateFlow<Boolean> = _ultimaLlamadaBien.asStateFlow()

    /** El rol lo decide la caja al abrir la sesión; el móvil solo lo lee. */
    fun esEncargado(): Boolean = sesion()?.rol == "ENCARGADO"

    suspend fun <T> llamar(bloque: suspend ServicioComandera.(SesionDto) -> T): T {
        val s = sesion() ?: throw ErrorCuenta.TransicionInvalida("Vuelve a entrar con tu PIN")
        return try {
            servicio.bloque(s).also { _ultimaLlamadaBien.value = true }
        } catch (e: ErrorComandera) {
            // Cualquier otro error es una respuesta de la caja: hay red. Quien no pasa la huella no es la caja.
            _ultimaLlamadaBien.value = e.tipo != TipoErrorComandera.SIN_CONEXION && e.tipo != TipoErrorComandera.CAJA_DISTINTA
            avisarSiPerdida(e)
            throw e
        }
    }

    /**
     * Para el canal de eventos: avisa de la sesión perdida como [llamar], pero no toca [ultimaLlamadaBien].
     * Un intento fallido del canal no dice nada de las órdenes: la caja puede estar respondiendo.
     */
    suspend fun escuchar(bloque: suspend ServicioComandera.(SesionDto) -> Unit) {
        val s = sesion() ?: throw ErrorCuenta.TransicionInvalida("Vuelve a entrar con tu PIN")
        try {
            servicio.bloque(s)
        } catch (e: ErrorComandera) {
            avisarSiPerdida(e)
            throw e
        }
    }

    private fun avisarSiPerdida(e: ErrorComandera) {
        if (e.tipo == TipoErrorComandera.SESION || e.tipo == TipoErrorComandera.REVOCADO) alPerder(e)
    }

    /** El actor de lo que se anota en el móvil: el camarero de la sesión en este móvil. */
    suspend fun actor(): Actor {
        // dispositivoId() lee el almacén cifrado (disco y Keystore): una sola vez y fuera del hilo del que llama.
        val d = dispositivo ?: withContext(io) { servicio.dispositivoId().orEmpty() }.also { if (it.isNotEmpty()) dispositivo = it }
        return Actor(sesion()?.empleadoId.orEmpty(), d)
    }
}

/**
 * Repite [pedir] mientras alguien escucha; un fallo de red se salta (la banda sale de [SesionRemota.ultimaLlamadaBien]).
 * La espera se decide en cada vuelta y [despertar] la corta. Se escucha sin parar, y no solo durante
 * la espera: un aviso que llega mientras se lee puede ser posterior a esa lectura, y perderlo dejaría
 * el dato viejo hasta el siguiente ciclo. Los avisos pendientes se funden en una lectura.
 */
private fun <T> sondeo(cadaMs: () -> Long, despertar: Flow<Unit> = emptyFlow(), pedir: suspend () -> T): Flow<T> = flow {
    coroutineScope {
        val avisos = Channel<Unit>(Channel.CONFLATED)
        launch(start = CoroutineStart.UNDISPATCHED) { despertar.collect { avisos.trySend(Unit) } }
        while (true) {
            try {
                val leido = try {
                    pedir()
                } catch (e: CancellationException) {
                    // Si no nos cancelan a nosotros, es el cliente HTTP que se cierra por debajo (la dirección ha cambiado): un fallo más.
                    currentCoroutineContext().ensureActive()
                    throw IOException("Cliente cerrado", e)
                }
                emit(leido)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Red, sin sesión o una respuesta que no se entiende (un valor que esta versión no conoce):
                // nada, la última buena se queda y se reintenta en el siguiente ciclo.
            }
            delay(AGRUPAR_MS)
            // La ventana de agrupar cuenta dentro de la espera: el ciclo sigue siendo de cadaMs.
            withTimeoutOrNull((cadaMs() - AGRUPAR_MS).coerceAtLeast(0)) { avisos.receive() }
            // Lo que ya ha llegado queda cubierto por la lectura que va a empezar.
            avisos.tryReceive()
        }
    }
}

/** La espera del sondeo: larga solo si el canal está abierto ahora. */
private fun CanalEventos?.espera(sinCanalMs: Long): Long = if (this?.abierto?.value == true) CADA_MS_CON_CANAL else sinCanalMs

/** Avisa con los eventos que [interesa] y con [CanalEventos.TODO]. */
private fun CanalEventos?.avisos(interesa: (EventoLan) -> Boolean): Flow<Unit> =
    this?.cambios?.filter { it == CanalEventos.TODO || interesa(it) }?.map { } ?: emptyFlow()

/**
 * Como [avisos], y además al cortarse el canal: el sondeo no se queda en la espera larga que
 * empezó con él abierto, y la lectura dice enseguida si la caja sigue ahí.
 */
private fun CanalEventos?.avisosYCortes(interesa: (EventoLan) -> Boolean): Flow<Unit> =
    merge(avisos(interesa), this?.abierto?.drop(1)?.filter { !it }?.map { } ?: emptyFlow())

/** La sala ya traducida: el mapeo va dentro del sondeo para que una respuesta rara se salte como un fallo de red. */
private class SalaLeida(val plano: PlanoSala, val abiertas: List<Cuenta>, val pases: Map<String, Pase>)

/** Traduce la cuenta de la caja; si trae algo que esta versión no conoce, es un error de cuenta y no un cierre de la app. */
private fun CuentaDto.dominioSeguro(): Cuenta = try {
    aDominio()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    throw ErrorCuenta.TransicionInvalida(RESPUESTA_RARA)
}

/**
 * Las impresoras de la caja mientras alguien las mira (spec de la entrega 4, §5): se releen cada 30 s con
 * el canal abierto y cada [cadaMs] sin él. Un fallo se salta y se queda la última lista.
 */
class ImpresorasRemotas(sr: SesionRemota, canal: CanalEventos, alcance: CoroutineScope, cadaMs: Long = 5_000) {
    val lista: StateFlow<List<ImpresoraLanDto>> =
        sondeo({ canal.espera(cadaMs) }, canal.avisosYCortes { it.tipo == EventoLan.IMPRESORAS }) { sr.llamar { impresoras(it) }.impresoras }
            .stateIn(alcance, SharingStarted.WhileSubscribed(0), emptyList())
}

class PuertoSalaRemoto(
    private val sr: SesionRemota,
    alcance: CoroutineScope,
    cadaMs: Long = 5_000,
    canal: CanalEventos? = null,
    private val nuevoId: () -> String = { java.util.UUID.randomUUID().toString() },
    /** Con cada lectura buena de la sala, las cuentas abiertas: una lectura que falla no llega aquí. */
    private val alLeerAbiertas: (Set<String>) -> Unit = {},
) : PuertoSala {

    /** La barra en camino (nombre, id): si la red falla y se repite el mismo nombre, se reutiliza el id y la caja no la duplica. */
    @Volatile private var pendiente: Pair<String, String>? = null

    private val sala: Flow<SalaLeida> = sondeo({ canal.espera(cadaMs) }, canal.avisosYCortes { it.tipo == EventoLan.SALA }) {
        val d = sr.llamar { sala(it) }
        SalaLeida(d.plano(), d.cuentas(), d.pasesPorId()).also { l -> alLeerAbiertas(l.abiertas.mapTo(HashSet()) { it.id }) }
    }.shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    override fun observarSala(): Flow<PlanoSala> = sala.map { it.plano }
    override fun observarAbiertas(): Flow<List<Cuenta>> = sala.map { it.abiertas }
    override fun observarPases(): Flow<Map<String, Pase>> = sala.map { it.pases }

    override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = try {
        sr.llamar { abrirMesa(it, mesaId, comensales) }.dominioSeguro()
    } catch (e: ErrorComandera) {
        val otra = e.ref
        if (e.tipo == TipoErrorComandera.MESA_OCUPADA && otra != null) {
            try {
                sr.llamar { cuenta(it, otra) }.dominioSeguro()
            } catch (x: ErrorComandera) {
                throw ErrorCuenta.TransicionInvalida(x.message.orEmpty())
            }
        } else {
            throw ErrorCuenta.TransicionInvalida(e.message.orEmpty())
        }
    }

    override suspend fun abrirBarra(nombre: String): Cuenta {
        val id = pendiente?.takeIf { it.first == nombre }?.second ?: nuevoId().also { pendiente = nombre to it }
        try {
            return sr.llamar { abrirBarra(it, nombre, id) }.dominioSeguro().also { pendiente = null }
        } catch (e: ErrorComandera) {
            // Sin conexión no se sabe si la caja la abrió: el id se conserva. Con cualquier otra respuesta, se olvida.
            if (e.tipo != TipoErrorComandera.SIN_CONEXION) pendiente = null
            throw ErrorCuenta.TransicionInvalida(e.message.orEmpty())
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PuertoCuentaRemoto(
    private val sr: SesionRemota,
    private val borradores: AlmacenBorradores,
    private val alcance: CoroutineScope,
    private val reloj: () -> Long,
    private val nuevoId: () -> String,
    private val io: CoroutineDispatcher,
    private val cadaMs: Long = 5_000,
    cartaCadaMs: Long = 60_000,
    private val canal: CanalEventos? = null,
) : PuertoCuenta {

    @Volatile private var etag: String? = null
    @Volatile private var ultimaCarta: CartaVigente? = null
    @Volatile private var ultimaReferencia: Referencia? = null

    // Hasta que llega la primera carta se reintenta cada [cadaMs]; después, cada [cartaCadaMs].
    private val carta: Flow<CartaVigente> = sondeo({ if (ultimaCarta == null) cadaMs else cartaCadaMs }, canal.avisos { it.tipo == EventoLan.CARTA }) {
        val r = sr.llamar { carta(it, if (ultimaCarta == null) null else etag) }
        etag = r.etag
        r.carta?.aDominio()?.also { ultimaCarta = it } ?: ultimaCarta ?: CartaVigente.VACIA
    }.shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    /** Un agotado marcado o quitado desde este móvil: se ve al momento, sin esperar al siguiente sondeo. */
    private val cartaLocal = MutableSharedFlow<CartaVigente>(extraBufferCapacity = 1)

    /** El borrador de cada cuenta en memoria; cada cambio se guarda en disco y emite al instante. */
    private val enMemoria = HashMap<String, MutableStateFlow<Borrador>>()

    /** La última cuenta del Core de cada id (sondeo o respuesta de `enviar`); nunca retrocede de versión. */
    private val delCore = HashMap<String, MutableStateFlow<Cuenta?>>()

    private val _rechazos = MutableStateFlow<Map<String, String>>(emptyMap())

    private val _avisos = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val avisos: Flow<String> = _avisos

    @Volatile private var conciliando: Job? = null

    private fun estadoCore(id: String): MutableStateFlow<Cuenta?> =
        synchronized(delCore) { delCore.getOrPut(id) { MutableStateFlow(null) } }

    /**
     * Publica la cuenta del Core y concilia el borrador con ella: toda línea del borrador que la caja ya tiene
     * (un envío cuya respuesta se perdió) se quita de él, en memoria y en disco. Primero va la cuenta del Core,
     * así la pantalla no ve hueco.
     */
    private suspend fun publicar(c: Cuenta) {
        estadoCore(c.id).update { cur -> if (cur == null || c.version >= cur.version) c else cur }
        val enCore = c.lineas.mapTo(HashSet()) { it.id }
        if (!c.estado.viva) {
            descartarBorrador(c.id)
            return
        }
        val flujo = borrador(c.id)
        var podado: Borrador? = null
        flujo.update { cur ->
            if (cur.lineas.any { it.id in enCore }) cur.copy(lineas = cur.lineas.filter { it.id !in enCore }).also { podado = it } else cur
        }
        podado?.let { b -> withContext(io) { if (b.lineas.isEmpty()) borradores.borrar(b.cuentaId) else borradores.guardar(b) } }
    }

    /**
     * Revocación: vacía el borrador de todas las cuentas (memoria y disco) y los rechazos. Es `suspend`
     * porque toca el disco en [io]; quien la llama (el ViewModel) la lanza en su propio ámbito.
     * Las pantallas que observan ven al instante la cuenta sin líneas propias.
     */
    suspend fun olvidarBorradores() {
        val flujos = synchronized(enMemoria) { enMemoria.values.toList().also { enMemoria.clear() } }
        synchronized(delCore) { delCore.clear() }
        flujos.forEach { it.value = Borrador(it.value.cuentaId, emptyList(), reloj()) }
        _rechazos.value = emptyMap()
        ultimaReferencia = null
        ultimaCarta = null
        etag = null
        withContext(io) { borradores.borrarTodos() }
    }

    /**
     * Cobrada o anulada en la caja: lo que no se envió ya no tiene dónde ir. El relevo es atómico, así avisa una
     * sola vez. El fichero se borra siempre: también el que no se pudo leer, o el que un corte dejó atrás.
     */
    private suspend fun descartarBorrador(cuentaId: String) {
        val previo = borrador(cuentaId).getAndUpdate { it.copy(lineas = emptyList()) }
        if (previo.lineas.isNotEmpty()) {
            val suyas = previo.lineas.mapTo(HashSet()) { it.id }
            _rechazos.update { it - suyas }
            _avisos.tryEmit(AVISO_CUENTA_CERRADA)
        }
        withContext(io) { borradores.borrar(cuentaId) }
    }

    /**
     * Mira los borradores contra la sala recién leída (spec de la entrega 4, §7.1): con el camarero en la
     * Sala nadie lee esa cuenta, y sus líneas se perderían sin aviso. No salir en [abiertas] no quiere decir
     * cerrada, porque la cuenta puede ser posterior a la lectura: decide lo que responda la caja por cada una.
     * Va en [alcance] y no en la lectura: no retrasa la Sala y salir de ella no la deja a medias.
     */
    fun conciliarBorradores(abiertas: Set<String>) {
        if (conciliando?.isActive == true) return // La siguiente lectura vuelve a mirarlos.
        conciliando = alcance.launch {
            withContext(io) { borradores.ids() }.filter { it !in abiertas }.forEach { conciliar(it) }
        }
    }

    /** Solo la respuesta de la caja descarta un borrador: un fallo de cualquier tipo lo deja para la siguiente lectura. */
    private suspend fun conciliar(cuentaId: String) {
        try {
            publicar(sr.llamar { cuenta(it, cuentaId) }.aDominio())
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (e: ErrorComandera) {
            if (e.tipo == TipoErrorComandera.NO_ENCONTRADO) descartarBorrador(cuentaId)
        } catch (e: Exception) {
            // Sin sesión o una respuesta que no se entiende.
        }
    }

    private suspend fun borrador(cuentaId: String): MutableStateFlow<Borrador> = synchronized(enMemoria) { enMemoria[cuentaId] }
        ?: withContext(io) { borradores.leer(cuentaId) }.let { leido ->
            synchronized(enMemoria) {
                enMemoria.getOrPut(cuentaId) { MutableStateFlow(leido ?: Borrador(cuentaId, emptyList(), reloj())) }
            }
        }

    private suspend fun guardar(b: Borrador) {
        borrador(b.cuentaId).value = b
        withContext(io) { if (b.lineas.isEmpty()) borradores.borrar(b.cuentaId) else borradores.guardar(b) }
    }

    /** La cuenta del Core más las líneas del borrador como pendientes. La versión es la del Core. */
    private suspend fun mezclar(core: Cuenta, b: Borrador, v: CartaVigente): Cuenta {
        val actor = sr.actor()
        val propias = b.lineas.mapNotNull { g ->
            if (core.lineas.any { it.id == g.id }) return@mapNotNull null
            val p = v.completa.productos.firstOrNull { it.id == g.productoId }
            val f = p?.formatos?.firstOrNull { it.id == g.formatoId }
            if (p != null && f != null) {
                LineaCuenta.nueva(g.id, p, f, g.cantidad, g.nota, g.ts, actor, v.completa.familias.firstOrNull { it.id == p.familiaId })
            } else {
                // Ya no está en la carta: se ve igualmente (con lo guardado) para que el camarero pueda quitarla.
                LineaCuenta(
                    id = g.id, productoId = g.productoId, formatoId = g.formatoId,
                    nombre = g.nombre.ifEmpty { "Ya no está en la carta" }, nombreFormato = g.nombreFormato,
                    cantidad = g.cantidad, precioUnitario = Cents(g.precioCents), costeUnitario = null, iva = VatRate(0),
                    nota = g.nota, paseId = "", puestoId = "", creadaTs = g.ts, creadaPor = actor,
                )
            }
        }
        return core.copy(lineas = core.lineas + propias)
    }

    override fun observarCuenta(id: String): Flow<Cuenta?> = channelFlow {
        val b = borrador(id)
        val core = estadoCore(id)
        // El sondeo solo alimenta el estado; lo que se emite sale de combinar estado, borrador y carta.
        val despertar = canal.avisosYCortes { it.tipo == EventoLan.CUENTA && it.id == id }
        val sondeando = launch { sondeo({ canal.espera(cadaMs) }, despertar) { sr.llamar { cuenta(it, id) }.aDominio() }.collect { publicar(it) } }
        // Sin carta cargada no se emite nada: una carta vacía ocultaría las líneas del borrador.
        combine(core.filterNotNull(), b, carta.filter { it != CartaVigente.VACIA }) { c, bor, v -> mezclar(c, bor, v) }
            .collect { send(it) }
        sondeando.cancel()
    }

    override fun observarSala(): Flow<PlanoSala> = flowOf(PlanoSala(emptyList(), emptyList()))
    /**
     * Lo repetido por el sondeo puede ser anterior a un agotado de este móvil: se emite la última conocida.
     * El permiso de marcar agotados es el rol de la sesión de ahora (lo decide la caja) y se aplica al leer:
     * el puerto vive lo que la Activity y la carta guardada (con su etag) sobrevive a un cambio de sesión.
     */
    override fun observarCarta(): Flow<CartaVigente> = merge(carta, cartaLocal).map { v ->
        (ultimaCarta ?: v).let { if (it == CartaVigente.VACIA) it else it.copy(puedeMarcarAgotado = sr.esEncargado()) }
    }
    override fun observarRechazos(): Flow<Map<String, String>> = _rechazos.asStateFlow()

    /** Hay conexión si el canal está abierto o la última llamada fue bien: sin SSE, sigue valiendo el sondeo (spec de la entrega 4, §6). */
    override val conexion: StateFlow<EstadoConexion> =
        estadoConexion(combine(canal?.abierto ?: flowOf(false), sr.ultimaLlamadaBien) { abierto, bien -> abierto || bien })
            .stateIn(alcance, SharingStarted.Eagerly, EstadoConexion.CONECTADO)

    override fun autorizaSinPin(): Boolean = sr.esEncargado()

    /**
     * Los pases y los motivos de anulación salen de la sala de la caja. Nunca lanza: con una referencia ya guardada la devuelve al
     * momento, sin esperar a la red; la primera vez, sin red o sin sesión, reintenta cada [cadaMs] hasta
     * que llega (una sesión perdida ya se avisa por `sr.llamar`/`alPerder`) y se puede cancelar. Una lectura sin
     * motivos se devuelve pero no se guarda: la siguiente llamada vuelve a leer la sala.
     */
    override suspend fun referencia(): Referencia {
        ultimaReferencia?.let { return it }
        while (true) {
            try {
                val sala = sr.llamar { sala(it) }
                val nueva = Referencia(sala.motivosAnulacion(), sala.pasesPorId())
                // Sin motivos no se guarda: la siguiente petición vuelve a leer la sala en vez de repetir la lista vacía.
                if (nueva.motivos.isNotEmpty()) ultimaReferencia = nueva
                return nueva
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Red, sin sesión o respuesta rara: se reintenta en el siguiente ciclo.
            }
            delay(cadaMs)
        }
    }

    private suspend fun cartaActual(): CartaVigente = ultimaCarta ?: carta.first { it != CartaVigente.VACIA }

    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta {
        val b = borrador(c.id).value
        // Una línea que la caja ya tiene (envío cuya respuesta se perdió) no se reutiliza: sería invisible.
        val enCaja = estadoCore(c.id).value?.lineas?.mapTo(HashSet()) { it.id }.orEmpty()
        val igual = b.lineas.lastOrNull { it.id !in enCaja && it.productoId == productoId && it.formatoId == formatoId && it.nota == null }
        val lineas = if (igual != null) {
            b.lineas.map { if (it.id == igual.id) it.copy(cantidad = (it.cantidad + cantidad).coerceAtMost(99)) else it }
        } else {
            val v = cartaActual()
            val p = v.completa.productos.firstOrNull { it.id == productoId }
            val f = p?.formatos?.firstOrNull { it.id == formatoId }
            b.lineas + LineaGuardada(
                nuevoId(), productoId, formatoId, cantidad, null, reloj(),
                nombre = p?.nombre.orEmpty(), nombreFormato = f?.nombre.orEmpty(), precioCents = f?.precio?.value ?: 0,
            )
        }
        return cambiarBorrador(c, b.copy(lineas = lineas, actualizadoTs = reloj()))
    }

    /** Quita de [c] las líneas del borrador anterior y vuelve a mezclar con el nuevo. */
    private suspend fun cambiarBorrador(c: Cuenta, nuevo: Borrador): Cuenta {
        val viejo = borrador(c.id).value
        guardar(nuevo)
        val delCore = c.copy(lineas = c.lineas.filter { l -> viejo.lineas.none { it.id == l.id } })
        return mezclar(delCore, nuevo, cartaActual())
    }

    private suspend fun editar(c: Cuenta, lineaId: String, cambio: (LineaGuardada) -> LineaGuardada?): Cuenta {
        val b = borrador(c.id).value
        if (b.lineas.none { it.id == lineaId }) throw ErrorCuenta.TransicionInvalida(DE_LA_CAJA)
        val lineas = b.lineas.mapNotNull { if (it.id == lineaId) cambio(it) else it }
        _rechazos.value = _rechazos.value - lineaId
        return cambiarBorrador(c, b.copy(lineas = lineas, actualizadoTs = reloj()))
    }

    override suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta =
        editar(c, lineaId) { it.copy(nota = nota?.trim()?.takeIf { n -> n.isNotEmpty() }) }

    override suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta {
        if (cantidad !in 1..99) throw ErrorCuenta.TransicionInvalida("La cantidad es al menos 1: para quitarla, quítala")
        return editar(c, lineaId) { it.copy(cantidad = cantidad) }
    }

    override suspend fun quitar(c: Cuenta, lineaId: String): Cuenta = editar(c, lineaId) { null }

    override suspend fun enviar(c: Cuenta): Cuenta {
        val b = borrador(c.id).value
        val lineas = b.lineas.map { LineaBorradorDto(it.id, it.productoId, it.formatoId, it.cantidad, it.nota) }
        val enviada = try {
            sr.llamar { enviar(it, c.id, lineas) }.dominioSeguro()
        } catch (e: ErrorComandera) {
            throw when (e.tipo) {
                TipoErrorComandera.NO_DISPONIBLE -> {
                    e.ref?.let { _rechazos.value = _rechazos.value + (it to e.message.orEmpty()) }
                    ErrorCuenta.TransicionInvalida(e.message.orEmpty())
                }
                TipoErrorComandera.CUENTA_CERRADA -> ErrorCuenta.CuentaCerrada(EstadoCuenta.COBRADA)
                TipoErrorComandera.SIN_CONEXION -> ErrorCuenta.TransicionInvalida(SIN_ENVIAR)
                else -> ErrorCuenta.TransicionInvalida(e.message.orEmpty())
            }
        }
        // Primero la cuenta del Core con lo enviado y después se vacía el borrador: la pantalla no ve hueco.
        publicar(enviada)
        guardar(Borrador(c.id, emptyList(), reloj()))
        _rechazos.value = emptyMap()
        return enviada
    }

    /** Ejecuta una orden directa: publica la cuenta devuelta y traduce los errores a los de la tablet. */
    private suspend fun orden(c: Cuenta, llamada: suspend ServicioComandera.(SesionDto) -> CuentaDto): Cuenta {
        val nueva = try {
            sr.llamar(llamada).dominioSeguro()
        } catch (e: ErrorComandera) {
            throw when (e.tipo) {
                TipoErrorComandera.PIN -> ErrorCuenta.PinIncorrecto()
                TipoErrorComandera.PIN_NECESARIO -> {
                    // La caja sabe algo que la pantalla no: se trae la cuenta de ahora, como con CUENTA_CAMBIADA.
                    try {
                        sr.llamar { cuenta(it, c.id) }.dominioSeguro()
                    } catch (x: CancellationException) {
                        throw x
                    } catch (x: Exception) {
                        null
                    }?.let { publicar(it) }
                    ErrorCuenta.PinNecesario()
                }
                TipoErrorComandera.BLOQUEADO -> ErrorCuenta.PinBloqueado(e.esperaMs ?: 60_000L)
                TipoErrorComandera.PIN_SIN_CREAR -> ErrorCuenta.PinSinCrear()
                TipoErrorComandera.CUENTA_CERRADA -> ErrorCuenta.CuentaCerrada(EstadoCuenta.COBRADA)
                TipoErrorComandera.CUENTA_CAMBIADA -> {
                    // Se trae la cuenta de ahora para que la hoja enseñe lo que ha cambiado.
                    val actual = try {
                        sr.llamar { cuenta(it, c.id) }.dominioSeguro()
                    } catch (x: CancellationException) {
                        throw x
                    } catch (x: Exception) {
                        null
                    }
                    actual?.let { publicar(it) }
                    ErrorCuenta.CuentaModificada(c.version, actual?.version ?: c.version)
                }
                TipoErrorComandera.SIN_CONEXION -> ErrorCuenta.TransicionInvalida(SIN_RED_ORDEN)
                else -> ErrorCuenta.TransicionInvalida(e.message.orEmpty())
            }
        }
        publicar(nueva)
        return nueva
    }

    // La c que llega es la mezcla del Core con el borrador: su versión es la del Core y estas órdenes
    // solo tocan líneas que ya están en la caja, así que no hay nada que filtrar.
    override suspend fun marchar(c: Cuenta, paseId: String) = orden(c) { marchar(it, c.id, c.version, paseId) }
    override suspend fun servir(c: Cuenta, lineaId: String) = orden(c) { servir(it, c.id, c.version, lineaId) }
    override suspend fun precuenta(c: Cuenta) = orden(c) { precuenta(it, c.id, c.version) }
    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?) =
        orden(c) { anularLinea(it, c.id, c.version, lineaId, motivoId, nota, pin) }
    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?) =
        orden(c) { invitar(it, c.id, c.version, lineaId, motivo, pin) }
    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?) =
        orden(c) { anularCuenta(it, c.id, c.version, motivoId, nota, pin) }

    override suspend fun marcarAgotado(p: Producto) = cambiarAgotado(p, true)
    override suspend fun quitarAgotado(p: Producto) = cambiarAgotado(p, false)

    private suspend fun cambiarAgotado(p: Producto, agotado: Boolean) {
        try {
            sr.llamar { agotado(it, p.id, agotado) }
        } catch (e: ErrorComandera) {
            throw ErrorCuenta.TransicionInvalida(if (e.tipo == TipoErrorComandera.SIN_CONEXION) SIN_RED_ORDEN else e.message.orEmpty())
        }
        ultimaCarta?.let { v ->
            val nueva = v.copy(agotados = if (agotado) v.agotados + p.id else v.agotados - p.id)
            ultimaCarta = nueva
            cartaLocal.emit(nueva)
        }
    }
}
