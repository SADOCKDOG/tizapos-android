package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.cadaMinuto
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Los cambios que llegan seguidos salen juntos. */
private const val AGRUPAR_MS = 3_000L

/** Aunque no cambie nada: la web sabe así que la caja sigue viva. */
private const val LATIDO_MS = 5 * 60_000L
private val ESPERAS_MS = listOf(10_000L, 30_000L, 60_000L, 5 * 60_000L)

/** Lo que espera [PublicadorCarta.enviarAhora]: un envío a medias y el suyo, cada uno con su reenvío. */
private const val ESPERA_AHORA_MS = 45_000L

private const val CARTA_APAGADA = """{"version":1,"apagada":true}"""

/** [APAGANDO]: se ha dejado de enviar, pero la web todavía no lo sabe. */
enum class SituacionWeb { APAGADA, ENVIANDO, APAGANDO }

enum class MotivoFalloWeb {
    SIN_CONEXION,
    CONEXION_NO_SEGURA,
    WEB_AVERIADA,
    NO_ES_LA_WEB,

    /** La clave está guardada y puede ser buena, pero el aparato no la deja leer. Si dura, hay que volver a escribirla. */
    CLAVE_NO_LEIDA,

    /** No se reintenta hasta que cambien la clave o pidan enviar ahora. */
    CLAVE_MALA,

    /** No se reintenta hasta que cambien la dirección o pidan enviar ahora. */
    DIRECCION_NO_PERMITIDA,

    /** Fallo nuestro: no se reintenta hasta que cambie la carta o pidan enviar ahora. */
    CARTA_RECHAZADA,

    /** La web va siempre por delante: alguien más envía con la misma clave. */
    OTRA_CAJA,

    /** La carta no se ha podido leer o el número no se ha podido guardar. */
    FALLO_DE_LA_CAJA,
}

/** [desde]: el primer intento de los que han fallado seguidos, aunque [motivo], que es el del último, haya cambiado. */
data class FalloWeb(val motivo: MotivoFalloWeb, val desde: Long)

/**
 * [ultimoEnvio]: cuándo aceptó la web la última carta, también antes de reiniciar. [fallo] es null si el último intento fue
 * bien. [recortada]: la carta no cabía entera en la web y ha salido sin alguna cosa.
 */
data class EstadoWeb(
    val situacion: SituacionWeb = SituacionWeb.APAGADA,
    val ultimoEnvio: Long? = null,
    val fallo: FalloWeb? = null,
    val recortada: Boolean = false,
)

/** Lo que se sabe después de pedir un envío. */
sealed interface RespuestaEnvio {
    /** Se ha intentado: [estado] dice si ha ido bien o por qué no. */
    data class Contestada(val estado: EstadoWeb) : RespuestaEnvio

    /** No se ha sabido a tiempo: ni bien ni mal. */
    data object SinRespuesta : RespuestaEnvio

    /** El servicio que envía no está en marcha: la web no tiene nada que ver. */
    data object Parado : RespuestaEnvio
}

/**
 * Mantiene la carta de la web al día. Vive en `ServicioCore`, aparte de todo: nadie de la caja lo espera, y él solo lee la
 * carta. Un solo envío a la vez, siempre con lo último; lo que no llegó no se guarda.
 */
