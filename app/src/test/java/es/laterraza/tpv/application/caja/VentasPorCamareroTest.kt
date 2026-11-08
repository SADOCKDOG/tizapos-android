package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

/** Gestión › Ventas por camarero: por jornadas de negocio y según quién abrió cada cuenta. */
class VentasPorCamareroTest {

    private val e = Escenario()
    /** Las cuentas se leen todas de una vez: leerlas una a una falla. */
    private val cuentasEnBloque = object : OrderRepository by e.cuentas {
        override suspend fun cuenta(id: String) = error("lee la cuenta $id una a una")
    }
    private val consulta = VentasPorCamarero(e.ventas, cuentasEnBloque, e.empleados, e.ajustes, e.reloj, e.zona, e.exigirPermiso, e.quien)

    private fun ts(dia: Int, hora: Int, minuto: Int = 0) =
        ZonedDateTime.of(2025, 10, dia, hora, minuto, 0, 0, e.zona).toInstant().toEpochMilli()

    private fun dia(d: Int) = LocalDate.of(2025, 10, d)

    private fun cuenta(id: String, empleadoId: String, dispositivo: String = "core") {
        val c = Cuenta.deMesa(id, Ejemplos.I1, comensales = 2, ts = ts(1, 12), actor = Actor(empleadoId, dispositivo))
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (id to c)
    }

    private var numero = 0L

    /** Una venta de [euros] cobrada por el encargado en la tablet: quien cobra no cuenta. */
    private fun venta(cuentaId: String, ts: Long, euros: Long): String {
        val n = ++numero
        val linea = LineaVenta(
            id = "l$n", productoId = "cana", formatoId = "f", nombre = "Caña", nombreFormato = "", cantidad = 1,
            precioUnitario = Cents.of(euros), costeUnitario = null, iva = VatRate(10), esInvitacion = false,
        )
        val total = linea.importe
        e.ventas.ventas["v$n"] = Venta("v$n", "T", n, cuentaId, ts, SesionEncargado.ENCARGADO_ID, "core", listOf(linea), Pago.efectivo(total, total))
        return "v$n"
    }

    private fun preparar() {
        e.empleados.flujo.value = e.empleados.flujo.value + listOf(
            Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO),
            Empleado("emp-ana", "Ana", RolEmpleado.CAMARERO, activo = false),
        )
        cuenta("c-paco", "emp-paco", dispositivo = "movil-1")
        cuenta("c-ana", "emp-ana")
        cuenta("c-enc", SesionEncargado.ENCARGADO_ID)
        cuenta("c-vieja", SesionEncargado.CAMARERO_ID)
        cuenta("c-sin-ficha", "emp-borrado")

        venta("c-paco", ts(12, 12), 100) // jornada 12: fuera
        venta("c-paco", ts(13, 23), 10) // jornada 13
        venta("c-paco", ts(14, 3), 5) // de madrugada: jornada 13
        venta("c-ana", ts(14, 5, 59), 7) // antes de las 06:00: jornada 13
        venta("c-enc", ts(14, 6), 20) // jornada 14
        venta("c-vieja", ts(14, 12), 3) // jornada 14, abierta antes de esta versión
        venta("c-perdida", ts(14, 12, 30), 2) // jornada 14, sin cuenta: para el encargado
        venta("c-sin-ficha", ts(15, 5), 4) // de madrugada: jornada 14
        venta("c-paco", ts(15, 6), 100) // jornada 15: fuera
    }

    @Test
    fun `un rango suma las jornadas pedidas y excluye las de fuera`() = runTest {
        preparar()
        assertEquals(
            listOf(
                LineaResumen("Encargado", 3, Cents.of(25)),
                LineaResumen("Paco", 2, Cents.of(15)),
                LineaResumen("Ana", 1, Cents.of(7)),
                LineaResumen("Sin ficha", 1, Cents.of(4)),
            ),
            consulta(dia(13), dia(14)),
        )
    }

    @Test
    fun `un solo día es su jornada de negocio, con la madrugada siguiente`() = runTest {
        preparar()
        assertEquals(
            listOf(LineaResumen("Paco", 2, Cents.of(15)), LineaResumen("Ana", 1, Cents.of(7))),
            consulta(dia(13), dia(13)),
        )
        assertEquals(
            listOf(LineaResumen("Encargado", 3, Cents.of(25)), LineaResumen("Sin ficha", 1, Cents.of(4))),
            consulta(dia(14), dia(14)),
        )
    }

    @Test
    fun `la jornada empieza a la hora de Gestión › Caja`() = runTest {
        preparar()
        e.ajustes.guardar(Ajuste.INICIO_JORNADA, "05:00")
        // Ana (05:59 del 14) pasa a la jornada 14; lo de las 05:00 del 15 ya es de la 15.
        assertEquals(
            listOf(LineaResumen("Encargado", 3, Cents.of(25)), LineaResumen("Ana", 1, Cents.of(7))),
            consulta(dia(14), dia(14)),
        )
    }

    @Test
    fun `solo cuentan las ventas completadas, como en el Z`() = runTest {
        preparar()
        e.ventas.noCompletadas += venta("c-paco", ts(14, 13), 50)
        assertEquals(
            listOf(LineaResumen("Encargado", 3, Cents.of(25)), LineaResumen("Sin ficha", 1, Cents.of(4))),
            consulta(dia(14), dia(14)),
        )
    }

    @Test
    fun `sin ventas o con las fechas al revés no hay filas`() = runTest {
        preparar()
        assertEquals(emptyList<LineaResumen>(), consulta(dia(20), dia(21)))
        assertEquals(emptyList<LineaResumen>(), consulta(dia(14), dia(13)))
    }

    @Test
    fun `al encargado solo van las sin autor, las del camarero genérico y las que ya no existen`() {
        assertEquals(SesionEncargado.ENCARGADO_ID, camareroQueAbrio(null))
        assertEquals(SesionEncargado.ENCARGADO_ID, camareroQueAbrio(""))
        assertEquals(SesionEncargado.ENCARGADO_ID, camareroQueAbrio(SesionEncargado.CAMARERO_ID))
        // Las que el móvil abrió antes de esta versión ya llevaban a su camarero: siguen contando para él.
        assertEquals("emp-paco", camareroQueAbrio("emp-paco"))
    }

    @Test
    fun `solo el encargado ve las ventas por camarero`() = runTest {
        preparar()
        for (camarero in listOf(Actor("emp-paco", "core"), Ejemplos.CAMARERO_TABLET, Actor("emp-paco", "dev-1"))) {
            val suya = VentasPorCamarero(e.ventas, cuentasEnBloque, e.empleados, e.ajustes, e.reloj, e.zona, e.exigirPermiso) { camarero }
            esperaError<ErrorCuenta.SinPermiso> { suya(dia(14), dia(14)) }
            // Tampoco con Gestión abierta: decide quien opera.
            e.sesion.abrir()
            esperaError<ErrorCuenta.SinPermiso> { suya(dia(14), dia(14)) }
            e.sesion.cerrar()
        }
    }

    @Test
    fun `hoy es la jornada en curso`() = runTest {
        e.reloj.ts = ts(14, 3)
        assertEquals(dia(13), consulta.hoy())
        e.reloj.ts = ts(14, 6)
        assertEquals(dia(14), consulta.hoy())
    }
}
