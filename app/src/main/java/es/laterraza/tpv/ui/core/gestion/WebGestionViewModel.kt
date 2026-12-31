package es.laterraza.tpv.ui.core.gestion

import android.util.Log
import es.laterraza.tpv.application.cadaMinuto
import es.laterraza.tpv.application.web.CasosCartaWeb
import es.laterraza.tpv.application.web.ClaveNoLeida
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.EstadoWeb
import es.laterraza.tpv.application.web.MotivoFalloWeb
import es.laterraza.tpv.application.web.RespuestaEnvio
import es.laterraza.tpv.application.web.ResumenCarta
import es.laterraza.tpv.application.web.SituacionWeb
import es.laterraza.tpv.application.web.WebAnteriorSinAvisar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

/** Lo que enseña Gestión › Carta en la web. Nunca lleva la clave. */
data class VistaWeb(
    val cargado: Boolean = false,
    /** Bar de ejemplo o app de pruebas: solo se puede enviar a una web de prueba. */
    val pruebas: Boolean = false,
    val situacion: SituacionWeb = SituacionWeb.APAGADA,
    val direccion: String? = null,
    /** Cuándo recibió la web la última carta, ya escrito. */
    val ultima: String? = null,
    val fallo: MotivoFalloWeb? = null,
    /** Activada y sin un envío bueno en 10 minutos, lo diga alguien o no. */
    val sinNoticias: Boolean = false,
    val resumen: ResumenCarta? = null,
    val resumenFallido: Boolean = false,
    val hayClave: Boolean = false,
    val ocupado: Boolean = false,
    /** Esperando lo que conteste la web a «Enviar ahora». */
    val enviando: Boolean = false,
    val errorDireccion: String? = null,
    val errorClave: String? = null,
    val resultado: ResultadoWeb? = null,
    /** La web que no sabe que se ha dejado de enviar: hay que confirmar antes de activar otra. */
    val webSinAvisar: String? = null,
    /** Sube cada vez que se guarda una clave: el campo se vacía. */
    val guardadas: Int = 0,
) {
    /** A esta dirección no ha llegado ninguna carta: puede estar mal escrita. */
    val nuncaRecibio: Boolean get() = ultima == null
}

/** Cómo acabó «Enviar ahora». */
data class ResultadoWeb(val texto: String, val bien: Boolean)

/** [que] pasa y [queHacer]. */
internal data class TextoFalloWeb(val que: String, val queHacer: String)

private const val SE_REINTENTA = "TizaPOS lo sigue intentando solo."

internal fun textoFalloWeb(m: MotivoFalloWeb): TextoFalloWeb = when (m) {
    MotivoFalloWeb.SIN_CONEXION ->
        TextoFalloWeb("No hay conexión con la web", "Mira si la tablet tiene internet y si la dirección está bien escrita. $SE_REINTENTA")
    MotivoFalloWeb.CONEXION_NO_SEGURA -> TextoFalloWeb(
        "La conexión con la web no es segura",
        "Mira que la fecha y la hora de la tablet estén bien. Si lo están, avisa a quien lleva la web. $SE_REINTENTA",
    )
    MotivoFalloWeb.WEB_AVERIADA ->
        TextoFalloWeb("La web no funciona ahora mismo", "$SE_REINTENTA Si no se arregla en un rato, avisa a quien lleva la web.")
    MotivoFalloWeb.NO_ES_LA_WEB -> TextoFalloWeb(
        "En esa dirección no contesta la web de la carta",
        "Puede ser la Wi-Fi, que pide entrar, o la web, que está en obras. $SE_REINTENTA Si no se arregla en un rato, comprueba la " +
            "dirección con quien lleva la web.",
    )
    MotivoFalloWeb.CLAVE_NO_LEIDA ->
        TextoFalloWeb("La tablet no puede leer la clave guardada", "$SE_REINTENTA Si no se arregla en un rato, escribe la clave otra vez.")
    MotivoFalloWeb.CLAVE_MALA -> TextoFalloWeb("La web no acepta la clave", "Escríbela otra vez, tal como está en el papel.")
    MotivoFalloWeb.DIRECCION_NO_PERMITIDA ->
        TextoFalloWeb("Desde aquí no se puede enviar a esa dirección", "Deja de enviar y escribe otra dirección.")
    MotivoFalloWeb.CARTA_RECHAZADA -> TextoFalloWeb(
        "La web no ha aceptado esta carta",
        "Se volverá a enviar cuando cambie algo de la carta. Si sigue igual, avisa a quien lleva TizaPOS.",
    )
    MotivoFalloWeb.OTRA_CAJA -> TextoFalloWeb(
        "Otra caja está enviando la carta a esta web",
        "Solo puede enviarla una. Mira si hay otra tablet con TizaPOS y la carta activada, y deja de enviar desde una de las dos.",
    )
    MotivoFalloWeb.FALLO_DE_LA_CAJA ->
        TextoFalloWeb("La caja no ha podido preparar la carta", "$SE_REINTENTA Si sigue igual, cierra TizaPOS y vuelve a abrirlo.")
}

