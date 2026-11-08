package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.gestion.validarNuevo
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.erroresNombreEmpleado
import es.laterraza.tpv.domain.personal.esEncargado
import es.laterraza.tpv.domain.personal.vigenteEn
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val QUE = "cambiar el personal"

/** El genérico «Camarero» firma lo que se hace en la tablet sin PIN: no es una persona. */
private fun Empleado.visible() = id != SesionEncargado.CAMARERO_ID

private val ORDEN = compareByDescending<Empleado> { it.activo }.thenBy { it.nombre.lowercase() }

/** Lo que se pone en el papel o en la pantalla en lugar del nombre de quien ya no tiene ficha. */
const val SIN_FICHA = "Sin ficha"

/**
 * El nombre de un empleado a partir de su id, para el papel y para Gestión: el de su ficha en [fichas], aunque esté
 * de baja. Sin ficha, «Encargado» o «Camarero» para los dos de partida y [SIN_FICHA] para cualquier otro.
 */
fun nombresParaPapel(fichas: List<Empleado>): (String) -> String {
    val nombres = fichas.associate { it.id to it.nombre }
    return { id ->
        nombres[id] ?: when (id) {
            SesionEncargado.ENCARGADO_ID -> "Encargado"
            SesionEncargado.CAMARERO_ID -> "Camarero"
            else -> SIN_FICHA
        }
    }
}

/**
 * Puede entrar, fichar o tener un móvil en [hoy]. El encargado es el titular y no tiene vigencia: le basta estar
 * activo, también si el reloj de la tablet va por detrás de su «Desde». Los demás, [vigenteEn].
 */
fun Empleado.puedeEntrarEn(hoy: LocalDate): Boolean = if (esEncargado(id)) activo else vigenteEn(hoy)

/** La jornada de negocio en curso, o la de una hora, con la hora de inicio guardada (las 06:00 si no hay). */
class JornadaDeNegocio @Inject constructor(
    private val ajustes: AjustesRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend fun hoy(): LocalDate = de(reloj.ahora())

    suspend fun de(ts: Long): LocalDate = jornadaDe(ts, leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona)
}

class ConsultarEmpleados @Inject constructor(
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
) {
    operator fun invoke(): Flow<List<Empleado>> = empleados.observar().map { l -> l.filter { it.visible() }.sortedWith(ORDEN) }

    /** Los que pueden entrar en la tablet o en una comandera: activos y dentro de su vigencia en la jornada en curso. */
    suspend fun activos(): List<Empleado> {
        val hoy = jornada.hoy()
        return empleados.todos().filter { it.puedeEntrarEn(hoy) }.sortedWith(ORDEN)
    }

    /** Los que salen en «Fichar»: los [activos] sin el encargado, que no ficha. */
    suspend fun puedenFichar(): List<Empleado> = activos().filter { it.id != SesionEncargado.ENCARGADO_ID }
}

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** La vigencia para el Registro: «Desde el 08/11/2026 · Hasta el 10/11/2026» o «… · Indefinido». */
internal fun textoVigencia(desde: LocalDate, hasta: LocalDate?): String {
    val inicio = if (desde == LocalDate.MIN) "Sin fecha de inicio" else "Desde el ${desde.format(FECHA)}"
    return inicio + " · " + (hasta?.let { "Hasta el ${it.format(FECHA)}" } ?: "Indefinido")
}

private fun validarVigencia(desde: LocalDate, hasta: LocalDate?) {
    if (hasta != null && hasta < desde) {
        throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("hasta", "«Hasta» no puede ser anterior a «Desde»")))
    }
}

/**
 * Alta de un camarero con su PIN y su vigencia: [desde] es la jornada en curso si no se dice otra y [hasta] vacío
 * es indefinido. Con [hasta], la vigencia queda también en el Registro. Devuelve el id.
 */
class AltaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(
        nombre: String,
        pin: String,
        repetido: String,
        desde: LocalDate? = null,
        hasta: LocalDate? = null,
    ): String = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val errores = erroresNombreEmpleado(nombre, empleados.todos().filter { it.visible() && it.activo })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        validarNuevo(pin, repetido)
        // Kotlin no admite una llamada suspend como valor por defecto: null es la jornada en curso.
        val inicio = desde ?: jornada.hoy()
        validarVigencia(inicio, hasta)
        val nuevo = Empleado(
            ids.nuevo(), nombre.trim(), RolEmpleado.CAMARERO, activo = true, tienePin = true, validoDesde = inicio, validoHasta = hasta,
        )
        empleados.insertar(nuevo, codificador.codificar(pin))
        val ts = reloj.ahora()
        auditoria.registrar(nuevoEvento(ids, ts, sesion.actor(), TipoEvento.EMPLEADO_CREADO, TipoEntidad.EMPLEADO, nuevo.id, mapOf("nombre" to nuevo.nombre)))
        if (hasta != null) {
            auditoria.registrar(
                nuevoEvento(ids, ts, sesion.actor(), TipoEvento.EMPLEADO_VIGENCIA, TipoEntidad.EMPLEADO, nuevo.id,
                    mapOf("nombre" to nuevo.nombre, "despues" to textoVigencia(inicio, hasta))),
            )
        }
        nuevo.id
    }
}

/**
 * Cambia «Desde» y «Hasta» de un empleado (vacío = indefinido), con el antes y el después en el Registro. El
 * encargado no tiene vigencia. Quien queda fuera pierde la sesión de la tablet en la siguiente comprobación y la
 * del móvil en la siguiente petición.
 */
class CambiarVigencia @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, desde: LocalDate, hasta: LocalDate?): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El encargado no tiene fechas de vigencia")
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        validarVigencia(desde, hasta)
        if (e.validoDesde == desde && e.validoHasta == hasta) return@ejecutar
        empleados.actualizar(e.copy(validoDesde = desde, validoHasta = hasta))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_VIGENCIA, TipoEntidad.EMPLEADO, id,
                mapOf("nombre" to e.nombre, "antes" to textoVigencia(e.validoDesde, e.validoHasta), "despues" to textoVigencia(desde, hasta))),
        )
    }
}

class CambiarPinEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, pin: String, repetido: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El PIN del encargado se cambia en Permisos")
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        validarNuevo(pin, repetido)
        empleados.cambiarPin(id, codificador.codificar(pin))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_PIN_CAMBIADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/**
 * Nunca se borra: lo que hizo sigue firmado con su id. Sus sesiones del móvil caen en la siguiente
 * petición; la de la tablet, en el momento.
 */
class BajaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val tablet: SesionTablet,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) {
        tx.ejecutar {
            exigirEncargado(sesion, QUE)
            if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El encargado no se puede dar de baja")
            val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
            if (!e.activo) return@ejecutar
            empleados.actualizar(e.copy(activo = false))
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_BAJA, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
        }
        // Tras la transacción: si no llega a guardarse la baja, sigue dentro.
        tablet.expulsar(id)
    }
}

class RecuperarEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.activo) return@ejecutar
        if (empleados.todos().any { it.activo && it.visible() && it.nombre.equals(e.nombre, ignoreCase = true) }) {
            throw ErrorCuenta.TransicionInvalida("Ya hay un empleado activo llamado ${e.nombre}")
        }
        empleados.actualizar(e.copy(activo = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_RECUPERADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/** Lo que usan Gestión › Personal y, en la tablet, «¿Quién eres?» y Fichar. */
class CasosPersonal @Inject constructor(
    val consultar: ConsultarEmpleados,
    val alta: AltaEmpleado,
    val cambiarPin: CambiarPinEmpleado,
    val baja: BajaEmpleado,
    val recuperar: RecuperarEmpleado,
    val cambiarVigencia: CambiarVigencia,
    val fichar: Fichar,
    val estadoFichaje: EstadoFichaje,
    val jornada: JornadaDeNegocio,
)
