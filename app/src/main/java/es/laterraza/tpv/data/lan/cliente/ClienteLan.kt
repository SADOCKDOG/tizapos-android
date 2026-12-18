package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.TicketDetalleDto
import es.laterraza.tpv.data.lan.TicketsHoyDto
import es.laterraza.tpv.data.lan.AbrirBarraDto
import es.laterraza.tpv.data.lan.AbrirMesaDto
import es.laterraza.tpv.data.lan.AnularDto
import es.laterraza.tpv.data.lan.CABECERA_CODIGO
import es.laterraza.tpv.data.lan.CABECERA_SESION
import es.laterraza.tpv.data.lan.CartaVigenteDto
import es.laterraza.tpv.data.lan.ConfianzaFijada
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.EnviarDto
import es.laterraza.tpv.data.lan.ErrorDto
import es.laterraza.tpv.data.lan.EstadoEmparejamientoDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.ImpresorasDto
import es.laterraza.tpv.data.lan.InvitarDto
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.MarcharDto
import es.laterraza.tpv.data.lan.PedirEmparejamientoDto
import es.laterraza.tpv.data.lan.PedirSesionDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.SolicitudDto
import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.VersionDto
import es.laterraza.tpv.data.lan.YoDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readUTF8Line
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.security.cert.CertificateException
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sin nada por el canal en este tiempo, ni evento ni latido, salta la lectura y se reconecta.
 * Es más del doble del latido de la caja: se perdona uno perdido.
 */
const val CANAL_MUERTO_MS = 35_000

/** Habla con el Core por HTTPS fijando la huella del QR (spec §7.2). */
class ClienteLan(private val host: String, private val puerto: Int, huella: String) : Closeable {

    private val contexto = ConfianzaFijada(huella).contexto()

    private val http = crearHttp(socketTimeoutMs = 10_000)

    /** Solo para el canal de eventos: la misma fijación, con la lectura larga. */
    private val httpCanal = crearHttp(socketTimeoutMs = CANAL_MUERTO_MS)

    /** Para el APK: la misma fijación; la lectura salta solo si deja de llegar nada. */
    private val httpDescarga = crearHttp(socketTimeoutMs = 30_000)

    private fun crearHttp(socketTimeoutMs: Int) = HttpClient(Android) {
        engine {
            connectTimeout = 5_000
            socketTimeout = socketTimeoutMs
            sslManager = { conexion ->
                conexion.sslSocketFactory = contexto.socketFactory
                conexion.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
        }
        install(ContentNegotiation) { json(JSON_LAN) }
        expectSuccess = false
    }

    private fun url(ruta: String) = "https://$host:$puerto/lan/v1$ruta"

    private fun HttpRequestBuilder.dispositivo(token: String) = header(HttpHeaders.Authorization, "Bearer $token")

    /** Solo el pin de [ConfianzaFijada] (o el TLS al rechazarlo) cuenta como «caja distinta»; un corte de red no. */
    private fun esCertificadoRechazado(e: Throwable) = generateSequence(e) { it.cause }.any { it is CertificateException }

    /**
     * Hace la petición y convierte la respuesta dentro del mismo `try`: quien llama solo
     * ve [ErrorComandera], nunca una excepción de Ktor, de serialización ni de red.
     */
    private suspend fun <T> llamar(peticion: suspend () -> HttpResponse, convertir: suspend (HttpResponse) -> T): T = traducir {
        val r = peticion()
        if (r.status.isSuccess() || r.status == HttpStatusCode.NotModified) convertir(r) else throw errorDe(r)
    }

    /** Lo que la caja ha contestado con un error, ya como [ErrorComandera]. */
    private suspend fun errorDe(r: HttpResponse): ErrorComandera {
        val err = runCatching { JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()) }.getOrNull()
        val tipo = when (err?.error) {
            "revocado" -> TipoErrorComandera.REVOCADO
            "sesion" -> TipoErrorComandera.SESION
            "mesa_ocupada" -> TipoErrorComandera.MESA_OCUPADA
            "cuenta_cerrada" -> TipoErrorComandera.CUENTA_CERRADA
            "no_disponible" -> TipoErrorComandera.NO_DISPONIBLE
            "cuenta_cambiada" -> TipoErrorComandera.CUENTA_CAMBIADA
            "pin" -> TipoErrorComandera.PIN
            "pin_necesario" -> TipoErrorComandera.PIN_NECESARIO
            "bloqueado" -> TipoErrorComandera.BLOQUEADO
            "pin_sin_crear" -> TipoErrorComandera.PIN_SIN_CREAR
            "sin_permiso" -> TipoErrorComandera.SIN_PERMISO
            "no_encontrado" -> TipoErrorComandera.NO_ENCONTRADO
            "ocupada" -> TipoErrorComandera.OCUPADA
            else -> TipoErrorComandera.RECHAZO // incluye 413 y los códigos que no conocemos
        }
        // Un 404 sin cuerpo de la caja es una ruta que no conoce: la caja tiene una versión anterior.
        if (err == null && r.status == HttpStatusCode.NotFound) return ErrorComandera(TipoErrorComandera.RECHAZO, CAJA_SIN_ESTA_FUNCION)
        return ErrorComandera(tipo, err?.mensaje ?: "Error en la caja (${r.status.value})", err?.cuentaId ?: err?.lineaId, err?.esperaMs)
    }

