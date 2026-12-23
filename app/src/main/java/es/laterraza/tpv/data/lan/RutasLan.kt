package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.impresion.AvisosImpresion
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.ErrorLan
import es.laterraza.tpv.application.lan.EstadoEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.http.ContentType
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
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import io.ktor.utils.io.writeStringUtf8
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
    val comanda: CasosComanda,
    val eventos: EventosLan,
    val avisosImpresion: AvisosImpresion,
    val reloj: Clock,
    val apk: FuenteApk,
) {
    suspend fun nombreDe(empleadoId: String): String = repoEmpleados.empleado(empleadoId)?.nombre ?: empleadoId

    /** El mismo criterio que la tablet y los permisos: el encargado es `emp-encargado`, no el rol de la ficha. */
    fun esEncargado(id: String): Boolean = es.laterraza.tpv.domain.personal.esEncargado(id)

    /** El id del empleado si es encargado: autoriza él mismo sin PIN (spec de la entrega 3, §3.2). */
    fun encargadoDe(actor: Actor): String? = actor.empleadoId.takeIf { esEncargado(it) }
}

/** Las peticiones de la API local son diminutas; más de esto no es de una comandera. */
private const val LIMITE_CUERPO = 4 * 1024

/** «Enviar» lleva el borrador entero: una mesa grande ronda las 30 líneas (spec de la entrega 2, §4). */
const val LIMITE_CUERPO_ENVIO = 32 * 1024

private class CuerpoDemasiadoGrande : Exception("La petición es demasiado grande")

/**
 * Lee el cuerpo con tope antes de deserializar (también si llega troceado, sin
 * `Content-Length`): `POST /pair` no lleva token y no puede llenar la memoria de la caja.
 */
private suspend inline fun <reified T> ApplicationCall.recibir(limite: Int = LIMITE_CUERPO): T {
    val bytes = receiveChannel().readRemaining(limite + 1L).readByteArray()
    if (bytes.size > limite) throw CuerpoDemasiadoGrande()
    return JSON_LAN.decodeFromString<T>(bytes.decodeToString())
}

private val BLOQUEADO = HttpStatusCode(423, "Locked")

private data class Respuesta(val codigo: HttpStatusCode, val dto: ErrorDto)

private fun respuestaDe(e: Throwable): Respuesta {
    fun r(codigo: HttpStatusCode, error: String, mensaje: String, lineaId: String? = null, esperaMs: Long? = null) =
        Respuesta(codigo, ErrorDto(error, mensaje, lineaId = lineaId, esperaMs = esperaMs))
    return when (e) {
        is ErrorLan.DispositivoRevocado -> r(HttpStatusCode.Unauthorized, "revocado", e.message.orEmpty())
        is ErrorLan.SesionCaducada -> r(HttpStatusCode.Unauthorized, "sesion", e.message.orEmpty())
        is ErrorLan.CodigoCaducado -> r(HttpStatusCode.Gone, "caducado", e.message.orEmpty())
        is ErrorCuenta.PinBloqueado -> r(BLOQUEADO, "bloqueado", e.message.orEmpty(), esperaMs = e.esperaMs)
        is ErrorCuenta.PinIncorrecto -> r(HttpStatusCode.Forbidden, "pin", e.message.orEmpty())
        is ErrorCuenta.NoEncontrado -> r(HttpStatusCode.NotFound, "no_encontrado", e.message.orEmpty())
        is ErrorCuenta.DatosNoValidos -> r(HttpStatusCode.BadRequest, "datos", e.errores.joinToString(". ") { it.texto })
        is ErrorCuenta.CuentaCerrada -> r(HttpStatusCode.Conflict, "cuenta_cerrada", e.message.orEmpty())
        is ErrorCuenta.LineaNoDisponible -> r(HttpStatusCode.Conflict, "no_disponible", e.message.orEmpty(), lineaId = e.lineaId)
        is ErrorCuenta.CuentaModificada -> r(HttpStatusCode.Conflict, "cuenta_cambiada", e.message.orEmpty())
        is ErrorCuenta.PinNecesario -> r(HttpStatusCode.Forbidden, "pin_necesario", e.message.orEmpty())
        is ErrorCuenta.PinSinCrear -> r(HttpStatusCode.Conflict, "pin_sin_crear", e.message.orEmpty())
        is ErrorCuenta.SinPermiso -> r(HttpStatusCode.Forbidden, "sin_permiso", e.message.orEmpty())
        is ErrorCuenta -> r(HttpStatusCode.Conflict, "conflicto", e.message.orEmpty())
        is CuerpoDemasiadoGrande -> r(HttpStatusCode.PayloadTooLarge, "peticion", "Petición demasiado grande")
        is BadRequestException, is ContentTransformationException, is SerializationException ->
            r(HttpStatusCode.BadRequest, "peticion", "Petición no válida")
        else -> r(HttpStatusCode.InternalServerError, "interno", "Error en la caja: inténtalo de nuevo")
    }
}

