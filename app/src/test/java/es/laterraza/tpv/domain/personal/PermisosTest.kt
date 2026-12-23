package es.laterraza.tpv.domain.personal

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pruebas de la tabla de permisos por rol (spec §5). Una prueba por fila de la tabla,
 * con el nombre de la fila en el nombre de la prueba, para que un fallo diga qué
 * permiso cambió.
 */
class PermisosTest {

    private val interruptoresEncendidos = AjustesPermisos(camarerosCobran = true, camarerosAbrenCajon = true)

    // ENCARGADO: todo se puede.

    @Test
    fun `el encargado puede todo sin PIN`() {
        Permiso.entries.forEach { permiso ->
            assertEquals(
                "encargado, $permiso",
                Decision.SI,
                decidir(RolEmpleado.ENCARGADO, permiso, interruptoresEncendidos),
            )
        }
    }

    // CAMARERO con los dos interruptores encendidos: SI.

    @Test
    fun `camarero OPERAR_CUENTA da SI`() = assertCamarero(Permiso.OPERAR_CUENTA, Decision.SI)

    @Test
    fun `camarero QUITAR_SIN_ENVIAR da SI`() = assertCamarero(Permiso.QUITAR_SIN_ENVIAR, Decision.SI)

    @Test
    fun `camarero COBRAR da SI con el interruptor encendido`() = assertCamarero(Permiso.COBRAR, Decision.SI)

    @Test
    fun `camarero ABRIR_CAJA da SI`() = assertCamarero(Permiso.ABRIR_CAJA, Decision.SI)

    @Test
    fun `camarero ENTRADA_CAJA da SI`() = assertCamarero(Permiso.ENTRADA_CAJA, Decision.SI)

    @Test
    fun `camarero CAJON_SIN_COBRO da SI con el interruptor encendido`() =
        assertCamarero(Permiso.CAJON_SIN_COBRO, Decision.SI)

    @Test
    fun `camarero VER_TICKETS da SI`() = assertCamarero(Permiso.VER_TICKETS, Decision.SI)

    @Test
    fun `camarero REIMPRIMIR_TICKET da SI`() = assertCamarero(Permiso.REIMPRIMIR_TICKET, Decision.SI)

    // CAMARERO: con PIN del encargado.

    @Test
    fun `camarero ANULAR_ENVIADO da CON_PIN`() = assertCamarero(Permiso.ANULAR_ENVIADO, Decision.CON_PIN)

    @Test
    fun `camarero INVITAR da CON_PIN`() = assertCamarero(Permiso.INVITAR, Decision.CON_PIN)

    @Test
    fun `camarero ANULAR_CUENTA da CON_PIN`() = assertCamarero(Permiso.ANULAR_CUENTA, Decision.CON_PIN)

    @Test
    fun `camarero SALIDA_CAJA da CON_PIN`() = assertCamarero(Permiso.SALIDA_CAJA, Decision.CON_PIN)

    @Test
    fun `camarero RESOLVER_COBRO_TARJETA da CON_PIN`() = assertCamarero(Permiso.RESOLVER_COBRO_TARJETA, Decision.CON_PIN)

    @Test
    fun `camarero ALTA_CLIENTE da CON_PIN`() = assertCamarero(Permiso.ALTA_CLIENTE, Decision.CON_PIN)

    // CAMARERO: no se le ofrece.

    @Test
    fun `camarero INFORME_X da NO`() = assertCamarero(Permiso.INFORME_X, Decision.NO)

    @Test
    fun `camarero CERRAR_CAJA da NO`() = assertCamarero(Permiso.CERRAR_CAJA, Decision.NO)

    @Test
    fun `camarero REIMPRIMIR_Z da NO`() = assertCamarero(Permiso.REIMPRIMIR_Z, Decision.NO)

    @Test
    fun `camarero ENTRAR_GESTION da NO`() = assertCamarero(Permiso.ENTRAR_GESTION, Decision.NO)

    @Test
    fun `camarero VENTAS_POR_CAMARERO da NO`() = assertCamarero(Permiso.VENTAS_POR_CAMARERO, Decision.NO)

    // Interruptores apagados.

    @Test
    fun `con camarerosCobran apagado, camarero COBRAR da CON_PIN`() {
        val ajustes = interruptoresEncendidos.copy(camarerosCobran = false)
        assertEquals(Decision.CON_PIN, decidir(RolEmpleado.CAMARERO, Permiso.COBRAR, ajustes))
    }

    @Test
    fun `con camarerosAbrenCajon apagado, camarero CAJON_SIN_COBRO da CON_PIN`() {
        val ajustes = interruptoresEncendidos.copy(camarerosAbrenCajon = false)
        assertEquals(Decision.CON_PIN, decidir(RolEmpleado.CAMARERO, Permiso.CAJON_SIN_COBRO, ajustes))
    }

    private fun assertCamarero(permiso: Permiso, esperado: Decision) {
        assertEquals(
            "camarero, $permiso",
            esperado,
            decidir(RolEmpleado.CAMARERO, permiso, interruptoresEncendidos),
        )
    }
}