    /** Quien llama solo ve [ErrorComandera], nunca una excepción de Ktor, de serialización ni de red. */
    private suspend fun <T> traducir(bloque: suspend () -> T): T {
        try {
            return bloque()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErrorComandera) {
            throw e
        } catch (e: SSLException) {
            if (esCertificadoRechazado(e)) throw ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
            throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        } catch (e: IOException) {
            throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        } catch (e: Exception) {
            // Respuesta 2xx que no encaja con lo esperado (versiones distintas) u otro fallo del motor.
            throw ErrorComandera(TipoErrorComandera.RECHAZO, "Respuesta no válida de la caja: inténtalo de nuevo")
        }
    }

    /** Lanza [ErrorComandera] si esa dirección no responde o no pasa la fijación de la huella. */
    suspend fun ping() {
        llamar({ http.get(url("/ping")) }) { }
    }

    /** La versión de la app que reparte la caja; null si la caja es antigua y no tiene la ruta (404). */
    suspend fun version(): VersionAppDto? = traducir {
        val r = http.get(url("/version"))
        when {
            r.status == HttpStatusCode.NotFound -> null
            r.status.isSuccess() -> r.body<VersionAppDto>()
            else -> throw errorDe(r)
        }
    }

    /** Escribe el APK en [salida] según llega; [alProgreso] recibe el total de bytes escritos y se llama a menudo. */
    suspend fun descargarApk(token: String, salida: OutputStream, alProgreso: (Long) -> Unit) = traducir {
        httpDescarga.prepareGet(url("/app.apk")) { dispositivo(token) }.execute { r ->
            if (!r.status.isSuccess()) throw errorDe(r)
            val canal = r.bodyAsChannel()
            val trozo = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = canal.readAvailable(trozo)
                if (n < 0) break
                if (n > 0) {
                    withContext(Dispatchers.IO) { salida.write(trozo, 0, n) }
                    total += n
                    alProgreso(total)
                }
            }
        }
    }

    suspend fun pedirEmparejamiento(codigo: String, modelo: String): String = llamar({
        http.post(url("/pair")) {
            contentType(ContentType.Application.Json)
            setBody(PedirEmparejamientoDto(codigo, modelo))
        }
    }) { it.body<SolicitudDto>().solicitudId }

    suspend fun estadoEmparejamiento(solicitudId: String, codigo: String): EstadoEmparejamientoDto =
        llamar({ http.get(url("/pair/$solicitudId")) { header(CABECERA_CODIGO, codigo) } }) { it.body() }

    suspend fun empleados(token: String): EmpleadosDto =
        llamar({ http.get(url("/employees")) { dispositivo(token) } }) { it.body() }

    suspend fun abrirSesion(token: String, empleadoId: String, pin: String): SesionDto = llamar({
        http.post(url("/session")) {
            dispositivo(token)
            contentType(ContentType.Application.Json)
            setBody(PedirSesionDto(empleadoId, pin))
        }
    }) { it.body() }

    suspend fun cerrarSesion(token: String, sesion: String) {
        llamar({
            http.delete(url("/session")) {
                dispositivo(token)
                header(CABECERA_SESION, sesion)
            }
        }) { }
    }

    suspend fun yo(token: String, sesion: String): YoDto = llamar({
        http.get(url("/me")) {
            dispositivo(token)
            header(CABECERA_SESION, sesion)
        }
    }) { it.body() }

    private fun HttpRequestBuilder.credenciales(token: String, sesion: String) {
        dispositivo(token)
        header(CABECERA_SESION, sesion)
    }

    /**
     * El canal de eventos de la caja. Con la primera línea, que es el latido, emite [ABIERTO].
     * No acaba nunca bien: al cortarse, también si la caja termina la respuesta, lanza [ErrorComandera].
     *
     * El motor lee el socket con una llamada bloqueante que no atiende a la cancelación, y quien la
     * espera no sigue hasta el siguiente byte (un latido, o [CANAL_MUERTO_MS] sin red). Por eso se lee
     * en una corrutina aparte: al cancelar, el flujo acaba al momento y el socket se libera cuando
     * esa lectura vuelve.
     */
    fun eventos(token: String, sesion: String): Flow<EventoLan> = flow {
        val recibidos = Channel<EventoLan>(Channel.BUFFERED)
        val lector = CoroutineScope(Dispatchers.IO).launch {
            val fin = try {
                leerCanal(token, sesion) { recibidos.send(it) }
                ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            } catch (e: Throwable) {
                e
            }
            recibidos.close(fin)
        }
        try {
            for (e in recibidos) emit(e)
        } finally {
            lector.cancel()
        }
    }

    private suspend fun leerCanal(token: String, sesion: String, entregar: suspend (EventoLan) -> Unit) = traducir {
        httpCanal.prepareGet(url("/eventos")) { credenciales(token, sesion) }.execute { r ->
            if (!r.status.isSuccess()) throw errorDe(r)
            val canal = r.bodyAsChannel()
            var abierto = false
            while (true) {
                val linea = canal.readUTF8Line() ?: break
                if (!abierto) {
                    abierto = true
                    entregar(ABIERTO)
                }
                lineaSse(linea)?.let { entregar(it) }
            }
        }
    }

    suspend fun impresoras(token: String, sesion: String): ImpresorasDto =
        llamar({ http.get(url("/impresoras")) { credenciales(token, sesion) } }) { it.body() }

    /** Los tickets de hoy. Una caja anterior a esta consulta responde 404 sin cuerpo: se dice que hay que actualizarla. */
    suspend fun tickets(token: String, sesion: String): TicketsHoyDto =
        llamar({ http.get(url("/tickets")) { credenciales(token, sesion) } }) { it.body() }

    suspend fun ticket(token: String, sesion: String, ventaId: String): TicketDetalleDto =
        llamar({ http.get(url("/tickets/$ventaId")) { credenciales(token, sesion) } }) { it.body() }

    suspend fun sala(token: String, sesion: String): SalaDto =
        llamar({ http.get(url("/sala")) { credenciales(token, sesion) } }) { it.body() }

    /** Con [etag] de la última carta: si no ha cambiado, el Core responde 304 y [CartaRespuesta.carta] es null. */
    suspend fun carta(token: String, sesion: String, etag: String?): CartaRespuesta = llamar({
        http.get(url("/carta")) {
            credenciales(token, sesion)
            if (etag != null) header(HttpHeaders.IfNoneMatch, etag)
        }
    }) { r -> CartaRespuesta(r.headers[HttpHeaders.ETag] ?: etag, if (r.status == HttpStatusCode.NotModified) null else r.body()) }

    suspend fun abrirMesa(token: String, sesion: String, mesaId: String, comensales: Int?): CuentaDto = llamar({
        http.post(url("/mesas/$mesaId/abrir")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AbrirMesaDto(comensales))
        }
    }) { it.body() }

    suspend fun cuenta(token: String, sesion: String, id: String): CuentaDto =
        llamar({ http.get(url("/cuentas/$id")) { credenciales(token, sesion) } }) { it.body() }

    suspend fun enviar(token: String, sesion: String, id: String, lineas: List<LineaBorradorDto>): CuentaDto = llamar({
        http.post(url("/cuentas/$id/enviar")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(EnviarDto(lineas))
        }
    }) { it.body() }

    suspend fun abrirBarra(token: String, sesion: String, nombre: String, id: String? = null): CuentaDto = llamar({
        http.post(url("/barra/abrir")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AbrirBarraDto(nombre, id))
        }
    }) { it.body() }

    suspend fun marchar(token: String, sesion: String, id: String, version: Long, paseId: String): CuentaDto = llamar({
        http.post(url("/cuentas/$id/marchar")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(MarcharDto(version, paseId))
        }
    }) { it.body() }

    suspend fun precuenta(token: String, sesion: String, id: String, version: Long): CuentaDto = llamar({
        http.post(url("/cuentas/$id/precuenta")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(VersionDto(version))
        }
    }) { it.body() }

    suspend fun servir(token: String, sesion: String, id: String, version: Long, lineaId: String): CuentaDto = llamar({
        http.post(url("/cuentas/$id/lineas/$lineaId/servir")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(VersionDto(version))
        }
    }) { it.body() }

    /** El PIN, si hace falta, va solo en el cuerpo. */
    suspend fun anularLinea(token: String, sesion: String, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto = llamar({
        http.post(url("/cuentas/$id/lineas/$lineaId/anular")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AnularDto(version, motivoId, nota, pin))
        }
    }) { it.body() }

    suspend fun invitar(token: String, sesion: String, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto = llamar({
        http.post(url("/cuentas/$id/lineas/$lineaId/invitar")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(InvitarDto(version, motivo, pin))
        }
    }) { it.body() }

    suspend fun anularCuenta(token: String, sesion: String, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto = llamar({
        http.post(url("/cuentas/$id/anular")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AnularDto(version, motivoId, nota, pin))
        }
    }) { it.body() }

    /** Marca (POST) o quita (DELETE) el agotado de un producto. */
    suspend fun agotado(token: String, sesion: String, productoId: String, agotado: Boolean) {
        llamar({
            if (agotado) http.post(url("/productos/$productoId/agotado")) { credenciales(token, sesion) }
            else http.delete(url("/productos/$productoId/agotado")) { credenciales(token, sesion) }
        }) { }
    }

    override fun close() {
        http.close()
        httpCanal.close()
        httpDescarga.close()
    }
}

/** La carta y su `ETag`; [carta] null = no ha cambiado desde [etag]. */
data class CartaRespuesta(val etag: String?, val carta: CartaVigenteDto?)

/** Lo que dice el móvil cuando la caja no conoce una consulta nueva. */
const val CAJA_SIN_ESTA_FUNCION = "La caja tiene una versión anterior: actualízala para usar esto"
