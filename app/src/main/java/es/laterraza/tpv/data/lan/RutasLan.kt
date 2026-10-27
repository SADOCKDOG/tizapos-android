package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.ErrorLan
import es.laterraza.tpv.application.lan.EstadoEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException

/** Lo que las rutas necesitan. Las reglas están en los casos de uso: aquí no hay ninguna. */
class CasosLan @Inject constructor(
    val pedir: PedirEmparejamiento,
    val consultar: ConsultarEmparejamiento,
    val autenticar: AutenticarDispositivo,
    val abrirSesion: AbrirSesionEmpleado,
    val validarSesion: ValidarSesion,
    val cerrarSesion: CerrarSesionEmpleado,
    val empleados: ConsultarEmpleados,
    private val repoEmpleados: EmpleadosRepository,
) {
    suspend fun nombreDe(empleadoId: String): String = repoEmpleados.empleado(empleadoId)?.nombre ?: empleadoId
}

/** Las peticiones de la API local son diminutas; más de esto no es de una comandera. */
private const val LIMITE_CUERPO = 4 * 1024

private class CuerpoDemasiadoGrande : Exception("La petición es demasiado grande")

/**
 * Lee el cuerpo con tope antes de deserializar (también si llega troceado, sin
 * `Content-Length`): `POST /pair` no lleva token y no puede llenar la memoria de la caja.
 */
private suspend inline fun <reified T> ApplicationCall.recibir(): T {
    val bytes = receiveChannel().readRemaining(LIMITE_CUERPO + 1L).readByteArray()
    if (bytes.size > LIMITE_CUERPO) throw CuerpoDemasiadoGrande()
    return JSON_LAN.decodeFromString<T>(bytes.decodeToString())
}

private val BLOQUEADO = HttpStatusCode(423, "Locked")

private fun respuestaDe(e: Throwable): Triple<HttpStatusCode, String, String> = when (e) {
    is ErrorLan.DispositivoRevocado -> Triple(HttpStatusCode.Unauthorized, "revocado", e.message.orEmpty())
    is ErrorLan.SesionCaducada -> Triple(HttpStatusCode.Unauthorized, "sesion", e.message.orEmpty())
    is ErrorLan.CodigoCaducado -> Triple(HttpStatusCode.Gone, "caducado", e.message.orEmpty())
    is ErrorCuenta.PinBloqueado -> Triple(BLOQUEADO, "bloqueado", e.message.orEmpty())
    is ErrorCuenta.PinIncorrecto -> Triple(HttpStatusCode.Forbidden, "pin", e.message.orEmpty())
    is ErrorCuenta.NoEncontrado -> Triple(HttpStatusCode.NotFound, "no_encontrado", e.message.orEmpty())
    is ErrorCuenta.DatosNoValidos -> Triple(HttpStatusCode.BadRequest, "datos", e.errores.joinToString(". ") { it.texto })
    is ErrorCuenta -> Triple(HttpStatusCode.Conflict, "conflicto", e.message.orEmpty())
    is CuerpoDemasiadoGrande -> Triple(HttpStatusCode.PayloadTooLarge, "peticion", "Petición demasiado grande")
    is BadRequestException, is ContentTransformationException, is SerializationException ->
        Triple(HttpStatusCode.BadRequest, "peticion", "Petición no válida")
    else -> Triple(HttpStatusCode.InternalServerError, "interno", "Error en la caja: inténtalo de nuevo")
}

private fun ApplicationCall.token(): String? =
    request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotEmpty() }

private suspend fun ApplicationCall.dispositivo(casos: CasosLan): Dispositivo = casos.autenticar(token())

/** La API local de la entrega 1 (spec §6.4). */
fun Application.moduloLan(casos: CasosLan) {
    install(ContentNegotiation) { json(JSON_LAN) }
    install(StatusPages) {
        exception<Throwable> { call, causa ->
            if (causa is CancellationException) throw causa
            val (codigo, error, mensaje) = respuestaDe(causa)
            if (codigo == HttpStatusCode.InternalServerError) call.application.log.error("Error en la API local", causa)
            call.respond(codigo, ErrorDto(error, mensaje))
        }
    }
    routing {
        route("/lan/v1") {
            get("/ping") { call.respond(OkDto()) }

            post("/pair") {
                val p = call.recibir<PedirEmparejamientoDto>()
                call.respond(SolicitudDto(casos.pedir(p.codigo, p.modelo)))
            }
            get("/pair/{id}") {
                val id = call.parameters["id"].orEmpty()
                val codigo = call.request.headers[CABECERA_CODIGO] ?: throw ErrorLan.CodigoCaducado()
                val dto = when (val e = casos.consultar(id, codigo)) {
                    EstadoEmparejamiento.Pendiente -> EstadoEmparejamientoDto("pendiente")
                    is EstadoEmparejamiento.Aceptado -> EstadoEmparejamientoDto("aceptado", e.dispositivoId, e.token)
                    EstadoEmparejamiento.Rechazado -> EstadoEmparejamientoDto("rechazado")
                    EstadoEmparejamiento.Caducado -> EstadoEmparejamientoDto("caducado")
                }
                call.respond(dto)
            }

            get("/employees") {
                val d = call.dispositivo(casos)
                call.respond(EmpleadosDto(casos.empleados.activos().map { EmpleadoDto(it.id, it.nombre) }, d.empleadoPorDefectoId))
            }
            post("/session") {
                val d = call.dispositivo(casos)
                val p = call.recibir<PedirSesionDto>()
                val s = casos.abrirSesion(d, p.empleadoId, p.pin)
                call.respond(SesionDto(s.token, s.empleadoId, casos.nombreDe(s.empleadoId), s.expiraTs))
            }
            delete("/session") {
                val d = call.dispositivo(casos)
                casos.cerrarSesion(d, call.request.headers[CABECERA_SESION])
                call.respond(OkDto())
            }
            get("/me") {
                val d = call.dispositivo(casos)
                val s = casos.validarSesion(d, call.request.headers[CABECERA_SESION])
                call.respond(YoDto(d.id, d.nombre, s.empleadoId, casos.nombreDe(s.empleadoId)))
            }
        }
    }
}