@Singleton
class PublicadorCarta @Inject constructor(
    private val armar: ArmarCartaPublica,
    private val almacen: AlmacenConfigWeb,
    private val cartero: Cartero,
    private val reloj: Clock,
) {
    private val _estado = MutableStateFlow(EstadoWeb())
    val estado: StateFlow<EstadoWeb> = _estado.asStateFlow()

    /** Cuántas veces se ha pedido enviar ya, y cuántas de ellas tienen ya su respuesta. */
    private val peticiones = MutableStateFlow(0)
    private val atendidas = MutableStateFlow(0)
    private val enMarcha = MutableStateFlow(false)

    /** Android puede crear el servicio nuevo antes de acabar con el viejo. */
    private val unoSolo = Mutex()

    /** No acaba nunca. Si algo falla se lo dice a [alFallar] y vuelve a empezar: no sale de aquí. */
    suspend fun mantener(alFallar: (Throwable) -> Unit): Unit = unoSolo.withLock {
        enMarcha.value = true
        try {
            repetir(alFallar)
        } finally {
            enMarcha.value = false
        }
    }

    private suspend fun repetir(alFallar: (Throwable) -> Unit) {
        while (true) {
            val inicio = reloj.ahora()
            try {
                publicar()
            } catch (e: Throwable) {
                // Solo se acaba si lo paran a él: una cancelación que venga de otro sitio es un fallo más.
                currentCoroutineContext().ensureActive()
                anotarFallo(MotivoFalloWeb.FALLO_DE_LA_CAJA, inicio)
                // Quien pidió enviar ya tiene su respuesta, y no es culpa de la web.
                atendidas.value = peticiones.value
                alFallar(e)
            }
            delay(ESPERA_AVERIA_MS)
        }
    }

    /** Que lo intente ya, sin esperar el resultado. */
    fun avisar() = peticiones.update { it + 1 }

    /** Lo intenta ya y dice cómo ha quedado. */
    suspend fun enviarAhora(): RespuestaEnvio {
        val mia = peticiones.updateAndGet { it + 1 }
        return withTimeoutOrNull(ESPERA_AHORA_MS) {
            combine(atendidas, enMarcha) { hechas, corre ->
                if (hechas >= mia) RespuestaEnvio.Contestada(_estado.value) else RespuestaEnvio.Parado.takeUnless { corre }
            }.filterNotNull().first()
        } ?: RespuestaEnvio.SinRespuesta
    }

    private suspend fun publicar() {
        // Con otra configuración, lo que estuviera a medias ya no vale.
        almacen.observar().collectLatest { c -> sinCancelacionAjena { segun(c) } }
    }

    private suspend fun segun(c: ConfigWeb) {
        val situacion = when {
            c.activa -> SituacionWeb.ENVIANDO
            c.apagadaPendiente -> SituacionWeb.APAGANDO
            else -> SituacionWeb.APAGADA
        }
        val ultimo = almacen.ultimoEnvio()
        // Tras una avería se vuelve por aquí: el fallo sigue hasta que un envío salga bien.
        _estado.update { if (it.situacion == situacion && it.ultimoEnvio == ultimo) it else EstadoWeb(situacion, ultimo) }
        when (situacion) {
            SituacionWeb.ENVIANDO -> publicarCarta()
            SituacionWeb.APAGANDO -> apagar(c)
            SituacionWeb.APAGADA -> {
                _estado.value = EstadoWeb(situacion, ultimo)
                // Quien pidió enviar mientras se entregaba la apagada ya tiene su respuesta.
                peticiones.collect { atendidas.value = it }
            }
        }
    }

    private suspend fun publicarCarta(): Unit = coroutineScope {
        // Sin la hora: es lo que se compara para saber si hay algo nuevo.
        val actual = MutableStateFlow<CartaPublica?>(null)
        launch { sinCancelacionAjena { armar.observar(cadaMinuto(reloj)).collect { actual.value = it.copy(generada = 0) } } }
        var fallos = 0
        while (true) {
            val carta = actual.filterNotNull().first()
            val vista = peticiones.value
            val r = enviar { carta.copy(generada = reloj.ahora()).aJson() }
            if (r == ResultadoEnvio.Ok) {
                val ts = reloj.ahora()
                almacen.guardarUltimoEnvio(ts)
                _estado.value = EstadoWeb(SituacionWeb.ENVIANDO, ts, recortada = carta.recortada)
            }
            atendidas.value = vista
            fallos = if (r.seReintenta()) fallos + 1 else 0
            when {
                r == ResultadoEnvio.Ok -> esperarCambio(actual, carta, vista, LATIDO_MS)
                r == ResultadoEnvio.CartaRechazada -> esperarCambio(actual, carta, vista, null)
                else -> esperarPeticion(vista, esperaTras(r, fallos))
            }
        }
    }

    private suspend fun apagar(c: ConfigWeb) {
        var fallos = 0
        while (true) {
            val vista = peticiones.value
            val r = enviar { CARTA_APAGADA }
            if (r == ResultadoEnvio.Ok) {
                _estado.update { it.copy(fallo = null) }
                atendidas.value = vista
                // Cambia la configuración, y con eso acaba esto.
                almacen.apagadaEntregada(c)
                return
            }
            atendidas.value = vista
            fallos++
            esperarPeticion(vista, esperaTras(r, fallos))
        }
    }

    /** Un envío, con su reenvío si la web va por delante, y el fallo anotado. */
    private suspend fun enviar(cuerpo: () -> String): ResultadoEnvio {
        val inicio = reloj.ahora()
        val texto = cuerpo()
        val numero = almacen.siguienteNumero(inicio)
        var r = mandar(numero, texto)
        if (r is ResultadoEnvio.Atrasado) r = mandar(almacen.siguienteNumero(maxOf(r.ultimo, numero) + 1), texto)
        r.motivo()?.let { anotarFallo(it, inicio) }
        return r
    }

    private suspend fun mandar(numero: Long, texto: String): ResultadoEnvio = try {
        cartero.enviar(numero, texto)
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        ResultadoEnvio.SinConexion
    }

    private fun anotarFallo(motivo: MotivoFalloWeb, inicio: Long) =
        _estado.update { it.copy(fallo = FalloWeb(motivo, it.fallo?.desde ?: inicio)) }

    private fun ResultadoEnvio.motivo(): MotivoFalloWeb? = when (this) {
        ResultadoEnvio.Ok -> null
        ResultadoEnvio.ClaveMala -> MotivoFalloWeb.CLAVE_MALA
        ResultadoEnvio.ClaveNoLeida -> MotivoFalloWeb.CLAVE_NO_LEIDA
        is ResultadoEnvio.Atrasado -> MotivoFalloWeb.OTRA_CAJA
        ResultadoEnvio.CartaRechazada -> MotivoFalloWeb.CARTA_RECHAZADA
        ResultadoEnvio.NoEsLaWeb -> MotivoFalloWeb.NO_ES_LA_WEB
        ResultadoEnvio.WebAveriada -> MotivoFalloWeb.WEB_AVERIADA
        ResultadoEnvio.ConexionNoSegura -> MotivoFalloWeb.CONEXION_NO_SEGURA
        ResultadoEnvio.DireccionNoPermitida -> MotivoFalloWeb.DIRECCION_NO_PERMITIDA
        ResultadoEnvio.SinConexion -> MotivoFalloWeb.SIN_CONEXION
    }

    /** Lo que puede arreglarse solo. «No es la web» también: un mantenimiento o una wifi que pide entrar. */
    private fun ResultadoEnvio.seReintenta() = when (this) {
        ResultadoEnvio.Ok, ResultadoEnvio.ClaveMala, ResultadoEnvio.DireccionNoPermitida, ResultadoEnvio.CartaRechazada -> false
        else -> true
    }

    /** null: hasta que alguien haga algo. */
    private fun esperaTras(r: ResultadoEnvio, fallos: Int): Long? =
        if (r.seReintenta()) ESPERAS_MS[(fallos - 1).coerceIn(ESPERAS_MS.indices)] else null

    private suspend fun esperarPeticion(vista: Int, ms: Long?) = hasta(ms) { peticiones.first { it != vista } }

    /** Hasta que la carta deje de ser [enviada] y pasen los segundos de agrupar, se pida enviar o se cumpla [ms]. */
    private suspend fun esperarCambio(actual: StateFlow<CartaPublica?>, enviada: CartaPublica, vista: Int, ms: Long?) {
        hasta(ms) { combine(actual, peticiones) { c, p -> c != enviada || p != vista }.first { it } } ?: return
        esperarPeticion(vista, AGRUPAR_MS)
    }

    private suspend fun <T : Any> hasta(ms: Long?, bloque: suspend () -> T): T? = if (ms == null) bloque() else withTimeoutOrNull(ms) { bloque() }
}

/**
 * Una corrutina que lanza una `CancellationException` acaba en silencio. Si nadie la ha cancelado a ella, viene de otro
 * sitio y tiene que verse como el fallo que es.
 */
private suspend fun sinCancelacionAjena(bloque: suspend () -> Unit) = try {
    bloque()
} catch (e: CancellationException) {
    currentCoroutineContext().ensureActive()
    throw IllegalStateException("Cancelado desde otro sitio", e)
}
