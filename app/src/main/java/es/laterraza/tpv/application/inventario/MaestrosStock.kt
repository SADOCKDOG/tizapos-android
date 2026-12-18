package es.laterraza.tpv.application.inventario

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
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.NOMBRE_STOCK_MAXIMO
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Puerto de los maestros de la clasificación del stock (familias, proveedores y ubicaciones). Nada se borra: una
 * baja es `actualizar` con `activo = false`. Las transacciones las abre el caso de uso.
 */
interface MaestrosStockRepository {
    /** Todos los del tipo, también los dados de baja, por orden y nombre. */
    suspend fun todos(tipo: TipoMaestroStock): List<MaestroStock>

    fun observar(tipo: TipoMaestroStock): Flow<List<MaestroStock>>

    suspend fun insertar(m: MaestroStock)

    /** Nombre, orden y activo; el id y el tipo no cambian. */
    suspend fun actualizar(m: MaestroStock)

    suspend fun maestro(tipo: TipoMaestroStock, id: String): MaestroStock?
}

/*
 * Casos de uso de los maestros del stock. Todos exigen al encargado y hacen, en una sola transacción, el cambio y su
 * apunte en el Registro (entidad `stock_master`, con el `tipo`, el `nombre` y, al cambiar, el `antes` y el `despues`).
 * Un nombre vacío, largo o repetido en el mismo tipo (también contra los de baja) es `ErrorCuenta.DatosNoValidos` en
 * el campo «nombre». Lo que no cambia no escribe nada.
 */

private fun TipoMaestroStock.unNombre() = when (this) {
    TipoMaestroStock.FAMILIA -> "una familia"
    TipoMaestroStock.PROVEEDOR -> "un proveedor"
    TipoMaestroStock.UBICACION -> "una ubicación"
}

/** «La usa» (familia, ubicación) o «Lo usa» (proveedor); con varios productos, «La usan» o «Lo usan». */
private fun TipoMaestroStock.laUsa(cuantos: Int) =
    (if (this == TipoMaestroStock.PROVEEDOR) "Lo usa" else "La usa") + if (cuantos == 1) "" else "n"

/** Los productos de stock activos que usan el maestro [m]. */
private fun ProductoStock.usa(m: MaestroStock) = activo && when (m.tipo) {
    TipoMaestroStock.FAMILIA -> familiaId == m.id
    TipoMaestroStock.PROVEEDOR -> proveedorId == m.id
    TipoMaestroStock.UBICACION -> ubicacionId == m.id
}

private fun erroresNombre(tipo: TipoMaestroStock, nombre: String, otros: List<MaestroStock>): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", ErrorStock.NombreVacio.mensaje))
    nombre.trim().length > NOMBRE_STOCK_MAXIMO -> listOf(ErrorCampo("nombre", ErrorStock.NombreLargo.mensaje))
    otros.any { normalizar(it.nombre) == normalizar(nombre) } ->
        listOf(ErrorCampo("nombre", "Ya existe ${tipo.unNombre()} con ese nombre"))
    else -> emptyList()
}

/** Con el encargado, el maestro [id] del [tipo]; si no existe, [ErrorCuenta.NoEncontrado]. */
private suspend fun MaestrosStockRepository.paraGestion(sesion: SesionEncargado, tipo: TipoMaestroStock, id: String): MaestroStock {
    exigirEncargado(sesion, QUE_STOCK)
    return maestro(tipo, id) ?: throw ErrorCuenta.NoEncontrado("${tipo.unNombre()} con ese id")
}

/** Alta al final de la lista. Devuelve el id. */
class AltaMaestroStock @Inject constructor(
    private val tx: Transaccion,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(tipo: TipoMaestroStock, nombre: String): String = tx.ejecutar {
        exigirEncargado(sesion, QUE_STOCK)
        val todos = maestros.todos(tipo)
        lanzarSiHay(erroresNombre(tipo, nombre, todos))
        val m = MaestroStock(ids.nuevo(), tipo, nombre.trim(), (todos.maxOfOrNull { it.orden } ?: 0) + 1, activo = true)
        maestros.insertar(m)
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.MAESTRO_STOCK_ALTA, TipoEntidad.MAESTRO_STOCK, m.id,
                mapOf("tipo" to tipo.name, "nombre" to m.nombre),
            ),
        )
        m.id
    }
}

