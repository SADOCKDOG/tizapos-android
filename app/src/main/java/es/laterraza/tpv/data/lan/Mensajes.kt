package es.laterraza.tpv.data.lan

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** El JSON de la red local, el mismo en el Core y en la comandera. */
val JSON_LAN = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

const val CABECERA_SESION = "X-Sesion"
const val CABECERA_CODIGO = "X-Codigo"

@Serializable data class OkDto(val ok: Boolean = true)

/** [cuentaId] va con `mesa_ocupada`, [lineaId] con `no_disponible` y [esperaMs] con `bloqueado`; el resto de errores no los llevan. */
@Serializable data class ErrorDto(
    val error: String,
    val mensaje: String,
    val cuentaId: String? = null,
    val lineaId: String? = null,
    val esperaMs: Long? = null,
)

@Serializable data class PedirEmparejamientoDto(val codigo: String, val modelo: String) {
    override fun toString() = "PedirEmparejamientoDto(codigo=***, modelo=$modelo)"
}

@Serializable data class SolicitudDto(val solicitudId: String)

/** `estado`: «pendiente», «aceptado», «rechazado» o «caducado». */
@Serializable data class EstadoEmparejamientoDto(val estado: String, val dispositivoId: String? = null, val token: String? = null) {
    override fun toString() = "EstadoEmparejamientoDto(estado=$estado, dispositivoId=$dispositivoId, token=${if (token == null) "null" else "***"})"
}

@Serializable data class EmpleadoDto(val id: String, val nombre: String)

@Serializable data class EmpleadosDto(val empleados: List<EmpleadoDto>, val porDefectoId: String)

@Serializable data class PedirSesionDto(val empleadoId: String, val pin: String) {
    override fun toString() = "PedirSesionDto(empleadoId=$empleadoId, pin=***)"
}

/** [rol] es «ENCARGADO» o «CAMARERO» y lo decide la caja; el valor por defecto permite leer sesiones guardadas antes. */
@Serializable data class SesionDto(val token: String, val empleadoId: String, val nombre: String, val expiraTs: Long, val rol: String = "CAMARERO") {
    override fun toString() = "SesionDto(token=***, empleadoId=$empleadoId, nombre=$nombre, expiraTs=$expiraTs, rol=$rol)"
}

@Serializable data class YoDto(val dispositivoId: String, val dispositivo: String, val empleadoId: String, val empleado: String)
