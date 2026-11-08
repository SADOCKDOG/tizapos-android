package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun EmployeeEntity.aDominio() = Empleado(
    id = id,
    nombre = name,
    rol = if (role == RolEmpleado.ENCARGADO.name) RolEmpleado.ENCARGADO else RolEmpleado.CAMARERO,
    activo = isActive,
    tienePin = pinHash != null,
    validoDesde = if (validFrom.isEmpty()) LocalDate.MIN else LocalDate.parse(validFrom),
    validoHasta = validTo?.let(LocalDate::parse),
)

/** «Desde siempre» se guarda vacío: `LocalDate.MIN` no es una fecha ISO de cuatro cifras. */
private fun desdeAColumna(d: LocalDate): String = if (d == LocalDate.MIN) "" else d.toString()

/** Las transacciones las abre el caso de uso. */
class RoomEmpleadosRepository @Inject constructor(db: PosDatabase) : EmpleadosRepository {
    private val dao = db.personal()

    override fun observar(): Flow<List<Empleado>> = dao.observeEmployees().map { l -> l.map { it.aDominio() } }
    override suspend fun todos(): List<Empleado> = dao.employees().map { it.aDominio() }
    override suspend fun empleado(id: String): Empleado? = dao.employee(id)?.aDominio()
    override suspend fun insertar(e: Empleado, pinHash: String) =
        dao.insertEmployee(
            EmployeeEntity(e.id, e.nombre, e.rol.name, pinHash, e.activo, desdeAColumna(e.validoDesde), e.validoHasta?.toString()),
        )
    override suspend fun actualizar(e: Empleado) =
        dao.updateEmployee(e.id, e.nombre, e.rol.name, e.activo, desdeAColumna(e.validoDesde), e.validoHasta?.toString())
    override suspend fun cambiarPin(id: String, pinHash: String) = dao.updatePin(id, pinHash)
    override suspend fun pinHash(id: String): String? = dao.employee(id)?.pinHash
}
