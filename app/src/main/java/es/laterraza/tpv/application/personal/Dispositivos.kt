package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.errorNombreDispositivo
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

private const val QUE = "cambiar las comanderas"

private suspend fun DispositivosRepository.activo(id: String): Dispositivo {
    val d = dispositivo(id) ?: throw ErrorCuenta.NoEncontrado("esa comandera")
    if (!d.activo) throw ErrorCuenta.TransicionInvalida("Esa comandera está revocada")
    return d
}

class ConsultarDispositivos @Inject constructor(private val dispositivos: DispositivosRepository) {
    operator fun invoke(): Flow<List<Dispositivo>> = dispositivos.observar()
}

class RenombrarDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, nombre: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        errorNombreDispositivo(nombre)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", it))) }
        val d = dispositivos.activo(id)
        val nuevo = nombre.trim()
        if (nuevo == d.nombre) return@ejecutar
        dispositivos.actualizar(d.copy(nombre = nuevo))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.DISPOSITIVO_CAMBIADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to nuevo, "antes" to d.nombre, "despues" to nuevo)),
        )
    }
}

class CambiarEmpleadoDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, empleadoId: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val d = dispositivos.activo(id)
        val e = empleados.empleado(empleadoId)?.takeIf { it.puedeEntrarEn(jornada.hoy()) }
            ?: throw ErrorCuenta.TransicionInvalida("Elige un empleado activo")
        if (d.empleadoPorDefectoId == empleadoId) return@ejecutar
        val antes = empleados.empleado(d.empleadoPorDefectoId)?.nombre ?: d.empleadoPorDefectoId
        dispositivos.actualizar(d.copy(empleadoPorDefectoId = empleadoId))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.DISPOSITIVO_CAMBIADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to d.nombre, "antes" to "Empleado: $antes", "despues" to "Empleado: ${e.nombre}")),
        )
    }
}

/** El token deja de valer en la siguiente petición: el servidor lo busca cada vez (spec §5.2). */
class RevocarDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val d = dispositivos.dispositivo(id) ?: throw ErrorCuenta.NoEncontrado("esa comandera")
        if (!d.activo) return@ejecutar
        val ts = reloj.ahora()
        dispositivos.actualizar(d.copy(revocadoTs = ts))
        auditoria.registrar(nuevoEvento(ids, ts, sesion.actor(), TipoEvento.DISPOSITIVO_REVOCADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to d.nombre)))
    }
}