private const val NOTA_MAXIMA = 140

private fun exigirNota(nota: String?) {
    if (nota != null && nota.length > NOTA_MAXIMA) {
        throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nota", "Como mucho 140 letras")))
    }
}

private fun exigirMotivo(motivo: String) {
    if (motivo.length > NOTA_MAXIMA) {
        throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("motivo", "Como mucho 140 letras")))
    }
}

private fun ApplicationCall.token(): String? =
    request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotEmpty() }

internal suspend fun ApplicationCall.dispositivo(casos: CasosLan): Dispositivo = casos.autenticar(token())

/** Móvil emparejado y empleado con sesión: el actor de lo que se haga es ese empleado en ese móvil. */
private suspend fun ApplicationCall.actor(casos: CasosLan): Actor {
    val d = dispositivo(casos)
    val s = casos.validarSesion(d, request.headers[CABECERA_SESION])
    return Actor(s.empleadoId, d.id)
}

/** La API local (spec de la fase 3 §6.4 y de la entrega 2 §4). */
fun Application.moduloLan(casos: CasosLan, latidoMs: Long = LATIDO_MS) {
    install(ContentNegotiation) { json(JSON_LAN) }
    install(StatusPages) {
        exception<Throwable> { call, causa ->
            if (causa is CancellationException) throw causa
            val r = respuestaDe(causa)
            if (r.codigo == HttpStatusCode.InternalServerError) call.application.log.error("Error en la API local", causa)
            call.respond(r.codigo, r.dto)
        }
    }
    routing {
        route("/lan/v1") {
            get("/ping") { call.respond(OkDto()) }
            rutasActualizacion(casos)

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
                val rol = if (casos.esEncargado(s.empleadoId)) "ENCARGADO" else "CAMARERO"
                call.respond(SesionDto(s.token, s.empleadoId, casos.nombreDe(s.empleadoId), s.expiraTs, rol))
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

            get("/eventos") {
                val d = call.dispositivo(casos)
                val sesion = call.request.headers[CABECERA_SESION]
                casos.validarSesion(d, sesion)
                call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
                    try {
                        // Un trabajo propio: al cancelarlo, la respuesta termina limpia y el móvil ve el final del canal.
                        coroutineScope {
                            val canal = launch {
                                canalEventos(
                                    casos.eventos.observar(),
                                    latidoMs,
                                    // Solo «sesion» si la caja dice que no vale: un fallo de la base no echa al camarero.
                                    vigente = {
                                        try {
                                            casos.validarSesion(casos.autenticar(call.token()), sesion)
                                            true
                                        } catch (e: ErrorLan) {
                                            false
                                        }
                                    },
                                ) { texto ->
                                    writeStringUtf8(texto)
                                    flush()
                                }
                            }
                            casos.eventos.abrirCanal(d.id, canal)
                        }
                    } catch (e: IOException) {
                        // El móvil se ha ido: es lo normal en un canal, no un error de la caja.
                    }
                }
            }

            get("/impresoras") {
                call.actor(casos)
                call.respond(casos.avisosImpresion.observar(flowOf(casos.reloj.ahora())).first().aImpresorasDto())
            }

            get("/sala") {
                call.actor(casos)
                val c = casos.comanda
                call.respond(c.catalogo.observarSala().first().aDto(c.cuentas.abiertas(), c.catalogo.pases(), c.catalogo.motivosAnulacion()))
            }
            // Los tickets de hoy, de todos los camareros, solo para consultar (spec 2026-12-18).
            get("/tickets") {
                call.actor(casos)
                val hoy = casos.comanda.tickets.hoy()
                call.respond(
                    TicketsHoyDto(
                        hoy.tickets.map { TicketResumenDto(it.ventaId, it.ticket, it.ts, it.donde, it.metodo.name, it.total.value) },
                        hoy.total.value,
                    ),
                )
            }
            get("/tickets/{id}") {
                call.actor(casos)
                val d = casos.comanda.tickets.detalle(call.parameters["id"].orEmpty())
                val v = d.venta
                call.respond(
                    TicketDetalleDto(
                        v.id, v.ticket, v.ts, d.donde, v.pago.metodo.name, v.total.value, d.cobradoPor,
                        v.lineas.map { LineaTicketDto(it.cantidad, it.nombre, it.nombreFormato, it.importe.value, it.esInvitacion) },
                        v.clienteNombre,
                    ),
                )
            }
            get("/carta") {
                call.actor(casos)
                val dto = casos.comanda.carta.ahora().aDtoEstable()
                val texto = JSON_LAN.encodeToString(CartaVigenteDto.serializer(), dto)
                val etag = "\"" + sha256(texto).take(16) + "\""
                if (call.request.headers[HttpHeaders.IfNoneMatch] == etag) {
                    call.respond(HttpStatusCode.NotModified)
                } else {
                    call.response.header(HttpHeaders.ETag, etag)
                    call.respondText(texto, ContentType.Application.Json)
                }
            }
            post("/mesas/{id}/abrir") {
                val actor = call.actor(casos)
                val mesaId = call.parameters["id"].orEmpty()
                val p = call.recibir<AbrirMesaDto>()
                try {
                    call.respond(casos.comanda.abrirMesa(mesaId, p.comensales, por = actor).aDto())
                } catch (e: ErrorCuenta.MesaOcupada) {
                    // El móvil entra en la cuenta que ya existe (spec de la entrega 2, §4).
                    val abierta = casos.comanda.cuentas.abiertaDeMesa(mesaId)?.id
                    call.respond(HttpStatusCode.Conflict, ErrorDto("mesa_ocupada", e.message.orEmpty(), cuentaId = abierta))
                }
            }
            get("/cuentas/{id}") {
                call.actor(casos)
                val id = call.parameters["id"].orEmpty()
                val c = casos.comanda.cuentas.cuenta(id) ?: throw ErrorCuenta.NoEncontrado("la cuenta $id")
                call.respond(c.aDto())
            }
            post("/cuentas/{id}/enviar") {
                val actor = call.actor(casos)
                val p = call.recibir<EnviarDto>(LIMITE_CUERPO_ENVIO)
                val c = casos.comanda.enviar(call.parameters["id"].orEmpty(), p.lineas.map { it.aDominio() }, actor)
                call.respond(c.aDto())
            }
            post("/barra/abrir") {
                val actor = call.actor(casos)
                val p = call.recibir<AbrirBarraDto>(LIMITE_CUERPO_ENVIO)
                call.respond(casos.comanda.abrirBarra(p.nombre, por = actor, id = p.id).aDto())
            }
            post("/cuentas/{id}/marchar") {
                val actor = call.actor(casos)
                val p = call.recibir<MarcharDto>(LIMITE_CUERPO_ENVIO)
                call.respond(casos.comanda.marchar(call.parameters["id"].orEmpty(), p.version, p.paseId, por = actor).aDto())
            }
            post("/cuentas/{id}/precuenta") {
                val actor = call.actor(casos)
                val p = call.recibir<VersionDto>(LIMITE_CUERPO_ENVIO)
                call.respond(casos.comanda.precuenta(call.parameters["id"].orEmpty(), p.version, por = actor).cuenta.aDto())
            }
            post("/cuentas/{id}/lineas/{lineaId}/servir") {
                call.actor(casos)
                val p = call.recibir<VersionDto>(LIMITE_CUERPO_ENVIO)
                call.respond(casos.comanda.servir(call.parameters["id"].orEmpty(), p.version, call.parameters["lineaId"].orEmpty()).aDto())
            }
            post("/cuentas/{id}/lineas/{lineaId}/anular") {
                val actor = call.actor(casos)
                val p = call.recibir<AnularDto>(LIMITE_CUERPO_ENVIO)
                exigirNota(p.nota)
                val c = casos.comanda.anularLinea(
                    call.parameters["id"].orEmpty(), p.version, call.parameters["lineaId"].orEmpty(),
                    p.motivoId, p.nota, p.pin, por = actor, encargado = casos.encargadoDe(actor),
                )
                call.respond(c.aDto())
            }
            post("/cuentas/{id}/lineas/{lineaId}/invitar") {
                val actor = call.actor(casos)
                val p = call.recibir<InvitarDto>(LIMITE_CUERPO_ENVIO)
                exigirMotivo(p.motivo)
                val c = casos.comanda.invitar(
                    call.parameters["id"].orEmpty(), p.version, call.parameters["lineaId"].orEmpty(),
                    p.motivo, p.pin, por = actor, encargado = casos.encargadoDe(actor),
                )
                call.respond(c.aDto())
            }
            post("/cuentas/{id}/anular") {
                val actor = call.actor(casos)
                val p = call.recibir<AnularDto>(LIMITE_CUERPO_ENVIO)
                exigirNota(p.nota)
                val c = casos.comanda.anularCuenta(
                    call.parameters["id"].orEmpty(), p.version, p.motivoId, p.nota, p.pin,
                    por = actor, encargado = casos.encargadoDe(actor),
                )
                call.respond(c.aDto())
            }
            post("/productos/{id}/agotado") {
                val actor = call.actor(casos)
                val id = call.parameters["id"].orEmpty()
                casos.comanda.marcarAgotado(id, casos.comanda.nombrePlato(id), por = actor, esEncargado = casos.esEncargado(actor.empleadoId))
                call.respond(OkDto())
            }
            delete("/productos/{id}/agotado") {
                val actor = call.actor(casos)
                val id = call.parameters["id"].orEmpty()
                casos.comanda.quitarAgotado(id, casos.comanda.nombrePlato(id), por = actor, esEncargado = casos.esEncargado(actor.empleadoId))
                call.respond(OkDto())
            }
        }
    }
}
