package es.laterraza.tpv.data.lan.cliente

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
import es.laterraza.tpv.data.lan.InvitarDto
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.MarcharDto
import es.laterraza.tpv.data.lan.PedirEmparejamientoDto
import es.laterraza.tpv.data.lan.PedirSesionDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.SolicitudDto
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
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.Closeable
import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

/** Habla con el Core por HTTPS fijando la huella del QR (spec §7.2). */
class ClienteLan(private val host: String, private val puerto: Int, huella: String) : Closeable {

    private val contexto = ConfianzaFijada(huella).contexto()

    private val http = HttpClient(Android) {
        engine {
            connectTimeout = 5_000
            socketTimeout = 10_000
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
    private suspend fun <T> llamar(peticion: suspend () -> HttpResponse, convertir: suspend (HttpResponse) -> T): T {
        try {
            val r = peticion()
            if (r.status.isSuccess() || r.status == HttpStatusCode.NotModified) return convertir(r)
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
                else -> TipoErrorComandera.RECHAZO // incluye 413 y los códigos que no conocemos
            }
            throw ErrorComandera(tipo, err?.mensaje ?: "Error en la caja (${r.status.value})", err?.cuentaId ?: err?.lineaId, err?.esperaMs)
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

    suspend fun abrirBarra(token: String, sesion: String, nombre: String): CuentaDto = llamar({
        http.post(url("/barra/abrir")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AbrirBarraDto(nombre))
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

    override fun close() = http.close()
}

/** La carta y su `ETag`; [carta] null = no ha cambiado desde [etag]. */
data class CartaRespuesta(val etag: String?, val carta: CartaVigenteDto?)