/** Cambia el nombre; se puede cambiar solo la capitalización del propio. Sin cambios no escribe nada. */
class RenombrarMaestroStock @Inject constructor(
    private val tx: Transaccion,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(tipo: TipoMaestroStock, id: String, nombre: String): Unit = tx.ejecutar {
        val m = maestros.paraGestion(sesion, tipo, id)
        lanzarSiHay(erroresNombre(tipo, nombre, maestros.todos(tipo).filter { it.id != id }))
        if (nombre.trim() == m.nombre) return@ejecutar
        maestros.actualizar(m.copy(nombre = nombre.trim()))
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.MAESTRO_STOCK_CAMBIADO, TipoEntidad.MAESTRO_STOCK, id,
                mapOf("tipo" to tipo.name, "nombre" to nombre.trim(), "antes" to m.nombre, "despues" to nombre.trim()),
            ),
        )
    }
}

/**
 * Baja lógica. Si algún producto de stock activo lo usa, se rechaza diciendo cuáles: hay que cambiarles antes la
 * clasificación. Ya de baja, no hace nada.
 */
class BajaMaestroStock @Inject constructor(
    private val tx: Transaccion,
    private val maestros: MaestrosStockRepository,
    private val stock: StockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(tipo: TipoMaestroStock, id: String): Unit = tx.ejecutar {
        val m = maestros.paraGestion(sesion, tipo, id)
        if (!m.activo) return@ejecutar
        val usan = stock.todos().filter { it.usa(m) }.sortedBy { it.nombre }
        if (usan.isNotEmpty()) {
            val que = if (usan.size == 1) "producto de inventario activo" else "productos de inventario activos"
            throw ErrorCuenta.TransicionInvalida("${tipo.laUsa(usan.size)} ${usan.size} $que: ${usan.joinToString(", ") { it.nombre }}")
        }
        maestros.actualizar(m.copy(activo = false))
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.MAESTRO_STOCK_BAJA, TipoEntidad.MAESTRO_STOCK, id,
                mapOf("tipo" to tipo.name, "nombre" to m.nombre),
            ),
        )
    }
}

/** Quita la baja. El nombre sigue siendo único también entre los de baja, así que no puede chocar. */
class RecuperarMaestroStock @Inject constructor(
    private val tx: Transaccion,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(tipo: TipoMaestroStock, id: String): Unit = tx.ejecutar {
        val m = maestros.paraGestion(sesion, tipo, id)
        if (m.activo) return@ejecutar
        maestros.actualizar(m.copy(activo = true))
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.MAESTRO_STOCK_RECUPERADO, TipoEntidad.MAESTRO_STOCK, id,
                mapOf("tipo" to tipo.name, "nombre" to m.nombre),
            ),
        )
    }
}

/**
 * Sube o baja un puesto en la lista del tipo (con los de baja). En el borde no hace nada. Deja el orden como
 * 1, 2, 3… sin huecos ni repetidos.
 */
class OrdenarMaestroStock @Inject constructor(
    private val tx: Transaccion,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(tipo: TipoMaestroStock, id: String, subir: Boolean): Unit = tx.ejecutar {
        val m = maestros.paraGestion(sesion, tipo, id)
        val lista = maestros.todos(tipo).toMutableList()
        val i = lista.indexOfFirst { it.id == id }
        val j = if (subir) i - 1 else i + 1
        if (j !in lista.indices) return@ejecutar
        lista[i] = lista[j].also { lista[j] = lista[i] }
        lista.forEachIndexed { k, otro -> if (otro.orden != k + 1) maestros.actualizar(otro.copy(orden = k + 1)) }
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.MAESTRO_STOCK_CAMBIADO, TipoEntidad.MAESTRO_STOCK, id,
                mapOf("tipo" to tipo.name, "nombre" to m.nombre, "antes" to "Posición: ${i + 1}", "despues" to "Posición: ${j + 1}"),
            ),
        )
    }
}
