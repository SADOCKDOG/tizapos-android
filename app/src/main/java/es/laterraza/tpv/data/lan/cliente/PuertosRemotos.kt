package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.aDominio
import es.laterraza.tpv.data.lan.cuentas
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext

private const val NO_EN_MOVIL = "Desde el móvil todavía no se puede: hazlo en la caja"
private const val DE_LA_CAJA = "Esa línea se pidió en la caja: cámbiala allí"
private const val SIN_ENVIAR = "No se ha podido enviar: el pedido sigue guardado en el móvil"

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


    suspend fun <T> llamar(bloque: suspend ServicioComandera.(SesionDto) -> T): T {
        val s = sesion() ?: throw ErrorCuenta.TransicionInvalida("Vuelve a entrar con tu PIN")
        return try {
            servicio.bloque(s)
        } catch (e: ErrorComandera) {
            if (e.tipo == TipoErrorComandera.SESION || e.tipo == TipoErrorComandera.REVOCADO) alPerder(e)
            throw e
        }
    }

    /** El actor de lo que se anota en el móvil: el camarero de la sesión en este móvil. */
    suspend fun actor(): Actor {
        // dispositivoId() lee el almacén cifrado (disco y Keystore): una sola vez y fuera del hilo del que llama.
        val d = dispositivo ?: withContext(io) { servicio.dispositivoId().orEmpty() }.also { if (it.isNotEmpty()) dispositivo = it }
        return Actor(sesion()?.empleadoId.orEmpty(), d)
    }
}

/** Repite [pedir] cada [cadaMs] mientras alguien escucha; un fallo de red se salta (la banda la pone la comandera). */
private fun <T> sondeo(cadaMs: Long, pedir: suspend () -> T): Flow<T> = flow {
    while (true) {
        try {
            emit(pedir())
        } catch (e: ErrorComandera) {
            // Nada: se reintenta en el siguiente ciclo.
        } catch (e: ErrorCuenta) {
            // Sin sesión todavía: lo mismo.
        }
        delay(cadaMs)
    }
}

class PuertoSalaRemoto(private val sr: SesionRemota, alcance: CoroutineScope, cadaMs: Long = 5_000) : PuertoSala {

    private val sala: Flow<SalaDto> = sondeo(cadaMs) { sr.llamar { sala(it) } }
        .shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    override fun observarSala(): Flow<PlanoSala> = sala.map { it.plano() }
    override fun observarAbiertas(): Flow<List<Cuenta>> = sala.map { it.cuentas() }
    override fun observarPases(): Flow<Map<String, Pase>> = sala.map { it.pasesPorId() }

    override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = try {
        sr.llamar { abrirMesa(it, mesaId, comensales) }.aDominio()
    } catch (e: ErrorComandera) {
        val otra = e.ref
        if (e.tipo == TipoErrorComandera.MESA_OCUPADA && otra != null) {
            try {
                sr.llamar { cuenta(it, otra) }.aDominio()
            } catch (x: ErrorComandera) {
                throw ErrorCuenta.TransicionInvalida(x.message.orEmpty())
            }
        } else {
            throw ErrorCuenta.TransicionInvalida(e.message.orEmpty())
        }
    }

    override suspend fun abrirBarra(nombre: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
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
) : PuertoCuenta {

    private var etag: String? = null
    private var ultimaCarta: CartaVigente? = null

    private val carta: Flow<CartaVigente> = sondeo(cartaCadaMs) {
        val r = sr.llamar { carta(it, etag) }
        etag = r.etag
        r.carta?.aDominio()?.also { ultimaCarta = it } ?: ultimaCarta ?: CartaVigente.VACIA
    }.shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    /** El borrador de cada cuenta en memoria; cada cambio se guarda en disco y emite al instante. */
    private val enMemoria = HashMap<String, MutableStateFlow<Borrador>>()

    private val _rechazos = MutableStateFlow<Map<String, String>>(emptyMap())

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
            val p = v.completa.productos.firstOrNull { it.id == g.productoId } ?: return@mapNotNull null
            val f = p.formatos.firstOrNull { it.id == g.formatoId } ?: return@mapNotNull null
            LineaCuenta.nueva(g.id, p, f, g.cantidad, g.nota, g.ts, actor, v.completa.familias.firstOrNull { it.id == p.familiaId })
        }
        return core.copy(lineas = core.lineas + propias)
    }

    override fun observarCuenta(id: String): Flow<Cuenta?> = flow {
        val b = borrador(id)
        emitAll(
            combine(sondeo(cadaMs) { sr.llamar { cuenta(it, id) }.aDominio() }, b, carta) { core, bor, v -> mezclar(core, bor, v) },
        )
    }

    override fun observarSala(): Flow<PlanoSala> = flowOf(PlanoSala(emptyList(), emptyList()))
    override fun observarCarta(): Flow<CartaVigente> = carta
    override fun observarRechazos(): Flow<Map<String, String>> = _rechazos.asStateFlow()

    override suspend fun referencia(): Referencia = try {
        Referencia(emptyList(), sr.llamar { sala(it) }.pasesPorId())
    } catch (e: ErrorComandera) {
        throw ErrorCuenta.TransicionInvalida(e.message.orEmpty())
    }

    private suspend fun cartaActual(): CartaVigente = ultimaCarta ?: carta.first()

    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta {
        val b = borrador(c.id).value
        val igual = b.lineas.lastOrNull { it.productoId == productoId && it.formatoId == formatoId && it.nota == null }
        val lineas = if (igual != null) {
            b.lineas.map { if (it.id == igual.id) it.copy(cantidad = (it.cantidad + cantidad).coerceAtMost(99)) else it }
        } else {
            b.lineas + LineaGuardada(nuevoId(), productoId, formatoId, cantidad, null, reloj())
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
            sr.llamar { enviar(it, c.id, lineas) }.aDominio()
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
        guardar(Borrador(c.id, emptyList(), reloj()))
        _rechazos.value = emptyMap()
        return enviada
    }

    override suspend fun marchar(c: Cuenta, paseId: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun servir(c: Cuenta, lineaId: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun precuenta(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun marcarAgotado(p: Producto) = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun quitarAgotado(p: Producto) = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
}