private const val SIN_NOTICIAS_MS = 10 * 60_000L
private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")

/** Gestión › Carta en la web. Crearlo no consulta nada: se crea al arrancar la app. */
class WebGestionViewModel(
    private val casos: CasosCartaWeb,
    private val tic: Flow<Long> = cadaMinuto(casos.reloj),
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaWeb())
    val estado: StateFlow<VistaWeb> = _estado.asStateFlow()

    private var trabajo: Job? = null
    private var vigilancia: Job? = null
    private var cuenta: Job? = null

    /** Lo que espera a que se confirme [VistaWeb.webSinAvisar]; lleva la clave, así que no va al estado. */
    private var porConfirmar: Pair<String, String>? = null

    /** Cuándo se activó desde aquí: hasta que pasen 10 minutos es normal que no haya un envío. */
    private var activadaTs: Long? = null

    private var ultimoVisto: Long? = null

    /** Sube con cada acción y al salir: lo que acabe después ya no es de nadie. */
    private var turno = 0
    private var abierto = false

    /** Al girar la tablet se vuelve a llamar sin haber salido: todo sigue como estaba. */
    fun abrir() {
        if (abierto) return
        abierto = true
        _estado.value = VistaWeb()
        vigilancia = lanzar {
            val pruebas = casos.pruebas()
            val hayClave = hayClave()
            _estado.update { it.copy(pruebas = pruebas, hayClave = hayClave) }
            combine(casos.almacen.observar(), casos.publicador.estado, tic) { c, e, _ -> c to e }.collect { (c, e) -> mirar(c, e) }
        }
        cuenta = contar()
    }

    /** Aparte: que no se pueda contar no quita ver cómo va ni dejar de enviar. */
    private fun contar() = lanzar {
        val resumen = try {
            casos.resumir()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.e("WebGestionViewModel", "No se ha podido contar lo que sale en la web", e)
            null
        }
        _estado.update { it.copy(resumen = resumen, resumenFallido = resumen == null) }
    }

    fun salir() {
        abierto = false
        turno++
        vigilancia?.cancel()
        cuenta?.cancel()
        trabajo?.cancel()
        porConfirmar = null
    }

    /** Manda la configuración, no el publicador: si el servicio no corre, él no se ha enterado de nada. */
    private suspend fun mirar(c: ConfigWeb, e: EstadoWeb) {
        val situacion = when {
            c.activa -> SituacionWeb.ENVIANDO
            c.apagadaPendiente -> SituacionWeb.APAGANDO
            else -> SituacionWeb.APAGADA
        }
        val ultimo = casos.almacen.ultimoEnvio()
        val fallo = e.fallo?.motivo?.takeIf { e.situacion == situacion }
        val sinNoticias = c.activa && !reciente(ultimo) && !reciente(activadaTs)
        val haLlegado = ultimo != ultimoVisto || situacion != _estado.value.situacion
        ultimoVisto = ultimo
        _estado.update {
            it.copy(
                cargado = true,
                situacion = situacion,
                direccion = c.direccion,
                ultima = ultimo?.let(::textoUltima),
                fallo = fallo,
                sinNoticias = sinNoticias,
                // Lo que contestó «Enviar ahora», mientras siga siendo verdad.
                resultado = it.resultado?.takeUnless { r -> if (r.bien) fallo != null || sinNoticias else haLlegado },
            )
        }
    }

    /** También por delante: si el reloj de la tablet se atrasa, una hora del futuro no dice que todo vaya bien. */
    private fun reciente(ts: Long?) = ts != null && abs(casos.reloj.ahora() - ts) <= SIN_NOTICIAS_MS

    private fun textoUltima(ts: Long): String {
        val cuando = Instant.ofEpochMilli(ts).atZone(casos.zona)
        val hoy = Instant.ofEpochMilli(casos.reloj.ahora()).atZone(casos.zona).toLocalDate()
        val dia = if (cuando.toLocalDate() == hoy) "" else "el ${cuando.format(DIA_MES)} "
        return "Última carta enviada ${dia}a las ${cuando.format(HORA)}"
    }

    /** Una guardada que ahora no se puede leer también cuenta: al usarla se dice qué le pasa. */
    private suspend fun hayClave(): Boolean = try {
        casos.almacen.clave() != null
    } catch (e: ClaveNoLeida) {
        true
    }

    /** Con [clave] en blanco vale la que ya hubiera guardada. */
    fun activar(direccion: String, clave: String) = guardar(direccion, clave, sinAvisar = false)

    /** Se ha confirmado que la web anterior se queda sin saberlo. */
    fun activarSinAvisar() {
        val (direccion, clave) = porConfirmar ?: return
        descartarConfirmacion()
        guardar(direccion, clave, sinAvisar = true)
    }

    fun descartarConfirmacion() {
        porConfirmar = null
        _estado.update { it.copy(webSinAvisar = null) }
    }

    private fun guardar(direccion: String, clave: String, sinAvisar: Boolean) = ocupado {
        try {
            conErrores { casos.activar(direccion, clave.ifBlank { null }, sinAvisar) } || return@ocupado
        } catch (e: WebAnteriorSinAvisar) {
            porConfirmar = direccion to clave
            _estado.update { it.copy(webSinAvisar = it.direccion) }
            return@ocupado
        }
        activadaTs = casos.reloj.ahora()
        _estado.update { it.copy(hayClave = true, guardadas = it.guardadas + 1, sinNoticias = false) }
        avisar("Carta en la web activada")
    }

    /** Corrige la clave de la web a la que ya se envía. */
    fun cambiarClave(clave: String) {
        val direccion = _estado.value.direccion ?: return
        ocupado {
            conErrores { casos.activar(direccion, clave) } || return@ocupado
            _estado.update { it.copy(hayClave = true, guardadas = it.guardadas + 1) }
            avisar("Clave guardada")
        }
    }

    /** true si ha ido bien; lo que esté mal escrito se dice en su campo. */
    private suspend fun conErrores(bloque: suspend () -> Unit): Boolean = try {
        bloque()
        true
    } catch (e: ErrorCuenta.DatosNoValidos) {
        fun de(campo: String) = e.errores.firstOrNull { it.campo == campo }?.texto
        _estado.update { it.copy(errorDireccion = de("direccion"), errorClave = de("clave")) }
        false
    }

    fun enviarAhora() = ocupado {
        val apagando = _estado.value.situacion == SituacionWeb.APAGANDO
        _estado.update { it.copy(enviando = true) }
        val resultado = when (val r = casos.enviarAhora()) {
            RespuestaEnvio.Parado -> ResultadoWeb("El envío está parado en esta tablet. Cierra TizaPOS y vuelve a abrirlo.", false)
            RespuestaEnvio.SinRespuesta -> ResultadoWeb("No se ha sabido a tiempo si ha llegado a la web. $SE_REINTENTA", false)
            is RespuestaEnvio.Contestada -> {
                val fallo = r.estado.fallo
                when {
                    fallo != null -> ResultadoWeb("No se ha podido: ${textoFalloWeb(fallo.motivo).que.replaceFirstChar { it.lowercase() }}.", false)
                    apagando -> ResultadoWeb("La web ya sabe que has dejado de enviar.", true)
                    else -> ResultadoWeb("Enviada. La web tiene la carta al día.", true)
                }
            }
        }
        _estado.update { it.copy(resultado = resultado) }
    }

    /** No espera a «Enviar ahora»: ese envío ya no interesa. */
    fun dejarDeEnviar() {
        if (_estado.value.enviando) {
            trabajo?.cancel()
            turno++
            _estado.update { it.copy(ocupado = false, enviando = false) }
        }
        ocupado {
            casos.dejar()
            activadaTs = null
        }
    }

    /** Una sola cosa a la vez; lo que acabe tras salir no toca la pantalla nueva. */
    private fun ocupado(bloque: suspend () -> Unit) {
        if (_estado.value.ocupado) return
        val mio = ++turno
        _estado.update { it.copy(ocupado = true, errorDireccion = null, errorClave = null, resultado = null) }
        trabajo = lanzar {
            try {
                bloque()
            } finally {
                if (mio == turno) _estado.update { it.copy(ocupado = false, enviando = false) }
            }
        }
    }
}
